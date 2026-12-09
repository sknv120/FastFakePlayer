package dev.jiaren.fastfakeplayer.core.gui;

import dev.jiaren.fastfakeplayer.api.BotActionMode;
import dev.jiaren.fastfakeplayer.api.BotActionType;
import dev.jiaren.fastfakeplayer.api.BotMoveDirection;
import dev.jiaren.fastfakeplayer.api.BotSettings;
import dev.jiaren.fastfakeplayer.core.bot.BotManager;
import dev.jiaren.fastfakeplayer.core.bot.FakePlayerInstance;
import dev.jiaren.fastfakeplayer.core.bot.InventoryGuiManager;
import dev.jiaren.fastfakeplayer.core.config.MessageService;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class BotMenuGuiManager {
    private static final int GUI_SIZE = 54;
    private static final int OVERVIEW_PAGE_SIZE = 45;
    private static final int RESTOCK_SLOTS = 36;

    private final PluginConfig config;
    private final MessageService messages;
    private final InventoryGuiManager invseeManager;
    private BotManager botManager;

    public BotMenuGuiManager(PluginConfig config, MessageService messages, InventoryGuiManager invseeManager) {
        this.config = config;
        this.messages = messages;
        this.invseeManager = invseeManager;
    }

    public void setBotManager(BotManager botManager) {
        this.botManager = botManager;
    }

    public void openOverview(Player viewer, int page, boolean onlyMine) {
        if (botManager == null) {
            return;
        }
        List<FakePlayerInstance> bots = botManager.getAllBots().stream()
            .filter(b -> !onlyMine || viewer.getUniqueId().equals(b.getOwnerUuid()))
            .filter(b -> botManager.canManage(viewer, b))
            .sorted(Comparator.comparing(FakePlayerInstance::getName))
            .toList();

        int maxPage = Math.max(0, (bots.size() - 1) / OVERVIEW_PAGE_SIZE);
        int safePage = Math.max(0, Math.min(page, maxPage));

        MenuHolder holder = new MenuHolder(MenuType.OVERVIEW, null, safePage, onlyMine);
        String scopeText = onlyMine ? "仅我的" : "全部";
        Component title = Component.text("FastFakePlayer 假人总览 [" + scopeText + "] 第 " + (safePage + 1) + " 页", NamedTextColor.DARK_AQUA);
        Inventory inv = Bukkit.createInventory(holder, GUI_SIZE, title);
        holder.setInventory(inv);

        int start = safePage * OVERVIEW_PAGE_SIZE;
        int end = Math.min(bots.size(), start + OVERVIEW_PAGE_SIZE);
        for (int i = start; i < end; i++) {
            FakePlayerInstance bot = bots.get(i);
            int slot = i - start;
            holder.slotToBotUuid.put(slot, bot.getUniqueId());
            inv.setItem(slot, buildBotOverviewHead(bot));
        }

        fillBottomBar(inv);
        if (safePage > 0) {
            inv.setItem(45, createItem(Material.ARROW, Component.text("上一页", NamedTextColor.YELLOW), List.of()));
        }
        inv.setItem(48, createItem(
            onlyMine ? Material.PLAYER_HEAD : Material.COMPASS,
            Component.text("当前筛选: " + scopeText, NamedTextColor.AQUA),
            List.of(Component.text("点击切换 全部 / 仅我的", NamedTextColor.GRAY))
        ));
        inv.setItem(49, createItem(
            Material.SUNFLOWER,
            Component.text("刷新列表", NamedTextColor.GREEN),
            List.of(Component.text("当前可管理假人: " + bots.size(), NamedTextColor.GRAY))
        ));
        inv.setItem(50, createItem(
            Material.BOOK,
            Component.text("全局运行状态", NamedTextColor.GOLD),
            List.of(
                Component.text("全服在线: " + botManager.getAllBots().size() + " / " + config.getMaxGlobal(), NamedTextColor.WHITE),
                Component.text("容器补货模式: " + (config.isRestockWalkToContainer() ? "寻路取货" : "半径直取"), NamedTextColor.AQUA),
                Component.text("搜索半径: " + config.getRestockSearchRadius() + " 格", NamedTextColor.GRAY)
            )
        ));
        inv.setItem(52, createItem(
            Material.WRITABLE_BOOK,
            Component.text("保存全部假人", NamedTextColor.AQUA),
            List.of(Component.text("点击将可管理假人写入存储", NamedTextColor.GRAY))
        ));
        if (safePage < maxPage) {
            inv.setItem(53, createItem(Material.ARROW, Component.text("下一页", NamedTextColor.YELLOW), List.of()));
        } else {
            inv.setItem(53, createItem(Material.BARRIER, Component.text("关闭菜单", NamedTextColor.RED), List.of()));
        }

        viewer.openInventory(inv);
    }

    public void openBotControl(Player viewer, FakePlayerInstance bot) {
        if (bot == null || !bot.isOnline()) {
            return;
        }
        MenuHolder holder = new MenuHolder(MenuType.BOT_CONTROL, bot.getUniqueId(), 0, false);
        Component title = Component.text("假人控制台: " + bot.getName(), NamedTextColor.DARK_AQUA);
        Inventory inv = Bukkit.createInventory(holder, GUI_SIZE, title);
        holder.setInventory(inv);

        fillAllGlass(inv);
        Player bp = bot.getBukkitPlayer();
        BotSettings s = bot.getSettings();

        inv.setItem(0, createItem(
            Material.SUNFLOWER,
            Component.text("刷新假人状态", NamedTextColor.GREEN),
            List.of(Component.text("点击刷新生命、饱食与任务状态", NamedTextColor.GRAY))
        ));
        inv.setItem(1, createItem(
            Material.ENDER_CHEST,
            Component.text("打开实时背包 (invsee)", NamedTextColor.AQUA),
            List.of(Component.text("查看/编辑假人背包、盔甲、副手与栏位", NamedTextColor.GRAY))
        ));
        inv.setItem(2, createItem(
            Material.CHEST,
            Component.text("容器自动补货物品选择", NamedTextColor.GOLD),
            List.of(
                Component.text("已选模板物品: " + bot.getRestockTargets().size() + " 种", NamedTextColor.YELLOW),
                Component.text("补货开关: " + (s.isContainerRestock() ? "开启" : "关闭"), s.isContainerRestock() ? NamedTextColor.GREEN : NamedTextColor.RED),
                Component.text("点击进入菜单点选要自动搜箱补货的物品", NamedTextColor.GRAY)
            )
        ));
        inv.setItem(4, buildBotOverviewHead(bot));
        inv.setItem(6, createItem(Material.ENDER_PEARL, Component.text("传送到假人", NamedTextColor.GREEN), List.of()));
        inv.setItem(7, createItem(Material.CHORUS_FRUIT, Component.text("拉假人到我身边", NamedTextColor.LIGHT_PURPLE), List.of()));
        inv.setItem(8, createItem(Material.WRITABLE_BOOK, Component.text("立即保存快照", NamedTextColor.AQUA), List.of()));

        // Row 2: 动作一键开关
        inv.setItem(10, buildActionToggle(bot, BotActionType.ATTACK, Material.IRON_SWORD, "持续攻击 (attack)"));
        inv.setItem(11, buildActionToggle(bot, BotActionType.USE, Material.LEVER, "持续右键交互 (use)"));
        inv.setItem(12, buildActionToggle(bot, BotActionType.MINE, Material.DIAMOND_PICKAXE, "持续挖掘 (mine)"));
        inv.setItem(13, buildActionToggle(bot, BotActionType.FISH, Material.FISHING_ROD, "自动钓鱼 (fish)"));
        inv.setItem(14, createItem(
            Material.COOKED_BEEF,
            Component.text("立即吃东西 (eat)", NamedTextColor.GOLD),
            List.of(
                Component.text("当前饱食度: " + bp.getFoodLevel() + " / 20", NamedTextColor.YELLOW),
                Component.text("点击令假人立即从背包找食物进食", NamedTextColor.GRAY)
            )
        ));
        inv.setItem(15, buildActionToggle(bot, BotActionType.SNEAK, Material.LEATHER_BOOTS, "持续潜行 (sneak)"));
        inv.setItem(16, buildActionToggle(bot, BotActionType.JUMP, Material.SLIME_BALL, "持续跳跃 (jump)"));
        inv.setItem(17, createItem(
            Material.REDSTONE_BLOCK,
            Component.text("停止全部动作与寻路", NamedTextColor.RED),
            List.of(Component.text("立刻中止所有循环动作、移动与巡逻", NamedTextColor.GRAY))
        ));

        // Row 3: 寻路、巡逻与补货触发
        inv.setItem(19, createItem(
            Material.COMPASS,
            Component.text("A* 寻路走到我这里", NamedTextColor.AQUA),
            List.of(Component.text("智能避障、爬台阶与绕岩浆走过来", NamedTextColor.GRAY))
        ));
        inv.setItem(20, createItem(
            Material.MAP,
            Component.text("添加当前位置为巡逻点", NamedTextColor.GREEN),
            List.of(Component.text("已有巡逻点: " + bot.getPatrolWaypoints().size() + " 个", NamedTextColor.YELLOW))
        ));
        inv.setItem(21, createItem(
            bot.isPatrolling() ? Material.LIME_BANNER : Material.WHITE_BANNER,
            Component.text("多点巡逻: " + (bot.isPatrolling() ? "运行中" : "已停止"), bot.isPatrolling() ? NamedTextColor.GREEN : NamedTextColor.GRAY),
            List.of(
                Component.text("路径点数: " + bot.getPatrolWaypoints().size(), NamedTextColor.YELLOW),
                Component.text("点击启动/暂停循环巡逻", NamedTextColor.GRAY)
            )
        ));
        inv.setItem(22, createItem(
            Material.TNT,
            Component.text("清空全部巡逻点", NamedTextColor.GOLD),
            List.of(Component.text("Shift + 左键确认清空", NamedTextColor.RED))
        ));
        inv.setItem(23, createItem(
            Material.IRON_BOOTS,
            Component.text("停止当前寻路", NamedTextColor.YELLOW),
            List.of(Component.text("当前状态: " + bot.getCurrentTaskSummary(), NamedTextColor.WHITE))
        ));
        inv.setItem(25, createItem(
            Material.HOPPER,
            Component.text("立即执行附近容器补货", NamedTextColor.GOLD),
            List.of(
                Component.text("模式: " + (config.isRestockWalkToContainer() ? "寻路走去取货" : "半径直接抽取"), NamedTextColor.AQUA),
                Component.text("点击马上搜索附近容器补足缺失模板", NamedTextColor.GRAY)
            )
        ));

        // Row 4-5: 行为配置开关
        inv.setItem(28, buildSettingToggle("常驻重启自动恢复", "resident", s.isResident(), Material.BEACON));
        inv.setItem(29, buildSettingToggle("创建者下线保活", "keep_online", s.isKeepOnline(), Material.CLOCK));
        inv.setItem(30, buildSettingToggle("背包内自动补货/工具", "auto_replenish", s.isAutoReplenish(), Material.DISPENSER));
        inv.setItem(31, buildSettingToggle("附近容器自动补货", "container_restock", s.isContainerRestock(), Material.BARREL));
        inv.setItem(32, buildSettingToggle("低饱食自动进食托管", "auto_eat", s.isAutoEat(), Material.GOLDEN_CARROT));
        inv.setItem(33, buildSettingToggle("钓鱼满包自动存箱", "fish_auto_store", s.isFishAutoStore(), Material.COD_BUCKET));
        inv.setItem(34, buildSettingToggle("允许拾取掉落物", "pickup_items", s.isPickupItems(), Material.DROPPER));

        inv.setItem(37, buildSettingToggle("无敌开关", "invulnerable", s.isInvulnerable(), Material.TOTEM_OF_UNDYING));
        inv.setItem(38, buildSettingToggle("实体碰撞", "collidable", s.isCollidable(), Material.PISTON));
        inv.setItem(39, buildSettingToggle("跳过睡眠人数检测", "skip_sleep", s.isSkipSleep(), Material.RED_BED));
        inv.setItem(43, createItem(
            Material.ENDER_EYE,
            Component.text("让假人看向我 (look here)", NamedTextColor.AQUA),
            List.of(Component.text("调整假人视线精准对准你当前位置", NamedTextColor.GRAY))
        ));

        inv.setItem(49, createItem(Material.ARROW, Component.text("返回总览", NamedTextColor.YELLOW), List.of()));
        inv.setItem(53, createItem(
            Material.BARRIER,
            Component.text("移除该假人", NamedTextColor.RED),
            List.of(Component.text("Shift + 左键点击确认移除", NamedTextColor.GRAY))
        ));

        viewer.openInventory(inv);
    }

    public void openRestockConfig(Player viewer, FakePlayerInstance bot) {
        if (bot == null || !bot.isOnline()) {
            return;
        }
        MenuHolder holder = new MenuHolder(MenuType.RESTOCK_CONFIG, bot.getUniqueId(), 0, false);
        Component title = Component.text("容器补货选物: " + bot.getName(), NamedTextColor.GOLD);
        Inventory inv = Bukkit.createInventory(holder, GUI_SIZE, title);
        holder.setInventory(inv);

        List<Map.Entry<Material, Integer>> sortedTargets = bot.getRestockTargets().entrySet().stream()
            .sorted(Comparator.comparing(e -> e.getKey().name()))
            .toList();

        int slot = 0;
        for (Map.Entry<Material, Integer> entry : sortedTargets) {
            if (slot >= RESTOCK_SLOTS) {
                break;
            }
            Material mat = entry.getKey();
            int targetAmount = entry.getValue();
            int step = mat.getMaxStackSize() <= 1 ? 1 : 16;

            ItemStack icon = new ItemStack(mat, Math.max(1, Math.min(mat.getMaxStackSize(), targetAmount)));
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.displayName(Component.text("补货模板: " + mat.name(), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
                meta.lore(List.of(
                    Component.text("目标保留数量: " + targetAmount, NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false),
                    Component.text("左键: +" + step + " | 右键: -" + step, NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false),
                    Component.text("Shift + 左键: 移出补货清单", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false)
                ));
                icon.setItemMeta(meta);
            }
            holder.slotToRestockMaterial.put(slot, mat);
            inv.setItem(slot++, icon);
        }

        for (int i = 36; i < 45; i++) {
            inv.setItem(i, createItem(
                Material.YELLOW_STAINED_GLASS_PANE,
                Component.text("如何添加补货物品？", NamedTextColor.YELLOW),
                List.of(
                    Component.text("直接点击下方你背包里的任意物品", NamedTextColor.GREEN),
                    Component.text("即可复制为补货模板（不会扣除你的物品！）", NamedTextColor.GRAY)
                )
            ));
        }

        fillBottomBar(inv);
        inv.setItem(45, createItem(Material.ARROW, Component.text("返回假人控制台", NamedTextColor.YELLOW), List.of()));
        inv.setItem(47, createItem(
            Material.FISHING_ROD,
            Component.text("快捷模板: 钓鱼竿 x2", NamedTextColor.AQUA),
            List.of(Component.text("点击快速加入自动补钓鱼竿模板", NamedTextColor.GRAY))
        ));
        inv.setItem(48, createItem(
            Material.COOKED_BEEF,
            Component.text("快捷模板: 牛排 x32", NamedTextColor.AQUA),
            List.of(Component.text("点击快速加入自动补食物模板", NamedTextColor.GRAY))
        ));
        boolean enabled = bot.getSettings().isContainerRestock();
        inv.setItem(49, createItem(
            enabled ? Material.LIME_DYE : Material.GRAY_DYE,
            Component.text("容器自动补货: " + (enabled ? "已开启" : "已关闭"), enabled ? NamedTextColor.GREEN : NamedTextColor.RED),
            List.of(
                Component.text("当前全局模式: " + (config.isRestockWalkToContainer() ? "寻路走去取货" : "半径内直接抽取"), NamedTextColor.GOLD),
                Component.text("搜索半径: " + config.getRestockSearchRadius() + " 格", NamedTextColor.GRAY),
                Component.text("点击切换该假人自动补货开关", NamedTextColor.YELLOW)
            )
        ));
        inv.setItem(51, createItem(
            Material.HOPPER,
            Component.text("立刻测试补货", NamedTextColor.GREEN),
            List.of(Component.text("立即搜索附近容器并补货", NamedTextColor.GRAY))
        ));
        inv.setItem(52, createItem(
            Material.TNT,
            Component.text("清空全部模板", NamedTextColor.GOLD),
            List.of(Component.text("Shift + 左键确认清空", NamedTextColor.RED))
        ));
        inv.setItem(53, createItem(Material.BARRIER, Component.text("关闭菜单", NamedTextColor.RED), List.of()));

        viewer.openInventory(inv);
    }

    public boolean handleClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof MenuHolder holder)) {
            return false;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player viewer) || botManager == null) {
            return true;
        }

        int rawSlot = event.getRawSlot();
        switch (holder.menuType) {
            case OVERVIEW -> handleOverviewClick(viewer, holder, rawSlot, event.getClick());
            case BOT_CONTROL -> handleControlClick(viewer, holder, rawSlot, event.getClick());
            case RESTOCK_CONFIG -> handleRestockClick(viewer, holder, rawSlot, event.getClick(), event.getCurrentItem());
        }
        return true;
    }

    public boolean handleDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof MenuHolder) {
            event.setCancelled(true);
            return true;
        }
        return false;
    }

    public void handleClose(InventoryCloseEvent event) {
    }

    private void handleOverviewClick(Player viewer, MenuHolder holder, int rawSlot, ClickType click) {
        if (rawSlot < 0 || rawSlot >= GUI_SIZE) {
            return;
        }
        if (rawSlot < OVERVIEW_PAGE_SIZE) {
            UUID targetUuid = holder.slotToBotUuid.get(rawSlot);
            if (targetUuid == null) {
                return;
            }
            FakePlayerInstance selected = botManager.getBotByUuid(targetUuid);
            if (selected == null || !selected.isOnline()) {
                openOverview(viewer, holder.page, holder.onlyMine);
                return;
            }
            if (!botManager.canManage(viewer, selected)) {
                messages.send(viewer, "error.not-owner", Map.of("name", selected.getName(), "owner", selected.getOwnerName()));
                openOverview(viewer, holder.page, holder.onlyMine);
                return;
            }
            if (click.isRightClick()) {
                if (!requirePerm(viewer, "fastfakeplayer.invsee")) {
                    return;
                }
                invseeManager.openInventory(viewer, selected);
            } else {
                openBotControl(viewer, selected);
            }
            return;
        }

        if (rawSlot == 45 && holder.page > 0) {
            openOverview(viewer, holder.page - 1, holder.onlyMine);
        } else if (rawSlot == 48) {
            openOverview(viewer, 0, !holder.onlyMine);
        } else if (rawSlot == 49) {
            openOverview(viewer, holder.page, holder.onlyMine);
        } else if (rawSlot == 52) {
            if (!requirePerm(viewer, "fastfakeplayer.save")) {
                return;
            }
            int saved = botManager.saveAllOnlineBotsForSender(viewer);
            messages.send(viewer, "info.saved-all", Map.of("count", String.valueOf(saved)));
        } else if (rawSlot == 53) {
            long totalCount = botManager.getAllBots().stream()
                .filter(b -> !holder.onlyMine || viewer.getUniqueId().equals(b.getOwnerUuid()))
                .filter(b -> botManager.canManage(viewer, b))
                .count();
            int maxPage = Math.max(0, ((int) totalCount - 1) / OVERVIEW_PAGE_SIZE);
            if (holder.page < maxPage) {
                openOverview(viewer, holder.page + 1, holder.onlyMine);
            } else {
                viewer.closeInventory();
            }
        }
    }

    private void handleControlClick(Player viewer, MenuHolder holder, int rawSlot, ClickType click) {
        if (rawSlot < 0 || rawSlot >= GUI_SIZE) {
            return;
        }
        FakePlayerInstance bot = botManager.getBotByUuid(holder.botUuid);
        if (bot == null || !bot.isOnline()) {
            viewer.closeInventory();
            return;
        }
        if (!botManager.canManage(viewer, bot)) {
            messages.send(viewer, "error.not-owner", Map.of("name", bot.getName(), "owner", bot.getOwnerName()));
            viewer.closeInventory();
            return;
        }

        switch (rawSlot) {
            case 0 -> openBotControl(viewer, bot);
            case 49 -> openOverview(viewer, 0, false);
            case 1 -> {
                if (requirePerm(viewer, "fastfakeplayer.invsee")) {
                    invseeManager.openInventory(viewer, bot);
                }
            }
            case 2 -> {
                if (requirePerm(viewer, "fastfakeplayer.restock")) {
                    openRestockConfig(viewer, bot);
                }
            }
            case 6 -> {
                if (requirePerm(viewer, "fastfakeplayer.tp")) {
                    viewer.teleport(bot.getBukkitPlayer().getLocation());
                    messages.send(viewer, "info.teleported-to-bot", Map.of("name", bot.getName()));
                }
            }
            case 7 -> {
                if (requirePerm(viewer, "fastfakeplayer.tp")) {
                    bot.getBridge().teleportTo(viewer.getLocation());
                    messages.send(viewer, "info.bot-teleported-here", Map.of("name", bot.getName()));
                    openBotControl(viewer, bot);
                }
            }
            case 8 -> {
                if (requirePerm(viewer, "fastfakeplayer.save")) {
                    botManager.saveBotForSender(viewer, bot);
                }
            }
            case 10 -> {
                if (requirePerm(viewer, "fastfakeplayer.action")) {
                    toggleContinuousAction(viewer, bot, BotActionType.ATTACK);
                }
            }
            case 11 -> {
                if (requirePerm(viewer, "fastfakeplayer.action")) {
                    toggleContinuousAction(viewer, bot, BotActionType.USE);
                }
            }
            case 12 -> {
                if (requirePerm(viewer, "fastfakeplayer.action")) {
                    toggleContinuousAction(viewer, bot, BotActionType.MINE);
                }
            }
            case 13 -> {
                if (requirePerm(viewer, "fastfakeplayer.action")) {
                    toggleContinuousAction(viewer, bot, BotActionType.FISH);
                }
            }
            case 14 -> {
                if (requirePerm(viewer, "fastfakeplayer.action")) {
                    botManager.setAction(bot, BotActionType.EAT, BotActionMode.ONCE, 1);
                    messages.send(viewer, "info.action-set", Map.of("name", bot.getName(), "action", "eat", "mode", "once"));
                    openBotControl(viewer, bot);
                }
            }
            case 15 -> {
                if (requirePerm(viewer, "fastfakeplayer.action")) {
                    toggleContinuousAction(viewer, bot, BotActionType.SNEAK);
                }
            }
            case 16 -> {
                if (requirePerm(viewer, "fastfakeplayer.action")) {
                    toggleContinuousAction(viewer, bot, BotActionType.JUMP);
                }
            }
            case 17 -> {
                if (requirePerm(viewer, "fastfakeplayer.action")) {
                    botManager.stopAction(bot, null);
                    botManager.stopNavigation(bot, true);
                    botManager.setMoveDirection(bot, BotMoveDirection.NONE);
                    messages.send(viewer, "info.action-stopped", Map.of("name", bot.getName(), "action", "all"));
                    openBotControl(viewer, bot);
                }
            }
            case 19 -> {
                if (!requirePerm(viewer, "fastfakeplayer.nav")) {
                    return;
                }
                int steps = botManager.navigateTo(bot, viewer.getLocation());
                if (steps < 0) {
                    messages.send(viewer, "error.path-not-found", Map.of("name", bot.getName()));
                } else {
                    Location loc = viewer.getLocation();
                    messages.send(viewer, "info.nav-started", Map.of(
                        "name", bot.getName(),
                        "world", loc.getWorld().getName(),
                        "x", String.valueOf(loc.getBlockX()),
                        "y", String.valueOf(loc.getBlockY()),
                        "z", String.valueOf(loc.getBlockZ()),
                        "nodes", String.valueOf(steps)
                    ));
                }
                openBotControl(viewer, bot);
            }
            case 20 -> {
                if (!requirePerm(viewer, "fastfakeplayer.nav")) {
                    return;
                }
                Location loc = viewer.getLocation();
                bot.addPatrolWaypoint(loc);
                messages.send(viewer, "info.patrol-added", Map.of(
                    "name", bot.getName(),
                    "index", String.valueOf(bot.getPatrolWaypoints().size()),
                    "world", loc.getWorld().getName(),
                    "x", String.valueOf(loc.getBlockX()),
                    "y", String.valueOf(loc.getBlockY()),
                    "z", String.valueOf(loc.getBlockZ())
                ));
                openBotControl(viewer, bot);
            }
            case 21 -> {
                if (!requirePerm(viewer, "fastfakeplayer.nav")) {
                    return;
                }
                if (bot.isPatrolling()) {
                    botManager.stopPatrol(bot);
                    messages.send(viewer, "info.patrol-stopped", Map.of("name", bot.getName()));
                } else if (botManager.startPatrol(bot)) {
                    messages.send(viewer, "info.patrol-started", Map.of(
                        "name", bot.getName(),
                        "count", String.valueOf(bot.getPatrolWaypoints().size())
                    ));
                } else {
                    messages.send(viewer, "error.patrol-empty", Map.of("name", bot.getName()));
                }
                openBotControl(viewer, bot);
            }
            case 22 -> {
                if (click.isShiftClick() && requirePerm(viewer, "fastfakeplayer.nav")) {
                    botManager.stopPatrol(bot);
                    bot.clearPatrolWaypoints();
                    messages.send(viewer, "info.patrol-cleared", Map.of("name", bot.getName()));
                    openBotControl(viewer, bot);
                }
            }
            case 23 -> {
                if (requirePerm(viewer, "fastfakeplayer.nav")) {
                    botManager.stopNavigation(bot, true);
                    messages.send(viewer, "info.nav-stopped", Map.of("name", bot.getName()));
                    openBotControl(viewer, bot);
                }
            }
            case 25 -> {
                if (requirePerm(viewer, "fastfakeplayer.restock")) {
                    triggerRestockWithFeedback(viewer, bot);
                    openBotControl(viewer, bot);
                }
            }
            case 28 -> toggleSetting(viewer, bot, "resident");
            case 29 -> toggleSetting(viewer, bot, "keep_online");
            case 30 -> toggleSetting(viewer, bot, "auto_replenish");
            case 31 -> toggleSetting(viewer, bot, "container_restock");
            case 32 -> toggleSetting(viewer, bot, "auto_eat");
            case 33 -> toggleSetting(viewer, bot, "fish_auto_store");
            case 34 -> toggleSetting(viewer, bot, "pickup_items");
            case 37 -> toggleSetting(viewer, bot, "invulnerable");
            case 38 -> toggleSetting(viewer, bot, "collidable");
            case 39 -> toggleSetting(viewer, bot, "skip_sleep");
            case 43 -> {
                if (!requirePerm(viewer, "fastfakeplayer.action")) {
                    return;
                }
                Location botEye = bot.getBukkitPlayer().getEyeLocation();
                if (botEye.getWorld() == null || !botEye.getWorld().equals(viewer.getWorld())) {
                    messages.send(viewer, "error.different-world", Map.of("name", bot.getName()));
                    return;
                }
                Vector vec = viewer.getEyeLocation().toVector().subtract(botEye.toVector());
                Location calc = botEye.clone().setDirection(vec);
                bot.getBridge().setRotation(calc.getYaw(), calc.getPitch());
                messages.send(viewer, "info.look-updated", Map.of(
                    "name", bot.getName(),
                    "yaw", String.format(Locale.ROOT, "%.1f", calc.getYaw()),
                    "pitch", String.format(Locale.ROOT, "%.1f", calc.getPitch())
                ));
            }
            case 53 -> {
                if (click.isShiftClick() && requirePerm(viewer, "fastfakeplayer.remove")) {
                    botManager.removeBot(bot, "Removed via GUI by " + viewer.getName(), bot.getSettings().isResident());
                    messages.send(viewer, "info.removed", Map.of("name", bot.getName()));
                    openOverview(viewer, 0, false);
                }
            }
            default -> {
            }
        }
    }

    private void handleRestockClick(
        Player viewer,
        MenuHolder holder,
        int rawSlot,
        ClickType click,
        ItemStack clickedItem
    ) {
        FakePlayerInstance bot = botManager.getBotByUuid(holder.botUuid);
        if (bot == null || !bot.isOnline()) {
            viewer.closeInventory();
            return;
        }
        if (!botManager.canManage(viewer, bot)) {
            messages.send(viewer, "error.not-owner", Map.of("name", bot.getName(), "owner", bot.getOwnerName()));
            viewer.closeInventory();
            return;
        }
        if (!requirePerm(viewer, "fastfakeplayer.restock")) {
            viewer.closeInventory();
            return;
        }

        // 点击玩家自己下方背包中的任意物品 -> 复制为补货模板（不消耗真实物品）
        if (rawSlot >= GUI_SIZE) {
            if (clickedItem != null && !clickedItem.getType().isAir()) {
                Material mat = clickedItem.getType();
                int defaultAmt = mat.getMaxStackSize() <= 1
                    ? 2
                    : Math.min(config.getRestockDefaultTargetAmount(), mat.getMaxStackSize());
                bot.setRestockTarget(mat, defaultAmt);
                messages.send(viewer, "info.restock-added", Map.of(
                    "name", bot.getName(),
                    "item", mat.name(),
                    "amount", String.valueOf(defaultAmt)
                ));
                openRestockConfig(viewer, bot);
            }
            return;
        }

        // 点击上方模板格：使用固定槽位映射调整数量或移除
        if (rawSlot >= 0 && rawSlot < RESTOCK_SLOTS) {
            Material mat = holder.slotToRestockMaterial.get(rawSlot);
            if (mat != null && bot.getRestockTargets().containsKey(mat)) {
                if (click.isShiftClick()) {
                    bot.removeRestockTarget(mat);
                    messages.send(viewer, "info.restock-removed", Map.of(
                        "name", bot.getName(),
                        "item", mat.name()
                    ));
                } else {
                    int current = bot.getRestockTargets().getOrDefault(mat, 1);
                    int step = mat.getMaxStackSize() <= 1 ? 1 : 16;
                    int next = click.isRightClick() ? Math.max(1, current - step) : Math.min(2304, current + step);
                    bot.setRestockTarget(mat, next);
                }
                openRestockConfig(viewer, bot);
            }
            return;
        }

        switch (rawSlot) {
            case 45 -> openBotControl(viewer, bot);
            case 47 -> {
                bot.setRestockTarget(Material.FISHING_ROD, 2);
                messages.send(viewer, "info.restock-added", Map.of("name", bot.getName(), "item", "FISHING_ROD", "amount", "2"));
                openRestockConfig(viewer, bot);
            }
            case 48 -> {
                bot.setRestockTarget(Material.COOKED_BEEF, 32);
                messages.send(viewer, "info.restock-added", Map.of("name", bot.getName(), "item", "COOKED_BEEF", "amount", "32"));
                openRestockConfig(viewer, bot);
            }
            case 49 -> {
                if (!requirePerm(viewer, "fastfakeplayer.config")) {
                    return;
                }
                boolean next = !bot.getSettings().isContainerRestock();
                bot.getSettings().setContainerRestock(next);
                messages.send(viewer, "info.config-updated", Map.of(
                    "name", bot.getName(),
                    "key", "container_restock",
                    "value", String.valueOf(next)
                ));
                openRestockConfig(viewer, bot);
            }
            case 51 -> {
                triggerRestockWithFeedback(viewer, bot);
                openRestockConfig(viewer, bot);
            }
            case 52 -> {
                if (click.isShiftClick()) {
                    bot.getRestockTargets().clear();
                    openRestockConfig(viewer, bot);
                }
            }
            case 53 -> viewer.closeInventory();
            default -> {
            }
        }
    }

    private void triggerRestockWithFeedback(Player viewer, FakePlayerInstance bot) {
        int result = botManager.triggerManualRestock(bot);
        if (result == -2) {
            messages.send(viewer, "error.restock-disabled");
        } else if (result == -3) {
            messages.send(viewer, "error.restock-empty", Map.of("name", bot.getName()));
        } else if (result == -4) {
            messages.send(viewer, "error.restock-busy", Map.of("name", bot.getName()));
        } else if (result == -1) {
            messages.send(viewer, "error.restock-no-container", Map.of("name", bot.getName()));
        } else if (config.isRestockWalkToContainer() && result > 0) {
            messages.send(viewer, "info.restock-triggered", Map.of("name", bot.getName(), "mode", "寻路取货"));
        } else {
            messages.send(viewer, "info.restock-completed", Map.of("name", bot.getName(), "count", String.valueOf(result)));
        }
    }

    private void toggleContinuousAction(Player viewer, FakePlayerInstance bot, BotActionType type) {
        if (bot.getActiveActions().containsKey(type)) {
            botManager.stopAction(bot, type);
            messages.send(viewer, "info.action-stopped", Map.of("name", bot.getName(), "action", type.getId()));
        } else {
            botManager.setAction(bot, type, BotActionMode.CONTINUOUS, 1);
            messages.send(viewer, "info.action-set", Map.of("name", bot.getName(), "action", type.getId(), "mode", "continuous"));
        }
        openBotControl(viewer, bot);
    }

    private void toggleSetting(Player viewer, FakePlayerInstance bot, String key) {
        if (!requirePerm(viewer, "fastfakeplayer.config")) {
            return;
        }
        if ("resident".equals(key) && !requirePerm(viewer, "fastfakeplayer.resident")) {
            return;
        }
        if ("invulnerable".equals(key) && !requirePerm(viewer, "fastfakeplayer.invulnerable")) {
            return;
        }
        BotSettings s = bot.getSettings();
        boolean next;
        switch (key) {
            case "resident" -> { next = !s.isResident(); s.setResident(next); }
            case "keep_online" -> { next = !s.isKeepOnline(); s.setKeepOnline(next); }
            case "auto_replenish" -> { next = !s.isAutoReplenish(); s.setAutoReplenish(next); }
            case "container_restock" -> { next = !s.isContainerRestock(); s.setContainerRestock(next); }
            case "auto_eat" -> { next = !s.isAutoEat(); s.setAutoEat(next); }
            case "fish_auto_store" -> { next = !s.isFishAutoStore(); s.setFishAutoStore(next); }
            case "pickup_items" -> { next = !s.isPickupItems(); s.setPickupItems(next); }
            case "invulnerable" -> { next = !s.isInvulnerable(); s.setInvulnerable(next); }
            case "collidable" -> { next = !s.isCollidable(); s.setCollidable(next); }
            case "skip_sleep" -> { next = !s.isSkipSleep(); s.setSkipSleep(next); }
            default -> { return; }
        }
        bot.applySettingsToEntity();
        if ("resident".equals(key)) {
            botManager.saveBotForSender(viewer, bot);
        }
        messages.send(viewer, "info.config-updated", Map.of(
            "name", bot.getName(),
            "key", key,
            "value", String.valueOf(next)
        ));
        openBotControl(viewer, bot);
    }

    private boolean requirePerm(Player viewer, String permission) {
        if (!viewer.hasPermission(permission) && !viewer.hasPermission("fastfakeplayer.admin")) {
            messages.send(viewer, "error.no-permission");
            return false;
        }
        return true;
    }

    private ItemStack buildBotOverviewHead(FakePlayerInstance bot) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        if (meta != null) {
            Player bp = bot.getBukkitPlayer();
            meta.setPlayerProfile(bp.getPlayerProfile());
            meta.displayName(Component.text(bot.getName(), NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
            Location loc = bp.getLocation();
            meta.lore(List.of(
                Component.text("拥有者: " + bot.getOwnerName(), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text(String.format(Locale.ROOT, "位置: %s %d, %d, %d",
                    loc.getWorld() != null ? loc.getWorld().getName() : "?",
                    loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()), NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false),
                Component.text(String.format(Locale.ROOT, "生命: %.1f | 饱食: %d", bp.getHealth(), bp.getFoodLevel()), NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false),
                Component.text("状态: " + bot.getCurrentTaskSummary(), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false),
                Component.text("补货模板: " + bot.getRestockTargets().size() + " 种 | 巡逻点: " + bot.getPatrolWaypoints().size(), NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false),
                Component.text("左键: 打开控制台 | 右键: 打开实时背包", NamedTextColor.DARK_AQUA).decoration(TextDecoration.ITALIC, false)
            ));
            head.setItemMeta(meta);
        }
        return head;
    }

    private ItemStack buildActionToggle(FakePlayerInstance bot, BotActionType type, Material icon, String label) {
        boolean active = bot.getActiveActions().containsKey(type);
        return createItem(
            icon,
            Component.text(label + ": " + (active ? "运行中" : "已关闭"), active ? NamedTextColor.GREEN : NamedTextColor.GRAY),
            List.of(Component.text("点击切换持续启停", NamedTextColor.YELLOW))
        );
    }

    private ItemStack buildSettingToggle(String label, String key, boolean enabled, Material icon) {
        return createItem(
            icon,
            Component.text(label + ": " + (enabled ? "开" : "关"), enabled ? NamedTextColor.GREEN : NamedTextColor.RED),
            List.of(
                Component.text("配置键: " + key, NamedTextColor.DARK_GRAY),
                Component.text("点击切换开关状态", NamedTextColor.GRAY)
            )
        );
    }

    private void fillBottomBar(Inventory inv) {
        ItemStack pane = createItem(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of());
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, pane);
        }
    }

    private void fillAllGlass(Inventory inv) {
        ItemStack pane = createItem(Material.BLACK_STAINED_GLASS_PANE, Component.text(" "), List.of());
        for (int i = 0; i < GUI_SIZE; i++) {
            inv.setItem(i, pane);
        }
    }

    private ItemStack createItem(Material material, Component name, List<Component> lore) {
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

    private enum MenuType {
        OVERVIEW,
        BOT_CONTROL,
        RESTOCK_CONFIG
    }

    public static final class MenuHolder implements InventoryHolder {
        private final MenuType menuType;
        private final UUID botUuid;
        private final int page;
        private final boolean onlyMine;
        private final Map<Integer, UUID> slotToBotUuid = new HashMap<>();
        private final Map<Integer, Material> slotToRestockMaterial = new HashMap<>();
        private Inventory inventory;

        private MenuHolder(MenuType menuType, UUID botUuid, int page, boolean onlyMine) {
            this.menuType = menuType;
            this.botUuid = botUuid;
            this.page = page;
            this.onlyMine = onlyMine;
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
