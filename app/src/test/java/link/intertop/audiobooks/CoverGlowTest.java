package link.intertop.audiobooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CoverGlowTest {

    @Test
    public void theFoldedPlayerHasNoGlowAndTheExpandedOneAllOfIt() {
        assertEquals(0, CoverGlow.shownAt(0), 0);
        assertEquals(0, CoverGlow.shownAt(0.5f), 0);
        assertEquals(0.5f, CoverGlow.shownAt(0.75f), 0.001f);
        assertEquals(1, CoverGlow.shownAt(1), 0);
        assertEquals(0, CoverGlow.shownAt(-1), 0); // pulled below the folded place
    }

    @Test
    public void theGlowGoesOutBesideTheLowerPartOfTheCover() {
        assertEquals(700, CoverGlow.fadeFrom(100, 1100));
        assertTrue(CoverGlow.fadeFrom(100, 101) <= 101);
    }
}
