package link.intertop.audiobooks.pojo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

import org.junit.Test;

public class BackupValidatorTest {

    private static final String BOOK = "{\"name\":\"Book\",\"url\":\"https://example.com/b\",\"coments\":0}";
    private static final String AUDIO = "{\"name\":\"Chapter\",\"url\":\"https://example.com/b\",\"time\":5}";
    private static final String TRACK = "{\"bookUrl\":\"https://example.com/b\",\"bookName\":\"Book\","
            + "\"audioName\":\"Chapter\",\"audioUrl\":\"https://example.com/1.mp3\",\"time\":3}";
    private static final String AUTHOR = "{\"kind\":0,\"name\":\"Стивен Кинг\","
            + "\"urls\":[\"https://example.com/author/king\"],\"addedAt\":5}";
    private static final String READER = "{\"kind\":1,\"name\":\"Игорь Князев\",\"addedAt\":3}";

    private static final String MARK = "{\"urlBook\":\"https://example.com/b\",\"chapterIndex\":2,"
            + "\"chapterName\":\"Глава 3\",\"positionMs\":90000,\"note\":\"тут\",\"createdAt\":7}";

    @Test
    public void bookmarksAreReadAndAbsentOnesLeftAlone() throws Exception {
        BackupPOJO with = BackupPOJO.parse("{\"mVersion\":2,\"mBookmarks\":[" + MARK + "]}");
        assertEquals(1, with.getBookmarks().size());
        assertEquals(90000, with.getBookmarks().get(0).toEntity().positionMs);
        assertEquals("Глава 3", with.getBookmarks().get(0).toEntity().chapterName);
        assertNull(BackupPOJO.parse("{\"mVersion\":2,\"mBooksFavorite\":[]}").getBookmarks());
        assertEquals(0, BackupPOJO.parse("{\"mVersion\":2,\"mBookmarks\":[]}").getBookmarks().size());
    }

    @Test
    public void rejectsUnstorableBookmarks() {
        assertRejected("{\"mVersion\":2,\"mBookmarks\":[{\"urlBook\":\" \",\"chapterName\":\"a\"}]}");
        assertRejected("{\"mVersion\":2,\"mBookmarks\":[{\"urlBook\":\"u\"}]}");
        assertRejected("{\"mVersion\":2,\"mBookmarks\":[{\"urlBook\":\"u\",\"chapterName\":\"a\",\"positionMs\":-1}]}");
        assertRejected("{\"mVersion\":2,\"mBookmarks\":[null]}");
    }

    @Test
    public void listenedMarksAreReadAndAbsentOnesLeftAlone() throws Exception {
        BackupPOJO with = BackupPOJO.parse(
                "{\"mVersion\":2,\"mListened\":{\"https://example.com/a\":5,\"https://example.com/b\":-7}}");
        assertEquals(Long.valueOf(5), with.getListened().get("https://example.com/a"));
        assertEquals("a taken-off mark is kept with its time", Long.valueOf(-7),
                with.getListened().get("https://example.com/b"));
        assertNull(BackupPOJO.parse("{\"mVersion\":2,\"mBooksFavorite\":[]}").getListened());
    }

    @Test
    public void placesAreReadAndOnlyOfTheirOwnBook() throws Exception {
        assertEquals("2|3|754000|5|https://example.com/a", BackupPOJO.parse("{\"mVersion\":2,\"mPlaces\":"
                + "{\"https://example.com/a\":\"2|3|754000|5|https://example.com/a\"}}").getPlaces().get("https://example.com/a"));
        assertNull(BackupPOJO.parse("{\"mVersion\":2,\"mBooksFavorite\":[]}").getPlaces());
        assertRejected("{\"mVersion\":2,\"mPlaces\":{\"https://example.com/b\":\"2|3|754000|5|https://example.com/a\"}}");
        assertRejected("{\"mVersion\":2,\"mPlaces\":{\"https://example.com/a\":\"here\"}}");
    }

    @Test
    public void rejectsUnstorableListenedMarks() {
        assertRejected("{\"mVersion\":2,\"mListened\":{\" \":5}}");
        assertRejected("{\"mVersion\":2,\"mListened\":{\"u\":0}}");
        assertRejected("{\"mVersion\":2,\"mListened\":{\"u\":null}}");
    }

    @Test
    public void statisticsAreReadAndAbsentOnesLeftAlone() throws Exception {
        BackupPOJO with = BackupPOJO.parse("{\"mVersion\":2,\"mListenDays\":[{\"day\":20000,\"listenedMs\":60000}],"
                + "\"mFinished\":[{\"urlBook\":\"https://example.com/b\",\"finishedAt\":5}]}");
        assertEquals(1, with.getListenDays().size());
        assertEquals(60000, with.getListenDays().get(0).getListenedMs());
        assertEquals(1, with.getFinished().size());
        assertNull(BackupPOJO.parse("{\"mVersion\":2,\"mBooksFavorite\":[]}").getListenDays());
        assertNull(BackupPOJO.parse("{\"mVersion\":2,\"mBooksFavorite\":[]}").getFinished());
    }

    @Test
    public void rejectsUnstorableStatistics() {
        assertRejected("{\"mVersion\":2,\"mListenDays\":[{\"day\":1,\"listenedMs\":-5}]}");
        assertRejected("{\"mVersion\":2,\"mListenDays\":[null]}");
        assertRejected("{\"mVersion\":2,\"mFinished\":[{\"urlBook\":\" \",\"finishedAt\":5}]}");
        assertRejected("{\"mVersion\":2,\"mFinished\":[null]}");
    }

    @Test
    public void rejectsNullAndEmpty() {
        assertRejected(null);
        assertRejected("");
        assertRejected("  \n");
    }

    @Test
    public void rejectsDocumentsThatAreNotBackups() {
        assertRejected("{}");
        assertRejected("{\"name\":\"settings\",\"items\":[1,2]}");
        assertRejected("[" + BOOK + "]");
        assertRejected("\"text\"");
        assertRejected("not json {");
        assertRejected("{\"mBooksFavorite\":null}");
    }

    @Test
    public void rejectsMissingSupportOrMalformedVersion() {
        assertRejected("{\"mVersion\":99,\"mBooksFavorite\":[]}");
        assertRejected("{\"mVersion\":0,\"mBooksFavorite\":[]}");
        assertRejected("{\"mVersion\":\"two\",\"mBooksFavorite\":[]}");
        assertRejected("{\"mVersion\":null,\"mBooksFavorite\":[]}");
        assertRejected("{\"mVersion\":2}");
    }

    @Test
    public void rejectsCollectionWithOneMalformedItem() {
        assertRejected("{\"mVersion\":2,\"mBooksFavorite\":[" + BOOK + ",{\"url\":\"https://example.com/x\"}]}");
        assertRejected("{\"mVersion\":2,\"mBooksHistory\":[" + BOOK + ",null]}");
        assertRejected("{\"mVersion\":2,\"mBooksSaved\":[{\"name\":\"No url\"}]}");
        assertRejected("{\"mVersion\":2,\"mAudio\":[" + AUDIO + ",{\"url\":\"https://example.com/x\",\"name\":null}]}");
        assertRejected("{\"mVersion\":2,\"mAudio\":[{\"url\":\"https://example.com/x\",\"name\":\"c\",\"time\":-1}]}");
        assertRejected("{\"mVersion\":2,\"mAudioList\":[" + TRACK + ",{\"bookUrl\":\"u\",\"time\":\"abc\"}]}");
        assertRejected("{\"mVersion\":2,\"mAudioList\":[{\"bookUrl\":\"u\"}]}");
        assertRejected("{\"mVersion\":2,\"mBooksFavorite\":{\"name\":\"not a list\"}}");
    }

    @Test
    public void parsesValidDocument() throws Exception {
        BackupPOJO backup = BackupPOJO.parse("{\"mVersion\":2,"
                + "\"mBooksFavorite\":[" + BOOK + "," + BOOK + "],"
                + "\"mBooksHistory\":[" + BOOK + "],"
                + "\"mBooksSaved\":[],"
                + "\"mAudio\":[" + AUDIO + "],"
                + "\"mAudioList\":[" + TRACK + "," + TRACK + "," + TRACK + "]}");

        assertEquals(2, backup.getVersion());
        assertEquals(2, backup.getBooksFavorite().size());
        assertEquals(1, backup.getBooksHistory().size());
        assertEquals(0, backup.getBooksSaved().size());
        assertEquals(1, backup.getAudio().size());
        assertEquals(3, backup.getAudioList().size());
        assertEquals("Book", backup.getBooksFavorite().get(0).getName());
        assertEquals(5, backup.getAudio().get(0).getTime());
    }

    @Test
    public void acceptsUnversionedLegacyDocumentAndLeavesAbsentCollectionsNull() throws Exception {
        BackupPOJO backup = BackupPOJO.parse("{\"mBooksFavorite\":[" + BOOK + "],\"mAudio\":[]}");

        assertEquals(1, backup.getVersion());
        assertEquals(1, backup.getBooksFavorite().size());
        assertEquals(0, backup.getAudio().size());
        assertNull(backup.getBooksHistory());
        assertNull(backup.getBooksSaved());
        assertNull(backup.getAudioList());
    }

    @Test
    public void parsesFavoritePeople() throws Exception {
        BackupPOJO backup = BackupPOJO.parse("{\"mVersion\":2,\"mBooksFavorite\":[" + BOOK + "],"
                + "\"mPeopleFavorite\":[" + AUTHOR + "," + READER + "]}");

        assertEquals(2, backup.getPeopleFavorite().size());
        FavoritePersonPOJO author = backup.getPeopleFavorite().get(0);
        assertEquals(0, author.getKind());
        assertEquals("Стивен Кинг", author.getName());
        assertEquals(1, author.getUrls().size());
        assertEquals("https://example.com/author/king", author.getUrls().get(0));
        assertEquals(5, author.getAddedAt());
        FavoritePersonPOJO reader = backup.getPeopleFavorite().get(1);
        assertEquals(1, reader.getKind());
        assertEquals(0, reader.getUrls().size());
        assertEquals(3, reader.getAddedAt());
    }

    @Test
    public void documentWithoutPeopleLeavesThemAloneAndEmptyClearsThem() throws Exception {
        assertNull(BackupPOJO.parse("{\"mVersion\":2,\"mBooksFavorite\":[" + BOOK + "]}").getPeopleFavorite());
        assertNull(BackupPOJO.parse("{\"mBooksFavorite\":[]}").getPeopleFavorite());
        assertEquals(0, BackupPOJO.parse("{\"mVersion\":2,\"mPeopleFavorite\":[]}").getPeopleFavorite().size());
        assertNull(BackupPOJO.parse("{\"mVersion\":2,\"mPeopleFavorite\":[" + READER + "]}").getBooksFavorite());
    }

    @Test
    public void rejectsMalformedPerson() {
        assertRejected("{\"mVersion\":2,\"mPeopleFavorite\":[" + AUTHOR + ",{\"kind\":3,\"name\":\"Кинг\"}]}");
        assertRejected("{\"mVersion\":2,\"mPeopleFavorite\":[{\"kind\":-1,\"name\":\"Кинг\"}]}");
        assertRejected("{\"mVersion\":2,\"mPeopleFavorite\":[{\"kind\":0,\"name\":\"  \"}]}");
        assertRejected("{\"mVersion\":2,\"mPeopleFavorite\":[{\"kind\":0}]}");
        assertRejected("{\"mVersion\":2,\"mPeopleFavorite\":[{\"kind\":1,\"name\":\"—\"}]}");
        assertRejected("{\"mVersion\":2,\"mPeopleFavorite\":[" + READER + ",null]}");
        assertRejected("{\"mVersion\":2,\"mPeopleFavorite\":[{\"kind\":0,\"name\":\"Кинг\",\"urls\":\"x\"}]}");
    }

    private static void assertRejected(String json) {
        try {
            BackupPOJO.parse(json);
            fail("Accepted: " + json);
        } catch (BackupPOJO.InvalidBackupException expected) {
            // the typed rejection is the contract
        }
    }

    @Test
    public void keepsWhatIsNotShown() throws Exception {
        java.util.Map<String, String> hidden = BackupPOJO.parse(
                "{\"mVersion\":2,\"mHidden\":{\"hide_topics\":\"FANTASY\",\"hide_words\":\"маг\\nсталин\"}}").getHidden();
        assertEquals("FANTASY", hidden.get("hide_topics"));
        assertEquals("маг\nсталин", hidden.get("hide_words"));
        assertNull(BackupPOJO.parse("{\"mBooksFavorite\":[]}").getHidden());
        assertRejected("{\"mVersion\":2,\"mHidden\":\"x\"}");
    }

    @Test
    public void keepsTheSecondsBooksSkip() throws Exception {
        assertEquals("6|0", BackupPOJO.parse("{\"mVersion\":2,\"mSkips\":{\"https://akniga.org/x\":\"6|0\"}}")
                .getSkips().get("https://akniga.org/x"));
        assertNull(BackupPOJO.parse("{\"mBooksFavorite\":[]}").getSkips());
        assertRejected("{\"mVersion\":2,\"mSkips\":\"x\"}");
    }

    @Test
    public void keepsTheNotesOnBooks() throws Exception {
        assertEquals("Бросил\nна пятой главе", BackupPOJO.parse(
                "{\"mVersion\":2,\"mNotes\":{\"https://akniga.org/x\":\"Бросил\\nна пятой главе\"}}")
                .getNotes().get("https://akniga.org/x"));
        assertNull(BackupPOJO.parse("{\"mBooksFavorite\":[]}").getNotes());
        assertRejected("{\"mVersion\":2,\"mNotes\":\"x\"}");
    }
}
