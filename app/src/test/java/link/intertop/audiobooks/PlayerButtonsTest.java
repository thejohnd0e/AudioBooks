package link.intertop.audiobooks;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PlayerButtonsTest {

    @Test
    public void nothingIsTakenWhereTheRowFits() {
        int[] sizes = {16, 16};
        assertEquals(0, PlayerButtons.squeeze(sizes, 4, 0));
        assertEquals(0, PlayerButtons.squeeze(sizes, 4, -30));
        assertArrayEquals(new int[] {16, 16}, sizes);
    }

    @Test
    public void theLackIsSharedToTheLastPixel() {
        int[] sizes = {16, 16, 16};
        assertEquals(10, PlayerButtons.squeeze(sizes, 4, 10));
        assertEquals(38, sizes[0] + sizes[1] + sizes[2]);
        for (int size : sizes) {
            assertEquals(12.7f, size, 1f);
        }
    }

    @Test
    public void noneGoesBelowItsLeast() {
        int[] sizes = {48, 48, 40};
        assertEquals(28, PlayerButtons.squeeze(sizes, 36, 500));
        assertArrayEquals(new int[] {36, 36, 36}, sizes);
    }

    @Test
    public void aWideRowSpreadsItsButtonsUpToALimit() {
        assertEquals(15, PlayerButtons.spread(120, 4, 60));
        assertEquals("a tablet's row does not fall apart", 24, PlayerButtons.spread(4000, 4, 60));
        assertEquals(0, PlayerButtons.spread(-5, 4, 60));
    }

    @Test
    public void aLongNameIsWrittenSmaller() {
        assertEquals(12, PlayerAction.fitting(12, 50, 60), 0);
        assertEquals(9, PlayerAction.fitting(12, 80, 60), 0.01);
    }

    @Test
    public void aButtonAsWideAsItsTextAndANarrowOneStay() {
        int[] sizes = {48, -2, 20, 48}; // -2: WRAP_CONTENT
        assertEquals(12, PlayerButtons.squeeze(sizes, 36, 12));
        assertArrayEquals(new int[] {42, -2, 20, 42}, sizes);
    }
}
