package dev.jiaren.fastfakeplayer.core.bot;

import dev.jiaren.fastfakeplayer.api.BotActionMode;
import dev.jiaren.fastfakeplayer.api.BotActionType;
import dev.jiaren.fastfakeplayer.api.BotMoveDirection;
import dev.jiaren.fastfakeplayer.api.BotProfileData;
import dev.jiaren.fastfakeplayer.api.BotSettings;
import dev.jiaren.fastfakeplayer.api.BotSkin;
import dev.jiaren.fastfakeplayer.api.NmsBotAdapter;
import dev.jiaren.fastfakeplayer.api.NmsBotBridge;
import dev.jiaren.fastfakeplayer.api.event.FakePlayerRemoveEvent;
import dev.jiaren.fastfakeplayer.api.event.FakePlayerSpawnEvent;
import dev.jiaren.fastfakeplayer.core.compat.LoginPluginCompat;
import dev.jiaren.fastfakeplayer.core.config.MessageService;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import dev.jiaren.fastfakeplayer.core.nav.NavigationService;
import dev.jiaren.fastfakeplayer.core.restock.ContainerRestockService;
import dev.jiaren.fastfakeplayer.core.skin.SkinService;
import dev.jiaren.fastfakeplayer.core.storage.BotStorage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public final class BotManager {
    private final JavaPlugin plugin;
    private final PluginConfig config;
    private final MessageService messages;
    private final NmsBotAdapter nmsAdapter;
    private final BotStorage storage;
    private final SkinService skinService;
    private final LoginPluginCompat loginCompat;
    private final TabDisplayService tabDisplayService;
    private final ActionEngine actionEngine;
    private final InventoryGuiManager guiManager;
    private final NavigationService navigationService;
    private final ContainerRestockService restockService;
    private final AutoEatService autoEatService;
    private final AutoFishService autoFishService;

    private final Map<String, FakePlayerInstance> botsByKey = new ConcurrentHashMap<>();
    private final Map<UUID, FakePlayerInstance> botsByUuid = new ConcurrentHashMap<>();
    private final Set<String> savedBotNamesCache = ConcurrentHashMap.newKeySet();

    private BukkitTask tickTask;
    private BukkitTask autoSaveTask;
    private long tickCounter;

    public BotManager(
        JavaPlugin plugin,
        PluginConfig config,
        MessageService messages,
        NmsBotAdapter nmsAdapter,
        BotStorage storage,
        SkinService skinService,
        LoginPluginCompat loginCompat,
        TabDisplayService tabDisplayService,
        ActionEngine actionEngine,
        InventoryGuiManager guiManager,
        NavigationService navigationService,
        ContainerRestockService restockService,
        AutoEatService autoEatService,
        AutoFishService autoFishService
    ) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.nmsAdapter = nmsAdapter;
        this.storage = storage;
        this.skinService = skinService;
        this.loginCompat = loginCompat;
        this.tabDisplayService = tabDisplayService;
        this.actionEngine = actionEngine;
        this.guiManager = guiManager;
        this.navigationService = navigationService;
        this.restockService = restockService;
        this.autoEatService = autoEatService;
        this.autoFishService = autoFishService;
    }

    public void startTasks() {
        refreshSavedNamesCacheAsync();
        this.tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::onTick, 1L, 1L);
        restartAutoSaveTask();
    }

    private void refreshSavedNamesCacheAsync() {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                List<BotProfileData> all = storage.loadAll();
                savedBotNamesCache.clear();
                for (BotProfileData data : all) {
                    if (data.getName() != null) {
                        savedBotNamesCache.add(data.getName());
                    }
                }
            } catch (Exception ignored) {
            }
        });
    }

    public void restartAutoSaveTask() {
        if (autoSaveTask != null) {
            autoSaveTask.cancel();
            autoSaveTask = null;
        }
        int intervalSec = config.getAutoSaveIntervalSeconds();
        if (intervalSec > 0) {
            long intervalTicks = intervalSec * 20L;
            this.autoSaveTask = Bukkit.getScheduler().runTaskTimer(plugin, this::autoSaveOnlineBots, intervalTicks, intervalTicks);
        }
    }

    private void onTick() {
        tickCounter++;
        long now = System.currentTimeMillis();
        List<FakePlayerInstance> snapshot = new ArrayList<>(botsByKey.values());
        List<FakePlayerInstance> expired = null;

        for (FakePlayerInstance bot : snapshot) {
            if (!bot.isOnline()) {
                cleanupDetachedBot(bot, "Disconnected");
                continue;
            }
            if (bot.isExpired(now)) {
                if (expired == null) {
                    expired = new ArrayList<>();
                }
                expired.add(bot);
                continue;
            }
            bot.getBridge().tick();
        }

        navigationService.tick(snapshot);
        autoEatService.tick(snapshot);
        autoFishService.tick(snapshot);
        restockService.tick(snapshot);
        actionEngine.tick(snapshot);

        if (tickCounter % 5L == 0L) {
            guiManager.refreshAllOpenGuis();
        }

        if (expired != null) {
            for (FakePlayerInstance bot : expired) {
                Player owner = bot.getOwnerUuid() == null ? null : Bukkit.getPlayer(bot.getOwnerUuid());
                removeBot(bot, "Lifespan expired", false);
                if (owner != null && owner.isOnline()) {
                    messages.send(owner, "info.bot-expired", Map.of("name", bot.getName()));
                }
            }
        }
    }

    public String buildFullBotName(String rawName) {
        String trimmed = rawName.trim();
        String prefix = config.getNamePrefix();
        String suffix = config.getNameSuffix();
        String withPrefix = (!prefix.isEmpty() && !trimmed.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT)))
            ? prefix + trimmed
            : trimmed;
        return (!suffix.isEmpty() && !withPrefix.toLowerCase(Locale.ROOT).endsWith(suffix.toLowerCase(Locale.ROOT)))
            ? withPrefix + suffix
            : withPrefix;
    }

    public boolean isValidRawName(String rawName, String fullName) {
        if (rawName == null || rawName.isBlank()) {
            return false;
        }
        if (fullName.length() > 16 || fullName.isEmpty()) {
            return false;
        }
        return config.getNamePattern().matcher(rawName.trim()).matches();
    }

    public boolean isNameConflict(String fullName) {
        if (botsByKey.containsKey(fullName.toLowerCase(Locale.ROOT))) {
            return true;
        }
        if (config.isPreventDuplicateRealPlayerName()) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getName().equalsIgnoreCase(fullName)) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean canSpawnMore(CommandSender sender) {
        if (sender.hasPermission("fastfakeplayer.bypass.limit") || sender.hasPermission("fastfakeplayer.admin")) {
            return true;
        }
        if (botsByKey.size() >= config.getMaxGlobal()) {
            messages.send(sender, "error.global-limit-reached", Map.of("limit", String.valueOf(config.getMaxGlobal())));
            return false;
        }
        if (sender instanceof Player player) {
            long owned = botsByKey.values().stream()
                .filter(b -> player.getUniqueId().equals(b.getOwnerUuid()))
                .count();
            if (owned >= config.getMaxPerPlayer()) {
                messages.send(sender, "error.player-limit-reached", Map.of("limit", String.valueOf(config.getMaxPerPlayer())));
                return false;
            }
        }
        return true;
    }

    public boolean canManage(CommandSender sender, FakePlayerInstance bot) {
        if (sender.hasPermission("fastfakeplayer.manage.others") || sender.hasPermission("fastfakeplayer.admin")) {
            return true;
        }
        if (!(sender instanceof Player player)) {
            return true;
        }
        return player.getUniqueId().equals(bot.getOwnerUuid());
    }

    public FakePlayerInstance spawnBot(
        CommandSender creator,
        String rawName,
        String requestedSkin,
        Location location
    ) {
        String fullName = buildFullBotName(rawName);
        if (!isValidRawName(rawName, fullName)) {
            messages.send(creator, "error.invalid-name", Map.of("name", fullName));
            return null;
        }
        if (isNameConflict(fullName)) {
            messages.send(creator, "error.name-conflict", Map.of("name", fullName));
            return null;
        }
        if (!canSpawnMore(creator)) {
            return null;
        }

        UUID botUuid = UUID.nameUUIDFromBytes(("FFP:" + fullName.toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8));
        UUID ownerUuid = creator instanceof Player p ? p.getUniqueId() : null;
        String ownerName = creator instanceof Player p ? p.getName() : "Console";
        int lifespan = (creator.hasPermission("fastfakeplayer.bypass.limit") || creator.hasPermission("fastfakeplayer.admin"))
            ? 0
            : config.getMaxLifespanMinutes();

        String skinName = (requestedSkin != null && !requestedSkin.isBlank())
            ? requestedSkin.trim()
            : (!config.getDefaultSkin().isBlank() ? config.getDefaultSkin() : rawName.trim());

        BotSkin initialSkin = skinService.getCachedSkin(skinName).orElse(BotSkin.EMPTY);
        BotSettings settings = config.createDefaultBotSettings();

        FakePlayerInstance instance = createRuntimeBot(
            botUuid,
            fullName,
            location,
            ownerUuid,
            ownerName,
            settings,
            initialSkin,
            System.currentTimeMillis(),
            lifespan
        );
        if (instance == null) {
            messages.send(creator, "error.spawn-failed", Map.of("name", fullName, "reason", "NMS spawn exception"));
            return null;
        }

        messages.send(creator, "info.spawned", Map.of(
            "name", instance.getName(),
            "world", location.getWorld().getName(),
            "x", String.format(Locale.ROOT, "%.1f", location.getX()),
            "y", String.format(Locale.ROOT, "%.1f", location.getY()),
            "z", String.format(Locale.ROOT, "%.1f", location.getZ())
        ));

        if (!initialSkin.isValid() && config.isEnableSkinFetch() && !skinName.isBlank()) {
            applySkinAsync(instance, skinName, null);
        }
        return instance;
    }

    public FakePlayerInstance spawnFromProfile(BotProfileData data) {
        if (data == null || data.getName() == null) {
            return null;
        }
        if (isNameConflict(data.getName())) {
            plugin.getLogger().warning("Skip restoring fake player " + data.getName() + " due to name conflict.");
            return null;
        }
        World world = Bukkit.getWorld(data.getWorldName());
        if (world == null) {
            plugin.getLogger().warning("Skip restoring fake player " + data.getName() + ": world not found (" + data.getWorldName() + ").");
            return null;
        }
        Location loc = new Location(world, data.getX(), data.getY(), data.getZ(), data.getYaw(), data.getPitch());
        FakePlayerInstance instance = createRuntimeBot(
            data.getUuid(),
            data.getName(),
            loc,
            data.getOwnerUuid(),
            data.getOwnerName(),
            data.getSettings(),
            data.getSkin(),
            System.currentTimeMillis(),
            data.getLifespanMinutes()
        );
        if (instance == null) {
            return null;
        }

        instance.applySavedProfileExtras(data);
        for (BotProfileData.SavedActionEntry savedAction : data.getActiveActions()) {
            Optional<BotActionType> type = BotActionType.fromId(savedAction.type());
            Optional<BotActionMode> mode = BotActionMode.fromId(savedAction.mode());
            if (type.isPresent() && mode.isPresent() && mode.get() != BotActionMode.ONCE) {
                actionEngine.setAction(instance, type.get(), mode.get(), savedAction.intervalTicks());
            }
        }
        if (instance.isPatrolling()) {
            navigationService.startPatrol(instance);
        }
        return instance;
    }

    private FakePlayerInstance createRuntimeBot(
        UUID botUuid,
        String fullName,
        Location location,
        UUID ownerUuid,
        String ownerName,
        BotSettings settings,
        BotSkin skin,
        long createdAtMillis,
        int lifespanMinutes
    ) {
        try {
            NmsBotBridge bridge = nmsAdapter.spawnFakePlayer(botUuid, fullName, location, skin);
            FakePlayerInstance instance = new FakePlayerInstance(
                bridge,
                ownerUuid,
                ownerName,
                settings,
                skin,
                createdAtMillis,
                lifespanMinutes
            );
            botsByKey.put(instance.getKey(), instance);
            botsByUuid.put(instance.getUniqueId(), instance);

            instance.applySettingsToEntity();
            tabDisplayService.applyTabStyle(instance);
            loginCompat.bypassLogin(instance.getBukkitPlayer());

            Bukkit.getPluginManager().callEvent(new FakePlayerSpawnEvent(instance));
            return instance;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Failed to spawn fake player " + fullName, t);
            return null;
        }
    }

    public void removeBot(FakePlayerInstance bot, String reason, boolean saveBeforeRemove) {
        if (bot == null) {
            return;
        }
        if (saveBeforeRemove) {
            saveBotSync(bot);
        }
        cleanupBotServices(bot);
        botsByKey.remove(bot.getKey());
        botsByUuid.remove(bot.getUniqueId());

        try {
            bot.getBridge().disconnect(reason);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Error disconnecting fake player " + bot.getName(), t);
        }
        Bukkit.getPluginManager().callEvent(new FakePlayerRemoveEvent(bot, reason));
    }

    private void cleanupDetachedBot(FakePlayerInstance bot, String reason) {
        cleanupBotServices(bot);
        botsByKey.remove(bot.getKey());
        botsByUuid.remove(bot.getUniqueId());
        Bukkit.getPluginManager().callEvent(new FakePlayerRemoveEvent(bot, reason));
    }

    private void cleanupBotServices(FakePlayerInstance bot) {
        actionEngine.stopAll(bot);
        navigationService.removeBot(bot.getUniqueId());
        restockService.removeBot(bot.getUniqueId());
        autoEatService.removeBot(bot.getUniqueId());
        autoFishService.removeBot(bot.getUniqueId());
        guiManager.closeAllForBot(bot.getUniqueId());
        tabDisplayService.removeFromTeam(bot.getName());
    }

    public int removeAllAccessible(CommandSender sender) {
        List<FakePlayerInstance> targets = new ArrayList<>();
        for (FakePlayerInstance bot : botsByKey.values()) {
            if (canManage(sender, bot)) {
                targets.add(bot);
            }
        }
        for (FakePlayerInstance bot : targets) {
            removeBot(bot, "Removed by " + sender.getName(), bot.getSettings().isResident());
        }
        return targets.size();
    }

    public void handleOwnerQuit(UUID ownerUuid) {
        List<FakePlayerInstance> toRemove = new ArrayList<>();
        for (FakePlayerInstance bot : botsByKey.values()) {
            if (ownerUuid.equals(bot.getOwnerUuid()) && !bot.getSettings().isKeepOnline()) {
                toRemove.add(bot);
            }
        }
        for (FakePlayerInstance bot : toRemove) {
            removeBot(bot, "Owner logged out", bot.getSettings().isResident());
        }
    }

    public void restoreResidentBots() {
        if (!config.isRestoreResidentOnStartup()) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            try {
                List<BotProfileData> residents = storage.loadResidents();
                int restored = 0;
                for (BotProfileData profile : residents) {
                    if (spawnFromProfile(profile) != null) {
                        restored++;
                    }
                }
                if (restored > 0) {
                    plugin.getLogger().info("Restored " + restored + " resident fake player(s) from " + storage.getBackendName() + " storage.");
                }
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to restore resident fake players", e);
            }
        }, config.getRestoreDelayTicks());
    }

    public void saveBotSync(FakePlayerInstance bot) {
        try {
            BotProfileData snapshot = bot.toProfileData();
            storage.save(snapshot);
            savedBotNamesCache.add(snapshot.getName());
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Failed to save fake player " + bot.getName(), e);
        }
    }

    public void saveBotAsync(FakePlayerInstance bot) {
        BotProfileData snapshot = bot.toProfileData();
        savedBotNamesCache.add(snapshot.getName());
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                storage.save(snapshot);
            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "Failed to async save fake player " + snapshot.getName(), e);
            }
        });
    }

    public int saveAllOnlineBotsAsync() {
        List<BotProfileData> snapshots = new ArrayList<>();
        for (FakePlayerInstance bot : botsByKey.values()) {
            if (bot.isOnline()) {
                BotProfileData snapshot = bot.toProfileData();
                snapshots.add(snapshot);
                savedBotNamesCache.add(snapshot.getName());
            }
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            for (BotProfileData data : snapshots) {
                try {
                    storage.save(data);
                } catch (Exception e) {
                    plugin.getLogger().log(Level.WARNING, "Failed to save fake player " + data.getName(), e);
                }
            }
        });
        return snapshots.size();
    }

    private void autoSaveOnlineBots() {
        List<BotProfileData> snapshots = new ArrayList<>();
        for (FakePlayerInstance bot : botsByKey.values()) {
            if (bot.isOnline() && bot.getSettings().isResident()) {
                snapshots.add(bot.toProfileData());
            }
        }
        if (snapshots.isEmpty()) {
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            for (BotProfileData data : snapshots) {
                try {
                    storage.save(data);
                } catch (Exception e) {
                    plugin.getLogger().log(Level.WARNING, "Auto-save failed for " + data.getName(), e);
                }
            }
        });
    }

    public Optional<BotProfileData> loadSavedProfile(String keyOrName) {
        try {
            Optional<BotProfileData> direct = storage.load(keyOrName);
            if (direct.isPresent()) {
                return direct;
            }
            String prefixed = buildFullBotName(keyOrName);
            return storage.load(prefixed);
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Failed to load saved profile: " + keyOrName, e);
            return Optional.empty();
        }
    }

    public List<String> listSavedBotNames() {
        return savedBotNamesCache.stream().sorted().toList();
    }

    public void applySkinAsync(FakePlayerInstance bot, String skinName, CommandSender notifyTarget) {
        if (notifyTarget != null) {
            messages.send(notifyTarget, "info.skin-fetching", Map.of("skin", skinName));
        }
        skinService.fetchSkinAsync(skinName).thenAccept(optionalSkin ->
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!bot.isOnline()) {
                    return;
                }
                if (optionalSkin.isPresent()) {
                    bot.setSkin(optionalSkin.get());
                    tabDisplayService.applyTabStyle(bot);
                    if (notifyTarget != null) {
                        messages.send(notifyTarget, "info.skin-applied", Map.of(
                            "name", bot.getName(),
                            "skin", skinName
                        ));
                    }
                } else if (notifyTarget != null) {
                    messages.send(notifyTarget, "info.skin-failed", Map.of("skin", skinName));
                }
            })
        );
    }

    public void setAction(FakePlayerInstance bot, BotActionType type, BotActionMode mode, int intervalTicks) {
        actionEngine.setAction(bot, type, mode, intervalTicks);
    }

    public void stopAction(FakePlayerInstance bot, BotActionType type) {
        actionEngine.stopAction(bot, type);
    }

    public void setMoveDirection(FakePlayerInstance bot, BotMoveDirection direction) {
        bot.setMoveDirection(direction);
    }

    public int navigateTo(FakePlayerInstance bot, Location target) {
        return navigationService.navigateTo(bot, target, 1.0, NavigationService.NavKind.GOTO, null, null);
    }

    public void stopNavigation(FakePlayerInstance bot, boolean stopPatrol) {
        navigationService.stopNavigation(bot, stopPatrol);
    }

    public boolean startPatrol(FakePlayerInstance bot) {
        return navigationService.startPatrol(bot);
    }

    public void stopPatrol(FakePlayerInstance bot) {
        navigationService.stopPatrol(bot);
    }

    public int triggerManualRestock(FakePlayerInstance bot) {
        return restockService.triggerManualRestock(bot);
    }

    public void refreshTabDisplayAll() {
        tabDisplayService.refreshTeamStyle();
        for (FakePlayerInstance bot : botsByKey.values()) {
            tabDisplayService.applyTabStyle(bot);
        }
    }

    public boolean isFakePlayer(UUID uuid) {
        return uuid != null && botsByUuid.containsKey(uuid);
    }

    public FakePlayerInstance getBotByUuid(UUID uuid) {
        return uuid == null ? null : botsByUuid.get(uuid);
    }

    public FakePlayerInstance getBotByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        FakePlayerInstance direct = botsByKey.get(name.trim().toLowerCase(Locale.ROOT));
        if (direct != null) {
            return direct;
        }
        String withAffix = buildFullBotName(name).toLowerCase(Locale.ROOT);
        return botsByKey.get(withAffix);
    }

    public Collection<FakePlayerInstance> getAllBots() {
        return Collections.unmodifiableCollection(botsByKey.values());
    }

    public List<String> getOnlineBotNames() {
        return botsByKey.values().stream().map(FakePlayerInstance::getName).sorted().toList();
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        if (autoSaveTask != null) {
            autoSaveTask.cancel();
            autoSaveTask = null;
        }
        guiManager.closeAll();

        List<FakePlayerInstance> remaining = new ArrayList<>(botsByKey.values());
        for (FakePlayerInstance bot : remaining) {
            boolean shouldSave = bot.getSettings().isResident();
            removeBot(bot, "Server shutting down", shouldSave);
        }
        tabDisplayService.cleanupTeam();
    }
}
