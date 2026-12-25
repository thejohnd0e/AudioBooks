package link.intertop.audiobooks.smb;

import androidx.annotation.NonNull;
import com.hierynomus.protocol.Packet;
import com.hierynomus.protocol.PacketData;
import com.hierynomus.protocol.transport.PacketHandlers;
import com.hierynomus.protocol.transport.PacketReceiver;
import com.hierynomus.protocol.transport.TransportException;
import com.hierynomus.protocol.transport.TransportLayer;
import com.hierynomus.smbj.SmbConfig;
import com.hierynomus.smbj.transport.TransportLayerFactory;
import com.hierynomus.smbj.transport.tcp.direct.DirectTcpTransportFactory;
import java.util.concurrent.RejectedExecutionException;

/**
 * SMBJ's own transport whose reader thread does not crash the app. A server tells of each change in a folder it was
 * asked to list, our own deletions too; when that comes while the connection closes, SMBJ 0.15 hands it to an executor
 * already shut down, and nothing in its reader catches the refusal.
 */
final class SafeTransport<D extends PacketData<?>, P extends Packet<?>> implements TransportLayerFactory<D, P> {

    @Override
    public TransportLayer<P> createTransportLayer(PacketHandlers<D, P> handlers, SmbConfig config) {
        return new DirectTcpTransportFactory<D, P>().createTransportLayer(new PacketHandlers<>(
                handlers.getSerializer(), safe(handlers.getReceiver()), handlers.getPacketFactory()), config);
    }

    @NonNull
    static <D extends PacketData<?>> PacketReceiver<D> safe(@NonNull PacketReceiver<D> receiver) {
        return new PacketReceiver<D>() {
            @Override
            public void handle(D packet) throws TransportException {
                try {
                    receiver.handle(packet);
                } catch (RejectedExecutionException e) {
                    // news for a connection that is closing: nobody needs it
                } catch (RuntimeException e) {
                    throw new TransportException(e); // the reader ends the connection, and its user is told
                }
            }

            @Override
            public void handleError(Throwable t) {
                receiver.handleError(t);
            }
        };
    }
}
