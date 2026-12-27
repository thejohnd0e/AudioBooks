package link.intertop.audiobooks.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.ByteArrayDataSource;
import androidx.media3.datasource.DataSink;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSink;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheWriter;
import androidx.media3.datasource.cache.NoOpCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Random;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** A download written while the storage fills up: what stays in the store is whole, and the rest is fetched again. */
@UnstableApi
@RunWith(AndroidJUnit4.class)
public class WholePiecesTest {

    private static final String KEY = "https://cdn.example.org/book/1.mp3";

    private final byte[] data = new byte[300_000];
    private File base;
    private StandaloneDatabaseProvider database;
    private SimpleCache cache;

    @Before
    public void setUp() {
        new Random(5).nextBytes(data);
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        base = new File(context.getCacheDir(), "whole-pieces-" + System.nanoTime());
        database = new StandaloneDatabaseProvider(context);
        cache = new SimpleCache(new File(base, "cache"), new NoOpCacheEvictor(), database);
    }

    @After
    public void tearDown() {
        cache.release();
        SimpleCache.delete(new File(base, "cache"), database);
        //noinspection ResultOfMethodCallIgnored
        base.delete();
    }

    /**
     * What Media3's sink does when a write finds no space and closing the piece finds some: a part of the buffer is in
     * the file twice, and the piece is committed with the length it was meant to have.
     */
    private static final class FullDisk implements DataSink {
        private final Cache cache;
        private final int failAt;
        private final boolean tells;
        private File file;
        private FileOutputStream out;
        private int written;

        FullDisk(Cache cache, int failAt, boolean tells) {
            this.cache = cache;
            this.failAt = failAt;
            this.tells = tells;
        }

        @Override
        public void open(@NonNull DataSpec dataSpec) throws IOException {
            file = cache.startFile(KEY, dataSpec.position, dataSpec.length);
            out = new FileOutputStream(file);
            written = 0;
        }

        @Override
        public void write(@NonNull byte[] buffer, int offset, int length) throws IOException {
            boolean fails = written < failAt && written + length >= failAt;
            if (fails) out.write(buffer, offset, Math.min(718, length));
            out.write(buffer, offset, length);
            written += length;
            if (fails && tells) throw new IOException("write failed: ENOSPC (No space left on device)");
        }

        @Override
        public void close() throws IOException {
            if (out == null) return;
            out.close();
            out = null;
            cache.commitFile(file, written);
        }
    }

    private void download(DataSink sink) throws IOException {
        CacheDataSource source = new CacheDataSource.Factory().setCache(cache)
                .setCacheWriteDataSinkFactory(() -> sink)
                .setUpstreamDataSourceFactory(() -> new ByteArrayDataSource(data)).createDataSource();
        new CacheWriter(source, new DataSpec.Builder().setUri(Uri.parse(KEY)).setKey(KEY).build(), null, null).cache();
    }

    private byte[] stored() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DownloadUtil.copyExact(cache, KEY, Uri.parse(KEY), data.length, out);
        return out.toByteArray();
    }

    /** The case as it was: the download goes on to its end, and its beginning cannot be read. */
    @Test
    public void withoutTheGuardADownloadIsCompleteWithAHole() throws Exception {
        try {
            download(new FullDisk(cache, 100_000, true));
            fail("the write has failed");
        } catch (IOException expected) {
            // no space
        }
        download(new CacheDataSink(cache, CacheDataSink.DEFAULT_FRAGMENT_SIZE));
        assertTrue("listed as whole", cache.isCached(KEY, 0, data.length));
        try {
            stored();
            fail("a piece of the wrong length was read");
        } catch (IOException e) {
            assertTrue("told as a hole", WholePieces.Missing.in(e));
        }
    }

    @Test
    public void aPieceWithAFailedWriteIsFetchedAgain() throws Exception {
        try {
            download(new WholePieces(cache, into -> new FullDisk(into, 100_000, true), 0));
            fail("the write has failed");
        } catch (IOException expected) {
            assertTrue(StorageFull.is(expected));
        }
        assertEquals("nothing of it stays", 0, cache.getCachedBytes(KEY, 0, data.length));
        download(new WholePieces(cache));
        assertArrayEquals(data, stored());
    }

    @Test
    public void aPieceOfAnotherLengthIsAFailure() throws Exception {
        try {
            download(new WholePieces(cache, into -> new FullDisk(into, 100_000, false), 0));
            fail("the piece is longer than it was meant to be");
        } catch (IOException expected) {
            // not a completed download
        }
        assertEquals(0, cache.getCachedBytes(KEY, 0, data.length));
    }

    @Test
    public void nothingIsBegunWithTheStorageNearlyFull() throws Exception {
        try {
            download(new WholePieces(cache,
                    into -> new CacheDataSink(into, CacheDataSink.DEFAULT_FRAGMENT_SIZE), Long.MAX_VALUE));
            fail("written without space");
        } catch (IOException expected) {
            assertTrue("told as a full storage", StorageFull.is(expected));
        }
        assertFalse(cache.isCached(KEY, 0, 1));
    }
}
