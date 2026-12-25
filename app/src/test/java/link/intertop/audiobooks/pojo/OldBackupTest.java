package link.intertop.audiobooks.pojo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

/** The backup of AudioBooks 7.x, whose release build shortened the names in it to letters. */
public class OldBackupTest {

    private static final String BOOK = "{\"a\":\"https://akniga.org/uploads/1.jpg\",\"b\":\"Роулинг Джоан\","
            + "\"c\":\"Клюквин Александр\",\"d\":\"https://akniga.org/performer/k/page<page>/\","
            + "\"e\":\"https://akniga.org/author/r/page<page>/\",\"f\":\"11 часов 2 минуты\",\"g\":\"Гарри Поттер (1)\","
            + "\"h\":\"https://akniga.org/series/gp/page<page>/\",\"i\":\"Фэнтези\","
            + "\"j\":\"https://akniga.org/section/fantasy/page<page>/\",\"k\":\"125\",\"l\":14,"
            + "\"m\":\"Философский камень\",\"n\":\"https://akniga.org/rouling-filosofskiy-kamen\",\"o\":\"О книге\"}";
    private static final String BARE = "{\"k\":\"0\",\"l\":0,\"m\":\"Без подробностей\","
            + "\"n\":\"https://knigavuhe.org/book/bez-podrobnostejj/\"}";
    private static final String PLACE = "{\"a\":\"Глава 5\",\"b\":\"https://akniga.org/rouling-filosofskiy-kamen\","
            + "\"c\":754,\"d\":-1,\"e\":-1}";
    private static final String CHAPTER = "{\"a\":\"https://akniga.org/rouling-filosofskiy-kamen\","
            + "\"b\":\"Философский камень\",\"c\":\"Глава 5\",\"d\":\"https://r1.akniga.club/5.mp3\",\"e\":1800,"
            + "\"f\":7200,\"g\":9000}";

    @Test
    public void everyListComesBackUnderItsOwnName() throws Exception {
        BackupPOJO backup = BackupPOJO.parse("{\"a\":[" + BOOK + "," + BARE + "],\"b\":[" + BARE + "],\"c\":[" + PLACE
                + "],\"d\":[" + CHAPTER + "]}");

        assertEquals(1, backup.getVersion());
        assertEquals(2, backup.getBooksFavorite().size());
        BookPOJO book = backup.getBooksFavorite().get(0);
        assertEquals("Философский камень", book.getName());
        assertEquals("https://akniga.org/rouling-filosofskiy-kamen", book.getUrl());
        assertEquals("https://akniga.org/uploads/1.jpg", book.getPhoto());
        assertEquals("Роулинг Джоан", book.getAutor());
        assertEquals("https://akniga.org/author/r/page<page>/", book.getUrlAutor());
        assertEquals("Клюквин Александр", book.getArtist());
        assertEquals("https://akniga.org/performer/k/page<page>/", book.getUrlArtist());
        assertEquals("11 часов 2 минуты", book.getTime());
        assertEquals("Гарри Поттер (1)", book.getSeries());
        assertEquals("https://akniga.org/series/gp/page<page>/", book.getUrlSeries());
        assertEquals("Фэнтези", book.getGenre());
        assertEquals("https://akniga.org/section/fantasy/page<page>/", book.getUrlGenre());
        assertEquals("125", book.getReting());
        assertEquals(14, book.getComents());
        assertEquals("О книге", book.getDesc());
        assertEquals("Без подробностей", backup.getBooksHistory().get(0).getName());

        TimeStartPOJO place = backup.getAudio().get(0);
        assertEquals("Глава 5", place.getName());
        assertEquals("https://akniga.org/rouling-filosofskiy-kamen", place.getUrl());
        assertEquals(754, place.getTime());

        AudioListPOJO chapter = backup.getAudioList().get(0);
        assertEquals("https://akniga.org/rouling-filosofskiy-kamen", chapter.getBookUrl());
        assertEquals("Философский камень", chapter.getBookName());
        assertEquals("Глава 5", chapter.getAudioName());
        assertEquals("https://r1.akniga.club/5.mp3", chapter.getAudioUrl());
        assertEquals(1800, chapter.getTime());
        assertEquals(7200, chapter.getTimeStart());
        assertEquals(9000, chapter.getTimeEnd());

        // what the old app had no notion of is left as it is
        assertNull(backup.getBooksSaved());
        assertNull(backup.getShelves());
        assertNull(backup.getBookmarks());
    }

    @Test
    public void aBrokenRowDoesNotCostTheRest() throws Exception {
        BackupPOJO backup = BackupPOJO.parse("{\"a\":[" + BOOK + ",{\"m\":\"\",\"n\":\"https://akniga.org/x\"},"
                + "{\"m\":\"Без страницы\"},null],\"b\":[],\"c\":[" + PLACE + ",{\"a\":\"Глава\",\"c\":1}],\"d\":[]}");
        assertEquals(1, backup.getBooksFavorite().size());
        assertEquals(0, backup.getBooksHistory().size());
        assertEquals(1, backup.getAudio().size());
    }

    @Test
    public void anythingElseWithLettersIsNoBackup() {
        assertRejected("{\"a\":[]}"); // it would clear the favourites
        assertRejected("{\"a\":[],\"b\":[],\"c\":[],\"d\":[]}");
        assertRejected("{\"a\":1}");
        assertRejected("{\"a\":[1,2,3]}");
        assertRejected("{\"a\":[{\"m\":\"Книга\",\"n\":\"не ссылка\"}]}");
        assertRejected("{\"a\":[" + BOOK + "],\"b\":[{\"x\":1}]}");
        assertRejected("{\"a\":[" + BOOK + "],\"e\":[]}");
        assertRejected("{\"a\":[" + BOOK + "],\"users\":[]}");
    }

    private static void assertRejected(String json) {
        assertThrows(json, BackupPOJO.InvalidBackupException.class, () -> BackupPOJO.parse(json));
    }
}
