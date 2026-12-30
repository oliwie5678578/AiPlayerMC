package ai.bot;

import ai.bot.mixin.ConnectionAccessor;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;

public class FakeConnection extends Connection {
    public FakeConnection() {
        super(PacketFlow.SERVERBOUND);
        ((ConnectionAccessor) this).aiplayer$setChannel(new EmbeddedChannel());
    }
    @Override public void send(Packet<?> p, PacketSendListener l, boolean flush) {}
    @Override public void setReadOnly() {}
    @Override public void handleDisconnection() {}
    @Override public void setListenerForServerboundHandshake(PacketListener l) {}
    @Override public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> i, T l) {}
}
