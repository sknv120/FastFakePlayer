package dev.jiaren.fastfakeplayer.api;

public record BotSkin(
    String sourceName,
    String textureValue,
    String textureSignature,
    long fetchedAtMillis
) {
    public static final BotSkin EMPTY = new BotSkin("", "", "", 0L);

    public boolean isValid() {
        return textureValue != null && !textureValue.isBlank();
    }
}
