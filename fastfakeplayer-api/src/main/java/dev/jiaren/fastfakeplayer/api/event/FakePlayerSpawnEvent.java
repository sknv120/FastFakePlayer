package dev.jiaren.fastfakeplayer.api.event;

import dev.jiaren.fastfakeplayer.api.FakePlayerHandle;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public final class FakePlayerSpawnEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final FakePlayerHandle handle;

    public FakePlayerSpawnEvent(FakePlayerHandle handle) {
        this.handle = handle;
    }

    public FakePlayerHandle getHandle() {
        return handle;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
