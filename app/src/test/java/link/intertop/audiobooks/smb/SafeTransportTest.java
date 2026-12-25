package link.intertop.audiobooks.smb;

import static org.junit.Assert.assertThrows;

import com.hierynomus.mssmb2.SMB2PacketData;
import com.hierynomus.mssmb2.messages.SMB2LeaseBreakNotification;
import com.hierynomus.protocol.transport.PacketReceiver;
import com.hierynomus.protocol.transport.TransportException;
import com.hierynomus.smbj.connection.LeaseManager;
import java.util.concurrent.RejectedExecutionException;
import org.junit.Test;

public class SafeTransportTest {

    private static PacketReceiver<SMB2PacketData> receiver(Runnable onPacket) {
        return new PacketReceiver<SMB2PacketData>() {
            @Override
            public void handle(SMB2PacketData packet) {
                onPacket.run();
            }

            @Override
            public void handleError(Throwable t) {
            }
        };
    }

    /** The crash of 8.9.20 on deleting from a server that tells of changes in its folders. */
    @Test
    public void newsOfAFolderAfterTheConnectionClosedIsDropped() throws Exception {
        LeaseManager leases = new LeaseManager();
        leases.close();
        PacketReceiver<SMB2PacketData> smbj = receiver(() -> leases.dispatchBreak(new SMB2LeaseBreakNotification()));
        assertThrows(RejectedExecutionException.class, () -> smbj.handle(null));
        SafeTransport.safe(smbj).handle(null);
    }

    @Test
    public void anyOtherFailureEndsTheConnectionOnly() {
        PacketReceiver<SMB2PacketData> broken = receiver(() -> {
            throw new IllegalStateException();
        });
        assertThrows(TransportException.class, () -> SafeTransport.safe(broken).handle(null));
    }
}
