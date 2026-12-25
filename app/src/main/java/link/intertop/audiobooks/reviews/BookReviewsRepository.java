package link.intertop.audiobooks.reviews;

import androidx.annotation.NonNull;
import io.reactivex.Single;
import java.io.IOException;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Coordinates review loading across sources with bounded in-memory caching, priority fallback, and pagination.
 */
public class BookReviewsRepository {

    private static final int MAX_CACHE_ENTRIES = 30;
    private static final BookReviewsRepository SHARED = new BookReviewsRepository();

    private final Map<ReviewSource, ReviewSourceClient> clients;
    private final Map<String, BookReviewPage> cache = Collections.synchronizedMap(
            new LinkedHashMap<String, BookReviewPage>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, BookReviewPage> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });

    public BookReviewsRepository() {
        this(defaultClients());
    }

    public BookReviewsRepository(@NonNull Map<ReviewSource, ReviewSourceClient> clients) {
        this.clients = new EnumMap<>(ReviewSource.class);
        this.clients.putAll(clients);
    }

    @NonNull
    public static BookReviewsRepository shared() {
        return SHARED;
    }

    @NonNull
    private static Map<ReviewSource, ReviewSourceClient> defaultClients() {
        Map<ReviewSource, ReviewSourceClient> map = new EnumMap<>(ReviewSource.class);
        map.put(ReviewSource.LITRES, new LitresReviewSource());
        map.put(ReviewSource.FANTLAB, new FantlabReviewSource());
        map.put(ReviewSource.LIVELIB, new LivelibReviewSource());
        return map;
    }

    @NonNull
    public Single<BookReviewPage> loadWithFallback(
            @NonNull String bookKey,
            @NonNull String title,
            @NonNull String author,
            @NonNull List<ReviewSource> orderedSources) {
        return Single.fromCallable(() -> {
            if (orderedSources.isEmpty()) {
                return BookReviewPage.notFound(ReviewSource.LITRES, null);
            }
            BookReviewPage firstResult = null;
            BookReviewPage emptySuccessFallback = null;

            for (ReviewSource source : orderedSources) {
                BookReviewPage page = fetchOrCached(bookKey, title, author, source, false);
                if (firstResult == null) {
                    firstResult = page;
                }
                if (page.hasReviews()) {
                    return page;
                }
                if (page.isSuccess() && emptySuccessFallback == null) {
                    emptySuccessFallback = page;
                }
            }
            return emptySuccessFallback != null ? emptySuccessFallback : firstResult;
        });
    }

    @NonNull
    public Single<BookReviewPage> loadSource(
            @NonNull String bookKey,
            @NonNull String title,
            @NonNull String author,
            @NonNull ReviewSource source,
            boolean forceRefresh) {
        return Single.fromCallable(() -> fetchOrCached(bookKey, title, author, source, forceRefresh));
    }

    @NonNull
    public Single<BookReviewPage> loadNextPage(
            @NonNull String bookKey,
            @NonNull BookReviewPage current) {
        return Single.fromCallable(() -> {
            if (current.nextPageToken == null || current.nextPageToken.isEmpty()) {
                return current;
            }
            ReviewSourceClient client = clients.get(current.source);
            if (client == null) {
                return current;
            }
            BookReviewPage next = client.fetchNextPage(current);
            if (!next.isSuccess()) {
                return next;
            }
            BookReviewPage merged = current.appendPage(next);
            cache.put(cacheKey(bookKey, current.source), merged);
            return merged;
        });
    }

    @NonNull
    private BookReviewPage fetchOrCached(
            @NonNull String bookKey,
            @NonNull String title,
            @NonNull String author,
            @NonNull ReviewSource source,
            boolean forceRefresh) {
        String key = cacheKey(bookKey, source);
        if (!forceRefresh) {
            BookReviewPage cached = cache.get(key);
            if (cached != null) {
                return cached;
            }
        }
        ReviewSourceClient client = clients.get(source);
        if (client == null) {
            return BookReviewPage.error(source, "Source client missing", null);
        }
        try {
            BookReviewPage loaded = client.fetchInitial(title, author);
            if (loaded.isSuccess() || loaded.notFound) {
                cache.put(key, loaded);
            }
            return loaded;
        } catch (IOException | RuntimeException e) {
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            return BookReviewPage.error(source, msg, null);
        }
    }

    @NonNull
    static String cacheKey(@NonNull String bookKey, @NonNull ReviewSource source) {
        return bookKey + "|" + source.key;
    }
}
