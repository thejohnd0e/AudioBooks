package link.intertop.audiobooks.reviews;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import link.intertop.audiobooks.CookesExeption;
import java.io.IOException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.After;
import org.junit.Test;

public class LivelibReviewSourceTest {

    private static final String SEARCH_HTML = "<html><body>"
            + "<div class=\"object-edition\">"
            + "  <div class=\"brow-title\"><a class=\"title\" href=\"/book/1016094523-piknik\">Пикник на обочине</a></div>"
            + "  <a class=\"description\" href=\"/author/102587\">Аркадий и Борис Стругацкие</a>"
            + "  <span class=\"rating-value\" itemprop=\"ratingValue\">4.4</span>"
            + "</div>"
            + "</body></html>";

    private static final String REVIEWS_HTML = "<html><body>"
            + "<span itemprop=\"ratingValue\">4.4</span>"
            + "<article class=\"review-card\">"
            + "  <a class=\"header-card-user__name\" href=\"/reader/ivan\">Иван</a>"
            + "  <span class=\"lenta-card__date\">12 февраля 2024</span>"
            + "  <span class=\"lenta-card__mymark\">5</span>"
            + "  <h3 class=\"lenta-card__title\">Классика</h3>"
            + "  <div id=\"lenta-card__text-review-escaped\"><p>Отличная книга.</p><p>Рекомендую.</p></div>"
            + "</article>"
            + "<a href=\"/book/1016094523-piknik/reviews~2\">Далее</a>"
            + "</body></html>";

    @Test
    public void parseSearchExtractsBookHitAndRating() {
        Document doc = Jsoup.parse(SEARCH_HTML, "https://www.livelib.ru/");
        LivelibReviewSource.SearchHit hit = LivelibReviewSource.parseSearch(
                doc, "Пикник на обочине", "Стругацкие");
        assertNotNull(hit);
        assertEquals("/book/1016094523-piknik", hit.path);
        assertEquals("https://www.livelib.ru/book/1016094523-piknik", hit.bookUrl);
        assertEquals(Double.valueOf(4.4), hit.rating);
    }

    @Test
    public void parseReviewsExtractsCardsAndNextPage() {
        Document doc = Jsoup.parse(REVIEWS_HTML, "https://www.livelib.ru/");
        LivelibReviewSource.SearchHit hit = new LivelibReviewSource.SearchHit(
                "/book/1016094523-piknik",
                "Пикник на обочине",
                "Аркадий и Борис Стругацкие",
                "https://www.livelib.ru/book/1016094523-piknik",
                null);
        BookReviewPage page = LivelibReviewSource.parseReviews(doc, hit, 1);

        assertEquals(ReviewSource.LIVELIB, page.source);
        assertEquals(Double.valueOf(4.4), page.bookRating);
        assertEquals(1, page.reviews.size());
        BookReview r = page.reviews.get(0);
        assertEquals("Иван", r.author);
        assertEquals("12 февраля 2024", r.date);
        assertEquals(Double.valueOf(5.0), r.rating);
        assertEquals("Классика", r.title);
        assertEquals("Отличная книга.\n\nРекомендую.", r.text);
        assertEquals("https://www.livelib.ru/book/1016094523-piknik/reviews~2", page.nextPageToken);
    }

    @Test
    public void parseReviewsTreatsUnconfirmedEmptyHtmlAsErrorAndConfirmedEmptyAsSuccess() {
        Document unconfirmed = Jsoup.parse("<html><body><h1>Глубокие воды</h1></body></html>");
        LivelibReviewSource.SearchHit hit = new LivelibReviewSource.SearchHit(
                "/book/1", "Книга", "Автор", "https://www.livelib.ru/book/1", 4.0);
        BookReviewPage errorPage = LivelibReviewSource.parseReviews(unconfirmed, hit, 1);
        assertFalse(errorPage.isSuccess());

        Document confirmed = Jsoup.parse("<html><body><h1>Книга</h1><p>Пока нет рецензий</p></body></html>");
        BookReviewPage emptyPage = LivelibReviewSource.parseReviews(confirmed, hit, 1);
        assertTrue(emptyPage.isSuccess());
        assertTrue(emptyPage.reviews.isEmpty());
        assertNull(emptyPage.nextPageToken);
    }

    @Test
    public void parseCookieHeaderSplitsPairsOnFirstEquals() {
        java.util.Map<String, String> cookies = ReviewTextUtil.parseCookieHeader(
                "__ddg1_=abc; ll_sess=x=y=z; empty=; invalid");
        assertEquals(3, cookies.size());
        assertEquals("abc", cookies.get("__ddg1_"));
        assertEquals("x=y=z", cookies.get("ll_sess"));
        assertEquals("", cookies.get("empty"));
        assertTrue(ReviewTextUtil.parseCookieHeader(null).isEmpty());
    }

    @After
    public void clearLoader() {
        LivelibReviewSource.setPageLoader(null);
    }

    @Test
    public void fetchInitialFallsBackToPageLoaderWhenBlocked() throws IOException {
        LivelibReviewSource.setPageLoader((url, timeoutMs) -> {
            if (url.contains("/find/")) {
                return Jsoup.parse(SEARCH_HTML, "https://www.livelib.ru/");
            }
            if (url.contains("/reviews")) {
                return Jsoup.parse(REVIEWS_HTML, "https://www.livelib.ru/");
            }
            return null;
        });

        LivelibReviewSource source = new LivelibReviewSource() {
            @NonNull
            @Override
            protected Document fetchDirect(@NonNull String url, @NonNull String referer) throws IOException {
                throw new CookesExeption(url);
            }
        };

        BookReviewPage page = source.fetchInitial("Пикник на обочине", "Стругацкие");
        assertTrue(page.isSuccess());
        assertEquals(1, page.reviews.size());
        assertEquals("https://www.livelib.ru/book/1016094523-piknik/reviews~2", page.nextPageToken);
    }

    @Test
    public void fetchInitialReturnsBlockedWhenPageLoaderReturnsNull() throws IOException {
        LivelibReviewSource.setPageLoader((url, timeoutMs) -> null);

        LivelibReviewSource source = new LivelibReviewSource() {
            @NonNull
            @Override
            protected Document fetchDirect(@NonNull String url, @NonNull String referer) throws IOException {
                throw new CookesExeption(url);
            }
        };

        BookReviewPage page = source.fetchInitial("Пикник на обочине", "Стругацкие");
        assertTrue(page.blocked);
    }

    @Test
    public void matchesExpectedUrlPreventsStaleSearchDomForReviews() {
        assertFalse(HiddenWebPageLoader.matchesExpectedUrl(
                "https://www.livelib.ru/book/123/reviews",
                "https://www.livelib.ru/find/test"));
        assertTrue(HiddenWebPageLoader.matchesExpectedUrl(
                "https://www.livelib.ru/book/123/reviews",
                "https://www.livelib.ru/book/123/reviews"));
        assertTrue(HiddenWebPageLoader.matchesExpectedUrl(
                "https://www.livelib.ru/find/test",
                "https://www.livelib.ru/find/test"));
        assertTrue(HiddenWebPageLoader.matchesExpectedUrl(
                "https://www.livelib.ru/find/test",
                "https://www.livelib.ru/book/123-exact"));
        assertFalse(HiddenWebPageLoader.matchesExpectedUrl(
                "https://www.livelib.ru/find/test",
                "https://example.org/find/test"));
        assertFalse(HiddenWebPageLoader.matchesExpectedUrl(
                "https://www.livelib.ru/book/123/reviews-slug/~2",
                "https://www.livelib.ru/book/123/reviews-slug"));
        assertTrue(HiddenWebPageLoader.matchesExpectedUrl(
                "https://www.livelib.ru/book/123/reviews-slug/~2",
                "https://www.livelib.ru/book/123/reviews-slug/~2"));
    }

    @Test
    public void parseReviewsExtracts2026PostConstructorMarkupAndValidatesNextPage() {
        String modernHtml = "<html><body>"
                + "<article class=\"x123_PostConstructorReview\">"
                + "  <a href=\"/reader/avatar_only\"><img src=\"av.jpg\"/></a>"
                + "  <a class=\"ab_PostConstructorUserLink\" href=\"/reader/elena\">Елена</a>"
                + "  <span class=\"ab_PostConstructorUserCreated\">05 декабря 2026</span>"
                + "  <h2 class=\"ab_ReviewContainerTitle\">Психологический триллер</h2>"
                + "  <div class=\"ab_ReviewTextContent\"><p>Напряжённо до финала.</p><p>Советую.</p></div>"
                + "</article>"
                + "<a href=\"https://evil.example/book/1016094523/reviews-slug/~2\">2</a>"
                + "<a href=\"/book/9999999/reviews-other/~2\">2</a>"
                + "<a href=\"/book/1016094523/reviews-glubokie-vody/~2\">2</a>"
                + "</body></html>";
        Document doc = Jsoup.parse(modernHtml, "https://www.livelib.ru/book/1016094523/reviews-glubokie-vody");
        LivelibReviewSource.SearchHit hit = new LivelibReviewSource.SearchHit(
                "/book/1016094523-glubokie-vody",
                "Глубокие воды",
                "Патриция Хайсмит",
                "https://www.livelib.ru/book/1016094523-glubokie-vody",
                4.1);

        assertEquals(
                "https://www.livelib.ru/book/1016094523/reviews-glubokie-vody",
                LivelibReviewSource.buildReviewsUrl(hit.bookUrl));

        BookReviewPage page = LivelibReviewSource.parseReviews(doc, hit, 1);
        assertTrue(page.isSuccess());
        assertEquals(1, page.reviews.size());
        BookReview r = page.reviews.get(0);
        assertEquals("Елена", r.author);
        assertEquals("05 декабря 2026", r.date);
        assertNull(r.rating);
        assertEquals("Психологический триллер", r.title);
        assertEquals("Напряжённо до финала.\n\nСоветую.", r.text);
        assertEquals(
                "https://www.livelib.ru/book/1016094523/reviews-glubokie-vody/~2",
                page.nextPageToken);
    }

    @Test
    public void parseReviewsSupportsSchemaOrgAndReviewItemFallback() {
        String schemaHtml = "<html><body>"
                + "<div class=\"review-item\" itemscope itemtype=\"http://schema.org/Review\">"
                + "  <span itemprop=\"author\">Мария</span>"
                + "  <time itemprop=\"datePublished\">01.05.2025</time>"
                + "  <span itemprop=\"ratingValue\">4.5</span>"
                + "  <span itemprop=\"name\">Захватывает</span>"
                + "  <div itemprop=\"reviewBody\"><p>Очень атмосферный детектив.</p></div>"
                + "</div>"
                + "</body></html>";
        Document doc = Jsoup.parse(schemaHtml, "https://www.livelib.ru/book/123/reviews");
        LivelibReviewSource.SearchHit hit = new LivelibReviewSource.SearchHit(
                "/book/123", "Глубокие воды", "Патриция Хайсмит",
                "https://www.livelib.ru/book/123", 4.3);
        BookReviewPage page = LivelibReviewSource.parseReviews(doc, hit, 1);
        assertEquals(1, page.reviews.size());
        BookReview r = page.reviews.get(0);
        assertEquals("Мария", r.author);
        assertEquals("01.05.2025", r.date);
        assertEquals(Double.valueOf(4.5), r.rating);
        assertEquals("Захватывает", r.title);
        assertEquals("Очень атмосферный детектив.", r.text);
    }

    @Test
    public void isLivelibHostRequiresExactDomainOrSubdomain() {
        assertTrue(LivelibReviewSource.isLivelibHost("https://livelib.ru/book/1"));
        assertTrue(LivelibReviewSource.isLivelibHost("https://www.livelib.ru/book/1"));
        assertTrue(LivelibReviewSource.isLivelibHost("https://m.livelib.ru/book/1"));
        assertFalse(LivelibReviewSource.isLivelibHost("https://notlivelib.ru/book/1"));
        assertFalse(LivelibReviewSource.isLivelibHost("https://livelib.ru.evil.com/book/1"));
        assertFalse(LivelibReviewSource.isLivelibHost("https://evil.example/livelib.ru"));
        assertFalse(LivelibReviewSource.isLivelibHost(null));
        assertFalse(LivelibReviewSource.isLivelibHost(""));
    }
}
