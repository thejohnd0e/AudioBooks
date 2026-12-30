package link.intertop.audiobooks.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class SessionExtrasTest {

    private static final String URL = "https://knigavuhe.org/book/master-i-margarita/";

    @Test
    public void bookKey_isStableAndDiffersBetweenBooks() {
        //the same key across app versions: the launcher keeps the book's chapter lengths under it
        assertEquals("e6cfb749-2192-3189-8417-631a64e90b70", SessionExtras.bookKey(URL));
        assertNotEquals(SessionExtras.bookKey(URL), SessionExtras.bookKey(URL + "?page=2"));
    }

    @Test
    public void underChapter_theBookAndItsAuthor() {
        assertEquals("Человек на все рынки · Эдвард Торп",
                SessionExtras.underChapter("Игроки против казино", "Человек на все рынки", "Эдвард Торп"));
        assertEquals("no author", "Метель", SessionExtras.underChapter("01", " Метель ", null));
        assertEquals("no book", "Эдвард Торп", SessionExtras.underChapter("01", "", "Эдвард Торп"));
        assertEquals("", SessionExtras.underChapter(null, null, null));
    }

    @Test
    public void underChapter_saysNothingTwice() {
        assertEquals("the chapter is the book", "Владимир Сорокин",
                SessionExtras.underChapter("Метель", "метель", "Владимир Сорокин"));
        assertEquals("nothing else to say", "Метель", SessionExtras.underChapter("Метель", "Метель", ""));
        assertEquals("the author is in the title", "Роберт Эйкман - Темные проемы",
                SessionExtras.underChapter("01", "Роберт Эйкман - Темные проемы", "Роберт Эйкман"));
    }

    @Test
    public void bookKey_hidesTheUrl() {
        assertFalse(SessionExtras.bookKey(URL).contains("knigavuhe"));
    }

    @Test
    public void chapterDurationMs_secondsToMsWithoutOverflow() {
        assertEquals(6_480_000L, SessionExtras.chapterDurationMs(6480));
        assertEquals(2_147_483_647_000L, SessionExtras.chapterDurationMs(Integer.MAX_VALUE));
    }

    @Test
    public void chapterDurationMs_unknownIsZero() {
        assertEquals(0L, SessionExtras.chapterDurationMs(0));
        assertEquals(0L, SessionExtras.chapterDurationMs(-1));
    }

    @Test
    public void bookKey_noUrlNoKey() {
        assertNull(SessionExtras.bookKey(null));
        assertNull(SessionExtras.bookKey(""));
    }
}
