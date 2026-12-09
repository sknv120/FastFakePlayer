package dev.jiaren.fastfakeplayer.core.gui;

import dev.jiaren.fastfakeplayer.api.BotActionMode;
import dev.jiaren.fastfakeplayer.api.BotActionType;
import dev.jiaren.fastfakeplayer.api.BotCombatMode;
import dev.jiaren.fastfakeplayer.api.BotMoveDirection;
import dev.jiaren.fastfakeplayer.api.BotSettings;
import dev.jiaren.fastfakeplayer.api.BoundContainer;
import dev.jiaren.fastfakeplayer.core.bot.BotManager;
import dev.jiaren.fastfakeplayer.core.bot.FakePlayerInstance;
import dev.jiaren.fastfakeplayer.core.bot.InventoryGuiManager;
import dev.jiaren.fastfakeplayer.core.config.MessageService;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import dev.jiaren.fastfakeplayer.core.restock.ContainerBindManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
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
    private static final int TOOL_GUI_SIZE = 27;
    private static final int OVERVIEW_PAGE_SIZE = 45;
    private static final int RESTOCK_SLOTS = 36;

    private record MobPreset(int slot, EntityType type, Material icon, String label) {
    }

    private static final List<MobPreset> COMBAT_MOB_PRESETS = List.of(
        new MobPreset(9, EntityType.ZOMBIE, Material.ROTTEN_FLESH, "僵尸 (ZOMBIE)"),
        new MobPreset(10, EntityType.SKELETON, Material.BONE, "骷髅 (SKELETON)"),
        new MobPreset(11, EntityType.CREEPER, Material.GUNPOWDER, "苦力怕 (CREEPER)"),
        new MobPreset(12, EntityType.ENDERMAN, Material.ENDER_PEARL, "末影人 (ENDERMAN)"),
        new MobPreset(13, EntityType.ZOMBIFIED_PIGLIN, Material.GOLD_NUGGET, "僵尸猪灵 (ZOMBIFIED_PIGLIN)"),
        new MobPreset(14, EntityType.BLAZE, Material.BLAZE_ROD, "烈焰人 (BLAZE)"),
        new MobPreset(15, EntityType.WITCH, Material.GLASS_BOTTLE, "女巫 (WITCH)"),
        new MobPreset(16, EntityType.SPIDER, Material.STRING, "蜘蛛 (SPIDER)"),
        new MobPreset(17, EntityType.SLIME, Material.SLIME_BALL, "史莱姆 (SLIME)"),
        new MobPreset(18, EntityType.DROWNED, Material.TRIDENT, "溺尸 (DROWNED)"),
        new MobPreset(19, EntityType.WITHER_SKELETON, Material.COAL, "凋灵骷髅 (WITHER_SKELETON)"),
        new MobPreset(20, EntityType.GUARDIAN, Material.PRISMARINE_SHARD, "守卫者 (GUARDIAN)"),
        new MobPreset(21, EntityType.PILLAGER, Material.CROSSBOW, "掠夺者 (PILLAGER)"),
        new MobPreset(22, EntityType.PHANTOM, Material.PHANTOM_MEMBRANE, "幻翼 (PHANTOM)"),
        new MobPreset(23, EntityType.MAGMA_CUBE, Material.MAGMA_CREAM, "岩浆怪 (MAGMA_CUBE)"),
        new MobPreset(24, EntityType.COW, Material.BEEF, "牛 (COW)"),
        new MobPreset(25, EntityType.PIG, Material.PORKCHOP, "猪 (PIG)"),
        new MobPreset(26, EntityType.SHEEP, Material.WHITE_WOOL, "羊 (SHEEP)")
    );

    private final PluginConfig config;
    private final MessageService messages;
    private final InventoryGuiManager invseeManager;
    private final ContainerBindManager bindManager;
    private final ChatInputManager chatInputManager;
    private BotManager botManager;

    public BotMenuGuiManager(
        PluginConfig config,
        MessageService messages,
        InventoryGuiManager invseeManager,
        ContainerBindManager bindManager,
        ChatInputManager chatInputManager
    ) {
        this.config = config;
        this.messages = messages;
        this.invseeManager = invseeManager;
        this.bindManager = bindManager;
        this.chatInputManager = chatInputManager;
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
                Component.text("绑定策略: " + (config.isRestockBindOnlyMode() ? "严格仅绑定" : "绑定优先+半径回退"), NamedTextColor.YELLOW)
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

        fillAllGlass(inv, GUI_SIZE);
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
            Component.text("容器补货与专属箱绑定", NamedTextColor.GOLD),
            List.of(
                Component.text("补货模板: " + bot.getRestockTargets().size() + " 种 | 绑定箱: " + bot.getBoundContainers().size(), NamedTextColor.YELLOW),
                Component.text("补货开关: " + (s.isContainerRestock() ? "开启" : "关闭"), s.isContainerRestock() ? NamedTextColor.GREEN : NamedTextColor.RED),
                Component.text("点击进入选物与右键绑定专属容器", NamedTextColor.GRAY)
            )
        ));
        inv.setItem(3, createItem(
            Material.DIAMOND_SWORD,
            Component.text("智能战斗与防误伤配置", NamedTextColor.RED),
            List.of(
                Component.text("当前索敌: " + s.getCombatMode().getDisplayName(), NamedTextColor.GOLD),
                Component.text("白名单: " + bot.getCombatWhitelist().size() + " | 黑名单: " + bot.getCombatBlacklist().size(), NamedTextColor.YELLOW),
                Component.text("点击自定义刷怪塔目标、保护项与黑白名单", NamedTextColor.GRAY)
            )
        ));
        inv.setItem(4, buildBotOverviewHead(bot));
        inv.setItem(5, createItem(
            Material.ANVIL,
            Component.text("工具防爆与自动切工具", NamedTextColor.GOLD),
            List.of(
                Component.text("工具防爆: " + (s.isToolGuard() ? "开 (阈值 " + s.getToolGuardThreshold() + ")" : "关"), s.isToolGuard() ? NamedTextColor.GREEN : NamedTextColor.RED),
                Component.text("自动切最佳工具: " + (s.isAutoTool() ? "开" : "关"), s.isAutoTool() ? NamedTextColor.GREEN : NamedTextColor.RED),
                Component.text("点击调节耐久阈值或聊天栏自定义输入", NamedTextColor.GRAY)
            )
        ));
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
            List.of(Component.text("立刻中止所有循环动作、移动、跟随与巡逻", NamedTextColor.GRAY))
        ));

        // Row 3: 寻路、巡逻、跟随与补货触发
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
        boolean following = botManager.isFollowing(bot);
        inv.setItem(24, createItem(
            Material.LEAD,
            Component.text("智能跟随我: " + (following ? "跟随中" : "已关闭"), following ? NamedTextColor.GREEN : NamedTextColor.GRAY),
            List.of(
                Component.text(following ? "当前目标: " + botManager.getFollowTargetName(bot) : "点击让假人通过 A* 寻路平滑跟随你", NamedTextColor.YELLOW)
            )
        ));
        inv.setItem(25, createItem(
            Material.HOPPER,
            Component.text("立即执行附近容器补货", NamedTextColor.GOLD),
            List.of(
                Component.text("模式: " + (config.isRestockWalkToContainer() ? "寻路走去取货" : "半径直接抽取"), NamedTextColor.AQUA),
                Component.text("优先访问已绑定容器 (" + bot.getBoundContainers().size() + " 个)", NamedTextColor.YELLOW)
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
        inv.setItem(40, buildSettingToggle("工具低耐久防爆", "tool_guard", s.isToolGuard(), Material.SHIELD));
        inv.setItem(41, buildSettingToggle("挖掘自动切最佳工具", "auto_tool", s.isAutoTool(), Material.NETHERITE_PICKAXE));
        inv.setItem(42, buildSettingToggle("全职业满包自动存箱", "auto_store", s.isAutoStore(), Material.CHEST_MINECART));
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
        inv.setItem(46, createItem(
            Material.TRIPWIRE_HOOK,
            Component.text("右键绑定专属容器 (" + bot.getBoundContainers().size() + "/" + config.getRestockMaxBoundContainers() + ")", NamedTextColor.AQUA),
            List.of(
                Component.text("当前策略: " + (config.isRestockBindOnlyMode() ? "严格仅绑定" : "绑定优先 + 半径回退"), NamedTextColor.GOLD),
                Component.text("左键: 绑定双向通用箱 | 右键: 绑定补货源箱", NamedTextColor.GREEN),
                Component.text("Shift+左键: 绑定存货箱 | Shift+右键: 清空绑定", NamedTextColor.YELLOW)
            )
        ));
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
            List.of(Component.text("立即搜索绑定/附近容器并补货", NamedTextColor.GRAY))
        ));
        inv.setItem(52, createItem(
            Material.TNT,
            Component.text("清空全部模板", NamedTextColor.GOLD),
            List.of(Component.text("Shift + 左键确认清空", NamedTextColor.RED))
        ));
        inv.setItem(53, createItem(Material.BARRIER, Component.text("关闭菜单", NamedTextColor.RED), List.of()));

        viewer.openInventory(inv);
    }

    public void openToolGuardConfig(Player viewer, FakePlayerInstance bot) {
        if (bot == null || !bot.isOnline()) {
            return;
        }
        MenuHolder holder = new MenuHolder(MenuType.TOOL_GUARD_CONFIG, bot.getUniqueId(), 0, false);
        Component title = Component.text("工具防爆设置: " + bot.getName(), NamedTextColor.GOLD);
        Inventory inv = Bukkit.createInventory(holder, TOOL_GUI_SIZE, title);
        holder.setInventory(inv);

        fillAllGlass(inv, TOOL_GUI_SIZE);
        BotSettings s = bot.getSettings();
        int threshold = s.getToolGuardThreshold();

        inv.setItem(10, buildSettingToggle("工具低耐久防爆保护", "tool_guard", s.isToolGuard(), Material.SHIELD));
        inv.setItem(11, buildSettingToggle("挖掘自动切最佳工具", "auto_tool", s.isAutoTool(), Material.NETHERITE_PICKAXE));
        inv.setItem(13, createItem(
            Material.ANVIL,
            Component.text("当前防爆耐久阈值: " + threshold + " 点", NamedTextColor.GOLD),
            List.of(
                Component.text("主手工具剩余耐久 <= " + threshold + " 时自动换工具或停手", NamedTextColor.WHITE),
                Component.text("左键: +5 | 右键: -5", NamedTextColor.GREEN),
                Component.text("Shift+左键: +1 | Shift+右键: -1", NamedTextColor.YELLOW)
            )
        ));
        inv.setItem(14, createItem(
            Material.IRON_INGOT,
            Component.text("快捷档位: 5 点耐久", NamedTextColor.AQUA),
            List.of(Component.text("极限利用工具耐久，适合铁质/石质工具", NamedTextColor.GRAY))
        ));
        inv.setItem(15, createItem(
            Material.DIAMOND,
            Component.text("快捷档位: 15 点耐久 (推荐)", NamedTextColor.AQUA),
            List.of(Component.text("平衡安全与效率，推荐钻石/下界合金工具", NamedTextColor.GRAY))
        ));
        inv.setItem(16, createItem(
            Material.NETHERITE_INGOT,
            Component.text("快捷档位: 30 点耐久", NamedTextColor.AQUA),
            List.of(Component.text("高安全余量，保护极品附魔下界合金装备", NamedTextColor.GRAY))
        ));

        inv.setItem(18, createItem(Material.ARROW, Component.text("返回假人控制台", NamedTextColor.YELLOW), List.of()));
        inv.setItem(22, createItem(
            Material.NAME_TAG,
            Component.text("聊天栏自定义精确数值", NamedTextColor.LIGHT_PURPLE),
            List.of(
                Component.text("点击关闭界面并在聊天栏输入 1~500 整数", NamedTextColor.GREEN),
                Component.text("输入完成后将自动返回本设置界面", NamedTextColor.GRAY)
            )
        ));
        inv.setItem(26, createItem(Material.BARRIER, Component.text("关闭菜单", NamedTextColor.RED), List.of()));

        viewer.openInventory(inv);
    }

    public void openCombatConfig(Player viewer, FakePlayerInstance bot) {
        if (bot == null || !bot.isOnline()) {
            return;
        }
        MenuHolder holder = new MenuHolder(MenuType.COMBAT_CONFIG, bot.getUniqueId(), 0, false);
        Component title = Component.text("智能战斗与保护: " + bot.getName(), NamedTextColor.DARK_RED);
        Inventory inv = Bukkit.createInventory(holder, GUI_SIZE, title);
        holder.setInventory(inv);

        fillAllGlass(inv, GUI_SIZE);
        BotSettings s = bot.getSettings();

        inv.setItem(0, createItem(Material.ARROW, Component.text("返回假人控制台", NamedTextColor.YELLOW), List.of()));
        inv.setItem(2, createItem(
            Material.DIAMOND_SWORD,
            Component.text("索敌模式: " + s.getCombatMode().getDisplayName(), NamedTextColor.GOLD),
            List.of(
                Component.text("当前键值: " + s.getCombatMode().getId(), NamedTextColor.GRAY),
                Component.text("点击循环切换: 关闭 -> 敌对怪物 -> 被动动物 -> 全部生物 -> 仅白名单", NamedTextColor.YELLOW),
                Component.text("需同时开启「持续攻击 (attack)」生效", NamedTextColor.AQUA)
            )
        ));
        inv.setItem(4, buildSettingToggle("保护村民与流浪商人", "protect_villagers", s.isProtectVillagers(), Material.EMERALD));
        inv.setItem(5, buildSettingToggle("保护铁傀儡", "protect_iron_golem", s.isProtectIronGolem(), Material.IRON_BLOCK));
        inv.setItem(6, buildSettingToggle("保护已驯服宠物", "protect_tamed", s.isProtectTamed(), Material.BONE));
        inv.setItem(7, buildSettingToggle("保护带命名牌生物", "protect_named_mobs", s.isProtectNamedMobs(), Material.NAME_TAG));

        // Row 2-3: Common mob quick toggles
        for (MobPreset preset : COMBAT_MOB_PRESETS) {
            boolean inWl = bot.getCombatWhitelist().contains(preset.type());
            boolean inBl = bot.getCombatBlacklist().contains(preset.type());
            NamedTextColor color = inWl ? NamedTextColor.GREEN : (inBl ? NamedTextColor.RED : NamedTextColor.WHITE);
            String stateTag = inWl && inBl ? " [白+黑]" : (inWl ? " [白名单]" : (inBl ? " [黑名单]" : ""));
            inv.setItem(preset.slot(), createItem(
                preset.icon(),
                Component.text(preset.label() + stateTag, color),
                List.of(
                    Component.text("左键: 切换加入/移出白名单", NamedTextColor.GREEN),
                    Component.text("右键: 切换加入/移出黑名单", NamedTextColor.RED)
                )
            ));
        }

        // Row 4 (27..35): Active Whitelist entries
        List<EntityType> wlSorted = bot.getCombatWhitelist().stream()
            .sorted(Comparator.comparing(Enum::name))
            .toList();
        for (int i = 0; i < 9; i++) {
            int slot = 27 + i;
            if (i < wlSorted.size()) {
                EntityType type = wlSorted.get(i);
                holder.slotToCombatWhitelist.put(slot, type);
                inv.setItem(slot, createItem(
                    Material.LIME_CONCRETE,
                    Component.text("白名单: " + type.name(), NamedTextColor.GREEN),
                    List.of(Component.text("点击移出白名单", NamedTextColor.YELLOW))
                ));
            } else if (i == 0 && wlSorted.isEmpty()) {
                inv.setItem(slot, createItem(
                    Material.LIME_STAINED_GLASS_PANE,
                    Component.text("当前白名单为空", NamedTextColor.GRAY),
                    List.of(Component.text("仅在 whitelist 模式下按白名单索敌", NamedTextColor.DARK_GRAY))
                ));
            }
        }

        // Row 5 (36..44): Active Blacklist entries
        List<EntityType> blSorted = bot.getCombatBlacklist().stream()
            .sorted(Comparator.comparing(Enum::name))
            .toList();
        for (int i = 0; i < 9; i++) {
            int slot = 36 + i;
            if (i < blSorted.size()) {
                EntityType type = blSorted.get(i);
                holder.slotToCombatBlacklist.put(slot, type);
                inv.setItem(slot, createItem(
                    Material.RED_CONCRETE,
                    Component.text("黑名单: " + type.name(), NamedTextColor.RED),
                    List.of(Component.text("任何索敌模式下永不攻击 · 点击移出", NamedTextColor.YELLOW))
                ));
            } else if (i == 0 && blSorted.isEmpty()) {
                inv.setItem(slot, createItem(
                    Material.RED_STAINED_GLASS_PANE,
                    Component.text("当前黑名单为空", NamedTextColor.GRAY),
                    List.of(Component.text("可将不想误杀的特定生物加入黑名单", NamedTextColor.DARK_GRAY))
                ));
            }
        }

        // Row 6: Chat input & clear actions
        inv.setItem(45, createItem(Material.ARROW, Component.text("返回假人控制台", NamedTextColor.YELLOW), List.of()));
        inv.setItem(47, createItem(
            Material.LIME_DYE,
            Component.text("聊天栏自定义添加白名单", NamedTextColor.GREEN),
            List.of(
                Component.text("支持英文 (ENDERMAN) 与中文 (末影人/苦力怕)", NamedTextColor.AQUA),
                Component.text("支持空格/逗号一次输入多个生物", NamedTextColor.GRAY)
            )
        ));
        inv.setItem(48, createItem(
            Material.RED_DYE,
            Component.text("聊天栏自定义添加黑名单", NamedTextColor.RED),
            List.of(
                Component.text("支持英文 (CREEPER) 与中文 (苦力怕/铁傀儡)", NamedTextColor.AQUA),
                Component.text("加入黑名单的生物在任何模式下均不会被锁定", NamedTextColor.GRAY)
            )
        ));
        inv.setItem(50, createItem(
            Material.SHIELD,
            Component.text("永久硬保护对象", NamedTextColor.GOLD),
            List.of(
                Component.text("真实玩家、假人、盔甲架始终受系统硬保护", NamedTextColor.WHITE),
                Component.text("智能索敌永远不会自动攻击以上目标", NamedTextColor.GRAY)
            )
        ));
        inv.setItem(51, createItem(
            Material.YELLOW_DYE,
            Component.text("清空战斗白名单", NamedTextColor.GOLD),
            List.of(Component.text("Shift + 左键确认清空", NamedTextColor.RED))
        ));
        inv.setItem(52, createItem(
            Material.TNT,
            Component.text("清空战斗黑名单", NamedTextColor.GOLD),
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
            case TOOL_GUARD_CONFIG -> handleToolGuardClick(viewer, holder, rawSlot, event.getClick());
            case COMBAT_CONFIG -> handleCombatClick(viewer, holder, rawSlot, event.getClick());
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
            case 3 -> {
                if (hasAnyPerm(viewer, "fastfakeplayer.config", "fastfakeplayer.action")) {
                    openCombatConfig(viewer, bot);
                }
            }
            case 5 -> {
                if (requirePerm(viewer, "fastfakeplayer.config")) {
                    openToolGuardConfig(viewer, bot);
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
            case 24 -> {
                if (!requirePerm(viewer, "fastfakeplayer.nav")) {
                    return;
                }
                if (botManager.isFollowing(bot)) {
                    botManager.stopFollowing(bot);
                    messages.send(viewer, "info.follow-stopped", Map.of("name", bot.getName()));
                } else {
                    botManager.startFollowing(bot, viewer);
                    messages.send(viewer, "info.follow-started", Map.of("name", bot.getName(), "target", viewer.getName()));
                }
                openBotControl(viewer, bot);
            }
            case 25 -> {
                if (requirePerm(viewer, "fastfakeplayer.restock")) {
                    triggerRestockWithFeedback(viewer, bot);
                    openBotControl(viewer, bot);
                }
            }
            case 28 -> toggleSetting(viewer, bot, "resident", MenuType.BOT_CONTROL);
            case 29 -> toggleSetting(viewer, bot, "keep_online", MenuType.BOT_CONTROL);
            case 30 -> toggleSetting(viewer, bot, "auto_replenish", MenuType.BOT_CONTROL);
            case 31 -> toggleSetting(viewer, bot, "container_restock", MenuType.BOT_CONTROL);
            case 32 -> toggleSetting(viewer, bot, "auto_eat", MenuType.BOT_CONTROL);
            case 33 -> toggleSetting(viewer, bot, "fish_auto_store", MenuType.BOT_CONTROL);
            case 34 -> toggleSetting(viewer, bot, "pickup_items", MenuType.BOT_CONTROL);
            case 37 -> toggleSetting(viewer, bot, "invulnerable", MenuType.BOT_CONTROL);
            case 38 -> toggleSetting(viewer, bot, "collidable", MenuType.BOT_CONTROL);
            case 39 -> toggleSetting(viewer, bot, "skip_sleep", MenuType.BOT_CONTROL);
            case 40 -> toggleSetting(viewer, bot, "tool_guard", MenuType.BOT_CONTROL);
            case 41 -> toggleSetting(viewer, bot, "auto_tool", MenuType.BOT_CONTROL);
            case 42 -> toggleSetting(viewer, bot, "auto_store", MenuType.BOT_CONTROL);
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
            case 46 -> {
                if (click.isShiftClick() && click.isRightClick()) {
                    bot.clearBoundContainers();
                    messages.send(viewer, "info.unbind-all", Map.of("name", bot.getName()));
                    openRestockConfig(viewer, bot);
                    return;
                }
                BoundContainer.Role role = click.isShiftClick()
                    ? BoundContainer.Role.DEPOSIT
                    : (click.isRightClick() ? BoundContainer.Role.SUPPLY : BoundContainer.Role.BOTH);
                viewer.closeInventory();
                bindManager.startSession(viewer, bot, role);
            }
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

    private void handleToolGuardClick(Player viewer, MenuHolder holder, int rawSlot, ClickType click) {
        if (rawSlot < 0 || rawSlot >= TOOL_GUI_SIZE) {
            return;
        }
        FakePlayerInstance bot = botManager.getBotByUuid(holder.botUuid);
        if (bot == null || !bot.isOnline()) {
            viewer.closeInventory();
            return;
        }
        if (!botManager.canManage(viewer, bot) || !requirePerm(viewer, "fastfakeplayer.config")) {
            viewer.closeInventory();
            return;
        }

        switch (rawSlot) {
            case 10 -> toggleSetting(viewer, bot, "tool_guard", MenuType.TOOL_GUARD_CONFIG);
            case 11 -> toggleSetting(viewer, bot, "auto_tool", MenuType.TOOL_GUARD_CONFIG);
            case 13 -> {
                int current = bot.getSettings().getToolGuardThreshold();
                int delta = click.isShiftClick() ? 1 : 5;
                int next = click.isRightClick() ? Math.max(1, current - delta) : Math.min(500, current + delta);
                bot.getSettings().setToolGuardThreshold(next);
                messages.send(viewer, "info.tool-guard-threshold-updated", Map.of(
                    "name", bot.getName(),
                    "threshold", String.valueOf(next)
                ));
                openToolGuardConfig(viewer, bot);
            }
            case 14 -> applyThresholdPreset(viewer, bot, 5);
            case 15 -> applyThresholdPreset(viewer, bot, 15);
            case 16 -> applyThresholdPreset(viewer, bot, 30);
            case 18 -> openBotControl(viewer, bot);
            case 22 -> {
                viewer.closeInventory();
                chatInputManager.requestToolGuardThreshold(viewer, bot, () -> {
                    if (viewer.isOnline() && bot.isOnline()) {
                        openToolGuardConfig(viewer, bot);
                    }
                });
            }
            case 26 -> viewer.closeInventory();
            default -> {
            }
        }
    }

    private void applyThresholdPreset(Player viewer, FakePlayerInstance bot, int value) {
        bot.getSettings().setToolGuardThreshold(value);
        messages.send(viewer, "info.tool-guard-threshold-updated", Map.of(
            "name", bot.getName(),
            "threshold", String.valueOf(value)
        ));
        openToolGuardConfig(viewer, bot);
    }

    private void handleCombatClick(Player viewer, MenuHolder holder, int rawSlot, ClickType click) {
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
        if (!hasAnyPerm(viewer, "fastfakeplayer.config", "fastfakeplayer.action")) {
            viewer.closeInventory();
            return;
        }

        // Check quick mob presets (slots 9..26)
        if (rawSlot >= 9 && rawSlot <= 26) {
            for (MobPreset preset : COMBAT_MOB_PRESETS) {
                if (preset.slot() == rawSlot) {
                    if (click.isRightClick()) {
                        bot.toggleCombatBlacklist(preset.type());
                    } else {
                        bot.toggleCombatWhitelist(preset.type());
                    }
                    openCombatConfig(viewer, bot);
                    return;
                }
            }
            return;
        }

        // Row 4 (27..35): click to remove from Whitelist
        if (rawSlot >= 27 && rawSlot <= 35) {
            EntityType type = holder.slotToCombatWhitelist.get(rawSlot);
            if (type != null) {
                bot.getCombatWhitelist().remove(type);
                openCombatConfig(viewer, bot);
            }
            return;
        }

        // Row 5 (36..44): click to remove from Blacklist
        if (rawSlot >= 36 && rawSlot <= 44) {
            EntityType type = holder.slotToCombatBlacklist.get(rawSlot);
            if (type != null) {
                bot.getCombatBlacklist().remove(type);
                openCombatConfig(viewer, bot);
            }
            return;
        }

        switch (rawSlot) {
            case 0, 45 -> openBotControl(viewer, bot);
            case 2 -> {
                BotCombatMode next = bot.getSettings().getCombatMode().next();
                bot.getSettings().setCombatMode(next);
                messages.send(viewer, "info.combat-mode-updated", Map.of(
                    "name", bot.getName(),
                    "mode", next.getDisplayName()
                ));
                openCombatConfig(viewer, bot);
            }
            case 4 -> toggleSetting(viewer, bot, "protect_villagers", MenuType.COMBAT_CONFIG);
            case 5 -> toggleSetting(viewer, bot, "protect_iron_golem", MenuType.COMBAT_CONFIG);
            case 6 -> toggleSetting(viewer, bot, "protect_tamed", MenuType.COMBAT_CONFIG);
            case 7 -> toggleSetting(viewer, bot, "protect_named_mobs", MenuType.COMBAT_CONFIG);
            case 47 -> {
                viewer.closeInventory();
                chatInputManager.requestCombatEntityInput(viewer, bot, true, () -> {
                    if (viewer.isOnline() && bot.isOnline()) {
                        openCombatConfig(viewer, bot);
                    }
                });
            }
            case 48 -> {
                viewer.closeInventory();
                chatInputManager.requestCombatEntityInput(viewer, bot, false, () -> {
                    if (viewer.isOnline() && bot.isOnline()) {
                        openCombatConfig(viewer, bot);
                    }
                });
            }
            case 51 -> {
                if (click.isShiftClick()) {
                    bot.getCombatWhitelist().clear();
                    messages.send(viewer, "info.combat-filter-cleared", Map.of("name", bot.getName(), "list", "白名单"));
                    openCombatConfig(viewer, bot);
                }
            }
            case 52 -> {
                if (click.isShiftClick()) {
                    bot.getCombatBlacklist().clear();
                    messages.send(viewer, "info.combat-filter-cleared", Map.of("name", bot.getName(), "list", "黑名单"));
                    openCombatConfig(viewer, bot);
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

    private void toggleSetting(Player viewer, FakePlayerInstance bot, String key, MenuType reopenMenu) {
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
            case "tool_guard" -> { next = !s.isToolGuard(); s.setToolGuard(next); }
            case "auto_tool" -> { next = !s.isAutoTool(); s.setAutoTool(next); }
            case "auto_store" -> { next = !s.isAutoStore(); s.setAutoStore(next); }
            case "protect_villagers" -> { next = !s.isProtectVillagers(); s.setProtectVillagers(next); }
            case "protect_iron_golem" -> { next = !s.isProtectIronGolem(); s.setProtectIronGolem(next); }
            case "protect_tamed" -> { next = !s.isProtectTamed(); s.setProtectTamed(next); }
            case "protect_named_mobs" -> { next = !s.isProtectNamedMobs(); s.setProtectNamedMobs(next); }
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
        switch (reopenMenu) {
            case TOOL_GUARD_CONFIG -> openToolGuardConfig(viewer, bot);
            case COMBAT_CONFIG -> openCombatConfig(viewer, bot);
            default -> openBotControl(viewer, bot);
        }
    }

    private boolean requirePerm(Player viewer, String permission) {
        if (!viewer.hasPermission(permission) && !viewer.hasPermission("fastfakeplayer.admin")) {
            messages.send(viewer, "error.no-permission");
            return false;
        }
        return true;
    }

    private boolean hasAnyPerm(Player viewer, String... permissions) {
        if (viewer.hasPermission("fastfakeplayer.admin")) {
            return true;
        }
        for (String perm : permissions) {
            if (viewer.hasPermission(perm)) {
                return true;
            }
        }
        messages.send(viewer, "error.no-permission");
        return false;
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
                Component.text("状态: " + bot.getCurrentTaskSummary() + " | 索敌: " + bot.getSettings().getCombatMode().getDisplayName(), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false),
                Component.text("补货模板: " + bot.getRestockTargets().size() + " | 绑定箱: " + bot.getBoundContainers().size() + " | 巡逻点: " + bot.getPatrolWaypoints().size(), NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false),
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

    private void fillAllGlass(Inventory inv, int size) {
        ItemStack pane = createItem(Material.BLACK_STAINED_GLASS_PANE, Component.text(" "), List.of());
        for (int i = 0; i < size; i++) {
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
        RESTOCK_CONFIG,
        TOOL_GUARD_CONFIG,
        COMBAT_CONFIG
    }

    public static final class MenuHolder implements InventoryHolder {
        private final MenuType menuType;
        private final UUID botUuid;
        private final int page;
        private final boolean onlyMine;
        private final Map<Integer, UUID> slotToBotUuid = new HashMap<>();
        private final Map<Integer, Material> slotToRestockMaterial = new HashMap<>();
        private final Map<Integer, EntityType> slotToCombatWhitelist = new HashMap<>();
        private final Map<Integer, EntityType> slotToCombatBlacklist = new HashMap<>();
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
