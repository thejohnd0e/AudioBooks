package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class CoverBackdropTest {

    @Test
    public void aWhiteCoverIsDarkEnoughForWhiteText() {
        int[] pixels = new int[60 * 90];
        Arrays.fill(pixels, 0xFFFFFFFF);
        CoverBackdrop.soften(pixels, 60, 90);
        for (int p : pixels) {
            assertTrue((p & 255) <= 63);
            assertEquals(0xFF, p >>> 24);
        }
    }

    @Test
    public void aDarkCoverKeepsItsColourAndAnEdgeIsBlurred() {
        int[] pixels = new int[60 * 90];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = i % 60 < 30 ? 0xFF000000 : 0xFF000064;
        }
        CoverBackdrop.soften(pixels, 60, 90);
        int left = pixels[45 * 60] & 255;
        int middle = pixels[45 * 60 + 30] & 255;
        int right = pixels[45 * 60 + 59] & 255;
        assertEquals(0, left);
        assertEquals(60, right, 1);
        assertTrue(middle > 20 && middle < 45);
    }
}
