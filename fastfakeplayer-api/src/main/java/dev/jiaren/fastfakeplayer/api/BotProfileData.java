package dev.jiaren.fastfakeplayer.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class BotProfileData {
    private String key;
    private UUID uuid;
    private String name;
    private UUID ownerUuid;
    private String ownerName;
    private String worldName;
    private double x;
    private double y;
    private double z;
    private float yaw;
    private float pitch;
    private int heldSlot;
    private BotSkin skin;
    private BotSettings settings;
    private String inventoryBase64;
    private String armorBase64;
    private String offhandBase64;
    private int lifespanMinutes;
    private long createdAtMillis;
    private long savedAtMillis;
    private List<SavedActionEntry> activeActions;
    private Map<String, Integer> restockTargets;
    private List<SavedWaypoint> patrolWaypoints;
    private boolean patrolling;
    private List<BoundContainer> boundContainers;
    private Set<String> combatWhitelist;
    private Set<String> combatBlacklist;

    public BotProfileData() {
        this.skin = BotSkin.EMPTY;
        this.settings = new BotSettings();
        this.activeActions = new ArrayList<>();
        this.restockTargets = new LinkedHashMap<>();
        this.patrolWaypoints = new ArrayList<>();
        this.boundContainers = new ArrayList<>();
        this.combatWhitelist = new LinkedHashSet<>();
        this.combatBlacklist = new LinkedHashSet<>();
    }

    public record SavedActionEntry(String type, String mode, int intervalTicks) {
    }

    public record SavedWaypoint(String worldName, double x, double y, double z) {
    }

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public UUID getUuid() {
        return uuid;
    }

    public void setUuid(UUID uuid) {
        this.uuid = uuid;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public void setOwnerUuid(UUID ownerUuid) {
        this.ownerUuid = ownerUuid;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public void setOwnerName(String ownerName) {
        this.ownerName = ownerName;
    }

    public String getWorldName() {
        return worldName;
    }

    public void setWorldName(String worldName) {
        this.worldName = worldName;
    }

    public double getX() {
        return x;
    }

    public void setX(double x) {
        this.x = x;
    }

    public double getY() {
        return y;
    }

    public void setY(double y) {
        this.y = y;
    }

    public double getZ() {
        return z;
    }

    public void setZ(double z) {
        this.z = z;
    }

    public float getYaw() {
        return yaw;
    }

    public void setYaw(float yaw) {
        this.yaw = yaw;
    }

    public float getPitch() {
        return pitch;
    }

    public void setPitch(float pitch) {
        this.pitch = pitch;
    }

    public int getHeldSlot() {
        return heldSlot;
    }

    public void setHeldSlot(int heldSlot) {
        this.heldSlot = heldSlot;
    }

    public BotSkin getSkin() {
        return skin == null ? BotSkin.EMPTY : skin;
    }

    public void setSkin(BotSkin skin) {
        this.skin = skin == null ? BotSkin.EMPTY : skin;
    }

    public BotSettings getSettings() {
        return settings == null ? new BotSettings() : settings;
    }

    public void setSettings(BotSettings settings) {
        this.settings = settings == null ? new BotSettings() : settings;
    }

    public String getInventoryBase64() {
        return inventoryBase64 == null ? "" : inventoryBase64;
    }

    public void setInventoryBase64(String inventoryBase64) {
        this.inventoryBase64 = inventoryBase64 == null ? "" : inventoryBase64;
    }

    public String getArmorBase64() {
        return armorBase64 == null ? "" : armorBase64;
    }

    public void setArmorBase64(String armorBase64) {
        this.armorBase64 = armorBase64 == null ? "" : armorBase64;
    }

    public String getOffhandBase64() {
        return offhandBase64 == null ? "" : offhandBase64;
    }

    public void setOffhandBase64(String offhandBase64) {
        this.offhandBase64 = offhandBase64 == null ? "" : offhandBase64;
    }

    public int getLifespanMinutes() {
        return lifespanMinutes;
    }

    public void setLifespanMinutes(int lifespanMinutes) {
        this.lifespanMinutes = lifespanMinutes;
    }

    public long getCreatedAtMillis() {
        return createdAtMillis;
    }

    public void setCreatedAtMillis(long createdAtMillis) {
        this.createdAtMillis = createdAtMillis;
    }

    public long getSavedAtMillis() {
        return savedAtMillis;
    }

    public void setSavedAtMillis(long savedAtMillis) {
        this.savedAtMillis = savedAtMillis;
    }

    public List<SavedActionEntry> getActiveActions() {
        return activeActions == null ? new ArrayList<>() : activeActions;
    }

    public void setActiveActions(List<SavedActionEntry> activeActions) {
        this.activeActions = activeActions == null ? new ArrayList<>() : new ArrayList<>(activeActions);
    }

    public Map<String, Integer> getRestockTargets() {
        return restockTargets == null ? new LinkedHashMap<>() : restockTargets;
    }

    public void setRestockTargets(Map<String, Integer> restockTargets) {
        this.restockTargets = restockTargets == null ? new LinkedHashMap<>() : new LinkedHashMap<>(restockTargets);
    }

    public List<SavedWaypoint> getPatrolWaypoints() {
        return patrolWaypoints == null ? new ArrayList<>() : patrolWaypoints;
    }

    public void setPatrolWaypoints(List<SavedWaypoint> patrolWaypoints) {
        this.patrolWaypoints = patrolWaypoints == null ? new ArrayList<>() : new ArrayList<>(patrolWaypoints);
    }

    public boolean isPatrolling() {
        return patrolling;
    }

    public void setPatrolling(boolean patrolling) {
        this.patrolling = patrolling;
    }

    public List<BoundContainer> getBoundContainers() {
        return boundContainers == null ? new ArrayList<>() : boundContainers;
    }

    public void setBoundContainers(List<BoundContainer> boundContainers) {
        this.boundContainers = boundContainers == null ? new ArrayList<>() : new ArrayList<>(boundContainers);
    }

    public Set<String> getCombatWhitelist() {
        return combatWhitelist == null ? new LinkedHashSet<>() : combatWhitelist;
    }

    public void setCombatWhitelist(Set<String> combatWhitelist) {
        this.combatWhitelist = combatWhitelist == null ? new LinkedHashSet<>() : new LinkedHashSet<>(combatWhitelist);
    }

    public Set<String> getCombatBlacklist() {
        return combatBlacklist == null ? new LinkedHashSet<>() : combatBlacklist;
    }

    public void setCombatBlacklist(Set<String> combatBlacklist) {
        this.combatBlacklist = combatBlacklist == null ? new LinkedHashSet<>() : new LinkedHashSet<>(combatBlacklist);
    }

    public boolean hasStoredInventory() {
        return !getInventoryBase64().isEmpty()
            || !getArmorBase64().isEmpty()
            || !getOffhandBase64().isEmpty();
    }

    public BotProfileData copyWithoutInventory() {
        BotProfileData copy = new BotProfileData();
        copy.setKey(key);
        copy.setUuid(uuid);
        copy.setName(name);
        copy.setOwnerUuid(ownerUuid);
        copy.setOwnerName(ownerName);
        copy.setWorldName(worldName);
        copy.setX(x);
        copy.setY(y);
        copy.setZ(z);
        copy.setYaw(yaw);
        copy.setPitch(pitch);
        copy.setHeldSlot(heldSlot);
        copy.setSkin(skin);
        copy.setSettings(settings == null ? new BotSettings() : settings.copy());
        copy.setInventoryBase64("");
        copy.setArmorBase64("");
        copy.setOffhandBase64("");
        copy.setLifespanMinutes(lifespanMinutes);
        copy.setCreatedAtMillis(createdAtMillis);
        copy.setSavedAtMillis(System.currentTimeMillis());
        copy.setActiveActions(activeActions);
        copy.setRestockTargets(restockTargets);
        copy.setPatrolWaypoints(patrolWaypoints);
        copy.setPatrolling(patrolling);
        copy.setBoundContainers(boundContainers);
        copy.setCombatWhitelist(combatWhitelist);
        copy.setCombatBlacklist(combatBlacklist);
        return copy;
    }
}
