package dev.jiaren.fastfakeplayer.api;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

public record BoundContainer(String worldName, int x, int y, int z, Role role) {
    public enum Role {
        SUPPLY("supply", "补货源箱"),
        DEPOSIT("deposit", "存货目标箱"),
        BOTH("both", "双向通用");

        private final String id;
        private final String displayName;

        Role(String id, String displayName) {
            this.id = id;
            this.displayName = displayName;
        }

        public String getId() {
            return id;
        }

        public String getDisplayName() {
            return displayName;
        }

        public boolean allowsSupply() {
            return this == SUPPLY || this == BOTH;
        }

        public boolean allowsDeposit() {
            return this == DEPOSIT || this == BOTH;
        }

        public static Optional<Role> fromId(String raw) {
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            String norm = raw.trim().toLowerCase(Locale.ROOT);
            for (Role role : values()) {
                if (role.id.equals(norm) || role.name().equalsIgnoreCase(norm)) {
                    return Optional.of(role);
                }
            }
            return Optional.empty();
        }
    }

    public BoundContainer {
        worldName = worldName == null ? "world" : worldName;
        role = role == null ? Role.BOTH : role;
    }

    public boolean sameBlock(String otherWorld, int ox, int oy, int oz) {
        return Objects.equals(worldName, otherWorld) && x == ox && y == oy && z == oz;
    }

    public String formatCoords() {
        return worldName + " (" + x + ", " + y + ", " + z + ")";
    }
}
