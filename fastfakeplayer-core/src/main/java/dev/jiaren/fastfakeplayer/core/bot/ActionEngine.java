package dev.jiaren.fastfakeplayer.core.bot;

import dev.jiaren.fastfakeplayer.api.BotActionMode;
import dev.jiaren.fastfakeplayer.api.BotActionState;
import dev.jiaren.fastfakeplayer.api.BotActionType;
import dev.jiaren.fastfakeplayer.api.NmsBotBridge;
import dev.jiaren.fastfakeplayer.api.event.FakePlayerActionEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Iterator;
import java.util.Map;

public final class ActionEngine {
    private final AutoReplenishService autoReplenishService;
    private AutoEatService autoEatService;
    private AutoFishService autoFishService;
    private ToolGuardService toolGuardService;
    private CombatService combatService;
    private InventoryGuiManager guiManager;
    private long currentTick;

    public ActionEngine(AutoReplenishService autoReplenishService) {
        this.autoReplenishService = autoReplenishService;
    }

    public void bindServices(
        AutoEatService autoEatService,
        AutoFishService autoFishService,
        ToolGuardService toolGuardService,
        CombatService combatService
    ) {
        this.autoEatService = autoEatService;
        this.autoFishService = autoFishService;
        this.toolGuardService = toolGuardService;
        this.combatService = combatService;
    }

    public void setGuiManager(InventoryGuiManager guiManager) {
        this.guiManager = guiManager;
        this.autoReplenishService.setGuiManager(guiManager);
    }

    public void setAction(FakePlayerInstance instance, BotActionType type, BotActionMode mode, int intervalTicks) {
        FakePlayerActionEvent event = new FakePlayerActionEvent(instance, type, mode);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            return;
        }

        if (mode == BotActionMode.ONCE) {
            if (type == BotActionType.SNEAK) {
                boolean next = !instance.getBukkitPlayer().isSneaking();
                instance.getBridge().setSneaking(next);
                return;
            }
            if (type == BotActionType.SPRINT) {
                boolean next = !instance.getBukkitPlayer().isSprinting();
                instance.getBridge().setSprinting(next);
                return;
            }
            if (type == BotActionType.EAT && autoEatService != null) {
                autoEatService.tryStartEating(instance, true);
                return;
            }
            executeActionTick(instance, type, BotActionMode.ONCE);
            return;
        }

        int sanitizedInterval = mode == BotActionMode.CONTINUOUS ? 1 : Math.max(1, intervalTicks);
        BotActionState state = new BotActionState(type, mode, sanitizedInterval, currentTick);
        instance.getMutableActions().put(type, state);
    }

    public void stopAction(FakePlayerInstance instance, BotActionType type) {
        if (type == null) {
            stopAll(instance);
            return;
        }
        instance.getMutableActions().remove(type);
        resetActionState(instance, type);
    }

    public void stopAll(FakePlayerInstance instance) {
        for (BotActionType type : BotActionType.values()) {
            if (instance.getMutableActions().remove(type) != null) {
                resetActionState(instance, type);
            }
        }
        instance.getBridge().stopMining();
        instance.getBridge().setSneaking(false);
        instance.getBridge().setSprinting(false);
        if (autoFishService != null) {
            autoFishService.stopFishing(instance);
        }
    }

    public void tick(Iterable<FakePlayerInstance> instances) {
        currentTick++;
        for (FakePlayerInstance instance : instances) {
            if (!instance.isOnline() || instance.isActionsPaused()) {
                continue;
            }
            Map<BotActionType, BotActionState> actions = instance.getMutableActions();
            if (actions.isEmpty()) {
                continue;
            }

            Iterator<Map.Entry<BotActionType, BotActionState>> it = actions.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<BotActionType, BotActionState> entry = it.next();
                BotActionState state = entry.getValue();
                if (state.getType() == BotActionType.FISH) {
                    continue;
                }
                if (currentTick < state.getNextExecuteTick()) {
                    continue;
                }

                executeActionTick(instance, state.getType(), state.getMode());
                if (state.getMode() == BotActionMode.ONCE) {
                    it.remove();
                } else {
                    int step = state.getMode() == BotActionMode.CONTINUOUS ? 1 : state.getIntervalTicks();
                    state.setNextExecuteTick(currentTick + step);
                }
            }
        }
    }

    private void executeActionTick(FakePlayerInstance instance, BotActionType type, BotActionMode mode) {
        NmsBotBridge bridge = instance.getBridge();
        Player bukkit = instance.getBukkitPlayer();
        if (bukkit == null || bukkit.isDead()) {
            return;
        }

        PlayerInventory inv = bukkit.getInventory();
        ItemStack prevMain = inv.getItemInMainHand().getType().isAir() ? null : inv.getItemInMainHand().clone();
        ItemStack prevOff = inv.getItemInOffHand().getType().isAir() ? null : inv.getItemInOffHand().clone();

        switch (type) {
            case ATTACK -> {
                if (toolGuardService != null) {
                    ToolGuardService.GuardOutcome guard = toolGuardService.checkBeforeAction(instance, BotActionType.ATTACK);
                    if (guard == ToolGuardService.GuardOutcome.STOP_ACTION) {
                        stopAction(instance, BotActionType.ATTACK);
                        return;
                    }
                    if (guard == ToolGuardService.GuardOutcome.WAITING_RESTOCK) {
                        return;
                    }
                }
                if (combatService != null && combatService.isSmartCombatEnabled(instance)) {
                    if (!combatService.aimAtBestTarget(instance)) {
                        return;
                    }
                }
                bridge.attack(mode == BotActionMode.CONTINUOUS);
                autoReplenishService.replenishIfNeeded(instance, prevMain, prevOff);
            }
            case USE -> {
                if (toolGuardService != null) {
                    ToolGuardService.GuardOutcome guard = toolGuardService.checkBeforeAction(instance, BotActionType.USE);
                    if (guard == ToolGuardService.GuardOutcome.STOP_ACTION) {
                        stopAction(instance, BotActionType.USE);
                        return;
                    }
                    if (guard == ToolGuardService.GuardOutcome.WAITING_RESTOCK) {
                        return;
                    }
                }
                bridge.useItemOrInteract();
                autoReplenishService.replenishIfNeeded(instance, prevMain, prevOff);
            }
            case MINE -> {
                if (toolGuardService != null) {
                    toolGuardService.selectBestToolForMining(instance);
                    ToolGuardService.GuardOutcome guard = toolGuardService.checkBeforeAction(instance, BotActionType.MINE);
                    if (guard == ToolGuardService.GuardOutcome.STOP_ACTION) {
                        stopAction(instance, BotActionType.MINE);
                        return;
                    }
                    if (guard == ToolGuardService.GuardOutcome.WAITING_RESTOCK) {
                        bridge.stopMining();
                        return;
                    }
                }
                bridge.tickMineBlock();
                autoReplenishService.replenishIfNeeded(instance, prevMain, prevOff);
            }
            case JUMP -> bridge.jump();
            case SNEAK -> bridge.setSneaking(true);
            case SPRINT -> bridge.setSprinting(true);
            case DROP -> {
                if (bridge.dropItem(false)) {
                    notifyInvChange(instance);
                }
                autoReplenishService.replenishIfNeeded(instance, prevMain, prevOff);
            }
            case DROP_STACK -> {
                if (bridge.dropItem(true)) {
                    notifyInvChange(instance);
                }
                autoReplenishService.replenishIfNeeded(instance, prevMain, prevOff);
            }
            case DROP_ALL -> {
                dropAllItems(bukkit);
                notifyInvChange(instance);
            }
            case SWAP_HANDS -> {
                bridge.swapHands();
                notifyInvChange(instance);
            }
            case EAT -> {
                if (autoEatService != null) {
                    autoEatService.tryStartEating(instance, false);
                }
            }
            case FISH -> bridge.useMainHandItem();
        }
    }

    private void notifyInvChange(FakePlayerInstance instance) {
        if (guiManager != null) {
            guiManager.notifyExternalInventoryChange(instance.getUniqueId());
        }
    }

    private void dropAllItems(Player bukkit) {
        PlayerInventory inv = bukkit.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack != null && !stack.getType().isAir()) {
                inv.setItem(i, null);
                bukkit.getWorld().dropItemNaturally(bukkit.getEyeLocation(), stack.clone());
            }
        }
        ItemStack off = inv.getItemInOffHand();
        if (!off.getType().isAir()) {
            inv.setItemInOffHand(null);
            bukkit.getWorld().dropItemNaturally(bukkit.getEyeLocation(), off.clone());
        }
    }

    private void resetActionState(FakePlayerInstance instance, BotActionType type) {
        NmsBotBridge bridge = instance.getBridge();
        switch (type) {
            case MINE -> bridge.stopMining();
            case SNEAK -> bridge.setSneaking(false);
            case SPRINT -> bridge.setSprinting(false);
            case EAT -> {
                if (autoEatService != null) {
                    autoEatService.cancelAndRestore(instance);
                } else {
                    bridge.stopUsingItem();
                }
            }
            case FISH -> {
                if (autoFishService != null) {
                    autoFishService.stopFishing(instance);
                }
            }
            default -> {
            }
        }
    }
}
