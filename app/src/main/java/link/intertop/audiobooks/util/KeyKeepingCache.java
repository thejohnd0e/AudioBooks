package link.intertop.audiobooks.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.datasource.cache.ContentMetadata;
import androidx.media3.datasource.cache.ContentMetadataMutations;
import java.io.File;
import java.util.NavigableSet;
import java.util.Set;

/**
 * The download cache as the downloaders see it: a removed HLS download leaves its AES-128 key behind. A site may have
 * one key for all its books (akniga's {@code /datakeys/enc.key}), and Media3 removes it with the first of them: the
 * others, downloaded already, could then be neither played without a network nor saved into files. A key is 16 bytes,
 * as no other resource is.
 */
@OptIn(markerClass = UnstableApi.class)
final class KeyKeepingCache implements Cache {

    static final int KEY_BYTES = 16;

    private final Cache cache;

    KeyKeepingCache(@NonNull Cache cache) {
        this.cache = cache;
    }

    @Override
    public void removeResource(@NonNull String key) {
        if (cache.getCachedBytes(key, 0, C.LENGTH_UNSET) != KEY_BYTES) {
            cache.removeResource(key);
        }
    }

    // ---------------------------------------------------------------- the rest as it is

    @Override
    public long getUid() {
        return cache.getUid();
    }

    @Override
    public void release() {
        cache.release();
    }

    @NonNull
    @Override
    public NavigableSet<CacheSpan> addListener(@NonNull String key, @NonNull Listener listener) {
        return cache.addListener(key, listener);
    }

    @Override
    public void removeListener(@NonNull String key, @NonNull Listener listener) {
        cache.removeListener(key, listener);
    }

    @NonNull
    @Override
    public NavigableSet<CacheSpan> getCachedSpans(@NonNull String key) {
        return cache.getCachedSpans(key);
    }

    @NonNull
    @Override
    public Set<String> getKeys() {
        return cache.getKeys();
    }

    @Override
    public long getCacheSpace() {
        return cache.getCacheSpace();
    }

    @NonNull
    @Override
    public CacheSpan startReadWrite(@NonNull String key, long position, long length)
            throws InterruptedException, CacheException {
        return cache.startReadWrite(key, position, length);
    }

    @Nullable
    @Override
    public CacheSpan startReadWriteNonBlocking(@NonNull String key, long position, long length)
            throws CacheException {
        return cache.startReadWriteNonBlocking(key, position, length);
    }

    @NonNull
    @Override
    public File startFile(@NonNull String key, long position, long length) throws CacheException {
        return cache.startFile(key, position, length);
    }

    @Override
    public void commitFile(@NonNull File file, long length) throws CacheException {
        cache.commitFile(file, length);
    }

    @Override
    public void releaseHoleSpan(@NonNull CacheSpan holeSpan) {
        cache.releaseHoleSpan(holeSpan);
    }

    @Override
    public void removeSpan(@NonNull CacheSpan span) {
        cache.removeSpan(span);
    }

    @Override
    public boolean isCached(@NonNull String key, long position, long length) {
        return cache.isCached(key, position, length);
    }

    @Override
    public long getCachedLength(@NonNull String key, long position, long length) {
        return cache.getCachedLength(key, position, length);
    }

    @Override
    public long getCachedBytes(@NonNull String key, long position, long length) {
        return cache.getCachedBytes(key, position, length);
    }

    @Override
    public void applyContentMetadataMutations(@NonNull String key, @NonNull ContentMetadataMutations mutations)
            throws CacheException {
        cache.applyContentMetadataMutations(key, mutations);
    }

    @NonNull
    @Override
    public ContentMetadata getContentMetadata(@NonNull String key) {
        return cache.getContentMetadata(key);
    }
}
