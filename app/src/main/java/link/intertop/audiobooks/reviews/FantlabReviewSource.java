package link.intertop.audiobooks.reviews;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.net.RateLimitedException;
import link.intertop.audiobooks.net.SiteHttp;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.jsoup.Connection;
import org.jsoup.HttpStatusException;

/**
 * Fetches text-book matches and reviews from FantLab JSON API.
 */
public class FantlabReviewSource implements ReviewSourceClient {

    private static final String SITE_BASE = "https://fantlab.ru";
    private static final String API_BASE = "https://api.fantlab.ru";
    private static final double MIN_MATCH_SCORE = 0.35;
    private static final int DEFAULT_PAGE_SIZE = 15;
    private static final Pattern BBCODE_TAG = Pattern.compile("\\[/?[a-zA-Z0-9_*]+(?:=[^\\]]*)?\\]");

    static final class SearchHit {
        final long workId;
        final String title;
        final String author;
        final String bookUrl;
        @Nullable final Double rating;
        final int ratingsCount;

        SearchHit(long workId, String title, String author, String bookUrl,
                @Nullable Double rating, int ratingsCount) {
            this.workId = workId;
            this.title = title;
            this.author = author;
            this.bookUrl = bookUrl;
            this.rating = rating;
            this.ratingsCount = ratingsCount;
        }
    }

    @NonNull
    @Override
    public ReviewSource source() {
        return ReviewSource.FANTLAB;
    }

    @NonNull
    @Override
    public BookReviewPage fetchInitial(@NonNull String bookTitle, @NonNull String bookAuthor) throws IOException {
        String query = BookQueryNormalizer.buildQuery(bookTitle, bookAuthor);
        if (query.isEmpty()) {
            return BookReviewPage.notFound(ReviewSource.FANTLAB, SITE_BASE);
        }
        String fallbackSearchPage = SITE_BASE + "/search-main?searchstr=" + ReviewTextUtil.urlEncode(query);
        try {
            SearchHit hit = search(buildSearchUrl(query), bookTitle, bookAuthor);
            if (hit == null) {
                String cleanTitle = BookQueryNormalizer.cleanTitle(bookTitle);
                if (!cleanTitle.isEmpty() && !cleanTitle.equals(query)) {
                    hit = search(buildSearchUrl(cleanTitle), bookTitle, bookAuthor);
                }
            }
            if (hit == null) {
                return BookReviewPage.notFound(ReviewSource.FANTLAB, fallbackSearchPage);
            }
            String reviewsUrl = buildResponsesUrl(hit.workId, 1);
            String json = fetchJson(reviewsUrl);
            return parseReviews(json, hit, 1);
        } catch (RateLimitedException e) {
            return BookReviewPage.blocked(ReviewSource.FANTLAB, fallbackSearchPage);
        } catch (HttpStatusException e) {
            if (e.getStatusCode() == 403 || e.getStatusCode() == 429) {
                return BookReviewPage.blocked(ReviewSource.FANTLAB, fallbackSearchPage);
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
        long workId = extractWorkId(current.bookUrl);
        if (workId <= 0) {
            return current;
        }
        int page;
        try {
            page = Integer.parseInt(current.nextPageToken);
        } catch (NumberFormatException e) {
            return current;
        }
        SearchHit hit = new SearchHit(
                workId,
                current.matchedTitle != null ? current.matchedTitle : "",
                current.matchedAuthor != null ? current.matchedAuthor : "",
                current.bookUrl,
                current.bookRating,
                current.ratingsCount
        );
        try {
            String json = fetchJson(buildResponsesUrl(workId, page));
            return parseReviews(json, hit, page);
        } catch (RateLimitedException e) {
            return BookReviewPage.blocked(ReviewSource.FANTLAB, current.bookUrl);
        } catch (HttpStatusException e) {
            if (e.getStatusCode() == 403 || e.getStatusCode() == 429) {
                return BookReviewPage.blocked(ReviewSource.FANTLAB, current.bookUrl);
            }
            throw e;
        }
    }

    @Nullable
    private SearchHit search(@NonNull String url, @NonNull String targetTitle, @NonNull String targetAuthor)
            throws IOException {
        String json = fetchJson(url);
        return PenNames.find(targetAuthor, author -> parseSearch(json, targetTitle, author));
    }

    @NonNull
    protected String fetchJson(@NonNull String url) throws IOException {
        return loadJson(url);
    }

    @NonNull
    static String loadJson(@NonNull String url) throws IOException {
        Connection.Response response = SiteHttp.execute(
                SiteHttp.connect(url)
                        .ignoreContentType(true)
                        .header("Accept", "application/json, text/plain, */*"));
        SiteHttp.throwForStatus(response);
        return response.body();
    }

    @NonNull
    static String buildSearchUrl(@NonNull String query) {
        return API_BASE + "/search-works?q=" + ReviewTextUtil.urlEncode(query) + "&page=1";
    }

    @NonNull
    static String buildAuthorsUrl(@NonNull String author) {
        return API_BASE + "/search-autors?q=" + ReviewTextUtil.urlEncode(author) + "&page=1";
    }

    @NonNull
    static String buildResponsesUrl(long workId, int page) {
        return API_BASE + "/work/" + workId + "/responses?page=" + page + "&sort=rating";
    }

    static long extractWorkId(@NonNull String bookUrl) {
        int idx = bookUrl.lastIndexOf("/work");
        if (idx < 0) {
            return 0L;
        }
        String tail = bookUrl.substring(idx + "/work".length());
        int end = 0;
        while (end < tail.length() && Character.isDigit(tail.charAt(end))) {
            end++;
        }
        if (end == 0) {
            return 0L;
        }
        try {
            return Long.parseLong(tail.substring(0, end));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    @Nullable
    static SearchHit parseSearch(
            @NonNull String json,
            @NonNull String targetTitle,
            @NonNull String targetAuthor) {
        JsonElement rootEl = JsonParser.parseString(json);
        if (!rootEl.isJsonObject()) {
            return null;
        }
        JsonObject root = rootEl.getAsJsonObject();
        if (!root.has("matches") || !root.get("matches").isJsonArray()) {
            return null;
        }
        JsonArray matches = root.getAsJsonArray("matches");
        SearchHit best = null;
        double bestScore = MIN_MATCH_SCORE - 0.0001;

        for (JsonElement el : matches) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject item = el.getAsJsonObject();
            long workId = ReviewTextUtil.optLong(item, "work_id", 0L);
            String title = ReviewTextUtil.optString(item, "rusname");
            if (title == null || title.trim().isEmpty()) {
                title = ReviewTextUtil.optString(item, "name");
            }
            if (workId <= 0 || title == null || title.trim().isEmpty()) {
                continue;
            }
            String author = ReviewTextUtil.optString(item, "all_autor_rusname");
            if (author == null || author.trim().isEmpty()) {
                author = ReviewTextUtil.optString(item, "autor1_rusname");
            }
            if (author == null || author.trim().isEmpty()) {
                author = ReviewTextUtil.optString(item, "all_autor_name");
            }
            if (author == null) {
                author = "";
            }
            String other = null;
            double score = BookQueryNormalizer.scoreMatch(targetTitle, targetAuthor, title, author);
            // the names other translators gave it: "Скрытые покои" is "Внутренняя комната" as well
            String names = ReviewTextUtil.optString(item, "altname");
            for (String name : names == null ? new String[0] : names.split(";")) {
                double byName = BookQueryNormalizer.scoreMatch(targetTitle, targetAuthor, name, author);
                if (byName > score) {
                    score = byName;
                    other = name.trim();
                }
            }
            if (score >= MIN_MATCH_SCORE && score > bestScore) {
                bestScore = score;
                Double rating = ReviewTextUtil.optDoubleOrFirst(item, "midmark");
                if (rating == null || rating <= 0) {
                    rating = ReviewTextUtil.optDoubleOrFirst(item, "midmark_by_weight");
                }
                if (rating != null && rating <= 0) {
                    rating = null;
                }
                int count = ReviewTextUtil.optInt(item, "markcount", 0);
                best = new SearchHit(
                        workId,
                        other == null ? title.trim() : title.trim() + " (" + other + ")",
                        author.trim(),
                        SITE_BASE + "/work" + workId,
                        rating,
                        count
                );
            }
        }
        return best;
    }

    @NonNull
    static BookReviewPage parseReviews(@NonNull String json, @NonNull SearchHit hit, int page) {
        JsonElement rootEl = JsonParser.parseString(json);
        if (!rootEl.isJsonObject()) {
            return BookReviewPage.error(ReviewSource.FANTLAB, "Invalid JSON", hit.bookUrl);
        }
        JsonObject root = rootEl.getAsJsonObject();
        int totalCount = ReviewTextUtil.optInt(root, "total_count", 0);
        List<BookReview> reviews = new ArrayList<>();
        int rawItemsCount = 0;

        if (root.has("items") && root.get("items").isJsonArray()) {
            JsonArray items = root.getAsJsonArray("items");
            rawItemsCount = items.size();
            for (JsonElement el : items) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject item = el.getAsJsonObject();
                String body = cleanBbCode(ReviewTextUtil.optString(item, "response_text"));
                if (body.isEmpty()) {
                    continue;
                }
                String author = ReviewTextUtil.optString(item, "user_name");
                if (author == null || author.trim().isEmpty()) {
                    author = "Читатель";
                }
                String date = ReviewTextUtil.formatDate(ReviewTextUtil.optString(item, "response_date"));
                Double mark = ReviewTextUtil.optDouble(item, "mark");
                if (mark != null && mark <= 0) {
                    mark = null;
                }
                int votes = ReviewTextUtil.optInt(item, "response_votes", 0);
                reviews.add(new BookReview(
                        author.trim(),
                        date,
                        mark,
                        ReviewSource.FANTLAB.ratingScale,
                        null,
                        body,
                        votes,
                        ReviewSource.FANTLAB
                ));
            }
        }

        String nextPageToken = null;
        int pageSize = rawItemsCount > 0 ? rawItemsCount : DEFAULT_PAGE_SIZE;
        if (rawItemsCount > 0 && page * pageSize < totalCount) {
            nextPageToken = String.valueOf(page + 1);
        }

        return new BookReviewPage(
                ReviewSource.FANTLAB,
                hit.title,
                hit.author,
                hit.bookUrl,
                hit.rating,
                ReviewSource.FANTLAB.ratingScale,
                hit.ratingsCount,
                reviews,
                nextPageToken,
                false,
                false,
                null
        );
    }

    @NonNull
    static String cleanBbCode(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String stripped = BBCODE_TAG.matcher(raw).replaceAll("");
        return ReviewTextUtil.normalizeParagraphs(stripped);
    }
}
