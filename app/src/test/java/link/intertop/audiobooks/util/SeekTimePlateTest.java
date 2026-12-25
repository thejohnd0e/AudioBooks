package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The large time over a dragged seek bar never leaves the screen. */
public class SeekTimePlateTest {

    @Test public void aPlateThatFitsKeepsItsSize() {
        assertEquals(1f, SeekTimePlate.scale(300, 100, 400, 200), 0);
        assertEquals(1f, SeekTimePlate.scale(400, 200, 400, 200), 0);
    }

    @Test public void theTighterSideDecides() {
        assertEquals(0.5f, SeekTimePlate.scale(800, 100, 400, 200), 0.001f);
        assertEquals(0.25f, SeekTimePlate.scale(800, 400, 400, 100), 0.001f);
    }

    @Test public void noRoomIsNotANegativeSize() {
        assertEquals(0.1f, SeekTimePlate.scale(300, 100, 400, -20), 0.001f);
    }
}
