package link.intertop.audiobooks.reviews;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.CookesExeption;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.net.RateLimitedException;
import link.intertop.audiobooks.net.SiteHttp;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Connection;
import org.jsoup.HttpStatusException;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

/**
 * Fetches text-book matches and reviews from LiveLib HTML pages with soft anti-bot fallback.
 */
public class LivelibReviewSource implements ReviewSourceClient {

    public static final String SITE_BASE = "https://www.livelib.ru";
    private static final String KEY_COOKIES = "livelib_cookies";
    private static final String KEY_USER_AGENT = "livelib_user_agent";
    private static final double MIN_MATCH_SCORE = 0.35;
    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+(?:[.,]\\d+)?)");
    /** A book has a page of its edition (/book/), a story never printed alone only one of the work (/work/). */
    private static final Pattern BOOK_ID_SLUG_PATTERN = Pattern.compile("/(book|work)/(\\d+)-([^/?#]+)");
    private static final Pattern BOOK_ID_PATTERN = Pattern.compile("/(?:book|work)/(\\d+)");
    private static final Pattern PAGE_NUM_PATTERN = Pattern.compile("(?:~|/reviews~)(\\d+)(?:$|[/?#])");
    private static final int MAX_OFFERED_PAGES = 10;
    private static final long PAGE_LOADER_TIMEOUT_MS = 25_000L;

    /** What a page of search results has at least one of. */
    public static final String FOUND_SELECTOR = ".object-edition, a[href^=\"/book/\"], a[href^=\"/work/\"]";
    static final String CARD_SELECTOR =
            "article[class*=\"_PostConstructorReview\"], article.review-card, .review-card, .lenta-card, .review-item, [itemtype*=\"Review\"]";
    static final String TEXT_SELECTOR =
            "div[class*=\"_ReviewTextContent\"], [id*=\"text-review\"], [itemprop=\"reviewBody\"], .lenta-card__text, .review-card__text, .review-text, .review-txt";
    static final String AUTHOR_SELECTOR =
            "a[class*=\"_PostConstructorUserLink\"], .header-card-user__name, .lenta-card__author, [itemprop=\"author\"], .review-user";
    static final String DATE_SELECTOR =
            "[class*=\"_PostConstructorUserCreated\"], .lenta-card__date, .header-card-user__date, [itemprop=\"datePublished\"], time";
    static final String TITLE_SELECTOR =
            "h2[class*=\"_ReviewContainerTitle\"], .lenta-card__title, [itemprop=\"name\"], .review-title, h3";
    static final String MARK_SELECTOR =
            ".lenta-card__mymark, [itemprop=\"ratingValue\"], .rating-value, .review-mark";

    private static final String[] EMPTY_REVIEWS_MARKERS = {
            "пока нет рецензий",
            "ещё нет рецензий",
            "еще нет рецензий",
            "рецензий пока нет",
            "рецензий не найдено",
            "отзывов пока нет",
            "написать первую рецензию"
    };

    public interface PageLoader {
        /** Loads {@code url} in a real browser engine; returns the parsed page, or null if it stayed on a challenge / timed out. */
        @Nullable
        Document load(@NonNull String url, long timeoutMs) throws IOException;
    }

    private static volatile PageLoader sPageLoader;
    private static volatile boolean sClearanceLoaded;
    @NonNull
    private static volatile String sCookiesHeader = "";
    @NonNull
    private static volatile String sUserAgent = "";
    private static final Map<String, Document> OFFERED_PAGES = Collections.synchronizedMap(
            new LinkedHashMap<String, Document>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Document> eldest) {
                    return size() > MAX_OFFERED_PAGES;
                }
            });

    public static void setPageLoader(@Nullable PageLoader loader) {
        sPageLoader = loader;
    }

    @Nullable
    public static PageLoader pageLoader() {
        return sPageLoader;
    }

    public static void loadClearance(@NonNull Context context) {
        if (sClearanceLoaded) {
            return;
        }
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
        String cookies = prefs.getString(KEY_COOKIES, "");
        String ua = prefs.getString(KEY_USER_AGENT, "");
        sCookiesHeader = cookies == null ? "" : cookies;
        sUserAgent = ua == null ? "" : ua;
        sClearanceLoaded = true;
    }

    public static void saveClearance(
            @NonNull Context context,
            @Nullable String cookieHeader,
            @Nullable String userAgent) {
        String cleanCookies = cookieHeader == null ? "" : cookieHeader.trim();
        String cleanUa = userAgent == null ? "" : userAgent.trim();
        sCookiesHeader = cleanCookies;
        sUserAgent = cleanUa;
        sClearanceLoaded = true;
        PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .edit()
                .putString(KEY_COOKIES, cleanCookies)
                .putString(KEY_USER_AGENT, cleanUa)
                .apply();
    }

    public static void offerPage(@NonNull String url, @NonNull Document doc) {
        OFFERED_PAGES.put(url, doc);
    }

    @Nullable
    static Document takeOfferedPage(@NonNull String url) {
        return OFFERED_PAGES.remove(url);
    }

    static final class SearchHit {
        final String path;
        final String title;
        final String author;
        final String bookUrl;
        @Nullable final Double rating;

        SearchHit(String path, String title, String author, String bookUrl, @Nullable Double rating) {
            this.path = path;
            this.title = title;
            this.author = author;
            this.bookUrl = bookUrl;
            this.rating = rating;
        }
    }

    @NonNull
    @Override
    public ReviewSource source() {
        return ReviewSource.LIVELIB;
    }

    @NonNull
    @Override
    public BookReviewPage fetchInitial(@NonNull String bookTitle, @NonNull String bookAuthor) throws IOException {
        String query = BookQueryNormalizer.buildQuery(bookTitle, bookAuthor);
        if (query.isEmpty()) {
            return BookReviewPage.notFound(ReviewSource.LIVELIB, SITE_BASE);
        }
        String searchUrl = buildSearchUrl(query);
        String activeFallbackUrl = searchUrl;
        try {
            SearchHit hit = search(searchUrl, bookTitle, bookAuthor);
            if (hit == null) {
                String cleanTitle = BookQueryNormalizer.cleanTitle(bookTitle);
                if (!cleanTitle.isEmpty() && !cleanTitle.equals(query)) {
                    hit = search(buildSearchUrl(cleanTitle), bookTitle, bookAuthor);
                }
            }
            if (hit == null) {
                return BookReviewPage.notFound(ReviewSource.LIVELIB, searchUrl);
            }
            activeFallbackUrl = buildReviewsUrl(hit.bookUrl);
            Document reviewsDoc;
            try {
                reviewsDoc = fetchDocument(activeFallbackUrl, searchUrl);
            } catch (HttpStatusException e) {
                if (e.getStatusCode() != 404) {
                    throw e;
                }
                return withoutReviews(hit); // nobody has written about this story yet, so it has no such page
            }
            return parseReviews(reviewsDoc, hit, 1);
        } catch (CookesExeption | RateLimitedException e) {
            return BookReviewPage.blocked(ReviewSource.LIVELIB, activeFallbackUrl);
        } catch (HttpStatusException e) {
            if (e.getStatusCode() == 403 || e.getStatusCode() == 429) {
                return BookReviewPage.blocked(ReviewSource.LIVELIB, activeFallbackUrl);
            }
            throw e;
        }
    }

    @NonNull
    @Override
    public BookReviewPage fetchNextPage(@NonNull BookReviewPage current) throws IOException {
        if (current.nextPageToken == null || current.nextPageToken.isEmpty() || current.bookUrl == null) {
            return current;
        }
        String token = current.nextPageToken.trim();
        String pageUrl;
        int page;
        if (token.startsWith("http://") || token.startsWith("https://")) {
            if (!isLivelibHost(token)) {
                return current;
            }
            pageUrl = token;
            page = extractPageNumber(pageUrl);
            if (page <= 1) {
                return current;
            }
        } else {
            try {
                page = Integer.parseInt(token);
            } catch (NumberFormatException e) {
                return current;
            }
            pageUrl = buildReviewsUrl(current.bookUrl) + "/~" + page;
        }
        String path = current.bookUrl.startsWith(SITE_BASE)
                ? current.bookUrl.substring(SITE_BASE.length())
                : current.bookUrl;
        SearchHit hit = new SearchHit(
                path,
                current.matchedTitle != null ? current.matchedTitle : "",
                current.matchedAuthor != null ? current.matchedAuthor : "",
                current.bookUrl,
                current.bookRating
        );
        try {
            Document doc = fetchDocument(pageUrl, buildReviewsUrl(current.bookUrl));
            return parseReviews(doc, hit, page);
        } catch (CookesExeption | RateLimitedException e) {
            return BookReviewPage.blocked(ReviewSource.LIVELIB, pageUrl);
        } catch (HttpStatusException e) {
            if (e.getStatusCode() == 403 || e.getStatusCode() == 429) {
                return BookReviewPage.blocked(ReviewSource.LIVELIB, pageUrl);
            }
            throw e;
        }
    }

    @Nullable
    private SearchHit search(@NonNull String url, @NonNull String targetTitle, @NonNull String targetAuthor)
            throws IOException {
        Document doc = fetchDocument(url, SITE_BASE + "/");
        return PenNames.find(targetAuthor, author -> parseSearch(doc, targetTitle, author));
    }

    @NonNull
    protected Document fetchDocument(@NonNull String url, @NonNull String referer) throws IOException {
        Document offered = takeOfferedPage(url);
        if (offered != null) {
            return offered;
        }
        RuntimeException blockedRuntime = null;
        IOException blockedIo = null;
        try {
            return fetchDirect(url, referer);
        } catch (CookesExeption e) {
            blockedRuntime = e;
        } catch (RateLimitedException e) {
            blockedIo = e;
        } catch (HttpStatusException e) {
            if (e.getStatusCode() != 403 && e.getStatusCode() != 429) {
                throw e;
            }
            blockedIo = e;
        }
        PageLoader loader = sPageLoader;
        if (loader != null) {
            Document doc = loader.load(url, PAGE_LOADER_TIMEOUT_MS);
            if (doc != null) {
                return doc;
            }
        }
        if (blockedRuntime != null) {
            throw blockedRuntime;
        }
        throw blockedIo;
    }

    @NonNull
    protected Document fetchDirect(@NonNull String url, @NonNull String referer) throws IOException {
        Connection connection = SiteHttp.connect(url).referrer(referer);
        String ua = sUserAgent;
        if (!ua.isEmpty()) {
            SiteHttp.asBrowser(connection, ua);
        }
        Map<String, String> cookies = ReviewTextUtil.parseCookieHeader(sCookiesHeader);
        if (!cookies.isEmpty()) {
            connection.cookies(cookies);
        }
        return SiteHttp.parse(SiteHttp.execute(connection));
    }

    static boolean isLivelibHost(@Nullable String url) {
        if (url == null || url.isEmpty()) {
            return false;
        }
        String host = Url.hostOf(url).toLowerCase(Locale.ROOT);
        return "livelib.ru".equals(host) || host.endsWith(".livelib.ru");
    }

    @NonNull
    static String buildSearchUrl(@NonNull String query) {
        return SITE_BASE + "/find/" + ReviewTextUtil.urlEncode(query);
    }

    @NonNull
    static String buildReviewsUrl(@NonNull String bookUrl) {
        Matcher m = BOOK_ID_SLUG_PATTERN.matcher(bookUrl);
        if (m.find()) {
            return SITE_BASE + "/" + m.group(1) + "/" + m.group(2) + "/reviews-" + m.group(3);
        }
        if (bookUrl.contains("/reviews")) {
            return bookUrl;
        }
        return bookUrl + "/reviews";
    }

    @NonNull
    static String extractBookId(@Nullable String url) {
        if (url == null || url.isEmpty()) {
            return "";
        }
        Matcher m = BOOK_ID_PATTERN.matcher(url);
        return m.find() ? m.group(1) : "";
    }

    static int extractPageNumber(@Nullable String url) {
        if (url == null || url.isEmpty()) {
            return 1;
        }
        Matcher m = PAGE_NUM_PATTERN.matcher(url);
        if (!m.find()) {
            return 1;
        }
        try {
            return Math.max(1, Integer.parseInt(m.group(1)));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    public static boolean hasReviewCardWithText(@NonNull Document doc) {
        for (Element card : doc.select(CARD_SELECTOR)) {
            Element textEl = card.selectFirst(TEXT_SELECTOR);
            if (textEl != null && !extractElementText(textEl).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasConfirmedNoReviews(@NonNull Document doc) {
        if (SiteHttp.isChallenge(null, doc.title()) || doc.selectFirst("#ddg-l10n-title") != null) {
            return false;
        }
        String text = doc.text().toLowerCase(Locale.ROOT).replace('ё', 'е');
        for (String marker : EMPTY_REVIEWS_MARKERS) {
            if (text.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    static String extractNextPageUrl(@NonNull Document doc, @NonNull String bookId, int currentPage) {
        int nextPage = currentPage + 1;
        Elements candidates = doc.select(
                "a[href*=\"/~" + nextPage + "\"], a[href*=\"/reviews~" + nextPage
                        + "\"], a.pagination__page--next, a[title*=\"Следующая\"]");
        for (Element link : candidates) {
            String abs = link.absUrl("href");
            if (abs.isEmpty()) {
                String rawHref = link.attr("href").trim();
                if (rawHref.startsWith("/")) {
                    abs = SITE_BASE + rawHref;
                }
            }
            if (abs.isEmpty()) {
                continue;
            }
            if (!isLivelibHost(abs)) {
                continue;
            }
            if (!bookId.isEmpty() && !bookId.equals(extractBookId(abs))) {
                continue;
            }
            if (abs.contains("/~" + nextPage) || abs.contains("/reviews~" + nextPage)
                    || extractPageNumber(abs) == nextPage) {
                return abs;
            }
        }
        return null;
    }

    @Nullable
    static SearchHit parseSearch(
            @NonNull Document doc,
            @NonNull String targetTitle,
            @NonNull String targetAuthor) {
        Elements cards = doc.select(".object-edition");
        SearchHit best = null;
        double bestScore = MIN_MATCH_SCORE - 0.0001;
        boolean read = false;

        for (Element card : cards) {
            Element titleLink = card.selectFirst(".brow-title a.title, a.brow-book-name, a.title[href*=\"/book/\"],"
                    + " a[href^=\"/book/\"], a[href^=\"/work/\"]");
            if (titleLink == null) {
                continue;
            }
            String href = normalizeBookPath(titleLink.attr("href"));
            Element nameLink = card.selectFirst(".brow-title a.title, a.brow-book-name");
            String title = (nameLink == null ? titleLink : nameLink).text().trim();
            if (title.isEmpty()) {
                title = titleLink.attr("title").trim(); // the cover's: "Автор - Название"
            }
            if (href == null || title.isEmpty()) {
                continue;
            }
            read = true;
            Element authorEl = card.selectFirst("a.description, a[href*=\"/author/\"], .brow-book-author");
            String author = authorEl != null ? authorEl.text().trim() : "";

            double score = BookQueryNormalizer.scoreMatch(targetTitle, targetAuthor, title, author);
            if (score >= MIN_MATCH_SCORE && score > bestScore) {
                bestScore = score;
                Element ratingEl = card.selectFirst("[itemprop=\"ratingValue\"], .rating-value");
                Double rating = parseDouble(ratingEl != null ? ratingEl.text() : null);
                best = new SearchHit(href, title, author, SITE_BASE + href, rating);
            }
        }

        if (read) {
            return best; // with the author compared: the links below tell the title only
        }

        // Fallback if LiveLib changes card wrapper classes.
        for (Element link : doc.select("a[href^=\"/book/\"], a[href^=\"/work/\"]")) {
            String href = normalizeBookPath(link.attr("href"));
            String title = link.text().trim();
            if (href == null || title.isEmpty()) {
                continue;
            }
            double score = BookQueryNormalizer.scoreMatch(targetTitle, "", title, "");
            if (score >= MIN_MATCH_SCORE && score > bestScore) {
                bestScore = score;
                best = new SearchHit(href, title, "", SITE_BASE + href, null);
            }
        }
        return best;
    }

    @NonNull
    private static BookReviewPage withoutReviews(@NonNull SearchHit hit) {
        return new BookReviewPage(ReviewSource.LIVELIB, hit.title, hit.author, hit.bookUrl, hit.rating,
                ReviewSource.LIVELIB.ratingScale, 0, new ArrayList<>(), null, false, false, null);
    }

    @NonNull
    static BookReviewPage parseReviews(@NonNull Document doc, @NonNull SearchHit hit, int page) {
        Double pageRating = hit.rating;
        if (pageRating == null) {
            Element ratingEl = doc.selectFirst("[itemprop=\"ratingValue\"], .bc-rating-medium, .rating-value");
            pageRating = parseDouble(ratingEl != null ? ratingEl.text() : null);
        }

        Elements cards = doc.select(CARD_SELECTOR);
        List<BookReview> reviews = new ArrayList<>();
        Set<String> seenBodies = new HashSet<>();
        for (Element card : cards) {
            Element textEl = card.selectFirst(TEXT_SELECTOR);
            String body = textEl != null ? extractElementText(textEl) : "";
            if (body.isEmpty() || !seenBodies.add(body)) {
                continue;
            }
            String author = extractReviewAuthor(card);

            Element dateEl = card.selectFirst(DATE_SELECTOR);
            String date = dateEl != null ? dateEl.text().trim() : "";

            Element markEl = card.selectFirst(MARK_SELECTOR);
            Double mark = parseDouble(markEl != null ? markEl.text() : null);
            if (mark != null && (mark <= 0 || mark > ReviewSource.LIVELIB.ratingScale)) {
                mark = null;
            }

            Element titleEl = card.selectFirst(TITLE_SELECTOR);
            String title = titleEl != null && !titleEl.text().trim().isEmpty()
                    ? titleEl.text().trim() : null;

            reviews.add(new BookReview(
                    author,
                    date,
                    mark,
                    ReviewSource.LIVELIB.ratingScale,
                    title,
                    body,
                    0,
                    ReviewSource.LIVELIB
            ));
        }

        try {
            Log.d("LivelibReviewSource", "parseReviews url=" + doc.location()
                    + " cards=" + cards.size() + " parsed=" + reviews.size());
        } catch (RuntimeException ignored) {
            // Unmocked android.util.Log in JVM unit tests.
        }

        if (reviews.isEmpty() && !hasConfirmedNoReviews(doc)) {
            return BookReviewPage.error(
                    ReviewSource.LIVELIB,
                    "Reviews not found in HTML",
                    buildReviewsUrl(hit.bookUrl));
        }

        String nextToken = reviews.isEmpty()
                ? null
                : extractNextPageUrl(doc, extractBookId(hit.bookUrl), page);

        return new BookReviewPage(
                ReviewSource.LIVELIB,
                hit.title,
                hit.author,
                hit.bookUrl,
                pageRating,
                ReviewSource.LIVELIB.ratingScale,
                0,
                reviews,
                nextToken,
                false,
                false,
                null
        );
    }

    @NonNull
    private static String extractReviewAuthor(@NonNull Element card) {
        Element authorEl = card.selectFirst(AUTHOR_SELECTOR);
        if (authorEl != null && !authorEl.text().trim().isEmpty()) {
            return authorEl.text().trim();
        }
        // Fallback for older cards: skip empty avatar <a href="/reader/..."> links first.
        for (Element link : card.select("a[href*=\"/reader/\"]")) {
            String text = link.text().trim();
            if (!text.isEmpty()) {
                return text;
            }
        }
        return "Читатель";
    }

    @Nullable
    static String normalizeBookPath(@Nullable String href) {
        if (href == null || href.isEmpty()) {
            return null;
        }
        String path = href;
        if (path.startsWith(SITE_BASE)) {
            path = path.substring(SITE_BASE.length());
        }
        if (!path.startsWith("/book/") && !path.startsWith("/work/")) {
            return null;
        }
        int q = path.indexOf('?');
        if (q >= 0) {
            path = path.substring(0, q);
        }
        int hash = path.indexOf('#');
        if (hash >= 0) {
            path = path.substring(0, hash);
        }
        if (path.endsWith("/editions") || path.endsWith("/quotes") || path.endsWith("/reviews")) {
            return null;
        }
        if (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    @NonNull
    private static String extractElementText(@NonNull Element el) {
        Elements paragraphs = el.select("p");
        if (paragraphs.isEmpty()) {
            return ReviewTextUtil.normalizeParagraphs(el.text());
        }
        StringBuilder sb = new StringBuilder();
        for (Element p : paragraphs) {
            String t = p.text().trim();
            if (!t.isEmpty()) {
                if (sb.length() > 0) {
                    sb.append("\n\n");
                }
                sb.append(t);
            }
        }
        if (sb.length() == 0) {
            return ReviewTextUtil.normalizeParagraphs(el.text());
        }
        return ReviewTextUtil.normalizeParagraphs(sb.toString());
    }

    @Nullable
    private static Double parseDouble(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        Matcher m = NUMBER_PATTERN.matcher(text);
        if (!m.find()) {
            return null;
        }
        try {
            return Double.parseDouble(m.group(1).replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
