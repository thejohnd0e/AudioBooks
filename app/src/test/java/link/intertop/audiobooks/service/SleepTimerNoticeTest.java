package link.intertop.audiobooks.service;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SleepTimerNoticeTest {

    @Test
    public void aLateTickIsNotAnotherEnd() {
        assertFalse(SleepTimerNotice.moved(100_000, 100_400));
        assertFalse(SleepTimerNotice.moved(100_000, 98_000));
    }

    @Test
    public void moreTimeOrASeekMovesTheEnd() {
        assertTrue(SleepTimerNotice.moved(100_000, 700_000));
        assertTrue(SleepTimerNotice.moved(100_000, 90_000));
    }
}
