package link.intertop.audiobooks.util;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

public class ChapterLengthsTest {

    /** A site without chapter lengths: those the player learned when it played the chapters fill the gaps. */
    @Test
    public void storedLengthsFillTheSitesGapsOnly() {
        int[] site = {0, 300, 0, 0};
        int[] rows = {120, 999, 0, 240};
        int[] rowOf = {0, 1, 2, -1};
        assertArrayEquals(new int[] {120, 300, 0, 0}, ChapterLengths.merged(site, rows, rowOf));
    }

    @Test
    public void aRowOutsideTheListIsIgnored() {
        assertArrayEquals(new int[] {0, 0}, ChapterLengths.merged(new int[] {0, 0}, new int[] {50}, new int[] {3}));
    }
}
