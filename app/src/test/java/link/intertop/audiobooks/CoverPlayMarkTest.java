package link.intertop.audiobooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;

/** The player's cover is one big play button. */
public class CoverPlayMarkTest {

    @Test public void theButtonGrowsWithTheCoverWithinLimits() {
        assertEquals(68.4, CoverPlayMark.radius(360, 400, 1), 0.01);
        assertEquals("a tablet", 112, CoverPlayMark.radius(866, 900, 1), 0.01);
        assertEquals("a low cover", 22.8, CoverPlayMark.radius(320, 120, 1), 0.01);
        assertEquals("in pixels", 136.8, CoverPlayMark.radius(720, 800, 2), 0.01);
    }

    @Test public void aCoverWithNoRoomHasNoButton() {
        assertEquals(0, CoverPlayMark.radius(320, 119, 1), 0);
        assertEquals(0, CoverPlayMark.radius(320, 0, 1), 0);
        assertFalse(CoverPlayMark.fits(239, 2)); // play is in the row under the cover then
        assertTrue(CoverPlayMark.fits(240, 2));
    }

    @Test public void theCoverPlaysAndTheRowOpensTheChapters() throws Exception {
        String code = new String(Files.readAllBytes(Paths.get(
                "src/main/java/link/intertop/audiobooks/activity/BookActivity.java")), StandardCharsets.UTF_8);
        assertTrue(code.contains("chaptersToggle.setOnClickListener(view -> toggleChapterList())"));
        assertFalse(code.contains("mPlayerCover.setOnClickListener(view -> toggleChapterList())"));
    }
}
