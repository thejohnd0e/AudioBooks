package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SleepTimerTextTest {

    @Test
    public void minutesAreRoundedUp() {
        assertEquals(30, SleepTimerText.minutes(30 * 60_000L));
        assertEquals(30, SleepTimerText.minutes(29 * 60_000L + 1));
        assertEquals(1, SleepTimerText.minutes(60_000));
    }

    @Test
    public void theLastMinuteIsInSeconds() {
        assertFalse(SleepTimerText.inSeconds(60_000));
        assertFalse(SleepTimerText.inSeconds(59_001));
        assertTrue(SleepTimerText.inSeconds(59_000));
        assertEquals(1, SleepTimerText.seconds(1));
        assertEquals(0, SleepTimerText.seconds(-5));
    }
}
