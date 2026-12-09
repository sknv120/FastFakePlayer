package dev.jiaren.fastfakeplayer.core.bot;

import dev.jiaren.fastfakeplayer.core.config.MessageService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.EquipmentSlot;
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

    private static final int EDITABLE_COUNT = 41; // 0..35 (storage) + 36..40 (helmet..offhand)

    private final JavaPlugin plugin;
    private final MessageService messages;
    private final Map<UUID, BotInventoryHolder> openSessions = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> botEditors = new ConcurrentHashMap<>();
    private final Map<UUID, PendingSync> pendingSyncs = new ConcurrentHashMap<>();
    private BotManager botManager;

    public InventoryGuiManager(JavaPlugin plugin, MessageService messages) {
        this.plugin = plugin;
        this.messages = messages;
    }

    public void setBotManager(BotManager botManager) {
        this.botManager = botManager;
    }

    public void openInventory(Player viewer, FakePlayerInstance bot) {
        if (viewer == null || bot == null || !bot.isOnline()) {
            return;
        }
        Player bukkitBot = bot.getBukkitPlayer();
        if (bukkitBot == null || bukkitBot.isDead()) {
            return;
        }

        UUID botUuid = bot.getUniqueId();
        UUID viewerId = viewer.getUniqueId();

        UUID currentEditorId = botEditors.get(botUuid);
        if (currentEditorId != null && !currentEditorId.equals(viewerId)) {
            Player currentEditor = Bukkit.getPlayer(currentEditorId);
            if (currentEditor != null && currentEditor.isOnline()
                && currentEditor.getOpenInventory().getTopInventory().getHolder() instanceof BotInventoryHolder active
                && active.botUuid.equals(botUuid)) {
                messages.send(viewer, "error.invsee-locked", Map.of(
                    "name", bot.getName(),
                    "viewer", currentEditor.getName()
                ));
                return;
            }
            botEditors.remove(botUuid, currentEditorId);
            openSessions.remove(currentEditorId);
        }

        releaseViewerSession(viewerId);
        flushPendingSync(bot);

        BotInventoryHolder holder = new BotInventoryHolder(botUuid, bot.getName());
        Component title = Component.text("假人背包: " + bot.getName(), NamedTextColor.DARK_AQUA);
        Inventory gui = Bukkit.createInventory(holder, GUI_SIZE, title);
        holder.setInventory(gui);

        syncBotToGui(bot, gui);
        openSessions.put(viewerId, holder);
        botEditors.put(botUuid, viewerId);
        viewer.openInventory(gui);
        messages.send(viewer, "info.invsee-opened", Map.of("name", bot.getName()));
    }

    public void refreshAllOpenGuis() {
        if (botManager == null || openSessions.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, BotInventoryHolder> entry : Set.copyOf(openSessions.entrySet())) {
            UUID viewerId = entry.getKey();
            BotInventoryHolder holder = entry.getValue();
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer == null || !viewer.isOnline()) {
                openSessions.remove(viewerId);
                botEditors.remove(holder.botUuid, viewerId);
                continue;
            }
            FakePlayerInstance bot = botManager.getBotByUuid(holder.botUuid);
            if (bot == null || !bot.isOnline() || bot.getBukkitPlayer() == null || bot.getBukkitPlayer().isDead()) {
                openSessions.remove(viewerId);
                botEditors.remove(holder.botUuid, viewerId);
                pendingSyncs.remove(holder.botUuid);
                viewer.closeInventory();
                continue;
            }
            if (pendingSyncs.containsKey(holder.botUuid)) {
                continue;
            }
            if (viewer.getOpenInventory().getTopInventory().getHolder() instanceof BotInventoryHolder active
                && active.botUuid.equals(holder.botUuid)) {
                syncBotToGui(bot, active.getInventory());
            } else {
                openSessions.remove(viewerId);
                botEditors.remove(holder.botUuid, viewerId);
            }
        }
    }

    public void flushAllPendingSyncs() {
        if (botManager == null || pendingSyncs.isEmpty()) {
            return;
        }
        for (UUID botUuid : Set.copyOf(pendingSyncs.keySet())) {
            FakePlayerInstance bot = botManager.getBotByUuid(botUuid);
            if (bot != null) {
                flushPendingSync(bot);
            } else {
                pendingSyncs.remove(botUuid);
            }
        }
    }

    public void flushPendingSync(FakePlayerInstance bot) {
        if (bot == null) {
            return;
        }
        UUID botUuid = bot.getUniqueId();
        PendingSync pending = pendingSyncs.remove(botUuid);
        if (pending == null) {
            return;
        }
        Player bukkitBot = bot.getBukkitPlayer();
        if (!bot.isOnline() || bukkitBot == null || bukkitBot.isDead()) {
            return;
        }

        PlayerInventory inv = bukkitBot.getInventory();
        for (int idx = 0; idx < EDITABLE_COUNT; idx++) {
            int guiSlot = editableIndexToGuiSlot(idx);
            ItemStack before = pending.beforeEditable[idx];
            ItemStack after = cloneOrNull(pending.gui.getItem(guiSlot));
            if (itemsEqual(before, after)) {
                continue;
            }
            if (isArmorSlot(guiSlot) && after != null && !isValidForArmorSlot(guiSlot, after)) {
                continue;
            }
            ItemStack live = getBotEditableSlot(inv, idx);
            if (itemsEqual(live, before)) {
                setBotEditableSlot(inv, idx, after);
            }
        }

        Player viewer = Bukkit.getPlayer(pending.viewerId);
        if (viewer != null && viewer.isOnline()
            && viewer.getOpenInventory().getTopInventory().getHolder() instanceof BotInventoryHolder active
            && active.botUuid.equals(botUuid)) {
            syncBotToGui(bot, active.getInventory());
        }
    }

    public void notifyExternalInventoryChange(UUID botUuid) {
        if (botUuid == null || botManager == null) {
            return;
        }
        FakePlayerInstance bot = botManager.getBotByUuid(botUuid);
        if (bot == null) {
            pendingSyncs.remove(botUuid);
            return;
        }
        flushPendingSync(bot);

        UUID editorId = botEditors.get(botUuid);
        if (editorId == null) {
            return;
        }
        Player viewer = Bukkit.getPlayer(editorId);
        if (viewer == null || !viewer.isOnline()) {
            botEditors.remove(botUuid, editorId);
            openSessions.remove(editorId);
            return;
        }
        if (bot.isOnline() && bot.getBukkitPlayer() != null && !bot.getBukkitPlayer().isDead()
            && viewer.getOpenInventory().getTopInventory().getHolder() instanceof BotInventoryHolder active
            && active.botUuid.equals(botUuid)) {
            syncBotToGui(bot, active.getInventory());
        }
    }

    public void closeAllForBot(UUID botUuid) {
        if (botUuid == null) {
            return;
        }
        FakePlayerInstance bot = botManager == null ? null : botManager.getBotByUuid(botUuid);
        if (bot != null) {
            flushPendingSync(bot);
        } else {
            pendingSyncs.remove(botUuid);
        }

        UUID editorId = botEditors.remove(botUuid);
        if (editorId != null) {
            openSessions.remove(editorId);
            Player viewer = Bukkit.getPlayer(editorId);
            if (viewer != null && viewer.isOnline()
                && viewer.getOpenInventory().getTopInventory().getHolder() instanceof BotInventoryHolder active
                && active.botUuid.equals(botUuid)) {
                viewer.closeInventory();
            }
        }
        for (Map.Entry<UUID, BotInventoryHolder> entry : Set.copyOf(openSessions.entrySet())) {
            if (entry.getValue().botUuid.equals(botUuid)) {
                openSessions.remove(entry.getKey());
                Player viewer = Bukkit.getPlayer(entry.getKey());
                if (viewer != null && viewer.isOnline()
                    && viewer.getOpenInventory().getTopInventory().getHolder() instanceof BotInventoryHolder active
                    && active.botUuid.equals(botUuid)) {
                    viewer.closeInventory();
                }
            }
        }
    }

    public void closeAll() {
        for (UUID botUuid : Set.copyOf(pendingSyncs.keySet())) {
            FakePlayerInstance bot = botManager == null ? null : botManager.getBotByUuid(botUuid);
            if (bot != null) {
                flushPendingSync(bot);
            }
        }
        pendingSyncs.clear();
        botEditors.clear();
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
        if (bot == null || !bot.isOnline() || bot.getBukkitPlayer() == null || bot.getBukkitPlayer().isDead()) {
            event.setCancelled(true);
            releaseViewerSession(viewer.getUniqueId());
            viewer.closeInventory();
            return;
        }
        if (!viewer.getUniqueId().equals(botEditors.get(holder.botUuid))) {
            event.setCancelled(true);
            viewer.closeInventory();
            return;
        }
        if (!viewer.hasPermission("fastfakeplayer.invsee") || !botManager.canManage(viewer, bot)) {
            event.setCancelled(true);
            releaseViewerSession(viewer.getUniqueId());
            viewer.closeInventory();
            messages.send(viewer, "error.no-permission");
            return;
        }

        // Commit any previous click from the same tick before inspecting the new click.
        flushPendingSync(bot);

        InventoryAction action = event.getAction();
        if (action == InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }

        int rawSlot = event.getRawSlot();
        if (rawSlot >= 0 && rawSlot < GUI_SIZE) {
            if (isDecorativeOrButtonSlot(rawSlot)) {
                event.setCancelled(true);
                handleButtonClick(viewer, bot, rawSlot);
                return;
            }
            if (isArmorSlot(rawSlot)) {
                ItemStack incoming = resolveIncomingArmorItem(viewer, event);
                if (incoming != null && !incoming.getType().isAir() && !isValidForArmorSlot(rawSlot, incoming)) {
                    event.setCancelled(true);
                    return;
                }
            }
        } else if (rawSlot >= GUI_SIZE) {
            if (action == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
                event.setCancelled(true);
                handleShiftClickFromViewerToBot(event, bot, holder.getInventory());
                return;
            }
            // Click strictly inside viewer's own bottom inventory without moving into top GUI.
            return;
        } else {
            // Clicked outside inventory window.
            return;
        }

        ItemStack[] before = snapshotEditableSlots(holder.getInventory());
        pendingSyncs.put(bot.getUniqueId(), new PendingSync(viewer.getUniqueId(), holder.getInventory(), before));
        Bukkit.getScheduler().runTask(plugin, () -> flushPendingSync(bot));
    }

    public void handleDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BotInventoryHolder holder)) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player viewer)) {
            return;
        }
        FakePlayerInstance bot = botManager == null ? null : botManager.getBotByUuid(holder.botUuid);
        if (bot == null || !bot.isOnline() || bot.getBukkitPlayer() == null || bot.getBukkitPlayer().isDead()) {
            event.setCancelled(true);
            releaseViewerSession(viewer.getUniqueId());
            viewer.closeInventory();
            return;
        }
        if (!viewer.getUniqueId().equals(botEditors.get(holder.botUuid))
            || !viewer.hasPermission("fastfakeplayer.invsee")
            || !botManager.canManage(viewer, bot)) {
            event.setCancelled(true);
            viewer.closeInventory();
            return;
        }

        boolean touchesTop = false;
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot >= 0 && rawSlot < GUI_SIZE) {
                touchesTop = true;
                if (isDecorativeOrButtonSlot(rawSlot)) {
                    event.setCancelled(true);
                    return;
                }
                if (isArmorSlot(rawSlot) && !isValidForArmorSlot(rawSlot, event.getOldCursor())) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
        if (!touchesTop) {
            return;
        }

        flushPendingSync(bot);
        ItemStack[] before = snapshotEditableSlots(holder.getInventory());
        pendingSyncs.put(bot.getUniqueId(), new PendingSync(viewer.getUniqueId(), holder.getInventory(), before));
        Bukkit.getScheduler().runTask(plugin, () -> flushPendingSync(bot));
    }

    public void handleClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof BotInventoryHolder holder)) {
            return;
        }
        UUID viewerId = event.getPlayer().getUniqueId();
        openSessions.remove(viewerId);
        botEditors.remove(holder.botUuid, viewerId);

        PendingSync pending = pendingSyncs.get(holder.botUuid);
        if (pending != null && pending.viewerId.equals(viewerId)) {
            FakePlayerInstance bot = botManager == null ? null : botManager.getBotByUuid(holder.botUuid);
            if (bot != null) {
                flushPendingSync(bot);
            } else {
                pendingSyncs.remove(holder.botUuid);
            }
        }
    }

    private void handleShiftClickFromViewerToBot(InventoryClickEvent event, FakePlayerInstance bot, Inventory gui) {
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        Player bukkitBot = bot.getBukkitPlayer();
        if (bukkitBot == null || bukkitBot.isDead()) {
            return;
        }

        ItemStack remaining = clicked.clone();
        PlayerInventory botInv = bukkitBot.getInventory();

        // First stack into matching partial slots in 0..35.
        int maxStack = remaining.getMaxStackSize();
        for (int slot = 0; slot < 36 && remaining.getAmount() > 0; slot++) {
            ItemStack existing = botInv.getItem(slot);
            if (existing != null && !existing.getType().isAir()
                && existing.isSimilar(remaining) && existing.getAmount() < maxStack) {
                int space = maxStack - existing.getAmount();
                int transfer = Math.min(space, remaining.getAmount());
                existing.setAmount(existing.getAmount() + transfer);
                botInv.setItem(slot, existing);
                remaining.setAmount(remaining.getAmount() - transfer);
            }
        }

        // Then fill empty slots in 0..35.
        for (int slot = 0; slot < 36 && remaining.getAmount() > 0; slot++) {
            ItemStack existing = botInv.getItem(slot);
            if (existing == null || existing.getType().isAir()) {
                botInv.setItem(slot, remaining.clone());
                remaining.setAmount(0);
            }
        }

        event.setCurrentItem(remaining.getAmount() > 0 ? remaining : null);
        syncBotToGui(bot, gui);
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
            if (!viewer.hasPermission("fastfakeplayer.save")) {
                messages.send(viewer, "error.no-permission");
                return;
            }
            botManager.saveBotForSender(viewer, bot);
        } else if (rawSlot == SLOT_STOP_ACTIONS && botManager != null) {
            if (!viewer.hasPermission("fastfakeplayer.action")) {
                messages.send(viewer, "error.no-permission");
                return;
            }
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

    private void releaseViewerSession(UUID viewerId) {
        BotInventoryHolder old = openSessions.remove(viewerId);
        if (old != null) {
            botEditors.remove(old.botUuid, viewerId);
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
            gui.setItem(i, cloneOrNull(inv.getItem(i)));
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
            List.of(Component.text("盔甲槽已启用类型校验，单人互斥编辑防刷物", NamedTextColor.GRAY))
        ));
        gui.setItem(SLOT_SAVE, createPane(
            Material.WRITABLE_BOOK,
            Component.text("立即保存假人快照", NamedTextColor.AQUA),
            List.of(Component.text("常驻/管理员保存完整状态，普通假人保存模板", NamedTextColor.GRAY))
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

    private static ItemStack[] snapshotEditableSlots(Inventory gui) {
        ItemStack[] snapshot = new ItemStack[EDITABLE_COUNT];
        for (int idx = 0; idx < EDITABLE_COUNT; idx++) {
            snapshot[idx] = cloneOrNull(gui.getItem(editableIndexToGuiSlot(idx)));
        }
        return snapshot;
    }

    private static int editableIndexToGuiSlot(int idx) {
        if (idx < 36) {
            return idx;
        }
        return SLOT_HELMET + (idx - 36);
    }

    private static ItemStack getBotEditableSlot(PlayerInventory inv, int idx) {
        if (idx < 36) {
            return cloneOrNull(inv.getItem(idx));
        }
        return switch (idx) {
            case 36 -> cloneOrNull(inv.getHelmet());
            case 37 -> cloneOrNull(inv.getChestplate());
            case 38 -> cloneOrNull(inv.getLeggings());
            case 39 -> cloneOrNull(inv.getBoots());
            case 40 -> cloneOrNull(inv.getItemInOffHand());
            default -> null;
        };
    }

    private static void setBotEditableSlot(PlayerInventory inv, int idx, ItemStack stack) {
        ItemStack copy = cloneOrNull(stack);
        if (idx < 36) {
            inv.setItem(idx, copy);
            return;
        }
        switch (idx) {
            case 36 -> inv.setHelmet(copy);
            case 37 -> inv.setChestplate(copy);
            case 38 -> inv.setLeggings(copy);
            case 39 -> inv.setBoots(copy);
            case 40 -> inv.setItemInOffHand(copy);
            default -> {
            }
        }
    }

    private static ItemStack resolveIncomingArmorItem(Player viewer, InventoryClickEvent event) {
        InventoryAction action = event.getAction();
        if (action == InventoryAction.HOTBAR_SWAP || action == InventoryAction.HOTBAR_MOVE_AND_READD) {
            if (event.getClick() == ClickType.SWAP_OFFHAND) {
                return viewer.getInventory().getItemInOffHand();
            }
            int btn = event.getHotbarButton();
            if (btn >= 0 && btn < 9) {
                return viewer.getInventory().getItem(btn);
            }
            return null;
        }
        if (action == InventoryAction.PLACE_ALL
            || action == InventoryAction.PLACE_ONE
            || action == InventoryAction.PLACE_SOME
            || action == InventoryAction.SWAP_WITH_CURSOR) {
            return event.getCursor();
        }
        return null;
    }

    private static boolean isArmorSlot(int rawSlot) {
        return rawSlot >= SLOT_HELMET && rawSlot <= SLOT_BOOTS;
    }

    private static boolean isValidForArmorSlot(int rawSlot, ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return true;
        }
        EquipmentSlot slot = item.getType().getEquipmentSlot();
        return switch (rawSlot) {
            case SLOT_HELMET -> slot == EquipmentSlot.HEAD;
            case SLOT_CHESTPLATE -> slot == EquipmentSlot.CHEST;
            case SLOT_LEGGINGS -> slot == EquipmentSlot.LEGS;
            case SLOT_BOOTS -> slot == EquipmentSlot.FEET;
            default -> true;
        };
    }

    private static boolean itemsEqual(ItemStack a, ItemStack b) {
        boolean aEmpty = (a == null || a.getType().isAir());
        boolean bEmpty = (b == null || b.getType().isAir());
        if (aEmpty && bEmpty) {
            return true;
        }
        if (aEmpty || bEmpty) {
            return false;
        }
        return a.getAmount() == b.getAmount() && a.isSimilar(b);
    }

    private static ItemStack cloneOrNull(ItemStack stack) {
        return (stack == null || stack.getType().isAir()) ? null : stack.clone();
    }

    private static boolean isDecorativeOrButtonSlot(int rawSlot) {
        return (rawSlot >= 36 && rawSlot <= 44) || (rawSlot >= 50 && rawSlot <= 53);
    }

    private record PendingSync(UUID viewerId, Inventory gui, ItemStack[] beforeEditable) {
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
