package dev.jiaren.fastfakeplayer.api.event;

import dev.jiaren.fastfakeplayer.api.FakePlayerHandle;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public final class FakePlayerRemoveEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final FakePlayerHandle handle;
    private final String reason;

    public FakePlayerRemoveEvent(FakePlayerHandle handle, String reason) {
        this.handle = handle;
        this.reason = reason;
    }

    public FakePlayerHandle getHandle() {
        return handle;
    }

    public String getReason() {
        return reason;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
