package link.intertop.audiobooks.smb;

import android.media.MediaDataSource;
import androidx.annotation.NonNull;
import java.io.IOException;

/** A file of a network folder for the system's MediaMetadataRetriever, which asks for a few bytes at a time. */
public final class SmbMediaSource extends MediaDataSource {
    private final SmbSession.Remote file;
    private final byte[] block = new byte[SmbSession.BLOCK];
    private long blockStart;
    private int blockLength;

    /** {@code file} stays the caller's to close. */
    public SmbMediaSource(@NonNull SmbSession.Remote file) {
        this.file = file;
    }

    @Override
    public synchronized int readAt(long position, byte[] buffer, int offset, int size) throws IOException {
        if (size == 0) {
            return 0;
        }
        if (position >= file.size) {
            return -1;
        }
        if (position < blockStart || position >= blockStart + blockLength) {
            blockLength = 0;
            int got = file.read(block, position, 0, (int) Math.min(block.length, file.size - position));
            if (got <= 0) {
                return -1;
            }
            blockStart = position;
            blockLength = got;
        }
        int at = (int) (position - blockStart);
        int n = Math.min(size, blockLength - at);
        System.arraycopy(block, at, buffer, offset, n);
        return n;
    }

    @Override
    public long getSize() {
        return file.size;
    }

    @Override
    public void close() {
    }
}
