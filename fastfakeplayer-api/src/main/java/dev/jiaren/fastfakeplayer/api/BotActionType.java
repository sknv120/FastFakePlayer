package dev.jiaren.fastfakeplayer.api;

import java.util.Locale;
import java.util.Optional;

public enum BotActionType {
    ATTACK("attack"),
    USE("use"),
    MINE("mine"),
    JUMP("jump"),
    SNEAK("sneak"),
    SPRINT("sprint"),
    DROP("drop"),
    DROP_STACK("drop_stack"),
    DROP_ALL("drop_all"),
    SWAP_HANDS("swap_hands"),
    EAT("eat"),
    FISH("fish");

    private final String id;

    BotActionType(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public static Optional<BotActionType> fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (BotActionType type : values()) {
            if (type.id.equals(normalized)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
