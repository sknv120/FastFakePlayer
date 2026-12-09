package dev.jiaren.fastfakeplayer.api;

public final class BotSettings {
    private boolean resident;
    private boolean keepOnline;
    private boolean autoReplenish;
    private boolean containerRestock;
    private boolean autoEat;
    private boolean fishAutoStore;
    private boolean pickupItems;
    private boolean invulnerable;
    private boolean collidable;
    private boolean skipSleep;

    // beta1.2 additions
    private boolean toolGuard;
    private int toolGuardThreshold;
    private boolean autoTool;
    private boolean autoStore;
    private BotCombatMode combatMode;
    private boolean protectVillagers;
    private boolean protectIronGolem;
    private boolean protectTamed;
    private boolean protectNamedMobs;

    public BotSettings() {
        this(
            false, true, true, true, true, true, true, false, true, true,
            true, 15, true, true, BotCombatMode.NONE, true, true, true, true
        );
    }

    public BotSettings(
        boolean resident,
        boolean keepOnline,
        boolean autoReplenish,
        boolean containerRestock,
        boolean autoEat,
        boolean fishAutoStore,
        boolean pickupItems,
        boolean invulnerable,
        boolean collidable,
        boolean skipSleep
    ) {
        this(
            resident, keepOnline, autoReplenish, containerRestock, autoEat,
            fishAutoStore, pickupItems, invulnerable, collidable, skipSleep,
            true, 15, true, true, BotCombatMode.NONE, true, true, true, true
        );
    }

    public BotSettings(
        boolean resident,
        boolean keepOnline,
        boolean autoReplenish,
        boolean containerRestock,
        boolean autoEat,
        boolean fishAutoStore,
        boolean pickupItems,
        boolean invulnerable,
        boolean collidable,
        boolean skipSleep,
        boolean toolGuard,
        int toolGuardThreshold,
        boolean autoTool,
        boolean autoStore,
        BotCombatMode combatMode,
        boolean protectVillagers,
        boolean protectIronGolem,
        boolean protectTamed,
        boolean protectNamedMobs
    ) {
        this.resident = resident;
        this.keepOnline = keepOnline;
        this.autoReplenish = autoReplenish;
        this.containerRestock = containerRestock;
        this.autoEat = autoEat;
        this.fishAutoStore = fishAutoStore;
        this.pickupItems = pickupItems;
        this.invulnerable = invulnerable;
        this.collidable = collidable;
        this.skipSleep = skipSleep;
        this.toolGuard = toolGuard;
        this.toolGuardThreshold = clampThreshold(toolGuardThreshold);
        this.autoTool = autoTool;
        this.autoStore = autoStore;
        this.combatMode = combatMode == null ? BotCombatMode.NONE : combatMode;
        this.protectVillagers = protectVillagers;
        this.protectIronGolem = protectIronGolem;
        this.protectTamed = protectTamed;
        this.protectNamedMobs = protectNamedMobs;
    }

    private static int clampThreshold(int value) {
        return Math.max(1, Math.min(500, value));
    }

    public boolean isResident() {
        return resident;
    }

    public void setResident(boolean resident) {
        this.resident = resident;
    }

    public boolean isKeepOnline() {
        return keepOnline;
    }

    public void setKeepOnline(boolean keepOnline) {
        this.keepOnline = keepOnline;
    }

    public boolean isAutoReplenish() {
        return autoReplenish;
    }

    public void setAutoReplenish(boolean autoReplenish) {
        this.autoReplenish = autoReplenish;
    }

    public boolean isContainerRestock() {
        return containerRestock;
    }

    public void setContainerRestock(boolean containerRestock) {
        this.containerRestock = containerRestock;
    }

    public boolean isAutoEat() {
        return autoEat;
    }

    public void setAutoEat(boolean autoEat) {
        this.autoEat = autoEat;
    }

    public boolean isFishAutoStore() {
        return fishAutoStore;
    }

    public void setFishAutoStore(boolean fishAutoStore) {
        this.fishAutoStore = fishAutoStore;
    }

    public boolean isPickupItems() {
        return pickupItems;
    }

    public void setPickupItems(boolean pickupItems) {
        this.pickupItems = pickupItems;
    }

    public boolean isInvulnerable() {
        return invulnerable;
    }

    public void setInvulnerable(boolean invulnerable) {
        this.invulnerable = invulnerable;
    }

    public boolean isCollidable() {
        return collidable;
    }

    public void setCollidable(boolean collidable) {
        this.collidable = collidable;
    }

    public boolean isSkipSleep() {
        return skipSleep;
    }

    public void setSkipSleep(boolean skipSleep) {
        this.skipSleep = skipSleep;
    }

    public boolean isToolGuard() {
        return toolGuard;
    }

    public void setToolGuard(boolean toolGuard) {
        this.toolGuard = toolGuard;
    }

    public int getToolGuardThreshold() {
        return toolGuardThreshold <= 0 ? 15 : toolGuardThreshold;
    }

    public void setToolGuardThreshold(int toolGuardThreshold) {
        this.toolGuardThreshold = clampThreshold(toolGuardThreshold);
    }

    public boolean isAutoTool() {
        return autoTool;
    }

    public void setAutoTool(boolean autoTool) {
        this.autoTool = autoTool;
    }

    public boolean isAutoStore() {
        return autoStore;
    }

    public void setAutoStore(boolean autoStore) {
        this.autoStore = autoStore;
    }

    public BotCombatMode getCombatMode() {
        return combatMode == null ? BotCombatMode.NONE : combatMode;
    }

    public void setCombatMode(BotCombatMode combatMode) {
        this.combatMode = combatMode == null ? BotCombatMode.NONE : combatMode;
    }

    public boolean isProtectVillagers() {
        return protectVillagers;
    }

    public void setProtectVillagers(boolean protectVillagers) {
        this.protectVillagers = protectVillagers;
    }

    public boolean isProtectIronGolem() {
        return protectIronGolem;
    }

    public void setProtectIronGolem(boolean protectIronGolem) {
        this.protectIronGolem = protectIronGolem;
    }

    public boolean isProtectTamed() {
        return protectTamed;
    }

    public void setProtectTamed(boolean protectTamed) {
        this.protectTamed = protectTamed;
    }

    public boolean isProtectNamedMobs() {
        return protectNamedMobs;
    }

    public void setProtectNamedMobs(boolean protectNamedMobs) {
        this.protectNamedMobs = protectNamedMobs;
    }

    public BotSettings copy() {
        return new BotSettings(
            resident,
            keepOnline,
            autoReplenish,
            containerRestock,
            autoEat,
            fishAutoStore,
            pickupItems,
            invulnerable,
            collidable,
            skipSleep,
            toolGuard,
            getToolGuardThreshold(),
            autoTool,
            autoStore,
            getCombatMode(),
            protectVillagers,
            protectIronGolem,
            protectTamed,
            protectNamedMobs
        );
    }
}
