package dev.jiaren.fastfakeplayer.core.bot;

import dev.jiaren.fastfakeplayer.api.BotActionType;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import dev.jiaren.fastfakeplayer.core.nav.NavigationService;
import dev.jiaren.fastfakeplayer.core.restock.ContainerRestockService;
import org.bukkit.Material;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.lang.ref.WeakReference;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AutoFishService {
    private static final Set<Material> FISH_PROTECTED_ITEMS = Set.of(
        Material.FISHING_ROD,
        Material.TORCH,
        Material.SHIELD,
        Material.TOTEM_OF_UNDYING
    );

    private final PluginConfig config;
    private final NavigationService navigationService;
    private final ContainerRestockService restockService;
    private final Map<UUID, FishSession> sessions = new ConcurrentHashMap<>();
    private ToolGuardService toolGuardService;
    private InventoryGuiManager guiManager;
    private long currentTick;

    public AutoFishService(
        PluginConfig config,
        NavigationService navigationService,
        ContainerRestockService restockService
    ) {
        this.config = config;
        this.navigationService = navigationService;
        this.restockService = restockService;
    }

    public void setGuiManager(InventoryGuiManager guiManager) {
        this.guiManager = guiManager;
    }

    public void setToolGuardService(ToolGuardService toolGuardService) {
        this.toolGuardService = toolGuardService;
    }

    public void handleFishEvent(FakePlayerInstance bot, PlayerFishEvent event) {
        if (bot == null || !bot.getActiveActions().containsKey(BotActionType.FISH)) {
            return;
        }
        FishSession session = sessions.computeIfAbsent(bot.getUniqueId(), k -> new FishSession());
        switch (event.getState()) {
            case FISHING -> {
                session.hookRef = new WeakReference<>(event.getHook());
                session.castTick = currentTick;
                session.bitePending = false;
            }
            case BITE -> {
                session.hookRef = new WeakReference<>(event.getHook());
                session.bitePending = true;
            }
            case CAUGHT_FISH, CAUGHT_ENTITY, IN_GROUND, REEL_IN, FAILED_ATTEMPT -> {
                session.hookRef = null;
                session.bitePending = false;
                session.nextCastAllowedTick = currentTick + config.getAutoFishRecastDelayTicks();
            }
            default -> {
            }
        }
    }

    public void tick(Collection<FakePlayerInstance> bots) {
        currentTick++;
        for (FakePlayerInstance bot : bots) {
            if (!bot.isOnline()) {
                cleanupSession(bot.getUniqueId());
                continue;
            }
            if (!bot.getActiveActions().containsKey(BotActionType.FISH)) {
                cleanupSession(bot.getUniqueId());
                continue;
            }
            if (bot.isActionsPaused() || navigationService.isBusyWithLogistics(bot.getUniqueId())) {
                continue;
            }
            tickFishBot(bot);
        }
    }

    private void tickFishBot(FakePlayerInstance bot) {
        Player player = bot.getBukkitPlayer();
        if (player == null || player.isDead()) {
            return;
        }
        FishSession session = sessions.computeIfAbsent(bot.getUniqueId(), k -> new FishSession());

        if (session.bitePending) {
            session.bitePending = false;
            if (ensureFishingRodInMainHand(bot)) {
                bot.getBridge().useMainHandItem();
            }
            session.hookRef = null;
            session.nextCastAllowedTick = currentTick + config.getAutoFishRecastDelayTicks();
            checkAutoStoreLoot(bot);
            return;
        }

        FishHook activeHook = session.hookRef == null ? null : session.hookRef.get();
        if (activeHook != null && activeHook.isValid() && !activeHook.isDead()) {
            if (currentTick - session.castTick >= config.getAutoFishBiteTimeoutTicks()) {
                if (ensureFishingRodInMainHand(bot)) {
                    bot.getBridge().useMainHandItem();
                }
                if (activeHook.isValid()) {
                    activeHook.remove();
                }
                session.hookRef = null;
                session.nextCastAllowedTick = currentTick + config.getAutoFishRecastDelayTicks();
            }
            return;
        }

        if (currentTick < session.nextCastAllowedTick) {
            return;
        }

        if (checkAutoStoreLoot(bot)) {
            return;
        }

        if (!ensureFishingRodInMainHand(bot)) {
            if (currentTick >= session.nextRodRestockAttemptTick) {
                session.nextRodRestockAttemptTick = currentTick + 80L;
                restockService.requestImmediateMaterial(bot, Material.FISHING_ROD, 1);
            }
            return;
        }

        if (toolGuardService != null) {
            ToolGuardService.GuardOutcome guard = toolGuardService.checkBeforeAction(bot, BotActionType.FISH);
            if (guard == ToolGuardService.GuardOutcome.STOP_ACTION) {
                bot.getMutableActions().remove(BotActionType.FISH);
                cleanupSession(bot.getUniqueId());
                return;
            }
            if (guard == ToolGuardService.GuardOutcome.WAITING_RESTOCK) {
                return;
            }
        }

        if (bot.getBridge().useMainHandItem()) {
            session.castTick = currentTick;
            session.nextCastAllowedTick = currentTick + 10L;
        }
    }

    private boolean ensureFishingRodInMainHand(FakePlayerInstance bot) {
        PlayerInventory inv = bot.getBukkitPlayer().getInventory();
        boolean guardOn = bot.getSettings().isToolGuard();
        int threshold = bot.getSettings().getToolGuardThreshold();

        ItemStack main = inv.getItemInMainHand();
        if (main.getType() == Material.FISHING_ROD && (!guardOn || !ToolGuardService.isLowDurability(main, threshold))) {
            return true;
        }
        for (int slot = 0; slot < 9; slot++) {
            ItemStack item = inv.getItem(slot);
            if (item != null && item.getType() == Material.FISHING_ROD
                && (!guardOn || !ToolGuardService.isLowDurability(item, threshold))) {
                bot.getBridge().setHeldSlot(slot);
                return true;
            }
        }
        for (int slot = 9; slot < 36; slot++) {
            ItemStack item = inv.getItem(slot);
            if (item != null && item.getType() == Material.FISHING_ROD
                && (!guardOn || !ToolGuardService.isLowDurability(item, threshold))) {
                ItemStack prev = inv.getItemInMainHand().clone();
                ItemStack rod = item.clone();
                inv.setItem(slot, prev.getType().isAir() ? null : prev);
                inv.setItemInMainHand(rod);
                if (guiManager != null) {
                    guiManager.notifyExternalInventoryChange(bot.getUniqueId());
                }
                return true;
            }
        }
        return main.getType() == Material.FISHING_ROD;
    }

    private boolean checkAutoStoreLoot(FakePlayerInstance bot) {
        if (!bot.getSettings().isFishAutoStore()) {
            return false;
        }
        int freeSlots = countFreeMainSlots(bot.getBukkitPlayer().getInventory());
        if (freeSlots > config.getAutoFishStoreFreeSlots()) {
            return false;
        }
        return restockService.triggerDepositLoot(
            bot,
            FISH_PROTECTED_ITEMS,
            config.getAutoFishStoreSearchRadius()
        );
    }

    private static int countFreeMainSlots(PlayerInventory inv) {
        int free = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.getType().isAir()) {
                free++;
            }
        }
        return free;
    }

    public void stopFishing(FakePlayerInstance bot) {
        if (bot == null) {
            return;
        }
        cleanupSession(bot.getUniqueId());
    }

    public void removeBot(UUID botUuid) {
        cleanupSession(botUuid);
    }

    private void cleanupSession(UUID botUuid) {
        if (botUuid == null) {
            return;
        }
        FishSession session = sessions.remove(botUuid);
        if (session != null && session.hookRef != null) {
            FishHook hook = session.hookRef.get();
            if (hook != null && hook.isValid()) {
                hook.remove();
            }
        }
    }

    private static final class FishSession {
        WeakReference<FishHook> hookRef;
        long castTick;
        long nextCastAllowedTick;
        long nextRodRestockAttemptTick;
        boolean bitePending;
    }
}
