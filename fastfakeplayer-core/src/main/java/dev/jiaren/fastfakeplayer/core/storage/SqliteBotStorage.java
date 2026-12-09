package dev.jiaren.fastfakeplayer.core.storage;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.jiaren.fastfakeplayer.api.BotCombatMode;
import dev.jiaren.fastfakeplayer.api.BotProfileData;
import dev.jiaren.fastfakeplayer.api.BotSettings;
import dev.jiaren.fastfakeplayer.api.BotSkin;
import dev.jiaren.fastfakeplayer.api.BoundContainer;

import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class SqliteBotStorage implements BotStorage {
    private static final Type ACTIONS_TYPE = new TypeToken<List<BotProfileData.SavedActionEntry>>() { }.getType();
    private static final Type RESTOCK_TYPE = new TypeToken<Map<String, Integer>>() { }.getType();
    private static final Type PATROL_TYPE = new TypeToken<List<BotProfileData.SavedWaypoint>>() { }.getType();
    private static final Type BOUND_CONTAINERS_TYPE = new TypeToken<List<BoundContainer>>() { }.getType();
    private static final Type STRING_SET_TYPE = new TypeToken<Set<String>>() { }.getType();

    private final Path dbPath;
    private final Gson gson = new Gson();
    private Connection connection;
    private volatile boolean closed;

    public SqliteBotStorage(Path dbPath) {
        this.dbPath = dbPath;
    }

    @Override
    public String getBackendName() {
        return "sqlite";
    }

    @Override
    public synchronized void init() throws Exception {
        Path parent = dbPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Class.forName("org.sqlite.JDBC");
        this.closed = false;
        this.connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath.toAbsolutePath());
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA busy_timeout=5000;");
            st.execute("PRAGMA journal_mode=WAL;");
            st.execute("PRAGMA synchronous=NORMAL;");
            st.execute("""
                CREATE TABLE IF NOT EXISTS ffp_bots (
                    bot_key TEXT PRIMARY KEY,
                    bot_uuid TEXT NOT NULL,
                    bot_name TEXT NOT NULL,
                    owner_uuid TEXT,
                    owner_name TEXT,
                    world_name TEXT NOT NULL,
                    x REAL NOT NULL,
                    y REAL NOT NULL,
                    z REAL NOT NULL,
                    yaw REAL NOT NULL,
                    pitch REAL NOT NULL,
                    held_slot INTEGER NOT NULL,
                    skin_name TEXT,
                    skin_value TEXT,
                    skin_signature TEXT,
                    skin_fetched_at INTEGER NOT NULL,
                    resident INTEGER NOT NULL,
                    keep_online INTEGER NOT NULL,
                    auto_replenish INTEGER NOT NULL,
                    container_restock INTEGER NOT NULL DEFAULT 1,
                    auto_eat INTEGER NOT NULL DEFAULT 1,
                    fish_auto_store INTEGER NOT NULL DEFAULT 1,
                    pickup_items INTEGER NOT NULL,
                    invulnerable INTEGER NOT NULL,
                    collidable INTEGER NOT NULL,
                    skip_sleep INTEGER NOT NULL,
                    tool_guard INTEGER NOT NULL DEFAULT 1,
                    tool_guard_threshold INTEGER NOT NULL DEFAULT 15,
                    auto_tool INTEGER NOT NULL DEFAULT 1,
                    auto_store INTEGER NOT NULL DEFAULT 1,
                    combat_mode TEXT NOT NULL DEFAULT 'none',
                    protect_villagers INTEGER NOT NULL DEFAULT 1,
                    protect_iron_golem INTEGER NOT NULL DEFAULT 1,
                    protect_tamed INTEGER NOT NULL DEFAULT 1,
                    protect_named_mobs INTEGER NOT NULL DEFAULT 1,
                    inventory_b64 TEXT,
                    armor_b64 TEXT,
                    offhand_b64 TEXT,
                    lifespan_minutes INTEGER NOT NULL,
                    created_at INTEGER NOT NULL,
                    saved_at INTEGER NOT NULL,
                    actions_json TEXT,
                    restock_json TEXT,
                    patrol_json TEXT,
                    patrolling INTEGER NOT NULL DEFAULT 0,
                    bound_containers_json TEXT,
                    combat_whitelist_json TEXT,
                    combat_blacklist_json TEXT
                );
                """);
            migrateColumnsIfNeeded(st);
            st.execute("CREATE INDEX IF NOT EXISTS idx_ffp_bots_resident ON ffp_bots(resident);");
        }
    }

    private void migrateColumnsIfNeeded(Statement st) throws SQLException {
        Set<String> existing = new HashSet<>();
        try (ResultSet rs = st.executeQuery("PRAGMA table_info(ffp_bots);")) {
            while (rs.next()) {
                existing.add(rs.getString("name").toLowerCase(Locale.ROOT));
            }
        }
        addColumnIfMissing(st, existing, "container_restock", "INTEGER NOT NULL DEFAULT 1");
        addColumnIfMissing(st, existing, "auto_eat", "INTEGER NOT NULL DEFAULT 1");
        addColumnIfMissing(st, existing, "fish_auto_store", "INTEGER NOT NULL DEFAULT 1");
        addColumnIfMissing(st, existing, "restock_json", "TEXT");
        addColumnIfMissing(st, existing, "patrol_json", "TEXT");
        addColumnIfMissing(st, existing, "patrolling", "INTEGER NOT NULL DEFAULT 0");
        // beta1.2 migrations
        addColumnIfMissing(st, existing, "tool_guard", "INTEGER NOT NULL DEFAULT 1");
        addColumnIfMissing(st, existing, "tool_guard_threshold", "INTEGER NOT NULL DEFAULT 15");
        addColumnIfMissing(st, existing, "auto_tool", "INTEGER NOT NULL DEFAULT 1");
        addColumnIfMissing(st, existing, "auto_store", "INTEGER NOT NULL DEFAULT 1");
        addColumnIfMissing(st, existing, "combat_mode", "TEXT NOT NULL DEFAULT 'none'");
        addColumnIfMissing(st, existing, "protect_villagers", "INTEGER NOT NULL DEFAULT 1");
        addColumnIfMissing(st, existing, "protect_iron_golem", "INTEGER NOT NULL DEFAULT 1");
        addColumnIfMissing(st, existing, "protect_tamed", "INTEGER NOT NULL DEFAULT 1");
        addColumnIfMissing(st, existing, "protect_named_mobs", "INTEGER NOT NULL DEFAULT 1");
        addColumnIfMissing(st, existing, "bound_containers_json", "TEXT");
        addColumnIfMissing(st, existing, "combat_whitelist_json", "TEXT");
        addColumnIfMissing(st, existing, "combat_blacklist_json", "TEXT");
    }

    private void addColumnIfMissing(Statement st, Set<String> existing, String column, String definition) throws SQLException {
        if (!existing.contains(column)) {
            st.execute("ALTER TABLE ffp_bots ADD COLUMN " + column + " " + definition + ";");
        }
    }

    private void ensureConnected() throws SQLException {
        if (closed) {
            throw new SQLException("SQLite storage has already been closed");
        }
        if (connection == null || connection.isClosed()) {
            this.connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath.toAbsolutePath());
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA busy_timeout=5000;");
            }
        }
    }

    @Override
    public synchronized void save(BotProfileData data) throws Exception {
        ensureConnected();
        String sql = """
            INSERT INTO ffp_bots (
                bot_key, bot_uuid, bot_name, owner_uuid, owner_name,
                world_name, x, y, z, yaw, pitch, held_slot,
                skin_name, skin_value, skin_signature, skin_fetched_at,
                resident, keep_online, auto_replenish, container_restock, auto_eat, fish_auto_store,
                pickup_items, invulnerable, collidable, skip_sleep,
                tool_guard, tool_guard_threshold, auto_tool, auto_store,
                combat_mode, protect_villagers, protect_iron_golem, protect_tamed, protect_named_mobs,
                inventory_b64, armor_b64, offhand_b64,
                lifespan_minutes, created_at, saved_at,
                actions_json, restock_json, patrol_json, patrolling,
                bound_containers_json, combat_whitelist_json, combat_blacklist_json
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(bot_key) DO UPDATE SET
                bot_uuid=excluded.bot_uuid,
                bot_name=excluded.bot_name,
                owner_uuid=excluded.owner_uuid,
                owner_name=excluded.owner_name,
                world_name=excluded.world_name,
                x=excluded.x,
                y=excluded.y,
                z=excluded.z,
                yaw=excluded.yaw,
                pitch=excluded.pitch,
                held_slot=excluded.held_slot,
                skin_name=excluded.skin_name,
                skin_value=excluded.skin_value,
                skin_signature=excluded.skin_signature,
                skin_fetched_at=excluded.skin_fetched_at,
                resident=excluded.resident,
                keep_online=excluded.keep_online,
                auto_replenish=excluded.auto_replenish,
                container_restock=excluded.container_restock,
                auto_eat=excluded.auto_eat,
                fish_auto_store=excluded.fish_auto_store,
                pickup_items=excluded.pickup_items,
                invulnerable=excluded.invulnerable,
                collidable=excluded.collidable,
                skip_sleep=excluded.skip_sleep,
                tool_guard=excluded.tool_guard,
                tool_guard_threshold=excluded.tool_guard_threshold,
                auto_tool=excluded.auto_tool,
                auto_store=excluded.auto_store,
                combat_mode=excluded.combat_mode,
                protect_villagers=excluded.protect_villagers,
                protect_iron_golem=excluded.protect_iron_golem,
                protect_tamed=excluded.protect_tamed,
                protect_named_mobs=excluded.protect_named_mobs,
                inventory_b64=excluded.inventory_b64,
                armor_b64=excluded.armor_b64,
                offhand_b64=excluded.offhand_b64,
                lifespan_minutes=excluded.lifespan_minutes,
                created_at=excluded.created_at,
                saved_at=excluded.saved_at,
                actions_json=excluded.actions_json,
                restock_json=excluded.restock_json,
                patrol_json=excluded.patrol_json,
                patrolling=excluded.patrolling,
                bound_containers_json=excluded.bound_containers_json,
                combat_whitelist_json=excluded.combat_whitelist_json,
                combat_blacklist_json=excluded.combat_blacklist_json
            """;

        BotSkin skin = data.getSkin();
        BotSettings settings = data.getSettings();
        String normalizedKey = normalizeKey(data.getKey() != null ? data.getKey() : data.getName());

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            int i = 1;
            ps.setString(i++, normalizedKey);
            ps.setString(i++, data.getUuid().toString());
            ps.setString(i++, data.getName());
            ps.setString(i++, data.getOwnerUuid() == null ? null : data.getOwnerUuid().toString());
            ps.setString(i++, data.getOwnerName());
            ps.setString(i++, data.getWorldName());
            ps.setDouble(i++, data.getX());
            ps.setDouble(i++, data.getY());
            ps.setDouble(i++, data.getZ());
            ps.setFloat(i++, data.getYaw());
            ps.setFloat(i++, data.getPitch());
            ps.setInt(i++, data.getHeldSlot());
            ps.setString(i++, skin.sourceName());
            ps.setString(i++, skin.textureValue());
            ps.setString(i++, skin.textureSignature());
            ps.setLong(i++, skin.fetchedAtMillis());
            ps.setInt(i++, settings.isResident() ? 1 : 0);
            ps.setInt(i++, settings.isKeepOnline() ? 1 : 0);
            ps.setInt(i++, settings.isAutoReplenish() ? 1 : 0);
            ps.setInt(i++, settings.isContainerRestock() ? 1 : 0);
            ps.setInt(i++, settings.isAutoEat() ? 1 : 0);
            ps.setInt(i++, settings.isFishAutoStore() ? 1 : 0);
            ps.setInt(i++, settings.isPickupItems() ? 1 : 0);
            ps.setInt(i++, settings.isInvulnerable() ? 1 : 0);
            ps.setInt(i++, settings.isCollidable() ? 1 : 0);
            ps.setInt(i++, settings.isSkipSleep() ? 1 : 0);
            ps.setInt(i++, settings.isToolGuard() ? 1 : 0);
            ps.setInt(i++, settings.getToolGuardThreshold());
            ps.setInt(i++, settings.isAutoTool() ? 1 : 0);
            ps.setInt(i++, settings.isAutoStore() ? 1 : 0);
            ps.setString(i++, settings.getCombatMode().getId());
            ps.setInt(i++, settings.isProtectVillagers() ? 1 : 0);
            ps.setInt(i++, settings.isProtectIronGolem() ? 1 : 0);
            ps.setInt(i++, settings.isProtectTamed() ? 1 : 0);
            ps.setInt(i++, settings.isProtectNamedMobs() ? 1 : 0);
            ps.setString(i++, data.getInventoryBase64());
            ps.setString(i++, data.getArmorBase64());
            ps.setString(i++, data.getOffhandBase64());
            ps.setInt(i++, data.getLifespanMinutes());
            ps.setLong(i++, data.getCreatedAtMillis());
            ps.setLong(i++, data.getSavedAtMillis());
            ps.setString(i++, gson.toJson(data.getActiveActions()));
            ps.setString(i++, gson.toJson(data.getRestockTargets()));
            ps.setString(i++, gson.toJson(data.getPatrolWaypoints()));
            ps.setInt(i++, data.isPatrolling() ? 1 : 0);
            ps.setString(i++, gson.toJson(data.getBoundContainers()));
            ps.setString(i++, gson.toJson(data.getCombatWhitelist()));
            ps.setString(i, gson.toJson(data.getCombatBlacklist()));
            ps.executeUpdate();
        }
    }

    @Override
    public synchronized Optional<BotProfileData> load(String key) throws Exception {
        ensureConnected();
        String sql = "SELECT * FROM ffp_bots WHERE bot_key = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, normalizeKey(key));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public synchronized List<BotProfileData> loadAll() throws Exception {
        ensureConnected();
        List<BotProfileData> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("SELECT * FROM ffp_bots ORDER BY bot_name ASC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapRow(rs));
            }
        }
        return list;
    }

    @Override
    public synchronized List<BotProfileData> loadResidents() throws Exception {
        ensureConnected();
        List<BotProfileData> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("SELECT * FROM ffp_bots WHERE resident = 1 ORDER BY bot_name ASC");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapRow(rs));
            }
        }
        return list;
    }

    @Override
    public synchronized boolean delete(String key) throws Exception {
        ensureConnected();
        try (PreparedStatement ps = connection.prepareStatement("DELETE FROM ffp_bots WHERE bot_key = ?")) {
            ps.setString(1, normalizeKey(key));
            return ps.executeUpdate() > 0;
        }
    }

    @Override
    public synchronized void close() {
        this.closed = true;
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ignored) {
            }
            connection = null;
        }
    }

    private BotProfileData mapRow(ResultSet rs) throws SQLException {
        BotProfileData data = new BotProfileData();
        data.setKey(rs.getString("bot_key"));
        data.setUuid(UUID.fromString(rs.getString("bot_uuid")));
        data.setName(rs.getString("bot_name"));
        String ownerUuidStr = rs.getString("owner_uuid");
        if (ownerUuidStr != null && !ownerUuidStr.isBlank()) {
            data.setOwnerUuid(UUID.fromString(ownerUuidStr));
        }
        data.setOwnerName(rs.getString("owner_name"));
        data.setWorldName(rs.getString("world_name"));
        data.setX(rs.getDouble("x"));
        data.setY(rs.getDouble("y"));
        data.setZ(rs.getDouble("z"));
        data.setYaw(rs.getFloat("yaw"));
        data.setPitch(rs.getFloat("pitch"));
        data.setHeldSlot(rs.getInt("held_slot"));

        data.setSkin(new BotSkin(
            nullToEmpty(rs.getString("skin_name")),
            nullToEmpty(rs.getString("skin_value")),
            nullToEmpty(rs.getString("skin_signature")),
            rs.getLong("skin_fetched_at")
        ));

        BotCombatMode combatMode = BotCombatMode.fromId(rs.getString("combat_mode")).orElse(BotCombatMode.NONE);
        data.setSettings(new BotSettings(
            rs.getInt("resident") == 1,
            rs.getInt("keep_online") == 1,
            rs.getInt("auto_replenish") == 1,
            rs.getInt("container_restock") == 1,
            rs.getInt("auto_eat") == 1,
            rs.getInt("fish_auto_store") == 1,
            rs.getInt("pickup_items") == 1,
            rs.getInt("invulnerable") == 1,
            rs.getInt("collidable") == 1,
            rs.getInt("skip_sleep") == 1,
            rs.getInt("tool_guard") == 1,
            rs.getInt("tool_guard_threshold"),
            rs.getInt("auto_tool") == 1,
            rs.getInt("auto_store") == 1,
            combatMode,
            rs.getInt("protect_villagers") == 1,
            rs.getInt("protect_iron_golem") == 1,
            rs.getInt("protect_tamed") == 1,
            rs.getInt("protect_named_mobs") == 1
        ));

        data.setInventoryBase64(rs.getString("inventory_b64"));
        data.setArmorBase64(rs.getString("armor_b64"));
        data.setOffhandBase64(rs.getString("offhand_b64"));
        data.setLifespanMinutes(rs.getInt("lifespan_minutes"));
        data.setCreatedAtMillis(rs.getLong("created_at"));
        data.setSavedAtMillis(rs.getLong("saved_at"));

        String actionsJson = rs.getString("actions_json");
        if (actionsJson != null && !actionsJson.isBlank()) {
            List<BotProfileData.SavedActionEntry> parsed = gson.fromJson(actionsJson, ACTIONS_TYPE);
            if (parsed != null) {
                data.setActiveActions(parsed);
            }
        }

        String restockJson = rs.getString("restock_json");
        if (restockJson != null && !restockJson.isBlank()) {
            Map<String, Integer> parsed = gson.fromJson(restockJson, RESTOCK_TYPE);
            if (parsed != null) {
                data.setRestockTargets(new LinkedHashMap<>(parsed));
            }
        }

        String patrolJson = rs.getString("patrol_json");
        if (patrolJson != null && !patrolJson.isBlank()) {
            List<BotProfileData.SavedWaypoint> parsed = gson.fromJson(patrolJson, PATROL_TYPE);
            if (parsed != null) {
                data.setPatrolWaypoints(parsed);
            }
        }
        data.setPatrolling(rs.getInt("patrolling") == 1);

        String boundJson = rs.getString("bound_containers_json");
        if (boundJson != null && !boundJson.isBlank()) {
            List<BoundContainer> parsed = gson.fromJson(boundJson, BOUND_CONTAINERS_TYPE);
            if (parsed != null) {
                data.setBoundContainers(parsed);
            }
        }

        String wlJson = rs.getString("combat_whitelist_json");
        if (wlJson != null && !wlJson.isBlank()) {
            Set<String> parsed = gson.fromJson(wlJson, STRING_SET_TYPE);
            if (parsed != null) {
                data.setCombatWhitelist(new LinkedHashSet<>(parsed));
            }
        }

        String blJson = rs.getString("combat_blacklist_json");
        if (blJson != null && !blJson.isBlank()) {
            Set<String> parsed = gson.fromJson(blJson, STRING_SET_TYPE);
            if (parsed != null) {
                data.setCombatBlacklist(new LinkedHashSet<>(parsed));
            }
        }
        return data;
    }

    private static String normalizeKey(String key) {
        return key.trim().toLowerCase(Locale.ROOT);
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
