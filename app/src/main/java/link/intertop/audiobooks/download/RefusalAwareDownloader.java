package link.intertop.audiobooks.download;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.offline.Downloader;

import link.intertop.audiobooks.smb.SmbFailure;
import java.io.IOException;

/**
 * Ends a download at once when the server refuses the address (403, 404 …): Media3 repeats every {@link IOException}
 * five times over some twelve seconds, and a book whose files are gone held the queue up for minutes. Network
 * failures, server errors and "too many requests" keep the retries.
 */
@OptIn(markerClass = UnstableApi.class)
public final class RefusalAwareDownloader implements Downloader {

    /** Not an IOException, so that Media3 does not retry; its cause tells the user why ({@link DownloadMonitor}). */
    static final class Refused extends RuntimeException {
        Refused(@NonNull IOException cause) {
            super(cause);
        }
    }

    private final Downloader downloader;

    public RefusalAwareDownloader(@NonNull Downloader downloader) {
        this.downloader = downloader;
    }

    @Override
    public void download(@Nullable ProgressListener progressListener) throws IOException, InterruptedException {
        try {
            downloader.download(progressListener);
        } catch (IOException e) {
            for (Throwable t = e; t != null; t = t.getCause()) {
                if (t instanceof HttpDataSource.InvalidResponseCodeException
                        && isRefusal(((HttpDataSource.InvalidResponseCodeException) t).responseCode)) {
                    throw new Refused(e);
                }
                if (t instanceof SmbFailure && !((SmbFailure) t).mayPass()) {
                    throw new Refused(e);
                }
            }
            throw e;
        }
    }

    /** A 4xx answer will not change by asking again, except a timeout, "too early" and "too many requests". */
    public static boolean isRefusal(int status) {
        return status >= 400 && status <= 499 && status != 408 && status != 425 && status != 429;
    }

    @Override
    public void cancel() {
        downloader.cancel();
    }

    @Override
    public void remove() {
        downloader.remove();
    }
}
