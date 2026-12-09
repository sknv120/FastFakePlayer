package dev.jiaren.fastfakeplayer.core.storage;

import dev.jiaren.fastfakeplayer.api.BotCombatMode;
import dev.jiaren.fastfakeplayer.api.BotProfileData;
import dev.jiaren.fastfakeplayer.api.BotSettings;
import dev.jiaren.fastfakeplayer.api.BotSkin;
import dev.jiaren.fastfakeplayer.api.BoundContainer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

public final class YamlBotStorage implements BotStorage {
    private final Path directory;
    private final Logger logger;

    public YamlBotStorage(Path directory, Logger logger) {
        this.directory = directory;
        this.logger = logger;
    }

    @Override
    public String getBackendName() {
        return "yaml";
    }

    @Override
    public synchronized void init() throws Exception {
        Files.createDirectories(directory);
    }

    @Override
    public synchronized void save(BotProfileData data) throws Exception {
        Files.createDirectories(directory);
        String key = sanitizeKey(data.getKey() != null ? data.getKey() : data.getName());
        YamlConfiguration yml = new YamlConfiguration();

        yml.set("key", key);
        yml.set("uuid", data.getUuid().toString());
        yml.set("name", data.getName());
        yml.set("owner.uuid", data.getOwnerUuid() == null ? null : data.getOwnerUuid().toString());
        yml.set("owner.name", data.getOwnerName());

        yml.set("location.world", data.getWorldName());
        yml.set("location.x", data.getX());
        yml.set("location.y", data.getY());
        yml.set("location.z", data.getZ());
        yml.set("location.yaw", data.getYaw());
        yml.set("location.pitch", data.getPitch());
        yml.set("held-slot", data.getHeldSlot());

        BotSkin skin = data.getSkin();
        yml.set("skin.source-name", skin.sourceName());
        yml.set("skin.value", skin.textureValue());
        yml.set("skin.signature", skin.textureSignature());
        yml.set("skin.fetched-at", skin.fetchedAtMillis());

        BotSettings s = data.getSettings();
        yml.set("settings.resident", s.isResident());
        yml.set("settings.keep-online", s.isKeepOnline());
        yml.set("settings.auto-replenish", s.isAutoReplenish());
        yml.set("settings.container-restock", s.isContainerRestock());
        yml.set("settings.auto-eat", s.isAutoEat());
        yml.set("settings.fish-auto-store", s.isFishAutoStore());
        yml.set("settings.pickup-items", s.isPickupItems());
        yml.set("settings.invulnerable", s.isInvulnerable());
        yml.set("settings.collidable", s.isCollidable());
        yml.set("settings.skip-sleep", s.isSkipSleep());
        yml.set("settings.tool-guard", s.isToolGuard());
        yml.set("settings.tool-guard-threshold", s.getToolGuardThreshold());
        yml.set("settings.auto-tool", s.isAutoTool());
        yml.set("settings.auto-store", s.isAutoStore());
        yml.set("settings.combat-mode", s.getCombatMode().getId());
        yml.set("settings.protect-villagers", s.isProtectVillagers());
        yml.set("settings.protect-iron-golem", s.isProtectIronGolem());
        yml.set("settings.protect-tamed", s.isProtectTamed());
        yml.set("settings.protect-named-mobs", s.isProtectNamedMobs());

        yml.set("inventory.main", data.getInventoryBase64());
        yml.set("inventory.armor", data.getArmorBase64());
        yml.set("inventory.offhand", data.getOffhandBase64());

        yml.set("meta.lifespan-minutes", data.getLifespanMinutes());
        yml.set("meta.created-at", data.getCreatedAtMillis());
        yml.set("meta.saved-at", data.getSavedAtMillis());

        List<Map<String, Object>> actionMaps = new ArrayList<>();
        for (BotProfileData.SavedActionEntry entry : data.getActiveActions()) {
            actionMaps.add(Map.of(
                "type", entry.type(),
                "mode", entry.mode(),
                "interval-ticks", entry.intervalTicks()
            ));
        }
        yml.set("actions", actionMaps);

        yml.set("restock-targets", data.getRestockTargets());
        List<Map<String, Object>> patrolMaps = new ArrayList<>();
        for (BotProfileData.SavedWaypoint wp : data.getPatrolWaypoints()) {
            patrolMaps.add(Map.of(
                "world", wp.worldName(),
                "x", wp.x(),
                "y", wp.y(),
                "z", wp.z()
            ));
        }
        yml.set("patrol.waypoints", patrolMaps);
        yml.set("patrol.enabled", data.isPatrolling());

        List<Map<String, Object>> boundMaps = new ArrayList<>();
        for (BoundContainer bc : data.getBoundContainers()) {
            boundMaps.add(Map.of(
                "world", bc.worldName(),
                "x", bc.x(),
                "y", bc.y(),
                "z", bc.z(),
                "role", bc.role().getId()
            ));
        }
        yml.set("bound-containers", boundMaps);
        yml.set("combat.whitelist", new ArrayList<>(data.getCombatWhitelist()));
        yml.set("combat.blacklist", new ArrayList<>(data.getCombatBlacklist()));

        Path target = directory.resolve(key + ".yml");
        Path temp = directory.resolve(key + ".yml.tmp");
        Files.writeString(temp, yml.saveToString(), StandardCharsets.UTF_8);
        moveAtomicOrReplace(temp, target);
    }

    @Override
    public synchronized Optional<BotProfileData> load(String key) throws Exception {
        Path file = directory.resolve(sanitizeKey(key) + ".yml");
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        return Optional.ofNullable(readFile(file));
    }

    @Override
    public synchronized List<BotProfileData> loadAll() throws Exception {
        List<BotProfileData> list = new ArrayList<>();
        if (!Files.isDirectory(directory)) {
            return list;
        }
        try (Stream<Path> stream = Files.list(directory)) {
            List<Path> files = stream
                .filter(p -> p.getFileName().toString().endsWith(".yml"))
                .sorted()
                .toList();
            for (Path file : files) {
                BotProfileData data = readFile(file);
                if (data != null) {
                    list.add(data);
                }
            }
        }
        return list;
    }

    @Override
    public synchronized List<BotProfileData> loadResidents() throws Exception {
        List<BotProfileData> residents = new ArrayList<>();
        for (BotProfileData data : loadAll()) {
            if (data.getSettings().isResident()) {
                residents.add(data);
            }
        }
        return residents;
    }

    @Override
    public synchronized boolean delete(String key) throws Exception {
        Path file = directory.resolve(sanitizeKey(key) + ".yml");
        return Files.deleteIfExists(file);
    }

    @Override
    public void close() {
    }

    private BotProfileData readFile(Path file) {
        try {
            String content = Files.readString(file, StandardCharsets.UTF_8);
            YamlConfiguration yml = new YamlConfiguration();
            yml.loadFromString(content);

            String uuidStr = yml.getString("uuid");
            String name = yml.getString("name");
            if (uuidStr == null || name == null) {
                return null;
            }

            BotProfileData data = new BotProfileData();
            data.setKey(yml.getString("key", sanitizeKey(name)));
            data.setUuid(UUID.fromString(uuidStr));
            data.setName(name);

            String ownerUuidStr = yml.getString("owner.uuid");
            if (ownerUuidStr != null && !ownerUuidStr.isBlank()) {
                data.setOwnerUuid(UUID.fromString(ownerUuidStr));
            }
            data.setOwnerName(yml.getString("owner.name"));

            data.setWorldName(yml.getString("location.world", "world"));
            data.setX(yml.getDouble("location.x"));
            data.setY(yml.getDouble("location.y"));
            data.setZ(yml.getDouble("location.z"));
            data.setYaw((float) yml.getDouble("location.yaw"));
            data.setPitch((float) yml.getDouble("location.pitch"));
            data.setHeldSlot(yml.getInt("held-slot", 0));

            data.setSkin(new BotSkin(
                yml.getString("skin.source-name", ""),
                yml.getString("skin.value", ""),
                yml.getString("skin.signature", ""),
                yml.getLong("skin.fetched-at", 0L)
            ));

            ConfigurationSection sec = yml.getConfigurationSection("settings");
            if (sec != null) {
                data.setSettings(new BotSettings(
                    sec.getBoolean("resident", false),
                    sec.getBoolean("keep-online", true),
                    sec.getBoolean("auto-replenish", true),
                    sec.getBoolean("container-restock", true),
                    sec.getBoolean("auto-eat", true),
                    sec.getBoolean("fish-auto-store", true),
                    sec.getBoolean("pickup-items", true),
                    sec.getBoolean("invulnerable", false),
                    sec.getBoolean("collidable", true),
                    sec.getBoolean("skip-sleep", true),
                    sec.getBoolean("tool-guard", true),
                    sec.getInt("tool-guard-threshold", 15),
                    sec.getBoolean("auto-tool", true),
                    sec.getBoolean("auto-store", true),
                    BotCombatMode.fromId(sec.getString("combat-mode", "none")).orElse(BotCombatMode.NONE),
                    sec.getBoolean("protect-villagers", true),
                    sec.getBoolean("protect-iron-golem", true),
                    sec.getBoolean("protect-tamed", true),
                    sec.getBoolean("protect-named-mobs", true)
                ));
            }

            data.setInventoryBase64(yml.getString("inventory.main", ""));
            data.setArmorBase64(yml.getString("inventory.armor", ""));
            data.setOffhandBase64(yml.getString("inventory.offhand", ""));

            data.setLifespanMinutes(yml.getInt("meta.lifespan-minutes", 0));
            data.setCreatedAtMillis(yml.getLong("meta.created-at", System.currentTimeMillis()));
            data.setSavedAtMillis(yml.getLong("meta.saved-at", System.currentTimeMillis()));

            List<BotProfileData.SavedActionEntry> actions = new ArrayList<>();
            for (Map<?, ?> map : yml.getMapList("actions")) {
                Object typeObj = map.get("type");
                Object modeObj = map.get("mode");
                Object intervalObj = map.get("interval-ticks");
                if (typeObj != null && modeObj != null) {
                    int interval = intervalObj instanceof Number n ? n.intValue() : 1;
                    actions.add(new BotProfileData.SavedActionEntry(
                        typeObj.toString(),
                        modeObj.toString(),
                        interval
                    ));
                }
            }
            data.setActiveActions(actions);

            ConfigurationSection restockSec = yml.getConfigurationSection("restock-targets");
            if (restockSec != null) {
                Map<String, Integer> restockMap = new LinkedHashMap<>();
                for (String matKey : restockSec.getKeys(false)) {
                    restockMap.put(matKey, Math.max(1, restockSec.getInt(matKey, 64)));
                }
                data.setRestockTargets(restockMap);
            }

            List<BotProfileData.SavedWaypoint> waypoints = new ArrayList<>();
            for (Map<?, ?> wpMap : yml.getMapList("patrol.waypoints")) {
                Object worldObj = wpMap.get("world");
                Object xObj = wpMap.get("x");
                Object yObj = wpMap.get("y");
                Object zObj = wpMap.get("z");
                if (worldObj != null && xObj instanceof Number xn && yObj instanceof Number yn && zObj instanceof Number zn) {
                    waypoints.add(new BotProfileData.SavedWaypoint(
                        worldObj.toString(),
                        xn.doubleValue(),
                        yn.doubleValue(),
                        zn.doubleValue()
                    ));
                }
            }
            data.setPatrolWaypoints(waypoints);
            data.setPatrolling(yml.getBoolean("patrol.enabled", false));

            List<BoundContainer> bound = new ArrayList<>();
            for (Map<?, ?> bMap : yml.getMapList("bound-containers")) {
                Object worldObj = bMap.get("world");
                Object xObj = bMap.get("x");
                Object yObj = bMap.get("y");
                Object zObj = bMap.get("z");
                Object roleObj = bMap.get("role");
                if (worldObj != null && xObj instanceof Number xn && yObj instanceof Number yn && zObj instanceof Number zn) {
                    BoundContainer.Role role = roleObj == null
                        ? BoundContainer.Role.BOTH
                        : BoundContainer.Role.fromId(roleObj.toString()).orElse(BoundContainer.Role.BOTH);
                    bound.add(new BoundContainer(worldObj.toString(), xn.intValue(), yn.intValue(), zn.intValue(), role));
                }
            }
            data.setBoundContainers(bound);
            data.setCombatWhitelist(new LinkedHashSet<>(yml.getStringList("combat.whitelist")));
            data.setCombatBlacklist(new LinkedHashSet<>(yml.getStringList("combat.blacklist")));
            return data;
        } catch (Exception e) {
            if (logger != null) {
                logger.log(Level.WARNING, "Failed to read YAML bot profile: " + file.getFileName(), e);
            }
            return null;
        }
    }

    private static void moveAtomicOrReplace(Path temp, Path target) throws IOException {
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String sanitizeKey(String raw) {
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_\\-]", "_");
    }
}
