package link.intertop.audiobooks.util;

import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSink;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSink;
import androidx.media3.datasource.cache.CacheDataSource;
import java.io.File;
import java.io.IOException;

/**
 * Only whole pieces of a download stay in its store. Media3 writes a piece through a buffer; when a write finds no
 * space, closing the piece writes the buffer once more, and if there is room by then the piece is kept with some bytes
 * in it twice. Its file is longer than the store was told, so the first read drops it: the download is complete, and
 * its chapter cannot be saved or played without a network. Here a piece with a failed write is thrown away and fetched
 * again, and none is begun with the storage nearly full.
 */
@OptIn(markerClass = UnstableApi.class)
final class WholePieces implements DataSink {

    /** Free space below which no piece is begun: a few of them are written at a time, and the database needs some. */
    static final long MIN_FREE = 32L * 1024 * 1024;

    /** Makes the writer of the pieces for a cache. */
    interface Writer {
        @NonNull
        DataSink into(@NonNull Cache cache);
    }

    private final Pieces pieces;
    private final DataSink sink;

    WholePieces(@NonNull Cache cache) {
        this(cache, into -> new CacheDataSink(into, CacheDataSink.DEFAULT_FRAGMENT_SIZE), MIN_FREE);
    }

    WholePieces(@NonNull Cache cache, @NonNull Writer writer, long minFree) {
        pieces = new Pieces(cache, minFree);
        sink = writer.into(pieces);
    }

    @Override
    public void open(@NonNull DataSpec dataSpec) throws IOException {
        pieces.broken = false;
        sink.open(dataSpec);
    }

    @Override
    public void write(@NonNull byte[] buffer, int offset, int length) throws IOException {
        try {
            sink.write(buffer, offset, length);
        } catch (IOException e) {
            pieces.broken = true;
            throw e;
        }
    }

    @Override
    public void close() throws IOException {
        sink.close();
    }

    /** The store as one writer sees it. */
    private static final class Pieces extends KeyKeepingCache {
        private final long minFree;
        boolean broken;

        Pieces(@NonNull Cache cache, long minFree) {
            super(cache);
            this.minFree = minFree;
        }

        @NonNull
        @Override
        public File startFile(@NonNull String key, long position, long length) throws CacheException {
            File file = super.startFile(key, position, length);
            File dir = file.getParentFile();
            if (dir != null && dir.isDirectory() && dir.getUsableSpace() < minFree) {
                throw new CacheException(new IOException("ENOSPC: the storage of the downloads is nearly full"));
            }
            return file;
        }

        @Override
        public void commitFile(@NonNull File file, long length) throws CacheException {
            long written = file.length();
            if (!broken && written == length) {
                super.commitFile(file, length);
                return;
            }
            //noinspection ResultOfMethodCallIgnored
            file.delete(); // a hole in the store: the next try goes on from here
            if (!broken) { // no write has failed, so nobody knows yet
                throw new CacheException(new IOException("A piece has " + written + " of " + length + " bytes"));
            }
        }
    }

    // ---------------------------------------------------------------- reading a download back

    /** Bytes of a completed download that are not in the store. */
    static final class Missing extends IOException {
        Missing(@NonNull Uri uri, long position) {
            super("Not in the download store: " + uri + " from " + position);
        }

        /** Whether {@code error}, or one of its causes, is a hole in a download. */
        static boolean in(@Nullable Throwable error) {
            for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
                if (t instanceof Missing) return true;
            }
            return false;
        }
    }

    /** Reads the store alone, neither the network nor a write; a hole is told as {@link Missing}. */
    @NonNull
    static CacheDataSource storeOnly(@NonNull Cache cache) {
        return new CacheDataSource.Factory()
                .setCache(cache)
                .setCacheWriteDataSinkFactory(null)
                .setUpstreamDataSourceFactory(NoSource::new)
                .createDataSource();
    }

    /** In place of the network: whatever is asked of it is missing. */
    private static final class NoSource implements DataSource {
        @Override
        public void addTransferListener(@NonNull TransferListener transferListener) {
        }

        @Override
        public long open(@NonNull DataSpec dataSpec) throws IOException {
            throw new Missing(dataSpec.uri, dataSpec.position);
        }

        @Override
        public int read(@NonNull byte[] buffer, int offset, int length) {
            throw new IllegalStateException("never open");
        }

        @Nullable
        @Override
        public Uri getUri() {
            return null;
        }

        @Override
        public void close() {
        }
    }
}
