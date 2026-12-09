package dev.jiaren.fastfakeplayer.api;

import java.util.Locale;
import java.util.Optional;

public enum BotActionMode {
    ONCE("once"),
    CONTINUOUS("continuous"),
    INTERVAL("interval");

    private final String id;

    BotActionMode(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public static Optional<BotActionMode> fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (BotActionMode mode : values()) {
            if (mode.id.equals(normalized)) {
                return Optional.of(mode);
            }
        }
        return Optional.empty();
    }
}
