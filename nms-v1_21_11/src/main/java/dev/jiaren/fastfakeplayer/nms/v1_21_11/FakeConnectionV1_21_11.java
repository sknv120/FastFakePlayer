package dev.jiaren.fastfakeplayer.nms.v1_21_11;

import io.netty.channel.ChannelFutureListener;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;
import java.net.SocketAddress;

public final class FakeConnectionV1_21_11 extends Connection {
    private static final SocketAddress LOCAL_ADDRESS = new InetSocketAddress("127.0.0.1", 0);
    private volatile boolean open = true;

    public FakeConnectionV1_21_11() {
        super(PacketFlow.SERVERBOUND);
        this.channel = new EmbeddedChannel();
    }

    @Override
    public boolean isConnected() {
        return open && this.channel != null && this.channel.isOpen();
    }

    @Override
    public boolean isMemoryConnection() {
        return true;
    }

    @Override
    public SocketAddress getRemoteAddress() {
        return LOCAL_ADDRESS;
    }

    @Override
    public void send(Packet<?> packet) {
    }

    @Override
    public void send(Packet<?> packet, @Nullable ChannelFutureListener listener) {
    }

    @Override
    public void send(Packet<?> packet, @Nullable ChannelFutureListener listener, boolean flush) {
    }

    @Override
    public void flushChannel() {
    }

    @Override
    public void tick() {
    }

    @Override
    public void setReadOnly() {
    }

    @Override
    public void disconnect(Component reason) {
        closeSilently();
    }

    @Override
    public void disconnect(DisconnectionDetails details) {
        closeSilently();
    }

    @Override
    public void handleDisconnection() {
    }

    public void closeSilently() {
        this.open = false;
        if (this.channel != null && this.channel.isOpen()) {
            this.channel.close();
        }
    }
}
