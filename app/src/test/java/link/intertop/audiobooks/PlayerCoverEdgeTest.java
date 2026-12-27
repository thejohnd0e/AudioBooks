package link.intertop.audiobooks;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Where the player's cover, a play button all over, does not take a touch: under the hand that holds the device. */
public class PlayerCoverEdgeTest {

    /** The band on the left, in dp, of a window {@code width} dp wide; the right one is the same. */
    private static int band(int width, float density) {
        int px = Math.round(width * density), dp = 0;
        while (PlayerCover.byTheEdge(dp * density, px, density)) {
            assertEquals(dp > 0, PlayerCover.byTheEdge(px - dp * density + (dp > 0 ? 0 : -px / 2f), px, density));
            dp++;
        }
        return dp;
    }

    @Test
    public void theEdgesOfEveryScreen() {
        assertEquals("a small phone", 36, band(320, 1.5f));
        assertEquals("a phone", 42, band(411, 3.5f));
        assertEquals("a tablet of 8 inches", 54, band(533, 1.5f));
        assertEquals("a large tablet", 72, band(866, 2.0f));
        assertEquals("a phone on its side", 72, band(891, 2.75f));
    }
}
