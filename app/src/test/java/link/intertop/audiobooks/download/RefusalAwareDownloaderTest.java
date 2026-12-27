package link.intertop.audiobooks.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import androidx.annotation.Nullable;
import androidx.media3.exoplayer.offline.Downloader;
import java.io.IOException;
import org.junit.Test;

/** Which failures Media3 may repeat: an {@link IOException} it does, a refusal it does not. */
public class RefusalAwareDownloaderTest {

    private static Downloader failing(IOException error) {
        return new RefusalAwareDownloader(new Downloader() {
            @Override
            public void download(@Nullable ProgressListener progressListener) throws IOException {
                throw error;
            }

            @Override
            public void cancel() {
            }

            @Override
            public void remove() {
            }
        });
    }

    /** How many times Media3 would be told to try again, out of {@code tries}. */
    private static int repeated(IOException error, int tries) throws Exception {
        Downloader downloader = failing(error);
        for (int i = 0; i < tries; i++) {
            try {
                downloader.download(null);
                fail("it fails every time");
            } catch (IOException e) {
                assertSame(error, e);
            } catch (RefusalAwareDownloader.Refused e) {
                assertSame("the reason is kept", error, e.getCause());
                return i;
            }
        }
        return tries;
    }

    @Test
    public void aFullStorageIsToldSoon() throws Exception {
        assertEquals(RefusalAwareDownloader.FULL_TRIES - 1,
                repeated(new IOException("write failed: ENOSPC (No space left on device)"), 6));
    }

    @Test
    public void aLostConnectionKeepsAllItsTries() throws Exception {
        assertEquals(6, repeated(new java.net.SocketTimeoutException("timeout"), 6));
    }
}
