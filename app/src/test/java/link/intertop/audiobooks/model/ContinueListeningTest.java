package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.pojo.AudioListPOJO;
import link.intertop.audiobooks.pojo.BookPOJO;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class ContinueListeningTest {

    private static List<AudioListPOJO> book(int... lengths) {
        List<AudioListPOJO> list = new ArrayList<>();
        for (int i = 0; i < lengths.length; i++) {
            AudioListPOJO chapter = new AudioListPOJO();
            chapter.setAudioName("Глава " + (i + 1));
            chapter.setTime(lengths[i]);
            list.add(chapter);
        }
        return list;
    }

    private static String place(String title, String author, String chapter) {
        BookPOJO book = new BookPOJO();
        book.setName(title);
        book.setAutor(author);
        return ContinueListening.place(book, chapter);
    }

    /** The row names the book and its author above: the chapter's line does not repeat them. */
    @Test
    public void theChapterIsNamedWithoutTheBookAndItsAuthor() {
        assertEquals("Часть 1", place("Метель", "Сорокин Владимир", "Владимир Сорокин. «Метель». Часть 1"));
        assertEquals("Часть 1", place("Метель", "", "«Метель» Часть 1"));
        assertEquals("", place("Кинжалы", "Эйкман Роберт", "Роберт ЭЙКМАН - Кинжалы"));
        assertEquals("", place("Эйкман Роберт - Кинжалы", "Роберт Эйкман", "Кинжалы."));
        assertEquals("", place("Ночная смена", null, "Ночная смена"));
        assertEquals("", place("Мёртвые идут!", "Роберт Эйкман", "Роберт ЭИ\u0306КМАН - Мертвые идут"));
        assertEquals("03", place("Метель", "Сорокин", "Метель 03"));
    }

    @Test
    public void aNameOfItsOwnIsKept() {
        assertEquals("Глава 01", place("Метель", "Сорокин", "Глава 01"));
        assertEquals("Ночь первая", place("Ночь", "Автор", "Ночь первая"));
        assertEquals("Оноре", place("Оно", "Кинг Стивен", "Оноре"));
        assertEquals("Глава «Метель»", place("Метель", "Сорокин", "Глава «Метель»"));
        assertEquals("Глава 1", place(null, null, "Глава 1"));
    }

    @Test
    public void aBookIsContinuedWhenAPlaceIsRecordedAndItIsNotFinished() {
        assertTrue(ContinueListening.qualifies("Глава 2", 0)); // a few seconds in is still a place
        assertTrue(ContinueListening.qualifies("Глава 2", 40));
        assertTrue(ContinueListening.qualifies("Глава 2", -1)); // chapters not stored here: still offered
        assertFalse(ContinueListening.qualifies("Глава 2", 100));
        assertFalse(ContinueListening.qualifies("", 40)); // never listened
        assertFalse(ContinueListening.qualifies(null, 40));
        assertFalse(ContinueListening.qualifies("  ", 40));
    }

    /**
     * A book whose page was only opened stands at the very start of its first chapter (older versions recorded that
     * place without a sound played): not begun, not continued. A moment into it, or another chapter, is a place.
     */
    @Test
    public void theVeryStartOfTheFirstChapterIsNotBegun() {
        List<AudioListPOJO> chapters = book(600, 600);
        assertFalse(ContinueListening.begun(chapters, "Глава 1", 0, -1, 0));
        assertTrue(ContinueListening.begun(chapters, "Глава 1", 1, -1, 0));
        assertTrue("moved on to the next chapter", ContinueListening.begun(chapters, "Глава 2", 0, -1, 0));
        assertTrue("chapters not stored here: offered",
                ContinueListening.begun(new ArrayList<>(), "Глава 1", 0, -1, 0));
        // the player's place counts milliseconds: a moment played is begun, a book prepared paused is not
        assertTrue(ContinueListening.begun(chapters, "Глава 1", 0, 0, 400));
        assertFalse(ContinueListening.begun(chapters, "Глава 1", 0, 0, 0));
        assertTrue(ContinueListening.begun(chapters, "Глава 1", 0, 1, 0));
    }

    @Test
    public void leftIsTheRestOfTheBookAtTheSpeed() {
        List<AudioListPOJO> chapters = book(600, 600, 600); // 30 min
        // 5 min into chapter 2: 600 + 300 behind, 900 s left
        assertEquals(900, ContinueListening.leftSeconds(chapters, "Глава 2", 300, 1f));
        assertEquals(450, ContinueListening.leftSeconds(chapters, "Глава 2", 300, 2f));
    }

    @Test
    public void leftIsUnknownForAMissingChapterOrAnUnknownLength() {
        assertEquals(-1, ContinueListening.leftSeconds(book(600, 600), "Другая", 10, 1f));
        assertEquals(-1, ContinueListening.leftSeconds(book(600, 0, 600), "Глава 1", 100, 1f));
        assertEquals(-1, ContinueListening.leftSeconds(new ArrayList<>(), "Глава 1", 100, 1f));
    }

    @Test
    public void leftIsUnknownWhenTheBookIsAlmostOver() {
        // under a minute left counts as listened (RemainingTime.DONE), not as a remainder
        assertEquals(-1, ContinueListening.leftSeconds(book(600), "Глава 1", 570, 1f));
    }
}
