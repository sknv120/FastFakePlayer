package dev.jiaren.fastfakeplayer.nms.v1_21_11;

import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

public final class FakePacketListenerV1_21_11 extends ServerGamePacketListenerImpl {
    public FakePacketListenerV1_21_11(
        MinecraftServer server,
        Connection connection,
        ServerPlayer player,
        CommonListenerCookie cookie
    ) {
        super(server, connection, player, cookie);
    }

    @Override
    public void send(Packet<?> packet) {
    }

    @Override
    protected void keepConnectionAlive() {
    }
}
