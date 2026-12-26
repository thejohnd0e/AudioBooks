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
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

/**
 * Fetches text-book matches and reviews from LitRes JSON API.
 */
public class LitresReviewSource implements ReviewSourceClient {

    private static final String SITE_BASE = "https://www.litres.ru";
    private static final String API_BASE = "https://api.litres.ru/foundation";
    private static final double MIN_MATCH_SCORE = 0.35;
    private static final Pattern BR_TAG = Pattern.compile("(?i)<br\\s*/?>");
    private static final Pattern BLOCK_END_TAG = Pattern.compile("(?i)</(?:p|div|li|blockquote)>");

    static final class SearchHit {
        final long artId;
        final String title;
        final String author;
        final String bookUrl;
        @Nullable final Double rating;
        final int ratingsCount;

        SearchHit(long artId, String title, String author, String bookUrl,
                @Nullable Double rating, int ratingsCount) {
            this.artId = artId;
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
        return ReviewSource.LITRES;
    }

    @NonNull
    @Override
    public BookReviewPage fetchInitial(@NonNull String bookTitle, @NonNull String bookAuthor) throws IOException {
        String query = BookQueryNormalizer.buildQuery(bookTitle, bookAuthor);
        if (query.isEmpty()) {
            return BookReviewPage.notFound(ReviewSource.LITRES, SITE_BASE);
        }
        String searchUrl = buildSearchUrl(query);
        String fallbackSearchPage = SITE_BASE + "/search/?q=" + ReviewTextUtil.urlEncode(query);
        try {
            SearchHit hit = search(searchUrl, bookTitle, bookAuthor);
            if (hit == null) {
                String cleanTitle = BookQueryNormalizer.cleanTitle(bookTitle);
                if (!cleanTitle.isEmpty() && !cleanTitle.equals(query)) {
                    hit = search(buildSearchUrl(cleanTitle), bookTitle, bookAuthor);
                }
            }
            if (hit == null) {
                return BookReviewPage.notFound(ReviewSource.LITRES, fallbackSearchPage);
            }
            String reviewsUrl = API_BASE + "/api/arts/" + hit.artId + "/reviews?limit=20&o=popular";
            String json = fetchJson(reviewsUrl);
            return parseReviews(json, hit);
        } catch (RateLimitedException e) {
            return BookReviewPage.blocked(ReviewSource.LITRES, fallbackSearchPage);
        } catch (HttpStatusException e) {
            if (e.getStatusCode() == 403 || e.getStatusCode() == 429) {
                return BookReviewPage.blocked(ReviewSource.LITRES, fallbackSearchPage);
            }
            throw e;
        }
    }

    @NonNull
    @Override
    public BookReviewPage fetchNextPage(@NonNull BookReviewPage current) throws IOException {
        if (current.nextPageToken == null || current.nextPageToken.isEmpty()) {
            return current;
        }
        String url = resolveNextUrl(current.nextPageToken);
        SearchHit hit = new SearchHit(
                0L,
                current.matchedTitle != null ? current.matchedTitle : "",
                current.matchedAuthor != null ? current.matchedAuthor : "",
                current.bookUrl != null ? current.bookUrl : SITE_BASE,
                current.bookRating,
                current.ratingsCount
        );
        try {
            String json = fetchJson(url);
            return parseReviews(json, hit);
        } catch (RateLimitedException e) {
            return BookReviewPage.blocked(ReviewSource.LITRES, current.bookUrl);
        } catch (HttpStatusException e) {
            if (e.getStatusCode() == 403 || e.getStatusCode() == 429) {
                return BookReviewPage.blocked(ReviewSource.LITRES, current.bookUrl);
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
        Connection.Response response = SiteHttp.execute(
                SiteHttp.connect(url)
                        .ignoreContentType(true)
                        .header("Accept", "application/json, text/plain, */*"));
        SiteHttp.throwForStatus(response);
        return response.body();
    }

    @NonNull
    static String buildSearchUrl(@NonNull String query) {
        return API_BASE + "/api/search?q=" + ReviewTextUtil.urlEncode(query) + "&types=text_book&limit=5";
    }

    @NonNull
    static String resolveNextUrl(@NonNull String nextPage) {
        if (nextPage.startsWith("http://") || nextPage.startsWith("https://")) {
            return nextPage;
        }
        if (nextPage.startsWith("/api/")) {
            return API_BASE + nextPage;
        }
        if (nextPage.startsWith("/")) {
            return API_BASE + nextPage;
        }
        return API_BASE + "/" + nextPage;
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
        JsonObject payload = root.has("payload") && root.get("payload").isJsonObject()
                ? root.getAsJsonObject("payload") : null;
        if (payload == null || !payload.has("data") || !payload.get("data").isJsonArray()) {
            return null;
        }
        JsonArray data = payload.getAsJsonArray("data");
        SearchHit best = null;
        double bestScore = MIN_MATCH_SCORE - 0.0001;

        for (JsonElement el : data) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject wrapper = el.getAsJsonObject();
            JsonObject inst = wrapper.has("instance") && wrapper.get("instance").isJsonObject()
                    ? wrapper.getAsJsonObject("instance") : wrapper;
            long artId = ReviewTextUtil.optLong(inst, "id", 0L);
            String title = ReviewTextUtil.optString(inst, "title");
            if (artId <= 0 || title == null || title.trim().isEmpty()) {
                continue;
            }
            String author = extractAuthors(inst);
            double score = BookQueryNormalizer.scoreMatch(targetTitle, targetAuthor, title, author);
            if (score >= MIN_MATCH_SCORE && score > bestScore) {
                bestScore = score;
                String relUrl = ReviewTextUtil.optString(inst, "url");
                String fullUrl = relUrl != null && !relUrl.isEmpty()
                        ? (relUrl.startsWith("http") ? relUrl : SITE_BASE + relUrl)
                        : SITE_BASE + "/book/" + artId + "/";
                Double rating = null;
                int ratingsCount = 0;
                if (inst.has("rating") && inst.get("rating").isJsonObject()) {
                    JsonObject ratingObj = inst.getAsJsonObject("rating");
                    Double avg = ReviewTextUtil.optDouble(ratingObj, "rated_avg");
                    if (avg != null && avg > 0) {
                        rating = avg;
                    }
                    ratingsCount = ReviewTextUtil.optInt(ratingObj, "rated_total_count", 0);
                }
                best = new SearchHit(artId, title.trim(), author, fullUrl, rating, ratingsCount);
            }
        }
        return best;
    }

    @NonNull
    private static String extractAuthors(@NonNull JsonObject instance) {
        if (!instance.has("persons") || !instance.get("persons").isJsonArray()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (JsonElement el : instance.getAsJsonArray("persons")) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject person = el.getAsJsonObject();
            String role = ReviewTextUtil.optString(person, "role");
            if (role == null || "author".equalsIgnoreCase(role)) {
                String fullName = ReviewTextUtil.optString(person, "full_name");
                if (fullName != null && !fullName.trim().isEmpty()) {
                    if (sb.length() > 0) {
                        sb.append(", ");
                    }
                    sb.append(fullName.trim());
                }
            }
        }
        return sb.toString();
    }

    @NonNull
    static BookReviewPage parseReviews(@NonNull String json, @NonNull SearchHit hit) {
        JsonElement rootEl = JsonParser.parseString(json);
        if (!rootEl.isJsonObject()) {
            return BookReviewPage.error(ReviewSource.LITRES, "Invalid JSON", hit.bookUrl);
        }
        JsonObject root = rootEl.getAsJsonObject();
        JsonObject payload = root.has("payload") && root.get("payload").isJsonObject()
                ? root.getAsJsonObject("payload") : null;
        if (payload == null) {
            return BookReviewPage.error(ReviewSource.LITRES, "Empty payload", hit.bookUrl);
        }
        String nextPage = null;
        if (payload.has("pagination") && payload.get("pagination").isJsonObject()) {
            nextPage = ReviewTextUtil.optString(payload.getAsJsonObject("pagination"), "next_page");
        }
        List<BookReview> reviews = new ArrayList<>();
        if (payload.has("data") && payload.get("data").isJsonArray()) {
            for (JsonElement el : payload.getAsJsonArray("data")) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject item = el.getAsJsonObject();
                if (ReviewTextUtil.optBoolean(item, "is_removed_by_moderator", false)) {
                    continue;
                }
                String body = stripHtml(ReviewTextUtil.optString(item, "text"));
                if (body.isEmpty()) {
                    continue;
                }
                String author = ReviewTextUtil.optString(item, "user_display_name");
                if (author == null || author.trim().isEmpty()) {
                    author = "Читатель";
                }
                String date = ReviewTextUtil.formatDate(ReviewTextUtil.optString(item, "created_at"));
                Double itemRating = ReviewTextUtil.optDouble(item, "item_rating");
                if (itemRating == null) {
                    itemRating = ReviewTextUtil.optDouble(item, "item_mark");
                }
                if (itemRating != null && itemRating <= 0) {
                    itemRating = null;
                }
                String caption = ReviewTextUtil.optString(item, "caption");
                if (caption != null && caption.trim().isEmpty()) {
                    caption = null;
                }
                int likes = ReviewTextUtil.optInt(item, "likes_count", 0);
                reviews.add(new BookReview(
                        author.trim(),
                        date,
                        itemRating,
                        ReviewSource.LITRES.ratingScale,
                        caption != null ? caption.trim() : null,
                        body,
                        likes,
                        ReviewSource.LITRES
                ));
            }
        }
        return new BookReviewPage(
                ReviewSource.LITRES,
                hit.title,
                hit.author,
                hit.bookUrl,
                hit.rating,
                ReviewSource.LITRES.ratingScale,
                hit.ratingsCount,
                reviews,
                nextPage,
                false,
                false,
                null
        );
    }

    @NonNull
    static String stripHtml(@Nullable String html) {
        if (html == null || html.isEmpty()) {
            return "";
        }
        String withNewlines = BR_TAG.matcher(html).replaceAll("\n");
        withNewlines = BLOCK_END_TAG.matcher(withNewlines).replaceAll("\n\n");
        Document doc = Jsoup.parse(withNewlines);
        doc.outputSettings(new Document.OutputSettings().prettyPrint(false));
        return ReviewTextUtil.normalizeParagraphs(doc.wholeText());
    }
}
