package dev.jiaren.fastfakeplayer.api;

import java.util.Locale;
import java.util.Optional;

public enum BotCombatMode {
    NONE("none", "关闭（仅打准星）"),
    HOSTILE("hostile", "敌对怪物"),
    ANIMALS("animals", "被动动物"),
    ALL_MOBS("all_mobs", "全部生物"),
    WHITELIST("whitelist", "仅自定义白名单");

    private final String id;
    private final String displayName;

    BotCombatMode(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public BotCombatMode next() {
        BotCombatMode[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static Optional<BotCombatMode> fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (BotCombatMode mode : values()) {
            if (mode.id.equals(normalized) || mode.name().equalsIgnoreCase(normalized)) {
                return Optional.of(mode);
            }
        }
        return Optional.empty();
    }
}
