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

    public BotSettings() {
        this(false, true, true, true, true, true, true, false, true, true);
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
            skipSleep
        );
    }
}
