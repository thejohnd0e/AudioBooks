package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BookTimeRowsTest {

    @Test
    public void whatDoesNotFitGoesToTheSecondLine() {
        assertEquals(BookTimeRows.ONE, BookTimeRows.of(125, 62, 70, 380, 14));
        // the percent stands in the middle of the screen: the longer time beside it decides, on either side
        assertEquals(BookTimeRows.TWO, BookTimeRows.of(125, 62, 70, 330, 14));
        assertEquals(BookTimeRows.TWO, BookTimeRows.of(70, 62, 125, 330, 14));
        assertEquals(BookTimeRows.TWO, BookTimeRows.of(125, 62, 125, 264, 14));
        assertEquals(BookTimeRows.STACKED, BookTimeRows.of(125, 62, 125, 263, 14));
    }
}
