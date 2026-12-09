package dev.jiaren.fastfakeplayer.api;

import java.util.Objects;

public final class BotActionState {
    private final BotActionType type;
    private final BotActionMode mode;
    private final int intervalTicks;
    private long nextExecuteTick;

    public BotActionState(BotActionType type, BotActionMode mode, int intervalTicks, long nextExecuteTick) {
        this.type = Objects.requireNonNull(type, "type");
        this.mode = Objects.requireNonNull(mode, "mode");
        this.intervalTicks = Math.max(1, intervalTicks);
        this.nextExecuteTick = nextExecuteTick;
    }

    public BotActionType getType() {
        return type;
    }

    public BotActionMode getMode() {
        return mode;
    }

    public int getIntervalTicks() {
        return intervalTicks;
    }

    public long getNextExecuteTick() {
        return nextExecuteTick;
    }

    public void setNextExecuteTick(long nextExecuteTick) {
        this.nextExecuteTick = nextExecuteTick;
    }

    public BotActionState copy() {
        return new BotActionState(type, mode, intervalTicks, nextExecuteTick);
    }
}
