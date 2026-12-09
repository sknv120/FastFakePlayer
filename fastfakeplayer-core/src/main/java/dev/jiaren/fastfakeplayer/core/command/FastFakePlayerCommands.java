package dev.jiaren.fastfakeplayer.core.command;

import dev.jiaren.fastfakeplayer.api.BotActionMode;
import dev.jiaren.fastfakeplayer.api.BotActionType;
import dev.jiaren.fastfakeplayer.api.BotMoveDirection;
import dev.jiaren.fastfakeplayer.api.BotProfileData;
import dev.jiaren.fastfakeplayer.api.BotSettings;
import dev.jiaren.fastfakeplayer.core.FastFakePlayerPlugin;
import dev.jiaren.fastfakeplayer.core.bot.BotManager;
import dev.jiaren.fastfakeplayer.core.bot.FakePlayerInstance;
import dev.jiaren.fastfakeplayer.core.bot.InventoryGuiManager;
import dev.jiaren.fastfakeplayer.core.config.MessageService;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import dev.jiaren.fastfakeplayer.core.gui.BotMenuGuiManager;
import dev.jorel.commandapi.CommandAPI;
import dev.jorel.commandapi.CommandAPICommand;
import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.ArgumentSuggestions;
import dev.jorel.commandapi.arguments.BooleanArgument;
import dev.jorel.commandapi.arguments.FloatArgument;
import dev.jorel.commandapi.arguments.IntegerArgument;
import dev.jorel.commandapi.arguments.LocationArgument;
import dev.jorel.commandapi.arguments.LocationType;
import dev.jorel.commandapi.arguments.MultiLiteralArgument;
import dev.jorel.commandapi.arguments.StringArgument;
import dev.jorel.commandapi.arguments.WorldArgument;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vehicle;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

public final class FastFakePlayerCommands {
    private static final String ROOT_COMMAND = "fastfakeplayer";

    private final FastFakePlayerPlugin plugin;
    private final PluginConfig config;
    private final BotManager botManager;
    private final InventoryGuiManager guiManager;
    private final BotMenuGuiManager menuGuiManager;
    private final MessageService messages;

    public FastFakePlayerCommands(
        FastFakePlayerPlugin plugin,
        PluginConfig config,
        BotManager botManager,
        InventoryGuiManager guiManager,
        BotMenuGuiManager menuGuiManager,
        MessageService messages
    ) {
        this.plugin = plugin;
        this.config = config;
        this.botManager = botManager;
        this.guiManager = guiManager;
        this.menuGuiManager = menuGuiManager;
        this.messages = messages;
    }

    public void register() {
        unregister();

        new CommandAPICommand(ROOT_COMMAND)
            .withAliases("ffp")
            .withPermission("fastfakeplayer.use")
            .withSubcommand(buildMenuCommand())
            .withSubcommand(buildSpawnCommand())
            .withSubcommand(buildSpawnAtWorldCommand())
            .withSubcommand(buildRemoveCommand())
            .withSubcommand(buildListCommand())
            .withSubcommand(buildInfoCommand())
            .withSubcommand(buildTpCommand())
            .withSubcommand(buildTpHereCommand())
            .withSubcommand(buildInvseeCommand())
            .withSubcommand(buildSlotCommand())
            .withSubcommand(buildSkinCommand())
            .withSubcommand(buildActionCommand())
            .withSubcommand(buildStopCommand())
            .withSubcommand(buildLookDirectionCommand())
            .withSubcommand(buildLookAnglesCommand())
            .withSubcommand(buildMoveCommand())
            .withSubcommand(buildGotoHereCommand())
            .withSubcommand(buildGotoLocationCommand())
            .withSubcommand(buildPatrolCommand())
            .withSubcommand(buildRestockCommand())
            .withSubcommand(buildMountCommand())
            .withSubcommand(buildDismountCommand())
            .withSubcommand(buildConfigCommand())
            .withSubcommand(buildSaveCommand())
            .withSubcommand(buildLoadCommand())
            .withSubcommand(buildReloadCommand())
            .executes((sender, args) -> {
                sendHelpSummary(sender);
            })
            .register();
    }

    public void unregister() {
        try {
            CommandAPI.unregister(ROOT_COMMAND);
        } catch (Throwable ignored) {
        }
    }

    private Argument<String> onlineBotArgument(String nodeName) {
        return new StringArgument(nodeName)
            .replaceSuggestions(ArgumentSuggestions.strings(info -> botManager.getOnlineBotNames().toArray(String[]::new)));
    }

    private CommandAPICommand buildMenuCommand() {
        return new CommandAPICommand("menu")
            .withAliases("gui")
            .withPermission("fastfakeplayer.menu")
            .withOptionalArguments(onlineBotArgument("bot"))
            .executesPlayer((player, args) -> {
                Optional<String> botNameOpt = args.getOptional("bot").map(String.class::cast);
                if (botNameOpt.isEmpty()) {
                    menuGuiManager.openOverview(player, 0, false);
                    return;
                }
                FakePlayerInstance bot = resolveManagedBot(player, botNameOpt.get());
                if (bot != null) {
                    menuGuiManager.openBotControl(player, bot);
                }
            });
    }

    private CommandAPICommand buildSpawnCommand() {
        return new CommandAPICommand("spawn")
            .withPermission("fastfakeplayer.spawn")
            .withArguments(new StringArgument("name"))
            .withOptionalArguments(
                new StringArgument("skin"),
                new LocationArgument("location", LocationType.PRECISE_POSITION)
            )
            .executes((sender, args) -> {
                String name = (String) args.get("name");
                String skin = (String) args.get("skin");
                Location loc = (Location) args.get("location");

                if (loc == null) {
                    if (!(sender instanceof Player player)) {
                        messages.send(sender, "error.player-only");
                        return;
                    }
                    loc = player.getLocation().clone();
                } else if (sender instanceof Player player) {
                    loc.setYaw(player.getLocation().getYaw());
                    loc.setPitch(player.getLocation().getPitch());
                }
                botManager.spawnBot(sender, name, skin, loc);
            });
    }

    private CommandAPICommand buildSpawnAtWorldCommand() {
        return new CommandAPICommand("spawnat")
            .withPermission("fastfakeplayer.spawn")
            .withArguments(
                new StringArgument("name"),
                new WorldArgument("world"),
                new FloatArgument("x"),
                new FloatArgument("y"),
                new FloatArgument("z")
            )
            .withOptionalArguments(new StringArgument("skin"))
            .executes((sender, args) -> {
                String name = (String) args.get("name");
                World world = (World) args.get("world");
                float x = (float) args.get("x");
                float y = (float) args.get("y");
                float z = (float) args.get("z");
                String skin = (String) args.get("skin");
                Location loc = new Location(world, x, y, z, 0.0f, 0.0f);
                botManager.spawnBot(sender, name, skin, loc);
            });
    }

    private CommandAPICommand buildRemoveCommand() {
        Argument<String> targetArg = new StringArgument("target")
            .replaceSuggestions(ArgumentSuggestions.strings(info -> {
                List<String> names = new java.util.ArrayList<>(botManager.getOnlineBotNames());
                names.add("all");
                return names.toArray(String[]::new);
            }));

        return new CommandAPICommand("remove")
            .withAliases("kill")
            .withPermission("fastfakeplayer.remove")
            .withArguments(targetArg)
            .executes((sender, args) -> {
                String target = (String) args.get("target");
                if ("all".equalsIgnoreCase(target)) {
                    int count = botManager.removeAllAccessible(sender);
                    messages.send(sender, "info.removed-all", Map.of("count", String.valueOf(count)));
                    return;
                }
                FakePlayerInstance bot = resolveManagedBot(sender, target);
                if (bot == null) {
                    return;
                }
                botManager.removeBot(bot, "Removed by " + sender.getName(), bot.getSettings().isResident());
                messages.send(sender, "info.removed", Map.of("name", bot.getName()));
            });
    }

    private CommandAPICommand buildListCommand() {
        return new CommandAPICommand("list")
            .withPermission("fastfakeplayer.use")
            .withOptionalArguments(new MultiLiteralArgument("scope", "all", "mine"))
            .executes((sender, args) -> {
                String scope = args.getOptional("scope").map(String.class::cast).orElse("all");
                List<FakePlayerInstance> bots = botManager.getAllBots().stream()
                    .filter(b -> !"mine".equalsIgnoreCase(scope)
                        || !(sender instanceof Player p)
                        || p.getUniqueId().equals(b.getOwnerUuid()))
                    .sorted(Comparator.comparing(FakePlayerInstance::getName))
                    .toList();

                if (bots.isEmpty()) {
                    messages.send(sender, "info.list-empty");
                    return;
                }

                messages.sendRaw(sender, "info.list-header", Map.of("count", String.valueOf(bots.size())));
                long now = System.currentTimeMillis();
                for (FakePlayerInstance bot : bots) {
                    Location loc = bot.getBukkitPlayer().getLocation();
                    long remain = bot.getRemainingSeconds(now);
                    String status = (bot.getSettings().isResident() ? "[常驻] " : "")
                        + bot.getCurrentTaskSummary()
                        + (remain >= 0 ? " (" + remain + "s)" : "");
                    boolean showCoords = botManager.canManage(sender, bot);

                    messages.sendRaw(sender, "info.list-entry", Map.of(
                        "name", bot.getName(),
                        "owner", bot.getOwnerName(),
                        "world", showCoords ? (loc.getWorld() != null ? loc.getWorld().getName() : "?") : "隐藏",
                        "x", showCoords ? String.valueOf(loc.getBlockX()) : "?",
                        "y", showCoords ? String.valueOf(loc.getBlockY()) : "?",
                        "z", showCoords ? String.valueOf(loc.getBlockZ()) : "?",
                        "status", status
                    ));
                }
            });
    }

    private CommandAPICommand buildInfoCommand() {
        return new CommandAPICommand("info")
            .withPermission("fastfakeplayer.use")
            .withArguments(onlineBotArgument("bot"))
            .executes((sender, args) -> {
                String name = (String) args.get("bot");
                FakePlayerInstance bot = botManager.getBotByName(name);
                if (bot == null) {
                    messages.send(sender, "error.bot-not-found", Map.of("name", name));
                    return;
                }
                Player bp = bot.getBukkitPlayer();
                Location loc = bp.getLocation();
                BotSettings s = bot.getSettings();
                boolean showCoords = botManager.canManage(sender, bot);
                String actionList = bot.getActiveActions().values().stream()
                    .map(a -> a.getType().getId() + "(" + a.getMode().getId()
                        + (a.getMode() == BotActionMode.INTERVAL ? ":" + a.getIntervalTicks() + "t" : "") + ")")
                    .collect(Collectors.joining(", "));
                if (actionList.isEmpty()) {
                    actionList = "无";
                }
                sender.sendMessage(messages.parse(
                    "<aqua>=== 假人详情: <white><name></white> ===</aqua>\n"
                        + "<gray>拥有者:</gray> <white><owner></white> <dark_gray>|</dark_gray> <gray>皮肤:</gray> <yellow><skin></yellow> <dark_gray>|</dark_gray> <gray>状态:</gray> <gold><task></gold>\n"
                        + "<gray>位置:</gray> <white><world> <x>, <y>, <z></white> <dark_gray>|</dark_gray> <gray>朝向:</gray> <white><yaw>/<pitch></white>\n"
                        + "<gray>属性:</gray> <green>HP <hp></green> <dark_gray>|</dark_gray> <gold>饱食 <food></gold> <dark_gray>|</dark_gray> <aqua>槽位 <slot></aqua>\n"
                        + "<gray>动作:</gray> <yellow><actions></yellow> <dark_gray>|</dark_gray> <gray>补货模板:</gray> <yellow><restockCount>种</yellow> <dark_gray>|</dark_gray> <gray>巡逻点:</gray> <yellow><patrolCount>个</yellow>\n"
                        + "<gray>配置:</gray> <white>resident=<res>, keep=<keep>, replenish=<rep>, restock=<rst>, auto_eat=<eat>, fish_store=<fst>, pickup=<pick>, invul=<inv>, collide=<col>, skip_sleep=<sleep></white>",
                    Map.ofEntries(
                        Map.entry("name", bot.getName()),
                        Map.entry("owner", bot.getOwnerName()),
                        Map.entry("skin", bot.getSkin().isValid() ? bot.getSkin().sourceName() : "默认"),
                        Map.entry("task", bot.getCurrentTaskSummary()),
                        Map.entry("world", showCoords ? (loc.getWorld() != null ? loc.getWorld().getName() : "?") : "隐藏"),
                        Map.entry("x", showCoords ? String.format(Locale.ROOT, "%.1f", loc.getX()) : "?"),
                        Map.entry("y", showCoords ? String.format(Locale.ROOT, "%.1f", loc.getY()) : "?"),
                        Map.entry("z", showCoords ? String.format(Locale.ROOT, "%.1f", loc.getZ()) : "?"),
                        Map.entry("yaw", showCoords ? String.format(Locale.ROOT, "%.1f", loc.getYaw()) : "?"),
                        Map.entry("pitch", showCoords ? String.format(Locale.ROOT, "%.1f", loc.getPitch()) : "?"),
                        Map.entry("hp", String.format(Locale.ROOT, "%.1f", bp.getHealth())),
                        Map.entry("food", String.valueOf(bp.getFoodLevel())),
                        Map.entry("slot", String.valueOf(bp.getInventory().getHeldItemSlot())),
                        Map.entry("actions", actionList),
                        Map.entry("restockCount", String.valueOf(bot.getRestockTargets().size())),
                        Map.entry("patrolCount", String.valueOf(bot.getPatrolWaypoints().size())),
                        Map.entry("res", String.valueOf(s.isResident())),
                        Map.entry("keep", String.valueOf(s.isKeepOnline())),
                        Map.entry("rep", String.valueOf(s.isAutoReplenish())),
                        Map.entry("rst", String.valueOf(s.isContainerRestock())),
                        Map.entry("eat", String.valueOf(s.isAutoEat())),
                        Map.entry("fst", String.valueOf(s.isFishAutoStore())),
                        Map.entry("pick", String.valueOf(s.isPickupItems())),
                        Map.entry("inv", String.valueOf(s.isInvulnerable())),
                        Map.entry("col", String.valueOf(s.isCollidable())),
                        Map.entry("sleep", String.valueOf(s.isSkipSleep()))
                    )
                ));
            });
    }

    private CommandAPICommand buildTpCommand() {
        return new CommandAPICommand("tp")
            .withPermission("fastfakeplayer.tp")
            .withArguments(onlineBotArgument("bot"))
            .executesPlayer((player, args) -> {
                FakePlayerInstance bot = resolveManagedBot(player, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                player.teleport(bot.getBukkitPlayer().getLocation());
                messages.send(player, "info.teleported-to-bot", Map.of("name", bot.getName()));
            });
    }

    private CommandAPICommand buildTpHereCommand() {
        return new CommandAPICommand("tphere")
            .withPermission("fastfakeplayer.tp")
            .withArguments(onlineBotArgument("bot"))
            .executesPlayer((player, args) -> {
                FakePlayerInstance bot = resolveManagedBot(player, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                bot.getBridge().teleportTo(player.getLocation());
                messages.send(player, "info.bot-teleported-here", Map.of("name", bot.getName()));
            });
    }

    private CommandAPICommand buildInvseeCommand() {
        return new CommandAPICommand("invsee")
            .withAliases("inv")
            .withPermission("fastfakeplayer.invsee")
            .withArguments(onlineBotArgument("bot"))
            .executesPlayer((player, args) -> {
                FakePlayerInstance bot = resolveManagedBot(player, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                guiManager.openInventory(player, bot);
            });
    }

    private CommandAPICommand buildSlotCommand() {
        return new CommandAPICommand("slot")
            .withPermission("fastfakeplayer.invsee")
            .withArguments(
                onlineBotArgument("bot"),
                new IntegerArgument("slot", 0, 8)
            )
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                int slot = (int) args.get("slot");
                bot.getBridge().setHeldSlot(slot);
                messages.send(sender, "info.slot-changed", Map.of(
                    "name", bot.getName(),
                    "slot", String.valueOf(slot)
                ));
            });
    }

    private CommandAPICommand buildSkinCommand() {
        return new CommandAPICommand("skin")
            .withPermission("fastfakeplayer.skin")
            .withArguments(
                onlineBotArgument("bot"),
                new StringArgument("skinName")
            )
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                String skinName = (String) args.get("skinName");
                botManager.applySkinAsync(bot, skinName, sender);
            });
    }

    private CommandAPICommand buildActionCommand() {
        return new CommandAPICommand("action")
            .withPermission("fastfakeplayer.action")
            .withArguments(
                onlineBotArgument("bot"),
                new MultiLiteralArgument(
                    "action",
                    "attack", "use", "mine", "jump", "sneak", "sprint",
                    "drop", "drop_stack", "drop_all", "swap_hands", "eat", "fish"
                ),
                new MultiLiteralArgument("mode", "once", "continuous", "interval", "stop")
            )
            .withOptionalArguments(new IntegerArgument("intervalTicks", 1))
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                String actionRaw = (String) args.get("action");
                String modeRaw = (String) args.get("mode");
                int interval = args.getOptional("intervalTicks").map(Integer.class::cast).orElse(20);

                Optional<BotActionType> actionType = BotActionType.fromId(actionRaw);
                if (actionType.isEmpty()) {
                    messages.send(sender, "error.invalid-action", Map.of("action", actionRaw));
                    return;
                }

                if ("stop".equalsIgnoreCase(modeRaw)) {
                    botManager.stopAction(bot, actionType.get());
                    messages.send(sender, "info.action-stopped", Map.of(
                        "name", bot.getName(),
                        "action", actionType.get().getId()
                    ));
                    return;
                }

                Optional<BotActionMode> actionMode = BotActionMode.fromId(modeRaw);
                if (actionMode.isEmpty()) {
                    messages.send(sender, "error.invalid-mode", Map.of("mode", modeRaw));
                    return;
                }

                botManager.setAction(bot, actionType.get(), actionMode.get(), interval);
                String modeLabel = actionMode.get() == BotActionMode.INTERVAL
                    ? "interval (" + interval + " ticks)"
                    : actionMode.get().getId();
                messages.send(sender, "info.action-set", Map.of(
                    "name", bot.getName(),
                    "action", actionType.get().getId(),
                    "mode", modeLabel
                ));
            });
    }

    private CommandAPICommand buildStopCommand() {
        return new CommandAPICommand("stop")
            .withPermission("fastfakeplayer.action")
            .withArguments(onlineBotArgument("bot"))
            .withOptionalArguments(new MultiLiteralArgument(
                "action",
                "all", "attack", "use", "mine", "jump", "sneak", "sprint",
                "drop", "drop_stack", "drop_all", "swap_hands", "eat", "fish"
            ))
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                String actionRaw = args.getOptional("action").map(String.class::cast).orElse("all");
                if ("all".equalsIgnoreCase(actionRaw)) {
                    botManager.stopAction(bot, null);
                    botManager.stopNavigation(bot, true);
                    botManager.setMoveDirection(bot, BotMoveDirection.NONE);
                    messages.send(sender, "info.action-stopped", Map.of("name", bot.getName(), "action", "all"));
                    return;
                }
                Optional<BotActionType> type = BotActionType.fromId(actionRaw);
                if (type.isEmpty()) {
                    messages.send(sender, "error.invalid-action", Map.of("action", actionRaw));
                    return;
                }
                botManager.stopAction(bot, type.get());
                messages.send(sender, "info.action-stopped", Map.of("name", bot.getName(), "action", type.get().getId()));
            });
    }

    private CommandAPICommand buildLookDirectionCommand() {
        return new CommandAPICommand("look")
            .withPermission("fastfakeplayer.action")
            .withArguments(
                onlineBotArgument("bot"),
                new MultiLiteralArgument("direction", "here", "north", "south", "east", "west", "up", "down")
            )
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                String dir = (String) args.get("direction");
                float yaw;
                float pitch;
                switch (dir.toLowerCase(Locale.ROOT)) {
                    case "here" -> {
                        if (!(sender instanceof Player p)) {
                            messages.send(sender, "error.player-only");
                            return;
                        }
                        Location botEye = bot.getBukkitPlayer().getEyeLocation();
                        if (botEye.getWorld() == null || !botEye.getWorld().equals(p.getWorld())) {
                            messages.send(sender, "error.different-world", Map.of("name", bot.getName()));
                            return;
                        }
                        Vector vec = p.getEyeLocation().toVector().subtract(botEye.toVector());
                        Location calc = botEye.clone().setDirection(vec);
                        yaw = calc.getYaw();
                        pitch = calc.getPitch();
                    }
                    case "north" -> { yaw = 180.0f; pitch = 0.0f; }
                    case "south" -> { yaw = 0.0f; pitch = 0.0f; }
                    case "east" -> { yaw = -90.0f; pitch = 0.0f; }
                    case "west" -> { yaw = 90.0f; pitch = 0.0f; }
                    case "up" -> { yaw = bot.getBukkitPlayer().getLocation().getYaw(); pitch = -90.0f; }
                    case "down" -> { yaw = bot.getBukkitPlayer().getLocation().getYaw(); pitch = 90.0f; }
                    default -> {
                        messages.send(sender, "error.invalid-direction", Map.of("dir", dir));
                        return;
                    }
                }
                bot.getBridge().setRotation(yaw, pitch);
                messages.send(sender, "info.look-updated", Map.of(
                    "name", bot.getName(),
                    "yaw", String.format(Locale.ROOT, "%.1f", yaw),
                    "pitch", String.format(Locale.ROOT, "%.1f", pitch)
                ));
            });
    }

    private CommandAPICommand buildLookAnglesCommand() {
        return new CommandAPICommand("look")
            .withPermission("fastfakeplayer.action")
            .withArguments(
                onlineBotArgument("bot"),
                new FloatArgument("yaw"),
                new FloatArgument("pitch", -90.0f, 90.0f)
            )
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                float yaw = (float) args.get("yaw");
                float pitch = (float) args.get("pitch");
                bot.getBridge().setRotation(yaw, pitch);
                messages.send(sender, "info.look-updated", Map.of(
                    "name", bot.getName(),
                    "yaw", String.format(Locale.ROOT, "%.1f", yaw),
                    "pitch", String.format(Locale.ROOT, "%.1f", pitch)
                ));
            });
    }

    private CommandAPICommand buildMoveCommand() {
        return new CommandAPICommand("move")
            .withPermission("fastfakeplayer.action")
            .withArguments(
                onlineBotArgument("bot"),
                new MultiLiteralArgument("direction", "forward", "backward", "left", "right", "stop")
            )
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                String dirRaw = (String) args.get("direction");
                Optional<BotMoveDirection> dir = BotMoveDirection.fromId(dirRaw);
                if (dir.isEmpty()) {
                    messages.send(sender, "error.invalid-direction", Map.of("dir", dirRaw));
                    return;
                }
                botManager.stopNavigation(bot, false);
                botManager.setMoveDirection(bot, dir.get());
                messages.send(sender, "info.move-updated", Map.of(
                    "name", bot.getName(),
                    "dir", dir.get().getId()
                ));
            });
    }

    private CommandAPICommand buildGotoHereCommand() {
        return new CommandAPICommand("goto")
            .withPermission("fastfakeplayer.nav")
            .withArguments(
                onlineBotArgument("bot"),
                new MultiLiteralArgument("target", "here", "stop")
            )
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                String target = (String) args.get("target");
                if ("stop".equalsIgnoreCase(target)) {
                    botManager.stopNavigation(bot, true);
                    messages.send(sender, "info.nav-stopped", Map.of("name", bot.getName()));
                    return;
                }
                if (!(sender instanceof Player player)) {
                    messages.send(sender, "error.player-only");
                    return;
                }
                triggerGoto(sender, bot, player.getLocation());
            });
    }

    private CommandAPICommand buildGotoLocationCommand() {
        return new CommandAPICommand("goto")
            .withPermission("fastfakeplayer.nav")
            .withArguments(
                onlineBotArgument("bot"),
                new LocationArgument("location", LocationType.PRECISE_POSITION)
            )
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                Location loc = (Location) args.get("location");
                triggerGoto(sender, bot, loc);
            });
    }

    private void triggerGoto(CommandSender sender, FakePlayerInstance bot, Location loc) {
        int steps = botManager.navigateTo(bot, loc);
        if (steps < 0) {
            messages.send(sender, "error.path-not-found", Map.of("name", bot.getName()));
            return;
        }
        messages.send(sender, "info.nav-started", Map.of(
            "name", bot.getName(),
            "world", loc.getWorld() != null ? loc.getWorld().getName() : "?",
            "x", String.valueOf(loc.getBlockX()),
            "y", String.valueOf(loc.getBlockY()),
            "z", String.valueOf(loc.getBlockZ()),
            "nodes", String.valueOf(steps)
        ));
    }

    private CommandAPICommand buildPatrolCommand() {
        return new CommandAPICommand("patrol")
            .withPermission("fastfakeplayer.nav")
            .withArguments(
                onlineBotArgument("bot"),
                new MultiLiteralArgument("op", "add", "start", "stop", "clear", "list")
            )
            .withOptionalArguments(new LocationArgument("location", LocationType.PRECISE_POSITION))
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                String op = ((String) args.get("op")).toLowerCase(Locale.ROOT);
                switch (op) {
                    case "add" -> {
                        Location loc = (Location) args.get("location");
                        if (loc == null) {
                            if (!(sender instanceof Player p)) {
                                messages.send(sender, "error.player-only");
                                return;
                            }
                            loc = p.getLocation();
                        }
                        bot.addPatrolWaypoint(loc);
                        messages.send(sender, "info.patrol-added", Map.of(
                            "name", bot.getName(),
                            "index", String.valueOf(bot.getPatrolWaypoints().size()),
                            "world", loc.getWorld().getName(),
                            "x", String.valueOf(loc.getBlockX()),
                            "y", String.valueOf(loc.getBlockY()),
                            "z", String.valueOf(loc.getBlockZ())
                        ));
                    }
                    case "start" -> {
                        if (botManager.startPatrol(bot)) {
                            messages.send(sender, "info.patrol-started", Map.of(
                                "name", bot.getName(),
                                "count", String.valueOf(bot.getPatrolWaypoints().size())
                            ));
                        } else {
                            messages.send(sender, "error.patrol-empty", Map.of("name", bot.getName()));
                        }
                    }
                    case "stop" -> {
                        botManager.stopPatrol(bot);
                        messages.send(sender, "info.patrol-stopped", Map.of("name", bot.getName()));
                    }
                    case "clear" -> {
                        botManager.stopPatrol(bot);
                        bot.clearPatrolWaypoints();
                        messages.send(sender, "info.patrol-cleared", Map.of("name", bot.getName()));
                    }
                    case "list" -> {
                        List<Location> wps = bot.getPatrolWaypoints();
                        if (wps.isEmpty()) {
                            messages.send(sender, "error.patrol-empty", Map.of("name", bot.getName()));
                            return;
                        }
                        StringBuilder sb = new StringBuilder("<aqua>巡逻点列表 (" + wps.size() + "):</aqua>");
                        for (int i = 0; i < wps.size(); i++) {
                            Location wp = wps.get(i);
                            sb.append("\n<gray>#").append(i + 1).append("</gray> <white>")
                                .append(wp.getWorld().getName()).append(" ")
                                .append(wp.getBlockX()).append(", ")
                                .append(wp.getBlockY()).append(", ")
                                .append(wp.getBlockZ()).append("</white>");
                        }
                        sender.sendMessage(messages.parse(sb.toString(), Map.of()));
                    }
                    default -> {
                    }
                }
            });
    }

    private CommandAPICommand buildRestockCommand() {
        return new CommandAPICommand("restock")
            .withPermission("fastfakeplayer.restock")
            .withArguments(
                onlineBotArgument("bot"),
                new MultiLiteralArgument("op", "menu", "now", "addhand", "clear")
            )
            .withOptionalArguments(new IntegerArgument("amount", 1, 2304))
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                String op = ((String) args.get("op")).toLowerCase(Locale.ROOT);
                switch (op) {
                    case "menu" -> {
                        if (!(sender instanceof Player player)) {
                            messages.send(sender, "error.player-only");
                            return;
                        }
                        menuGuiManager.openRestockConfig(player, bot);
                    }
                    case "now" -> {
                        int res = botManager.triggerManualRestock(bot);
                        if (res == -2) {
                            messages.send(sender, "error.restock-disabled");
                        } else if (res == -3) {
                            messages.send(sender, "error.restock-empty", Map.of("name", bot.getName()));
                        } else if (res == -4) {
                            messages.send(sender, "error.restock-busy", Map.of("name", bot.getName()));
                        } else if (res == -1) {
                            messages.send(sender, "error.restock-no-container", Map.of("name", bot.getName()));
                        } else if (config.isRestockWalkToContainer() && res > 0) {
                            messages.send(sender, "info.restock-triggered", Map.of("name", bot.getName(), "mode", "寻路取货"));
                        } else {
                            messages.send(sender, "info.restock-completed", Map.of("name", bot.getName(), "count", String.valueOf(res)));
                        }
                    }
                    case "addhand" -> {
                        if (!(sender instanceof Player player)) {
                            messages.send(sender, "error.player-only");
                            return;
                        }
                        ItemStack hand = player.getInventory().getItemInMainHand();
                        if (hand.getType().isAir()) {
                            messages.send(sender, "error.restock-empty", Map.of("name", bot.getName()));
                            return;
                        }
                        Material mat = hand.getType();
                        int defAmt = mat.getMaxStackSize() <= 1 ? 2 : config.getRestockDefaultTargetAmount();
                        int amt = args.getOptional("amount").map(Integer.class::cast).orElse(defAmt);
                        bot.setRestockTarget(mat, amt);
                        messages.send(sender, "info.restock-added", Map.of(
                            "name", bot.getName(),
                            "item", mat.name(),
                            "amount", String.valueOf(amt)
                        ));
                    }
                    case "clear" -> {
                        bot.getRestockTargets().clear();
                        messages.send(sender, "info.restock-removed", Map.of("name", bot.getName(), "item", "ALL"));
                    }
                    default -> {
                    }
                }
            });
    }

    private CommandAPICommand buildMountCommand() {
        return new CommandAPICommand("mount")
            .withPermission("fastfakeplayer.action")
            .withArguments(onlineBotArgument("bot"))
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                Player bp = bot.getBukkitPlayer();
                Entity nearest = bp.getNearbyEntities(4.0, 4.0, 4.0).stream()
                    .filter(e -> !e.getUniqueId().equals(bp.getUniqueId()))
                    .filter(e -> e instanceof Vehicle && e.getPassengers().isEmpty())
                    .min(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(bp.getLocation())))
                    .orElse(null);

                if (nearest == null) {
                    messages.send(sender, "error.mount-not-found", Map.of("name", bot.getName()));
                    return;
                }
                nearest.addPassenger(bp);
                messages.send(sender, "info.mounted", Map.of(
                    "name", bot.getName(),
                    "vehicle", nearest.getType().name().toLowerCase(Locale.ROOT)
                ));
            });
    }

    private CommandAPICommand buildDismountCommand() {
        return new CommandAPICommand("dismount")
            .withPermission("fastfakeplayer.action")
            .withArguments(onlineBotArgument("bot"))
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                bot.getBukkitPlayer().leaveVehicle();
                messages.send(sender, "info.dismounted", Map.of("name", bot.getName()));
            });
    }

    private CommandAPICommand buildConfigCommand() {
        return new CommandAPICommand("config")
            .withPermission("fastfakeplayer.config")
            .withArguments(
                onlineBotArgument("bot"),
                new MultiLiteralArgument(
                    "option",
                    "resident", "keep_online", "auto_replenish", "container_restock",
                    "auto_eat", "fish_auto_store", "pickup_items", "invulnerable",
                    "collidable", "skip_sleep"
                ),
                new BooleanArgument("value")
            )
            .executes((sender, args) -> {
                FakePlayerInstance bot = resolveManagedBot(sender, (String) args.get("bot"));
                if (bot == null) {
                    return;
                }
                String option = ((String) args.get("option")).toLowerCase(Locale.ROOT);
                boolean value = (boolean) args.get("value");

                if ("resident".equals(option) && !sender.hasPermission("fastfakeplayer.resident")) {
                    messages.send(sender, "error.no-permission");
                    return;
                }
                if ("invulnerable".equals(option) && !sender.hasPermission("fastfakeplayer.invulnerable")) {
                    messages.send(sender, "error.no-permission");
                    return;
                }

                BotSettings settings = bot.getSettings();
                switch (option) {
                    case "resident" -> settings.setResident(value);
                    case "keep_online" -> settings.setKeepOnline(value);
                    case "auto_replenish" -> settings.setAutoReplenish(value);
                    case "container_restock" -> settings.setContainerRestock(value);
                    case "auto_eat" -> settings.setAutoEat(value);
                    case "fish_auto_store" -> settings.setFishAutoStore(value);
                    case "pickup_items" -> settings.setPickupItems(value);
                    case "invulnerable" -> settings.setInvulnerable(value);
                    case "collidable" -> settings.setCollidable(value);
                    case "skip_sleep" -> settings.setSkipSleep(value);
                    default -> {
                        messages.send(sender, "error.invalid-config-key", Map.of("key", option));
                        return;
                    }
                }
                bot.applySettingsToEntity();
                if ("resident".equals(option)) {
                    botManager.saveBotForSender(sender, bot);
                }
                messages.send(sender, "info.config-updated", Map.of(
                    "name", bot.getName(),
                    "key", option,
                    "value", String.valueOf(value)
                ));
            });
    }

    private CommandAPICommand buildSaveCommand() {
        Argument<String> targetArg = new StringArgument("target")
            .replaceSuggestions(ArgumentSuggestions.strings(info -> {
                List<String> names = new java.util.ArrayList<>(botManager.getOnlineBotNames());
                names.add("all");
                return names.toArray(String[]::new);
            }));

        return new CommandAPICommand("save")
            .withPermission("fastfakeplayer.save")
            .withOptionalArguments(targetArg)
            .executes((sender, args) -> {
                String target = args.getOptional("target").map(String.class::cast).orElse("all");
                if ("all".equalsIgnoreCase(target)) {
                    int count = botManager.saveAllOnlineBotsForSender(sender);
                    messages.send(sender, "info.saved-all", Map.of("count", String.valueOf(count)));
                    return;
                }
                FakePlayerInstance bot = resolveManagedBot(sender, target);
                if (bot == null) {
                    return;
                }
                botManager.saveBotForSender(sender, bot);
            });
    }

    private CommandAPICommand buildLoadCommand() {
        Argument<String> savedNameArg = new StringArgument("name")
            .replaceSuggestions(ArgumentSuggestions.strings(info -> botManager.listSavedBotNames().toArray(String[]::new)));

        return new CommandAPICommand("load")
            .withPermission("fastfakeplayer.spawn")
            .withArguments(savedNameArg)
            .executes((sender, args) -> {
                String name = (String) args.get("name");
                if (!botManager.canSpawnMore(sender)) {
                    return;
                }
                botManager.loadSavedProfileAsync(name).thenAccept(profileOpt -> {
                    if (!plugin.isEnabled()) {
                        return;
                    }
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!plugin.isEnabled()) {
                            return;
                        }
                        if (sender instanceof Player p && !p.isOnline()) {
                            return;
                        }
                        if (profileOpt.isEmpty()) {
                            messages.send(sender, "error.saved-bot-not-found", Map.of("name", name));
                            return;
                        }
                        BotProfileData profile = profileOpt.get();
                        boolean canLoadOthers = sender.hasPermission("fastfakeplayer.manage.others")
                            || sender.hasPermission("fastfakeplayer.admin");
                        if (sender instanceof Player player && !canLoadOthers) {
                            if (profile.getOwnerUuid() == null || !profile.getOwnerUuid().equals(player.getUniqueId())) {
                                messages.send(sender, "error.not-owner", Map.of(
                                    "name", profile.getName(),
                                    "owner", profile.getOwnerName() == null ? "Console" : profile.getOwnerName()
                                ));
                                return;
                            }
                        }
                        if (!botManager.canSpawnMore(sender)) {
                            return;
                        }
                        FakePlayerInstance spawned = botManager.spawnFromProfile(profile);
                        if (spawned == null) {
                            messages.send(sender, "error.spawn-failed", Map.of(
                                "name", profile.getName(),
                                "reason", "World missing or name already online"
                            ));
                            return;
                        }
                        messages.send(sender, "info.loaded", Map.of("name", spawned.getName()));
                    });
                });
            });
    }

    private CommandAPICommand buildReloadCommand() {
        return new CommandAPICommand("reload")
            .withPermission("fastfakeplayer.admin")
            .executes((sender, args) -> {
                plugin.reloadPluginConfig();
                messages.send(sender, "info.reloaded", Map.of("storage", plugin.getActiveStorageBackendName()));
            });
    }

    private FakePlayerInstance resolveManagedBot(CommandSender sender, String botName) {
        FakePlayerInstance bot = botManager.getBotByName(botName);
        if (bot == null) {
            messages.send(sender, "error.bot-not-found", Map.of("name", botName));
            return null;
        }
        if (!botManager.canManage(sender, bot)) {
            messages.send(sender, "error.not-owner", Map.of(
                "name", bot.getName(),
                "owner", bot.getOwnerName()
            ));
            return null;
        }
        return bot;
    }

    private void sendHelpSummary(CommandSender sender) {
        sender.sendMessage(messages.parse(
            "<gradient:#00d2ff:#3a7bd5><bold>FastFakePlayer (FFP) 指令帮助</bold></gradient>\n"
                + "<aqua>/ffp menu [假人]</aqua> <gray>- 打开箱子控制菜单（总览/控制台/补货选物）</gray>\n"
                + "<aqua>/ffp spawn <名称> [皮肤] [坐标]</aqua> / <aqua>/ffp remove <假人|all></aqua>\n"
                + "<aqua>/ffp list [all|mine]</aqua> / <aqua>/ffp info <假人></aqua> <gray>- 查询状态</gray>\n"
                + "<aqua>/ffp action <假人> <动作|eat|fish> <once|continuous|interval|stop> [间隔]</aqua>\n"
                + "<aqua>/ffp goto <假人> <here|坐标|stop></aqua> / <aqua>/ffp patrol <假人> <add|start|stop|clear|list></aqua>\n"
                + "<aqua>/ffp restock <假人> <menu|now|addhand|clear></aqua> <gray>- 附近容器自动补货</gray>\n"
                + "<aqua>/ffp invsee / slot / look / move / mount / tp / tphere / skin / config</aqua>\n"
                + "<aqua>/ffp save [假人|all]</aqua> / <aqua>/ffp load <存档名></aqua> / <aqua>/ffp reload</aqua>",
            Map.of()
        ));
    }
}
