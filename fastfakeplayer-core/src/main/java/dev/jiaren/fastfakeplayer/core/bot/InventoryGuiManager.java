package dev.jiaren.fastfakeplayer.core.bot;

import dev.jiaren.fastfakeplayer.core.config.MessageService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class InventoryGuiManager {
    private static final int GUI_SIZE = 54;
    private static final int SLOT_INFO = 40;
    private static final int SLOT_HELMET = 45;
    private static final int SLOT_CHESTPLATE = 46;
    private static final int SLOT_LEGGINGS = 47;
    private static final int SLOT_BOOTS = 48;
    private static final int SLOT_OFFHAND = 49;
    private static final int SLOT_SAVE = 51;
    private static final int SLOT_STOP_ACTIONS = 52;
    private static final int SLOT_CLOSE = 53;

    private final JavaPlugin plugin;
    private final MessageService messages;
    private final Map<UUID, BotInventoryHolder> openSessions = new ConcurrentHashMap<>();
    private BotManager botManager;

    public InventoryGuiManager(JavaPlugin plugin, MessageService messages) {
        this.plugin = plugin;
        this.messages = messages;
    }

    public void setBotManager(BotManager botManager) {
        this.botManager = botManager;
    }

    public void openInventory(Player viewer, FakePlayerInstance bot) {
        BotInventoryHolder holder = new BotInventoryHolder(bot.getUniqueId(), bot.getName());
        Component title = Component.text("假人背包: " + bot.getName(), NamedTextColor.DARK_AQUA);
        Inventory gui = Bukkit.createInventory(holder, GUI_SIZE, title);
        holder.setInventory(gui);

        syncBotToGui(bot, gui);
        openSessions.put(viewer.getUniqueId(), holder);
        viewer.openInventory(gui);
        messages.send(viewer, "info.invsee-opened", Map.of("name", bot.getName()));
    }

    public void refreshAllOpenGuis() {
        if (botManager == null || openSessions.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, BotInventoryHolder> entry : Set.copyOf(openSessions.entrySet())) {
            Player viewer = Bukkit.getPlayer(entry.getKey());
            BotInventoryHolder holder = entry.getValue();
            if (viewer == null || !viewer.isOnline()) {
                openSessions.remove(entry.getKey());
                continue;
            }
            FakePlayerInstance bot = botManager.getBotByUuid(holder.botUuid);
            if (bot == null || !bot.isOnline()) {
                openSessions.remove(entry.getKey());
                viewer.closeInventory();
                continue;
            }
            if (viewer.getOpenInventory().getTopInventory().getHolder() instanceof BotInventoryHolder active
                && active.botUuid.equals(holder.botUuid)) {
                syncBotToGui(bot, active.getInventory());
            } else {
                openSessions.remove(entry.getKey());
            }
        }
    }

    public void closeAllForBot(UUID botUuid) {
        for (Map.Entry<UUID, BotInventoryHolder> entry : Set.copyOf(openSessions.entrySet())) {
            if (entry.getValue().botUuid.equals(botUuid)) {
                Player viewer = Bukkit.getPlayer(entry.getKey());
                openSessions.remove(entry.getKey());
                if (viewer != null && viewer.isOnline()
                    && viewer.getOpenInventory().getTopInventory().getHolder() instanceof BotInventoryHolder active
                    && active.botUuid.equals(botUuid)) {
                    viewer.closeInventory();
                }
            }
        }
    }

    public void closeAll() {
        for (UUID viewerId : Set.copyOf(openSessions.keySet())) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null && viewer.isOnline()
                && viewer.getOpenInventory().getTopInventory().getHolder() instanceof BotInventoryHolder) {
                viewer.closeInventory();
            }
        }
        openSessions.clear();
    }

    public void handleClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BotInventoryHolder holder)) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player viewer)) {
            return;
        }
        FakePlayerInstance bot = botManager == null ? null : botManager.getBotByUuid(holder.botUuid);
        if (bot == null || !bot.isOnline()) {
            event.setCancelled(true);
            viewer.closeInventory();
            return;
        }

        int rawSlot = event.getRawSlot();
        if (rawSlot >= 0 && rawSlot < GUI_SIZE) {
            if (isDecorativeOrButtonSlot(rawSlot)) {
                event.setCancelled(true);
                handleButtonClick(viewer, bot, rawSlot);
                return;
            }
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (bot.isOnline()) {
                syncGuiToBot(holder.getInventory(), bot);
                syncBotToGui(bot, holder.getInventory());
            }
        });
    }

    public void handleDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BotInventoryHolder holder)) {
            return;
        }
        FakePlayerInstance bot = botManager == null ? null : botManager.getBotByUuid(holder.botUuid);
        if (bot == null || !bot.isOnline()) {
            event.setCancelled(true);
            return;
        }

        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot >= 0 && rawSlot < GUI_SIZE && isDecorativeOrButtonSlot(rawSlot)) {
                event.setCancelled(true);
                return;
            }
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (bot.isOnline()) {
                syncGuiToBot(holder.getInventory(), bot);
                syncBotToGui(bot, holder.getInventory());
            }
        });
    }

    public void handleClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof BotInventoryHolder holder)) {
            return;
        }
        openSessions.remove(event.getPlayer().getUniqueId());
        FakePlayerInstance bot = botManager == null ? null : botManager.getBotByUuid(holder.botUuid);
        if (bot != null && bot.isOnline()) {
            syncGuiToBot(holder.getInventory(), bot);
        }
    }

    private void handleButtonClick(Player viewer, FakePlayerInstance bot, int rawSlot) {
        if (rawSlot >= 36 && rawSlot <= 44 && rawSlot != SLOT_INFO) {
            int targetHotbar = rawSlot - 36;
            bot.getBridge().setHeldSlot(targetHotbar);
            messages.send(viewer, "info.slot-changed", Map.of(
                "name", bot.getName(),
                "slot", String.valueOf(targetHotbar)
            ));
            syncBotToGui(bot, viewer.getOpenInventory().getTopInventory());
            return;
        }

        if (rawSlot == SLOT_SAVE && botManager != null) {
            botManager.saveBotAsync(bot);
            messages.send(viewer, "info.saved-one", Map.of("name", bot.getName()));
        } else if (rawSlot == SLOT_STOP_ACTIONS && botManager != null) {
            botManager.stopAction(bot, null);
            messages.send(viewer, "info.action-stopped", Map.of(
                "name", bot.getName(),
                "action", "all"
            ));
            syncBotToGui(bot, viewer.getOpenInventory().getTopInventory());
        } else if (rawSlot == SLOT_CLOSE) {
            viewer.closeInventory();
        }
    }

    private void syncBotToGui(FakePlayerInstance bot, Inventory gui) {
        Player bukkit = bot.getBukkitPlayer();
        if (bukkit == null) {
            return;
        }
        PlayerInventory inv = bukkit.getInventory();
        int heldSlot = inv.getHeldItemSlot();

        for (int i = 0; i < 36; i++) {
            ItemStack item = inv.getItem(i);
            gui.setItem(i, item == null ? null : item.clone());
        }

        for (int i = 0; i < 9; i++) {
            int barSlot = 36 + i;
            if (barSlot == SLOT_INFO) {
                gui.setItem(barSlot, createInfoItem(bot, bukkit));
            } else if (i == heldSlot) {
                gui.setItem(barSlot, createPane(
                    Material.LIME_STAINED_GLASS_PANE,
                    Component.text("当前手持栏位: " + i, NamedTextColor.GREEN),
                    List.of(Component.text("上方即假人主手物品", NamedTextColor.GRAY))
                ));
            } else {
                gui.setItem(barSlot, createPane(
                    Material.GRAY_STAINED_GLASS_PANE,
                    Component.text("点击切换手持栏位 -> " + i, NamedTextColor.GRAY),
                    List.of(Component.text("对应上方快捷栏第 " + i + " 格", NamedTextColor.DARK_GRAY))
                ));
            }
        }

        gui.setItem(SLOT_HELMET, cloneOrNull(inv.getHelmet()));
        gui.setItem(SLOT_CHESTPLATE, cloneOrNull(inv.getChestplate()));
        gui.setItem(SLOT_LEGGINGS, cloneOrNull(inv.getLeggings()));
        gui.setItem(SLOT_BOOTS, cloneOrNull(inv.getBoots()));
        gui.setItem(SLOT_OFFHAND, cloneOrNull(inv.getItemInOffHand()));

        gui.setItem(50, createPane(
            Material.BLACK_STAINED_GLASS_PANE,
            Component.text("左方 5 格: 头盔/胸甲/护腿/靴子/副手", NamedTextColor.YELLOW),
            List.of(Component.text("直接放入或取出物品即可实时同步", NamedTextColor.GRAY))
        ));
        gui.setItem(SLOT_SAVE, createPane(
            Material.WRITABLE_BOOK,
            Component.text("立即保存假人快照", NamedTextColor.AQUA),
            List.of(Component.text("点击将位置/背包/设置写入存储", NamedTextColor.GRAY))
        ));
        gui.setItem(SLOT_STOP_ACTIONS, createPane(
            Material.REDSTONE,
            Component.text("停止全部动作", NamedTextColor.GOLD),
            List.of(Component.text("点击中止当前假人的循环动作", NamedTextColor.GRAY))
        ));
        gui.setItem(SLOT_CLOSE, createPane(
            Material.BARRIER,
            Component.text("关闭界面", NamedTextColor.RED),
            List.of()
        ));
    }

    private void syncGuiToBot(Inventory gui, FakePlayerInstance bot) {
        Player bukkit = bot.getBukkitPlayer();
        if (bukkit == null) {
            return;
        }
        PlayerInventory inv = bukkit.getInventory();
        for (int i = 0; i < 36; i++) {
            inv.setItem(i, cloneOrNull(gui.getItem(i)));
        }
        inv.setHelmet(cloneOrNull(gui.getItem(SLOT_HELMET)));
        inv.setChestplate(cloneOrNull(gui.getItem(SLOT_CHESTPLATE)));
        inv.setLeggings(cloneOrNull(gui.getItem(SLOT_LEGGINGS)));
        inv.setBoots(cloneOrNull(gui.getItem(SLOT_BOOTS)));
        inv.setItemInOffHand(cloneOrNull(gui.getItem(SLOT_OFFHAND)));
    }

    private ItemStack createInfoItem(FakePlayerInstance bot, Player bukkit) {
        return createPane(
            Material.NETHER_STAR,
            Component.text("假人状态: " + bot.getName(), NamedTextColor.AQUA),
            List.of(
                Component.text("拥有者: " + bot.getOwnerName(), NamedTextColor.GRAY),
                Component.text(String.format("生命: %.1f | 饱食: %d", bukkit.getHealth(), bukkit.getFoodLevel()), NamedTextColor.GREEN),
                Component.text("手持槽位: " + bukkit.getInventory().getHeldItemSlot(), NamedTextColor.YELLOW),
                Component.text("常驻: " + (bot.getSettings().isResident() ? "是" : "否")
                    + " | 自动补货: " + (bot.getSettings().isAutoReplenish() ? "开" : "关"), NamedTextColor.GOLD),
                Component.text("活跃动作数: " + bot.getActiveActions().size(), NamedTextColor.LIGHT_PURPLE)
            )
        );
    }

    private ItemStack createPane(Material material, Component name, List<Component> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(name.decoration(TextDecoration.ITALIC, false));
            if (!lore.isEmpty()) {
                meta.lore(lore.stream().map(c -> c.decoration(TextDecoration.ITALIC, false)).toList());
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static ItemStack cloneOrNull(ItemStack stack) {
        return (stack == null || stack.getType().isAir()) ? null : stack.clone();
    }

    private static boolean isDecorativeOrButtonSlot(int rawSlot) {
        return (rawSlot >= 36 && rawSlot <= 44) || (rawSlot >= 50 && rawSlot <= 53);
    }

    public static final class BotInventoryHolder implements InventoryHolder {
        private final UUID botUuid;
        private final String botName;
        private Inventory inventory;

        private BotInventoryHolder(UUID botUuid, String botName) {
            this.botUuid = botUuid;
            this.botName = botName;
        }

        public UUID getBotUuid() {
            return botUuid;
        }

        public String getBotName() {
            return botName;
        }

        private void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }
}
