package link.intertop.audiobooks.reviews;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class LitresReviewSourceTest {

    private static final String SEARCH_JSON = "{"
            + "\"status\":200,"
            + "\"payload\":{\"data\":["
            + "  {\"type\":\"text_book\",\"instance\":{"
            + "    \"id\":999,\"title\":\"Пикник на обочине вселенной (сборник)\",\"url\":\"/book/other/\","
            + "    \"persons\":[{\"full_name\":\"Другой Автор\",\"role\":\"author\"}],"
            + "    \"rating\":{\"rated_avg\":4.1,\"rated_total_count\":12}"
            + "  }},"
            + "  {\"type\":\"text_book\",\"instance\":{"
            + "    \"id\":127607,\"title\":\"Пикник на обочине\",\"url\":\"/book/strugackie/piknik-127607/\","
            + "    \"persons\":[{\"full_name\":\"Аркадий и Борис Стругацкие\",\"role\":\"author\"}],"
            + "    \"rating\":{\"rated_avg\":4.75,\"rated_total_count\":5404}"
            + "  }}"
            + "]}}";

    private static final String REVIEWS_JSON = "{"
            + "\"status\":200,"
            + "\"payload\":{"
            + "  \"pagination\":{\"next_page\":\"/api/arts/127607/reviews?limit=20&after=abc\",\"previous_page\":null},"
            + "  \"data\":["
            + "    {\"id\":1,\"caption\":\"Сильная вещь\",\"text\":\"<p>Первый абзац.</p><p>Второй абзац.<br>Продолжение</p>\","
            + "     \"user_display_name\":\"Алексей\",\"created_at\":\"2025-03-14T10:00:00+03:00\","
            + "     \"item_rating\":5,\"likes_count\":12,\"is_removed_by_moderator\":false},"
            + "    {\"id\":2,\"caption\":null,\"text\":\"<p>Удалено</p>\","
            + "     \"user_display_name\":\"Модер\",\"created_at\":\"2025-03-10T00:00:00+03:00\","
            + "     \"item_rating\":1,\"likes_count\":0,\"is_removed_by_moderator\":true}"
            + "  ]"
            + "}}";

    @Test
    public void parseSearchSelectsBestMatchingTextBook() {
        LitresReviewSource.SearchHit hit = LitresReviewSource.parseSearch(
                SEARCH_JSON, "Пикник на обочине", "Стругацкие");
        assertNotNull(hit);
        assertEquals(127607L, hit.artId);
        assertEquals("Пикник на обочине", hit.title);
        assertEquals("Аркадий и Борис Стругацкие", hit.author);
        assertEquals("https://www.litres.ru/book/strugackie/piknik-127607/", hit.bookUrl);
        assertEquals(Double.valueOf(4.75), hit.rating);
        assertEquals(5404, hit.ratingsCount);
    }

    @Test
    public void parseReviewsStripsHtmlSkipsRemovedAndExtractsPagination() {
        LitresReviewSource.SearchHit hit = new LitresReviewSource.SearchHit(
                127607L, "Пикник на обочине", "Стругацкие", "https://www.litres.ru/book/127607/", 4.75, 5404);
        BookReviewPage page = LitresReviewSource.parseReviews(REVIEWS_JSON, hit);

        assertEquals(ReviewSource.LITRES, page.source);
        assertEquals(1, page.reviews.size());
        BookReview r = page.reviews.get(0);
        assertEquals("Алексей", r.author);
        assertEquals("14.03.2025", r.date);
        assertEquals(Double.valueOf(5.0), r.rating);
        assertEquals(5, r.ratingScale);
        assertEquals("Сильная вещь", r.title);
        assertEquals("Первый абзац.\n\nВторой абзац.\nПродолжение", r.text);
        assertEquals(12, r.likes);
        assertEquals("/api/arts/127607/reviews?limit=20&after=abc", page.nextPageToken);
        assertEquals("https://api.litres.ru/foundation/api/arts/127607/reviews?limit=20&after=abc",
                LitresReviewSource.resolveNextUrl(page.nextPageToken));
    }

    @Test
    public void parseSearchReturnsNullWhenNoCandidateMatches() {
        assertNull(LitresReviewSource.parseSearch(SEARCH_JSON, "Солярис", "Станислав Лем"));
    }
}
