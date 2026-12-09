package dev.jiaren.fastfakeplayer.api;

import org.bukkit.Location;

import java.util.UUID;

public interface NmsBotAdapter {
    String getTargetVersion();

    NmsBotBridge spawnFakePlayer(UUID uuid, String name, Location location, BotSkin skin);
}
