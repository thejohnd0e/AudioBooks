package link.intertop.audiobooks.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

/** The chapter list says the numbers only where the chapters' names do not. */
public class ChapterNumbersTest {

    @Test public void namesWithoutNumbersGetThem() {
        assertTrue(ChapterNumbers.needed(Arrays.asList("Пролог", "Зал ожидания", "Скрытые покои")));
        assertTrue(ChapterNumbers.needed(Arrays.asList("1984", "Глава 20", null))); // other numbers
    }

    @Test public void namesThatTellThemDoNot() {
        assertFalse(ChapterNumbers.needed(Arrays.asList("Глава 1", "Глава 2", "Глава 3")));
        assertFalse(ChapterNumbers.needed(Arrays.asList("01_Дорога", "02_Дом", "Эпилог")));
        assertFalse(ChapterNumbers.needed(Arrays.asList("0001", "0002")));
    }

    @Test public void oneChapterHasNoNumber() {
        assertFalse(ChapterNumbers.needed(Collections.singletonList("Книга")));
        assertFalse(ChapterNumbers.needed(Collections.emptyList()));
    }
}
