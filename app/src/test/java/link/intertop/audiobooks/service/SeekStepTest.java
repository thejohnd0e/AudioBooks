package link.intertop.audiobooks.service;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SeekStepTest {

    @Test
    public void theKeysSeekByTheChosenStep() {
        assertEquals(10_000, SeekStep.keysMillis("10"));
        assertEquals(30_000, SeekStep.keysMillis("30"));
        assertEquals(60_000, SeekStep.keysMillis("60"));
    }

    @Test
    public void theKeysChangeTheChapterUntilAStepIsChosen() {
        assertEquals(0, SeekStep.keysMillis((String) null));
        assertEquals(0, SeekStep.keysMillis("0"));
        assertEquals(0, SeekStep.keysMillis("45"));
        assertEquals(0, SeekStep.keysMillis("next"));
    }
}
