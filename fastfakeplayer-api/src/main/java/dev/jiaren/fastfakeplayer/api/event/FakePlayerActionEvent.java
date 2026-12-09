package dev.jiaren.fastfakeplayer.api.event;

import dev.jiaren.fastfakeplayer.api.BotActionMode;
import dev.jiaren.fastfakeplayer.api.BotActionType;
import dev.jiaren.fastfakeplayer.api.FakePlayerHandle;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public final class FakePlayerActionEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final FakePlayerHandle handle;
    private final BotActionType actionType;
    private final BotActionMode actionMode;
    private boolean cancelled;

    public FakePlayerActionEvent(FakePlayerHandle handle, BotActionType actionType, BotActionMode actionMode) {
        this.handle = handle;
        this.actionType = actionType;
        this.actionMode = actionMode;
    }

    public FakePlayerHandle getHandle() {
        return handle;
    }

    public BotActionType getActionType() {
        return actionType;
    }

    public BotActionMode getActionMode() {
        return actionMode;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
