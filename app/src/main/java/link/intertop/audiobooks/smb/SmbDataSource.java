package link.intertop.audiobooks.smb;

import android.content.Context;
import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import java.io.IOException;

/**
 * Plays {@code smb://id/path} ({@link SmbUri}) from the network folder of that id. Each opening has its own connection:
 * after a failure Media3 opens the file again at the position it needs.
 */
@OptIn(markerClass = UnstableApi.class)
public final class SmbDataSource extends BaseDataSource {

    /** One chapter's source. It notices a file rewritten meanwhile: the old positions do not fit the new one. */
    public static final class Factory implements DataSource.Factory {
        private final Context context;
        private long size = -1;
        private long modified;

        public Factory(@NonNull Context context) {
            this.context = context.getApplicationContext();
        }

        @NonNull
        @Override
        public DataSource createDataSource() {
            return new SmbDataSource(this);
        }

        /** Told once, at an opening past the start: the chapter is prepared again then, with the file as it is now. */
        private synchronized void check(SmbSession.Remote file, long position) throws SmbFailure {
            boolean changed = size >= 0 && (size != file.size || modified != file.modified);
            size = file.size;
            modified = file.modified;
            if (changed && position > 0) {
                throw new SmbFailure(SmbFailure.Kind.CHANGED, null);
            }
        }
    }

    private final Factory factory;
    @Nullable
    private Uri uri;
    @Nullable
    private SmbSession session;
    private SmbSession.Remote file;
    private byte[] block;
    private int blockPos;
    private int blockEnd;
    private long offset;
    private long remaining;
    private boolean started;

    private SmbDataSource(Factory factory) {
        super(true);
        this.factory = factory;
    }

    @Override
    public long open(@NonNull DataSpec spec) throws IOException {
        uri = spec.uri;
        transferInitializing(spec);
        try {
            SmbShare share = SmbShares.ofBooks(factory.context, spec.uri.getAuthority());
            if (share == null) {
                throw new SmbFailure(SmbFailure.Kind.NOT_SET_UP, null);
            }
            session = SmbSession.open(share);
            file = session.file(SmbUri.pathOf(spec.uri.toString()));
            factory.check(file, spec.position);
            if (spec.position > file.size) {
                throw new SmbFailure(SmbFailure.Kind.CHANGED, null);
            }
        } catch (IOException e) {
            release();
            throw e;
        }
        offset = spec.position;
        blockPos = 0;
        blockEnd = 0;
        long left = file.size - spec.position;
        remaining = spec.length == C.LENGTH_UNSET ? left : Math.min(spec.length, left);
        started = true;
        transferStarted(spec);
        return remaining;
    }

    @Override
    public int read(@NonNull byte[] buffer, int off, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        if (remaining == 0) {
            return C.RESULT_END_OF_INPUT;
        }
        if (blockPos == blockEnd) {
            if (block == null) {
                block = new byte[SmbSession.BLOCK];
            }
            int got = file.read(block, offset, 0, (int) Math.min(block.length, remaining));
            if (got <= 0) {
                throw new SmbFailure(SmbFailure.Kind.CHANGED, null); // shorter than it was
            }
            offset += got;
            blockPos = 0;
            blockEnd = got;
        }
        int n = (int) Math.min(Math.min(length, blockEnd - blockPos), remaining);
        System.arraycopy(block, blockPos, buffer, off, n);
        blockPos += n;
        remaining -= n;
        bytesTransferred(n);
        return n;
    }

    @Nullable
    @Override
    public Uri getUri() {
        return uri;
    }

    @Override
    public void close() {
        uri = null;
        release();
        if (started) {
            started = false;
            transferEnded();
        }
    }

    private void release() {
        if (session != null) {
            session.close();
            session = null;
        }
        file = null;
    }
}
