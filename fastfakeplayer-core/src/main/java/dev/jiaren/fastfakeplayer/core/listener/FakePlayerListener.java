package dev.jiaren.fastfakeplayer.core.listener;

import dev.jiaren.fastfakeplayer.core.bot.AutoFishService;
import dev.jiaren.fastfakeplayer.core.bot.BotManager;
import dev.jiaren.fastfakeplayer.core.bot.FakePlayerInstance;
import dev.jiaren.fastfakeplayer.core.bot.InventoryGuiManager;
import dev.jiaren.fastfakeplayer.core.config.MessageService;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import dev.jiaren.fastfakeplayer.core.gui.BotMenuGuiManager;
import dev.jiaren.fastfakeplayer.core.gui.ChatInputManager;
import dev.jiaren.fastfakeplayer.core.restock.ContainerBindManager;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;

public final class FakePlayerListener implements Listener {
    private final JavaPlugin plugin;
    private final PluginConfig config;
    private final MessageService messages;
    private final BotManager botManager;
    private final InventoryGuiManager guiManager;
    private final BotMenuGuiManager menuGuiManager;
    private final AutoFishService autoFishService;
    private final ContainerBindManager bindManager;
    private final ChatInputManager chatInputManager;

    public FakePlayerListener(
        JavaPlugin plugin,
        PluginConfig config,
        MessageService messages,
        BotManager botManager,
        InventoryGuiManager guiManager,
        BotMenuGuiManager menuGuiManager,
        AutoFishService autoFishService,
        ContainerBindManager bindManager,
        ChatInputManager chatInputManager
    ) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.botManager = botManager;
        this.guiManager = guiManager;
        this.menuGuiManager = menuGuiManager;
        this.autoFishService = autoFishService;
        this.bindManager = bindManager;
        this.chatInputManager = chatInputManager;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRightClickBot(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!config.isRightClickOpenInventory()) {
            return;
        }
        FakePlayerInstance bot = botManager.getBotByUuid(event.getRightClicked().getUniqueId());
        if (bot == null || !bot.isOnline() || bot.getBukkitPlayer().isDead()) {
            return;
        }
        Player clicker = event.getPlayer();
        if (config.isRightClickRequireSneak() && !clicker.isSneaking()) {
            return;
        }
        if (!clicker.hasPermission("fastfakeplayer.invsee")) {
            return;
        }
        if (!botManager.canManage(clicker, bot)) {
            messages.send(clicker, "error.not-owner", Map.of(
                "name", bot.getName(),
                "owner", bot.getOwnerName()
            ));
            event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        guiManager.openInventory(clicker, bot);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerFish(PlayerFishEvent event) {
        FakePlayerInstance bot = botManager.getBotByUuid(event.getPlayer().getUniqueId());
        if (bot != null) {
            autoFishService.handleFishEvent(bot, event);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockInteract(PlayerInteractEvent event) {
        if (bindManager != null) {
            bindManager.handleInteract(event, botManager);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAsyncChat(AsyncChatEvent event) {
        if (chatInputManager != null) {
            chatInputManager.handleAsyncChat(event, botManager, bindManager);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onOwnerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (botManager.isFakePlayer(player.getUniqueId())) {
            return;
        }
        if (bindManager != null) {
            bindManager.clearPlayer(player.getUniqueId());
        }
        if (chatInputManager != null) {
            chatInputManager.clearPlayer(player.getUniqueId());
        }
        botManager.handleOwnerQuit(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBotDeath(PlayerDeathEvent event) {
        FakePlayerInstance bot = botManager.getBotByUuid(event.getPlayer().getUniqueId());
        if (bot == null) {
            return;
        }

        // Immediately close any open invsee sessions so stale GUI snapshots cannot resurrect dropped items.
        guiManager.closeAllForBot(bot.getUniqueId());
        if (!event.getKeepInventory()) {
            botManager.clearStoredInventoryAsync(bot.getKey());
        }

        if (config.getDeathPolicy() == PluginConfig.DeathPolicy.REMOVE) {
            Bukkit.getScheduler().runTask(plugin, () ->
                botManager.removeBot(bot, "Fake player died", false)
            );
        } else {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (plugin.isEnabled() && bot.isOnline()) {
                    if (bot.getBridge().respawn()) {
                        bot.applySettingsToEntity();
                        guiManager.notifyExternalInventoryChange(bot.getUniqueId());
                    }
                }
            }, 2L);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityTarget(EntityTargetLivingEntityEvent event) {
        if (!config.isPreventPhantomTarget() || event.getTarget() == null) {
            return;
        }
        if (event.getEntityType() == EntityType.PHANTOM && botManager.isFakePlayer(event.getTarget().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickupItem(EntityPickupItemEvent event) {
        FakePlayerInstance bot = botManager.getBotByUuid(event.getEntity().getUniqueId());
        if (bot == null) {
            return;
        }
        if (!bot.getSettings().isPickupItems()) {
            event.setCancelled(true);
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (plugin.isEnabled() && bot.isOnline()) {
                guiManager.notifyExternalInventoryChange(bot.getUniqueId());
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBotDamage(EntityDamageEvent event) {
        FakePlayerInstance bot = botManager.getBotByUuid(event.getEntity().getUniqueId());
        if (bot != null && bot.getSettings().isInvulnerable()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!menuGuiManager.handleClick(event)) {
            guiManager.handleClick(event);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!menuGuiManager.handleDrag(event)) {
            guiManager.handleDrag(event);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        menuGuiManager.handleClose(event);
        guiManager.handleClose(event);
    }
}
