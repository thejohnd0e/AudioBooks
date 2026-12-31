package link.intertop.audiobooks.policy;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class BookSkipTest {

    private static final long WHOLE = Long.MAX_VALUE;

    /** «Большая четверка» read by Клюквин: six seconds of the same music before every chapter but the first. */
    @Test
    public void aChapterStartsPastItsJingleButNotTheFirst() {
        assertEquals(6_000, BookSkip.from(6, 0, false, 1_478_000));
        assertEquals(0, BookSkip.from(6, 0, true, 1_127_000));
        assertEquals("its length is not known yet", 6_000, BookSkip.from(6, 0, false, 0));
        assertEquals(0, BookSkip.from(0, 9, false, 1_478_000));
    }

    @Test
    public void aChapterEndsAtItsJingleButNotTheLast() {
        assertEquals(1_470_000, BookSkip.until(6, 8, false, 1_478_000));
        assertEquals(WHOLE, BookSkip.until(6, 8, true, 1_478_000));
        assertEquals(WHOLE, BookSkip.until(6, 0, false, 1_478_000));
        assertEquals("its length is not known yet", WHOLE, BookSkip.until(6, 8, false, 0));
    }

    @Test
    public void aShortChapterPlaysWhole() {
        assertEquals(0, BookSkip.from(6, 0, false, 59_000));
        assertEquals(WHOLE, BookSkip.until(0, 6, false, 59_000));
        assertEquals(6_000, BookSkip.from(6, 0, false, 60_000));
        assertEquals("more than half of it would go", 0, BookSkip.from(30, 31, false, 121_000));
        assertEquals(WHOLE, BookSkip.until(30, 31, false, 121_000));
        assertEquals(30_000, BookSkip.from(30, 31, false, 122_000));
    }

    @Test
    public void entry_readsWhatItWritesAndNothingElse() {
        assertNull("a book that skips nothing has none", BookSkip.serialize(0, 0));
        assertEquals("6|0", BookSkip.serialize(6, -3));
        assertEquals("60|12", BookSkip.serialize(90, 12));
        assertArrayEquals(new int[] {6, 0}, BookSkip.parse("6|0"));
        for (String bad : new String[] {null, "", "6", "6|", "x|1", "61|0", "-1|0", "1|2|3"}) {
            assertNull(bad, BookSkip.parse(bad));
        }
    }
}
