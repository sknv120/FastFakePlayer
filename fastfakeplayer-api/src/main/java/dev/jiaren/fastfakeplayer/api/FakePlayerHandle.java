package dev.jiaren.fastfakeplayer.api;

import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;

public interface FakePlayerHandle {
    UUID getUniqueId();

    String getName();

    UUID getOwnerUuid();

    String getOwnerName();

    Player getBukkitPlayer();

    BotSettings getSettings();

    BotSkin getSkin();

    BotMoveDirection getMoveDirection();

    Map<BotActionType, BotActionState> getActiveActions();

    long getCreatedAtMillis();

    int getLifespanMinutes();

    String getCurrentTaskSummary();

    boolean isOnline();
}
