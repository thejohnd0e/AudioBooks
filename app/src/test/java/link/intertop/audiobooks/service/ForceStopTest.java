package link.intertop.audiobooks.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ForceStopTest {

    private static final long HOUR = 3_600_000L;

    @Test
    public void countsOnlyPlayingTime() {
        ForceStop count = new ForceStop();
        count.playing(true, 0);
        count.playing(false, HOUR / 2); //headphones out: the count holds
        assertFalse(count.isPlaying());
        assertEquals(HOUR / 2, count.playedMs(5 * HOUR));
        count.playing(true, 5 * HOUR);
        assertEquals(HOUR / 2, count.leftMs(5 * HOUR + HOUR / 2, 2 * HOUR) - HOUR / 2);
        assertEquals(0, count.leftMs(5 * HOUR + 3 * HOUR / 2, 2 * HOUR));
    }

    @Test
    public void aTouchStartsOver() {
        ForceStop count = new ForceStop();
        count.playing(true, 0);
        count.touch(HOUR + 10);
        assertEquals(HOUR, count.leftMs(HOUR + 10, HOUR));
        assertEquals(HOUR - 5, count.leftMs(HOUR + 15, HOUR));
        count.playing(false, 2 * HOUR);
        count.touch(3 * HOUR); //a Play pressed while paused: nothing counted yet
        assertEquals(0, count.playedMs(3 * HOUR));
        assertFalse(count.isPlaying());
    }

    @Test
    public void startingTwiceKeepsTheFirstStart() {
        ForceStop count = new ForceStop();
        count.playing(true, 100);
        count.playing(true, 900);
        assertTrue(count.isPlaying());
        assertEquals(900, count.playedMs(1_000));
    }
}
