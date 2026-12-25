package link.intertop.audiobooks.reviews;

import static org.junit.Assert.assertEquals;

import androidx.annotation.NonNull;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class BookReviewsRepositoryTest {

    private static BookReview review(ReviewSource source, String text) {
        return new BookReview("Автор", "01.01.2025", 5.0, source.ratingScale, null, text, 0, source);
    }

    private static BookReviewPage successPage(ReviewSource source, String nextToken, String... texts) {
        java.util.List<BookReview> list = new java.util.ArrayList<>();
        for (String t : texts) {
            list.add(review(source, t));
        }
        return new BookReviewPage(
                source, "Книга", "Автор", "https://example.org", 4.5,
                source.ratingScale, 10, list, nextToken, false, false, null);
    }

    @Test
    public void loadWithFallbackSkipsNotFoundAndBlockedAndCachesResult() {
        AtomicInteger litresCalls = new AtomicInteger();
        AtomicInteger fantlabCalls = new AtomicInteger();

        Map<ReviewSource, ReviewSourceClient> clients = new EnumMap<>(ReviewSource.class);
        clients.put(ReviewSource.LITRES, new ReviewSourceClient() {
            @NonNull @Override public ReviewSource source() { return ReviewSource.LITRES; }
            @NonNull @Override public BookReviewPage fetchInitial(@NonNull String t, @NonNull String a) {
                litresCalls.incrementAndGet();
                return BookReviewPage.notFound(ReviewSource.LITRES, "https://litres.ru");
            }
            @NonNull @Override public BookReviewPage fetchNextPage(@NonNull BookReviewPage c) { return c; }
        });
        clients.put(ReviewSource.LIVELIB, new ReviewSourceClient() {
            @NonNull @Override public ReviewSource source() { return ReviewSource.LIVELIB; }
            @NonNull @Override public BookReviewPage fetchInitial(@NonNull String t, @NonNull String a) {
                return BookReviewPage.blocked(ReviewSource.LIVELIB, "https://livelib.ru");
            }
            @NonNull @Override public BookReviewPage fetchNextPage(@NonNull BookReviewPage c) { return c; }
        });
        clients.put(ReviewSource.FANTLAB, new ReviewSourceClient() {
            @NonNull @Override public ReviewSource source() { return ReviewSource.FANTLAB; }
            @NonNull @Override public BookReviewPage fetchInitial(@NonNull String t, @NonNull String a) {
                fantlabCalls.incrementAndGet();
                return successPage(ReviewSource.FANTLAB, "2", "Рецензия 1");
            }
            @NonNull @Override public BookReviewPage fetchNextPage(@NonNull BookReviewPage c) {
                return successPage(ReviewSource.FANTLAB, null, "Рецензия 2");
            }
        });

        BookReviewsRepository repo = new BookReviewsRepository(clients);
        BookReviewPage first = repo.loadWithFallback(
                "book-1", "Книга", "Автор",
                Arrays.asList(ReviewSource.LITRES, ReviewSource.LIVELIB, ReviewSource.FANTLAB))
                .blockingGet();

        assertEquals(ReviewSource.FANTLAB, first.source);
        assertEquals(1, first.reviews.size());
        assertEquals(1, litresCalls.get());
        assertEquals(1, fantlabCalls.get());

        // Cached loadSource should not call FantLab client again.
        BookReviewPage cached = repo.loadSource("book-1", "Книга", "Автор", ReviewSource.FANTLAB, false)
                .blockingGet();
        assertEquals(1, fantlabCalls.get());
        assertEquals(1, cached.reviews.size());

        // Pagination appends new review and updates cache.
        BookReviewPage page2 = repo.loadNextPage("book-1", cached).blockingGet();
        assertEquals(2, page2.reviews.size());
        BookReviewPage cachedAfterPage2 = repo.loadSource(
                "book-1", "Книга", "Автор", ReviewSource.FANTLAB, false).blockingGet();
        assertEquals(2, cachedAfterPage2.reviews.size());
    }

    @Test
    public void loadWithFallbackReturnsFirstResultWhenAllFailOrNotFound() {
        Map<ReviewSource, ReviewSourceClient> clients = new EnumMap<>(ReviewSource.class);
        clients.put(ReviewSource.LITRES, new ReviewSourceClient() {
            @NonNull @Override public ReviewSource source() { return ReviewSource.LITRES; }
            @NonNull @Override public BookReviewPage fetchInitial(@NonNull String t, @NonNull String a)
                    throws IOException {
                throw new IOException("timeout");
            }
            @NonNull @Override public BookReviewPage fetchNextPage(@NonNull BookReviewPage c) { return c; }
        });
        clients.put(ReviewSource.FANTLAB, new ReviewSourceClient() {
            @NonNull @Override public ReviewSource source() { return ReviewSource.FANTLAB; }
            @NonNull @Override public BookReviewPage fetchInitial(@NonNull String t, @NonNull String a) {
                return BookReviewPage.notFound(ReviewSource.FANTLAB, null);
            }
            @NonNull @Override public BookReviewPage fetchNextPage(@NonNull BookReviewPage c) { return c; }
        });

        BookReviewsRepository repo = new BookReviewsRepository(clients);
        BookReviewPage res = repo.loadWithFallback(
                "book-2", "Нет", "Нет",
                Arrays.asList(ReviewSource.LITRES, ReviewSource.FANTLAB))
                .blockingGet();

        assertEquals(ReviewSource.LITRES, res.source);
        assertEquals("timeout", res.errorMessage);
    }

    @Test
    public void loadWithFallbackPrefersEmptySuccessOverErrors() {
        Map<ReviewSource, ReviewSourceClient> clients = new EnumMap<>(ReviewSource.class);
        clients.put(ReviewSource.LITRES, new ReviewSourceClient() {
            @NonNull @Override public ReviewSource source() { return ReviewSource.LITRES; }
            @NonNull @Override public BookReviewPage fetchInitial(@NonNull String t, @NonNull String a) {
                return BookReviewPage.notFound(ReviewSource.LITRES, null);
            }
            @NonNull @Override public BookReviewPage fetchNextPage(@NonNull BookReviewPage c) { return c; }
        });
        clients.put(ReviewSource.FANTLAB, new ReviewSourceClient() {
            @NonNull @Override public ReviewSource source() { return ReviewSource.FANTLAB; }
            @NonNull @Override public BookReviewPage fetchInitial(@NonNull String t, @NonNull String a) {
                return new BookReviewPage(ReviewSource.FANTLAB, "Книга", "Автор", "https://fantlab.ru/work1",
                        8.0, 10, 5, Collections.emptyList(), null, false, false, null);
            }
            @NonNull @Override public BookReviewPage fetchNextPage(@NonNull BookReviewPage c) { return c; }
        });

        BookReviewsRepository repo = new BookReviewsRepository(clients);
        BookReviewPage res = repo.loadWithFallback(
                "book-3", "Книга", "Автор",
                Arrays.asList(ReviewSource.LITRES, ReviewSource.FANTLAB))
                .blockingGet();

        assertEquals(ReviewSource.FANTLAB, res.source);
        assertEquals("Книга", res.matchedTitle);
    }
}
