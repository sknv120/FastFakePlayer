package dev.jiaren.fastfakeplayer.nms.v1_21_11;

import com.destroystokyo.paper.profile.CraftPlayerProfile;
import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.mojang.authlib.GameProfile;
import dev.jiaren.fastfakeplayer.api.BotSkin;
import dev.jiaren.fastfakeplayer.api.NmsBotAdapter;
import dev.jiaren.fastfakeplayer.api.NmsBotBridge;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;

import java.util.Set;
import java.util.UUID;

public final class NmsAdapterV1_21_11 implements NmsBotAdapter {
    @Override
    public String getTargetVersion() {
        return "1.21.11";
    }

    @Override
    public NmsBotBridge spawnFakePlayer(UUID uuid, String name, Location location, BotSkin skin) {
        if (location == null || location.getWorld() == null) {
            throw new IllegalArgumentException("Spawn location and world must not be null");
        }

        MinecraftServer server = ((CraftServer) Bukkit.getServer()).getServer();
        ServerLevel level = ((CraftWorld) location.getWorld()).getHandle();

        PlayerProfile paperProfile = Bukkit.createProfile(uuid, name);
        if (skin != null && skin.isValid()) {
            String sig = (skin.textureSignature() == null || skin.textureSignature().isBlank()) ? null : skin.textureSignature();
            paperProfile.setProperty(new ProfileProperty("textures", skin.textureValue(), sig));
        }
        GameProfile gameProfile = CraftPlayerProfile.asAuthlibCopy(paperProfile);

        CommonListenerCookie cookie = CommonListenerCookie.createInitial(gameProfile, false);
        FakeConnectionV1_21_11 fakeConnection = new FakeConnectionV1_21_11();
        ServerPlayer serverPlayer = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());

        serverPlayer.absSnapTo(
            location.getX(),
            location.getY(),
            location.getZ(),
            location.getYaw(),
            location.getPitch()
        );

        server.getPlayerList().placeNewPlayer(fakeConnection, serverPlayer, cookie);

        FakePacketListenerV1_21_11 packetListener = new FakePacketListenerV1_21_11(server, fakeConnection, serverPlayer, cookie);
        serverPlayer.connection = packetListener;
        packetListener.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());

        serverPlayer.teleportTo(
            level,
            location.getX(),
            location.getY(),
            location.getZ(),
            Set.of(),
            location.getYaw(),
            location.getPitch(),
            true
        );
        serverPlayer.setYHeadRot(location.getYaw());
        serverPlayer.setYBodyRot(location.getYaw());
        packetListener.resetPosition();

        return new FakeBotBridgeV1_21_11(server, serverPlayer, fakeConnection);
    }
}
