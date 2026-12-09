package dev.jiaren.fastfakeplayer.core.config;

import dev.jiaren.fastfakeplayer.api.BotCombatMode;
import dev.jiaren.fastfakeplayer.api.BotSettings;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public final class PluginConfig {
    public enum StorageType {
        SQLITE,
        YAML,
        JSON;

        public static StorageType parse(String raw) {
            if (raw == null) {
                return SQLITE;
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "yaml", "yml" -> YAML;
                case "json" -> JSON;
                default -> SQLITE;
            };
        }
    }

    public enum DeathPolicy {
        REMOVE,
        RESPAWN;

        public static DeathPolicy parse(String raw) {
            if (raw != null && raw.trim().equalsIgnoreCase("RESPAWN")) {
                return RESPAWN;
            }
            return REMOVE;
        }
    }

    private final JavaPlugin plugin;

    private String chatPrefix;
    private String namePrefix;
    private String nameSuffix;
    private String nametagPrefix;
    private String nametagSuffix;

    private StorageType storageType;
    private String sqliteFile;
    private String yamlDirectory;
    private String jsonDirectory;
    private int autoSaveIntervalSeconds;

    private int maxGlobal;
    private int maxPerPlayer;
    private int maxLifespanMinutes;
    private Pattern namePattern;
    private boolean preventDuplicateRealPlayerName;

    private String tabFormat;
    private boolean enableSkinFetch;
    private String defaultSkin;
    private int skinFetchTimeoutMs;
    private int skinCacheTtlMinutes;

    private BotSettings defaultBotSettings;
    private boolean restoreResidentOnStartup;
    private int restoreDelayTicks;
    private boolean preventPhantomTarget;
    private boolean rightClickOpenInventory;
    private boolean rightClickRequireSneak;
    private DeathPolicy deathPolicy;
    private double interactionReach;

    private boolean restockEnabled;
    private boolean restockWalkToContainer;
    private int restockSearchRadius;
    private boolean restockRespectProtectionPlugins;
    private boolean restockBindOnlyMode;
    private int restockMaxBoundContainers;
    private int restockBoundMaxDistance;
    private int autoStoreFreeSlots;
    private int autoStoreSearchRadius;
    private int restockCheckIntervalTicks;
    private double restockTriggerRatio;
    private int restockDefaultTargetAmount;

    private int navMaxAstarNodes;
    private int navMaxSearchDistance;
    private int navStuckTimeoutTicks;
    private int navPatrolWaitTicks;
    private boolean navAllowDiagonal;

    private int autoEatFoodThreshold;
    private boolean autoEatToHeal;
    private int autoEatCheckIntervalTicks;

    private int autoFishRecastDelayTicks;
    private int autoFishBiteTimeoutTicks;
    private int autoFishStoreFreeSlots;
    private int autoFishStoreSearchRadius;

    private double combatSearchRadius;
    private int combatScanIntervalTicks;

    private double followStartDistance;
    private double followStopDistance;
    private int followCheckIntervalTicks;

    private boolean loginPluginAutoBypass;
    private boolean debug;

    public PluginConfig(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration cfg = plugin.getConfig();

        this.chatPrefix = cfg.getString("prefixes.chat", "<gradient:#00d2ff:#3a7bd5><bold>[FFP]</bold></gradient> ");
        this.namePrefix = cfg.getString(
            "prefixes.bot-name-prefix",
            cfg.getString("appearance.name-prefix", "bot_")
        );
        this.nameSuffix = cfg.getString(
            "prefixes.bot-name-suffix",
            cfg.getString("appearance.name-suffix", "")
        );
        this.nametagPrefix = cfg.getString("prefixes.nametag-prefix", "<gray>[假人] </gray>");
        this.nametagSuffix = cfg.getString("prefixes.nametag-suffix", "");

        this.storageType = StorageType.parse(cfg.getString("storage.type", "sqlite"));
        this.sqliteFile = cfg.getString("storage.sqlite.file", "data/bots.db");
        this.yamlDirectory = cfg.getString("storage.yaml.directory", "data/bots-yaml");
        this.jsonDirectory = cfg.getString("storage.json.directory", "data/bots-json");
        this.autoSaveIntervalSeconds = Math.max(0, cfg.getInt("storage.auto-save-interval-seconds", 300));

        this.maxGlobal = Math.max(1, cfg.getInt("limits.max-global", 20));
        this.maxPerPlayer = Math.max(1, cfg.getInt("limits.max-per-player", 3));
        this.maxLifespanMinutes = Math.max(0, cfg.getInt("limits.max-lifespan-minutes", 0));
        String regex = cfg.getString("limits.name-regex", "^[a-zA-Z0-9_]{1,14}$");
        try {
            this.namePattern = Pattern.compile(regex);
        } catch (PatternSyntaxException e) {
            plugin.getLogger().warning("Invalid limits.name-regex '" + regex + "', falling back to default ^[a-zA-Z0-9_]{1,14}$");
            this.namePattern = Pattern.compile("^[a-zA-Z0-9_]{1,14}$");
        }
        this.preventDuplicateRealPlayerName = cfg.getBoolean("limits.prevent-duplicate-real-player-name", true);

        this.tabFormat = cfg.getString("appearance.tab-format", "<gray>[假人]</gray> <aqua><name></aqua>");
        this.enableSkinFetch = cfg.getBoolean("appearance.enable-skin-fetch", true);
        this.defaultSkin = cfg.getString("appearance.default-skin", "");
        this.skinFetchTimeoutMs = Math.max(1000, cfg.getInt("appearance.skin-fetch-timeout-ms", 4000));
        this.skinCacheTtlMinutes = Math.max(5, cfg.getInt("appearance.skin-cache-ttl-minutes", 720));

        this.defaultBotSettings = new BotSettings(
            cfg.getBoolean("behavior.defaults.resident", false),
            cfg.getBoolean("behavior.defaults.keep-online", true),
            cfg.getBoolean("behavior.defaults.auto-replenish", true),
            cfg.getBoolean("behavior.defaults.container-restock", true),
            cfg.getBoolean("behavior.defaults.auto-eat", true),
            cfg.getBoolean("behavior.defaults.fish-auto-store", true),
            cfg.getBoolean("behavior.defaults.pickup-items", true),
            cfg.getBoolean("behavior.defaults.invulnerable", false),
            cfg.getBoolean("behavior.defaults.collidable", true),
            cfg.getBoolean("behavior.defaults.skip-sleep", true),
            cfg.getBoolean("behavior.defaults.tool-guard", true),
            cfg.getInt("behavior.defaults.tool-guard-threshold", 15),
            cfg.getBoolean("behavior.defaults.auto-tool", true),
            cfg.getBoolean("behavior.defaults.auto-store", true),
            BotCombatMode.fromId(cfg.getString("behavior.defaults.combat-mode", "none")).orElse(BotCombatMode.NONE),
            cfg.getBoolean("behavior.defaults.protect-villagers", true),
            cfg.getBoolean("behavior.defaults.protect-iron-golem", true),
            cfg.getBoolean("behavior.defaults.protect-tamed", true),
            cfg.getBoolean("behavior.defaults.protect-named-mobs", true)
        );
        this.restoreResidentOnStartup = cfg.getBoolean("behavior.restore-resident-on-startup", true);
        this.restoreDelayTicks = Math.max(1, cfg.getInt("behavior.restore-delay-ticks", 40));
        this.preventPhantomTarget = cfg.getBoolean("behavior.prevent-phantom-target", true);
        this.rightClickOpenInventory = cfg.getBoolean("behavior.right-click-open-inventory", true);
        this.rightClickRequireSneak = cfg.getBoolean("behavior.right-click-require-sneak", false);
        this.deathPolicy = DeathPolicy.parse(cfg.getString("behavior.death-policy", "REMOVE"));
        this.interactionReach = Math.max(2.0, Math.min(8.0, cfg.getDouble("behavior.interaction-reach", 4.5)));

        this.restockEnabled = cfg.getBoolean("restock.enabled", true);
        this.restockWalkToContainer = cfg.getBoolean("restock.walk-to-container", true);
        this.restockSearchRadius = Math.max(2, Math.min(32, cfg.getInt("restock.search-radius", 12)));
        this.restockRespectProtectionPlugins = cfg.getBoolean("restock.respect-protection-plugins", true);
        this.restockBindOnlyMode = cfg.getBoolean("restock.bind-only-mode", false);
        this.restockMaxBoundContainers = Math.max(1, Math.min(32, cfg.getInt("restock.max-bound-containers", 8)));
        this.restockBoundMaxDistance = Math.max(4, Math.min(96, cfg.getInt("restock.bound-max-distance", 48)));
        this.autoStoreFreeSlots = Math.max(0, Math.min(18, cfg.getInt("restock.auto-store-free-slots", 2)));
        this.autoStoreSearchRadius = Math.max(2, Math.min(32, cfg.getInt("restock.auto-store-search-radius", 12)));
        this.restockCheckIntervalTicks = Math.max(10, cfg.getInt("restock.check-interval-ticks", 40));
        this.restockTriggerRatio = Math.max(0.0, Math.min(0.95, cfg.getDouble("restock.trigger-ratio", 0.25)));
        this.restockDefaultTargetAmount = Math.max(1, Math.min(2304, cfg.getInt("restock.default-target-amount", 64)));

        this.navMaxAstarNodes = Math.max(100, Math.min(5000, cfg.getInt("navigation.max-astar-nodes", 900)));
        this.navMaxSearchDistance = Math.max(8, Math.min(96, cfg.getInt("navigation.max-search-distance", 48)));
        this.navStuckTimeoutTicks = Math.max(15, cfg.getInt("navigation.stuck-timeout-ticks", 40));
        this.navPatrolWaitTicks = Math.max(0, cfg.getInt("navigation.patrol-wait-ticks", 30));
        this.navAllowDiagonal = cfg.getBoolean("navigation.allow-diagonal", true);

        this.autoEatFoodThreshold = Math.max(1, Math.min(19, cfg.getInt("auto-eat.food-level-threshold", 16)));
        this.autoEatToHeal = cfg.getBoolean("auto-eat.eat-to-heal", true);
        this.autoEatCheckIntervalTicks = Math.max(5, cfg.getInt("auto-eat.check-interval-ticks", 10));

        this.autoFishRecastDelayTicks = Math.max(5, cfg.getInt("auto-fish.recast-delay-ticks", 20));
        this.autoFishBiteTimeoutTicks = Math.max(200, cfg.getInt("auto-fish.bite-timeout-ticks", 1200));
        this.autoFishStoreFreeSlots = Math.max(0, Math.min(10, cfg.getInt("auto-fish.auto-store-free-slots", 1)));
        this.autoFishStoreSearchRadius = Math.max(2, Math.min(32, cfg.getInt("auto-fish.store-search-radius", 12)));

        this.combatSearchRadius = Math.max(2.0, Math.min(8.0, cfg.getDouble("combat.search-radius", 4.5)));
        this.combatScanIntervalTicks = Math.max(1, Math.min(40, cfg.getInt("combat.scan-interval-ticks", 4)));

        this.followStartDistance = Math.max(2.0, Math.min(16.0, cfg.getDouble("follow.start-distance", 3.5)));
        this.followStopDistance = Math.max(1.2, Math.min(followStartDistance - 0.5, cfg.getDouble("follow.stop-distance", 2.2)));
        this.followCheckIntervalTicks = Math.max(4, Math.min(40, cfg.getInt("follow.check-interval-ticks", 10)));

        this.loginPluginAutoBypass = cfg.getBoolean("compat.login-plugin-auto-bypass", true);
        this.debug = cfg.getBoolean("compat.debug", false);
    }

    public String getChatPrefix() {
        return chatPrefix == null ? "" : chatPrefix;
    }

    public String getNamePrefix() {
        return namePrefix == null ? "" : namePrefix;
    }

    public String getNameSuffix() {
        return nameSuffix == null ? "" : nameSuffix;
    }

    public String getNametagPrefix() {
        return nametagPrefix == null ? "" : nametagPrefix;
    }

    public String getNametagSuffix() {
        return nametagSuffix == null ? "" : nametagSuffix;
    }

    public StorageType getStorageType() {
        return storageType;
    }

    public String getSqliteFile() {
        return sqliteFile;
    }

    public String getYamlDirectory() {
        return yamlDirectory;
    }

    public String getJsonDirectory() {
        return jsonDirectory;
    }

    public int getAutoSaveIntervalSeconds() {
        return autoSaveIntervalSeconds;
    }

    public int getMaxGlobal() {
        return maxGlobal;
    }

    public int getMaxPerPlayer() {
        return maxPerPlayer;
    }

    public int getMaxLifespanMinutes() {
        return maxLifespanMinutes;
    }

    public Pattern getNamePattern() {
        return namePattern;
    }

    public boolean isPreventDuplicateRealPlayerName() {
        return preventDuplicateRealPlayerName;
    }

    public String getTabFormat() {
        return tabFormat == null ? "<name>" : tabFormat;
    }

    public boolean isEnableSkinFetch() {
        return enableSkinFetch;
    }

    public String getDefaultSkin() {
        return defaultSkin == null ? "" : defaultSkin;
    }

    public int getSkinFetchTimeoutMs() {
        return skinFetchTimeoutMs;
    }

    public int getSkinCacheTtlMinutes() {
        return skinCacheTtlMinutes;
    }

    public BotSettings createDefaultBotSettings() {
        return defaultBotSettings.copy();
    }

    public boolean isRestoreResidentOnStartup() {
        return restoreResidentOnStartup;
    }

    public int getRestoreDelayTicks() {
        return restoreDelayTicks;
    }

    public boolean isPreventPhantomTarget() {
        return preventPhantomTarget;
    }

    public boolean isRightClickOpenInventory() {
        return rightClickOpenInventory;
    }

    public boolean isRightClickRequireSneak() {
        return rightClickRequireSneak;
    }

    public DeathPolicy getDeathPolicy() {
        return deathPolicy;
    }

    public double getInteractionReach() {
        return interactionReach;
    }

    public boolean isRestockEnabled() {
        return restockEnabled;
    }

    public boolean isRestockWalkToContainer() {
        return restockWalkToContainer;
    }

    public int getRestockSearchRadius() {
        return restockSearchRadius;
    }

    public boolean isRestockRespectProtectionPlugins() {
        return restockRespectProtectionPlugins;
    }

    public boolean isRestockBindOnlyMode() {
        return restockBindOnlyMode;
    }

    public int getRestockMaxBoundContainers() {
        return restockMaxBoundContainers;
    }

    public int getRestockBoundMaxDistance() {
        return restockBoundMaxDistance;
    }

    public int getAutoStoreFreeSlots() {
        return autoStoreFreeSlots;
    }

    public int getAutoStoreSearchRadius() {
        return autoStoreSearchRadius;
    }

    public int getRestockCheckIntervalTicks() {
        return restockCheckIntervalTicks;
    }

    public double getRestockTriggerRatio() {
        return restockTriggerRatio;
    }

    public int getRestockDefaultTargetAmount() {
        return restockDefaultTargetAmount;
    }

    public int getNavMaxAstarNodes() {
        return navMaxAstarNodes;
    }

    public int getNavMaxSearchDistance() {
        return navMaxSearchDistance;
    }

    public int getNavStuckTimeoutTicks() {
        return navStuckTimeoutTicks;
    }

    public int getNavPatrolWaitTicks() {
        return navPatrolWaitTicks;
    }

    public boolean isNavAllowDiagonal() {
        return navAllowDiagonal;
    }

    public int getAutoEatFoodThreshold() {
        return autoEatFoodThreshold;
    }

    public boolean isAutoEatToHeal() {
        return autoEatToHeal;
    }

    public int getAutoEatCheckIntervalTicks() {
        return autoEatCheckIntervalTicks;
    }

    public int getAutoFishRecastDelayTicks() {
        return autoFishRecastDelayTicks;
    }

    public int getAutoFishBiteTimeoutTicks() {
        return autoFishBiteTimeoutTicks;
    }

    public int getAutoFishStoreFreeSlots() {
        return autoFishStoreFreeSlots;
    }

    public int getAutoFishStoreSearchRadius() {
        return autoFishStoreSearchRadius;
    }

    public double getCombatSearchRadius() {
        return combatSearchRadius;
    }

    public int getCombatScanIntervalTicks() {
        return combatScanIntervalTicks;
    }

    public double getFollowStartDistance() {
        return followStartDistance;
    }

    public double getFollowStopDistance() {
        return followStopDistance;
    }

    public int getFollowCheckIntervalTicks() {
        return followCheckIntervalTicks;
    }

    public boolean isLoginPluginAutoBypass() {
        return loginPluginAutoBypass;
    }

    public boolean isDebug() {
        return debug;
    }
}
