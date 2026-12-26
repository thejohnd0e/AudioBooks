package link.intertop.audiobooks.reviews;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class FantlabReviewSourceTest {

    private static final String SEARCH_JSON = "{"
            + "\"matches\":["
            + "  {\"work_id\":569,\"rusname\":\"Пикник на обочине\",\"name\":\"\","
            + "   \"all_autor_rusname\":\"Аркадий и Борис Стругацкие\",\"midmark\":9.05,\"markcount\":8120},"
            + "  {\"work_id\":999,\"rusname\":\"Пикник в парке\",\"name\":\"\","
            + "   \"all_autor_rusname\":\"Иван Петров\",\"midmark\":6.1,\"markcount\":10}"
            + "]}";

    private static final String REVIEWS_JSON = "{"
            + "\"total_count\":40,"
            + "\"items\":["
            + "  {\"response_id\":98959,\"user_name\":\"fox_mulder\",\"mark\":10,"
            + "   \"response_date\":\"2009-02-06 18:22:02\","
            + "   \"response_text\":\"[b]Шедевр[/b] [spoiler]спойлер[/spoiler] фантастики.\",\"response_votes\":33}"
            + "]}";

    @Test
    public void parseSearchFindsWorkAndRatings() {
        FantlabReviewSource.SearchHit hit = FantlabReviewSource.parseSearch(
                SEARCH_JSON, "Пикник на обочине", "Стругацкие");
        assertNotNull(hit);
        assertEquals(569L, hit.workId);
        assertEquals("https://fantlab.ru/work569", hit.bookUrl);
        assertEquals(Double.valueOf(9.05), hit.rating);
        assertEquals(8120, hit.ratingsCount);
        assertEquals(569L, FantlabReviewSource.extractWorkId(hit.bookUrl));
    }

    @Test
    public void parseSearchKnowsTheOtherNamesOfAWork() {
        String json = "{\"matches\":[{\"work_id\":1999838,\"rusname\":\"Внутренняя комната\",\"name\":\"The Inner Room\","
                + "\"all_autor_rusname\":\"Дж. С. Флетчер\",\"altname\":\"\",\"markcount\":0},{\"work_id\":123156,"
                + "\"rusname\":\"Скрытые покои\",\"name\":\"The Inner Room\",\"altname\":\"Тайная комната; Внутренняя комната\","
                + "\"all_autor_rusname\":\"Роберт Эйкман\",\"midmark\":[7.27],\"markcount\":99}]}";
        FantlabReviewSource.SearchHit hit = FantlabReviewSource.parseSearch(json, "Внутренняя комната", "Эйкман Роберт");
        assertNotNull(hit);
        assertEquals(123156L, hit.workId);
        assertEquals("Скрытые покои (Внутренняя комната)", hit.title);
        assertEquals("Скрытые покои", FantlabReviewSource.parseSearch(json, "Скрытые покои", "Роберт Эйкман").title);
        assertNull("a namesake of another author", FantlabReviewSource.parseSearch(json, "Внутренняя комната", "Иван Петров"));
    }

    @Test
    public void parseSearchHandlesArrayMidmark() {
        String arrayJson = "{\"matches\":[{\"work_id\":1542289,\"rusname\":\"Глубокие воды\","
                + "\"all_autor_rusname\":\"Патриция Хайсмит\",\"midmark\":[7.63157987594604],\"markcount\":19}]}";
        FantlabReviewSource.SearchHit hit = FantlabReviewSource.parseSearch(
                arrayJson, "Глубокие воды", "Патриция Хайсмит");
        assertNotNull(hit);
        assertEquals(1542289L, hit.workId);
        assertNotNull(hit.rating);
        assertEquals(7.6315, hit.rating, 0.001);
    }

    @Test
    public void parseReviewsStripsBbCodeAndComputesNextPage() {
        FantlabReviewSource.SearchHit hit = new FantlabReviewSource.SearchHit(
                569L, "Пикник на обочине", "Стругацкие", "https://fantlab.ru/work569", 9.05, 8120);
        BookReviewPage page = FantlabReviewSource.parseReviews(REVIEWS_JSON, hit, 1);

        assertEquals(ReviewSource.FANTLAB, page.source);
        assertEquals(1, page.reviews.size());
        BookReview r = page.reviews.get(0);
        assertEquals("fox_mulder", r.author);
        assertEquals("06.02.2009", r.date);
        assertEquals(Double.valueOf(10.0), r.rating);
        assertEquals(10, r.ratingScale);
        assertEquals("Шедевр спойлер фантастики.", r.text);
        assertEquals(33, r.likes);
        assertEquals("2", page.nextPageToken);
    }

    @Test
    public void parseReviewsClearsNextPageAtEnd() {
        String lastJson = "{\"total_count\":1,\"items\":[{\"user_name\":\"u\",\"mark\":8,"
                + "\"response_date\":\"2020-01-01 00:00:00\",\"response_text\":\"Ок\",\"response_votes\":0}]}";
        FantlabReviewSource.SearchHit hit = new FantlabReviewSource.SearchHit(
                569L, "Пикник", "Стругацкие", "https://fantlab.ru/work569", 9.0, 1);
        BookReviewPage page = FantlabReviewSource.parseReviews(lastJson, hit, 1);
        assertNull(page.nextPageToken);
    }
}
