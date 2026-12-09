package dev.jiaren.fastfakeplayer.api;

import java.util.Locale;
import java.util.Optional;

public enum BotMoveDirection {
    NONE("stop", 0.0f, 0.0f),
    FORWARD("forward", 1.0f, 0.0f),
    BACKWARD("backward", -1.0f, 0.0f),
    LEFT("left", 0.0f, 1.0f),
    RIGHT("right", 0.0f, -1.0f);

    private final String id;
    private final float forward;
    private final float strafe;

    BotMoveDirection(String id, float forward, float strafe) {
        this.id = id;
        this.forward = forward;
        this.strafe = strafe;
    }

    public String getId() {
        return id;
    }

    public float getForward() {
        return forward;
    }

    public float getStrafe() {
        return strafe;
    }

    public static Optional<BotMoveDirection> fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (BotMoveDirection direction : values()) {
            if (direction.id.equals(normalized)) {
                return Optional.of(direction);
            }
        }
        return Optional.empty();
    }
}
