package dev.jiaren.fastfakeplayer.core.bot;

import dev.jiaren.fastfakeplayer.api.BotActionMode;
import dev.jiaren.fastfakeplayer.api.BotActionState;
import dev.jiaren.fastfakeplayer.api.BotActionType;
import dev.jiaren.fastfakeplayer.api.BotMoveDirection;
import dev.jiaren.fastfakeplayer.api.BotProfileData;
import dev.jiaren.fastfakeplayer.api.BotSettings;
import dev.jiaren.fastfakeplayer.api.BotSkin;
import dev.jiaren.fastfakeplayer.api.BoundContainer;
import dev.jiaren.fastfakeplayer.api.FakePlayerHandle;
import dev.jiaren.fastfakeplayer.api.NmsBotBridge;
import dev.jiaren.fastfakeplayer.core.storage.InventorySerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class FakePlayerInstance implements FakePlayerHandle {
    public enum PauseReason {
        EATING,
        RESTOCKING,
        STORING
    }

    private final String key;
    private final NmsBotBridge bridge;
    private final UUID ownerUuid;
    private final String ownerName;
    private final BotSettings settings;
    private final Map<BotActionType, BotActionState> activeActions = new ConcurrentHashMap<>();
    private final Map<Material, Integer> restockTargets = new ConcurrentHashMap<>();
    private final List<Location> patrolWaypoints = new CopyOnWriteArrayList<>();
    private final List<BoundContainer> boundContainers = new CopyOnWriteArrayList<>();
    private final Set<EntityType> combatWhitelist = ConcurrentHashMap.newKeySet();
    private final Set<EntityType> combatBlacklist = ConcurrentHashMap.newKeySet();
    private final Set<PauseReason> pauseReasons = ConcurrentHashMap.newKeySet();
    private final long createdAtMillis;
    private final int lifespanMinutes;

    private volatile BotSkin skin;
    private volatile BotMoveDirection moveDirection = BotMoveDirection.NONE;
    private volatile boolean patrolling;
    private volatile String currentTaskLabel = "";

    public FakePlayerInstance(
        NmsBotBridge bridge,
        UUID ownerUuid,
        String ownerName,
        BotSettings settings,
        BotSkin skin,
        long createdAtMillis,
        int lifespanMinutes
    ) {
        this.bridge = bridge;
        this.key = bridge.getName().toLowerCase(Locale.ROOT);
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName == null ? "Console" : ownerName;
        this.settings = settings == null ? new BotSettings() : settings.copy();
        this.skin = skin == null ? BotSkin.EMPTY : skin;
        this.createdAtMillis = createdAtMillis;
        this.lifespanMinutes = Math.max(0, lifespanMinutes);
    }

    public String getKey() {
        return key;
    }

    public NmsBotBridge getBridge() {
        return bridge;
    }

    @Override
    public UUID getUniqueId() {
        return bridge.getUniqueId();
    }

    @Override
    public String getName() {
        return bridge.getName();
    }

    @Override
    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    @Override
    public String getOwnerName() {
        return ownerName;
    }

    @Override
    public Player getBukkitPlayer() {
        return bridge.getBukkitPlayer();
    }

    @Override
    public BotSettings getSettings() {
        return settings;
    }

    @Override
    public BotSkin getSkin() {
        return skin;
    }

    public void setSkin(BotSkin skin) {
        this.skin = skin == null ? BotSkin.EMPTY : skin;
        bridge.applySkin(this.skin);
    }

    @Override
    public BotMoveDirection getMoveDirection() {
        return moveDirection;
    }

    public void setMoveDirection(BotMoveDirection direction) {
        this.moveDirection = direction == null ? BotMoveDirection.NONE : direction;
        bridge.setMoveInput(this.moveDirection.getForward(), this.moveDirection.getStrafe());
    }

    @Override
    public Map<BotActionType, BotActionState> getActiveActions() {
        return Collections.unmodifiableMap(activeActions);
    }

    public Map<BotActionType, BotActionState> getMutableActions() {
        return activeActions;
    }

    public Map<Material, Integer> getRestockTargets() {
        return restockTargets;
    }

    public void setRestockTarget(Material material, int amount) {
        if (material == null || material.isAir()) {
            return;
        }
        int clamped = Math.max(1, Math.min(2304, amount));
        restockTargets.put(material, clamped);
    }

    public boolean removeRestockTarget(Material material) {
        return material != null && restockTargets.remove(material) != null;
    }

    public List<Location> getPatrolWaypoints() {
        return patrolWaypoints;
    }

    public List<BoundContainer> getBoundContainers() {
        return boundContainers;
    }

    public boolean bindContainer(BoundContainer container, int maxLimit) {
        if (container == null) {
            return false;
        }
        for (int i = 0; i < boundContainers.size(); i++) {
            BoundContainer existing = boundContainers.get(i);
            if (existing.sameBlock(container.worldName(), container.x(), container.y(), container.z())) {
                boundContainers.set(i, container);
                return true;
            }
        }
        if (boundContainers.size() >= maxLimit) {
            return false;
        }
        boundContainers.add(container);
        return true;
    }

    public boolean unbindContainer(String worldName, int x, int y, int z) {
        return boundContainers.removeIf(c -> c.sameBlock(worldName, x, y, z));
    }

    public boolean unbindContainerByIndex(int zeroBasedIndex) {
        if (zeroBasedIndex < 0 || zeroBasedIndex >= boundContainers.size()) {
            return false;
        }
        boundContainers.remove(zeroBasedIndex);
        return true;
    }

    public void clearBoundContainers() {
        boundContainers.clear();
    }

    public Set<EntityType> getCombatWhitelist() {
        return combatWhitelist;
    }

    public Set<EntityType> getCombatBlacklist() {
        return combatBlacklist;
    }

    public boolean toggleCombatWhitelist(EntityType type) {
        if (type == null) {
            return false;
        }
        if (combatWhitelist.remove(type)) {
            return false;
        }
        combatWhitelist.add(type);
        return true;
    }

    public boolean toggleCombatBlacklist(EntityType type) {
        if (type == null) {
            return false;
        }
        if (combatBlacklist.remove(type)) {
            return false;
        }
        combatBlacklist.add(type);
        return true;
    }

    public void addPatrolWaypoint(Location location) {
        if (location != null && location.getWorld() != null) {
            patrolWaypoints.add(location.clone());
        }
    }

    public void clearPatrolWaypoints() {
        patrolWaypoints.clear();
        this.patrolling = false;
    }

    public boolean isPatrolling() {
        return patrolling;
    }

    public void setPatrolling(boolean patrolling) {
        this.patrolling = patrolling;
    }

    public boolean isActionsPaused() {
        return !pauseReasons.isEmpty();
    }

    public boolean hasPauseReason(PauseReason reason) {
        return reason != null && pauseReasons.contains(reason);
    }

    public void addPauseReason(PauseReason reason) {
        if (reason != null && pauseReasons.add(reason)) {
            bridge.stopMining();
        }
    }

    public void removePauseReason(PauseReason reason) {
        if (reason != null) {
            pauseReasons.remove(reason);
        }
    }

    public void clearPauseReasons() {
        pauseReasons.clear();
    }

    public void setCurrentTaskLabel(String label) {
        this.currentTaskLabel = label == null ? "" : label;
    }

    @Override
    public String getCurrentTaskSummary() {
        String label = this.currentTaskLabel;
        if (label != null && !label.isBlank()) {
            return label;
        }
        if (patrolling) {
            return "巡逻中";
        }
        if (activeActions.containsKey(BotActionType.FISH)) {
            return "钓鱼中";
        }
        if (activeActions.containsKey(BotActionType.EAT)) {
            return "进食中";
        }
        if (!activeActions.isEmpty()) {
            return "执行动作(" + activeActions.size() + ")";
        }
        BotMoveDirection dir = this.moveDirection;
        if (dir != BotMoveDirection.NONE) {
            return "移动(" + dir.getId() + ")";
        }
        return "空闲";
    }

    @Override
    public long getCreatedAtMillis() {
        return createdAtMillis;
    }

    @Override
    public int getLifespanMinutes() {
        return lifespanMinutes;
    }

    public boolean isExpired(long nowMillis) {
        if (lifespanMinutes <= 0) {
            return false;
        }
        long expiresAt = createdAtMillis + (lifespanMinutes * 60_000L);
        return nowMillis >= expiresAt;
    }

    public long getRemainingSeconds(long nowMillis) {
        if (lifespanMinutes <= 0) {
            return -1L;
        }
        long remainMs = (createdAtMillis + lifespanMinutes * 60_000L) - nowMillis;
        return Math.max(0L, remainMs / 1000L);
    }

    @Override
    public boolean isOnline() {
        return bridge.isConnected();
    }

    public void applySettingsToEntity() {
        Player player = getBukkitPlayer();
        if (player == null) {
            return;
        }
        player.setInvulnerable(settings.isInvulnerable());
        player.setCollidable(settings.isCollidable());
        player.setSleepingIgnored(settings.isSkipSleep());
        player.setCanPickupItems(settings.isPickupItems());
    }

    public void applySavedProfileExtras(BotProfileData data) {
        Player player = getBukkitPlayer();
        if (player != null) {
            PlayerInventory inv = player.getInventory();
            if (!data.getInventoryBase64().isEmpty()) {
                ItemStack[] storage = InventorySerializer.deserializeArray(data.getInventoryBase64(), 36);
                inv.setStorageContents(storage);
            }
            if (!data.getArmorBase64().isEmpty()) {
                ItemStack[] armor = InventorySerializer.deserializeArray(data.getArmorBase64(), 4);
                inv.setArmorContents(armor);
            }
            if (!data.getOffhandBase64().isEmpty()) {
                ItemStack offhand = InventorySerializer.deserializeSingle(data.getOffhandBase64());
                inv.setItemInOffHand(offhand);
            }

            bridge.setHeldSlot(data.getHeldSlot());
        }

        restockTargets.clear();
        for (Map.Entry<String, Integer> entry : data.getRestockTargets().entrySet()) {
            Material mat = Material.matchMaterial(entry.getKey());
            if (mat != null && !mat.isAir()) {
                restockTargets.put(mat, Math.max(1, entry.getValue()));
            }
        }

        patrolWaypoints.clear();
        for (BotProfileData.SavedWaypoint wp : data.getPatrolWaypoints()) {
            World world = Bukkit.getWorld(wp.worldName());
            if (world != null) {
                patrolWaypoints.add(new Location(world, wp.x(), wp.y(), wp.z()));
            }
        }
        this.patrolling = data.isPatrolling() && !patrolWaypoints.isEmpty();

        boundContainers.clear();
        boundContainers.addAll(data.getBoundContainers());

        combatWhitelist.clear();
        for (String name : data.getCombatWhitelist()) {
            try {
                combatWhitelist.add(EntityType.valueOf(name.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        combatBlacklist.clear();
        for (String name : data.getCombatBlacklist()) {
            try {
                combatBlacklist.add(EntityType.valueOf(name.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public BotProfileData toProfileData() {
        return toProfileData(true);
    }

    public BotProfileData toProfileData(boolean includeInventory) {
        Player player = getBukkitPlayer();
        Location loc = player.getLocation();
        PlayerInventory inv = player.getInventory();

        BotProfileData data = new BotProfileData();
        data.setKey(key);
        data.setUuid(getUniqueId());
        data.setName(getName());
        data.setOwnerUuid(ownerUuid);
        data.setOwnerName(ownerName);
        data.setWorldName(loc.getWorld() != null ? loc.getWorld().getName() : "world");
        data.setX(loc.getX());
        data.setY(loc.getY());
        data.setZ(loc.getZ());
        data.setYaw(loc.getYaw());
        data.setPitch(loc.getPitch());
        data.setHeldSlot(inv.getHeldItemSlot());
        data.setSkin(skin);
        data.setSettings(settings.copy());
        if (includeInventory) {
            data.setInventoryBase64(InventorySerializer.serializeArray(inv.getStorageContents()));
            data.setArmorBase64(InventorySerializer.serializeArray(inv.getArmorContents()));
            data.setOffhandBase64(InventorySerializer.serializeSingle(inv.getItemInOffHand()));
        } else {
            data.setInventoryBase64("");
            data.setArmorBase64("");
            data.setOffhandBase64("");
        }
        data.setLifespanMinutes(lifespanMinutes);
        data.setCreatedAtMillis(createdAtMillis);
        data.setSavedAtMillis(System.currentTimeMillis());

        List<BotProfileData.SavedActionEntry> savedActions = new ArrayList<>();
        for (BotActionState state : activeActions.values()) {
            if (state.getMode() != BotActionMode.ONCE) {
                savedActions.add(new BotProfileData.SavedActionEntry(
                    state.getType().getId(),
                    state.getMode().getId(),
                    state.getIntervalTicks()
                ));
            }
        }
        data.setActiveActions(savedActions);

        Map<String, Integer> savedRestock = new LinkedHashMap<>();
        for (Map.Entry<Material, Integer> entry : restockTargets.entrySet()) {
            savedRestock.put(entry.getKey().name(), entry.getValue());
        }
        data.setRestockTargets(savedRestock);

        List<BotProfileData.SavedWaypoint> savedWaypoints = new ArrayList<>();
        for (Location wp : patrolWaypoints) {
            if (wp.getWorld() != null) {
                savedWaypoints.add(new BotProfileData.SavedWaypoint(
                    wp.getWorld().getName(),
                    wp.getX(),
                    wp.getY(),
                    wp.getZ()
                ));
            }
        }
        data.setPatrolWaypoints(savedWaypoints);
        data.setPatrolling(patrolling);
        data.setBoundContainers(new ArrayList<>(boundContainers));

        Set<String> wl = new LinkedHashSet<>();
        for (EntityType type : combatWhitelist) {
            wl.add(type.name());
        }
        data.setCombatWhitelist(wl);

        Set<String> bl = new LinkedHashSet<>();
        for (EntityType type : combatBlacklist) {
            bl.add(type.name());
        }
        data.setCombatBlacklist(bl);
        return data;
    }
}
