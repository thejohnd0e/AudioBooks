package link.intertop.audiobooks.policy;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.service.PlaybackSettings;

import org.junit.Test;

public class BookSoundTest {

    @Test
    public void serialize_defaultsHaveNoEntry() {
        assertNull(BookSound.serialize(1f, 0f));
        assertNull(BookSound.serialize(1.0001f, 0.01f));
    }

    @Test
    public void serialize_roundedAndClamped() {
        assertEquals("1.1|0", BookSound.serialize(1.1f, 0f));
        assertEquals("1|-1.5", BookSound.serialize(1f, -1.5f));
        assertEquals("4|6", BookSound.serialize(9f, 20f));
        assertEquals("1.25|0.5", BookSound.serialize(1.249f, 0.5f));
    }

    @Test
    public void parse_readsWhatSerializeWrites() {
        assertArrayEquals(new float[] {1.1f, 0f}, BookSound.parse(BookSound.serialize(1.1f, 0f)), 0f);
        assertArrayEquals(new float[] {0.75f, -2f}, BookSound.parse("0.75|-2"), 0f);
    }

    @Test
    public void parse_rejectsAnotherForm() {
        assertNull(BookSound.parse(null));
        assertNull(BookSound.parse(""));
        assertNull(BookSound.parse("1.5"));
        assertNull(BookSound.parse("fast|0"));
        assertNull(BookSound.parse("0|0"));
        assertNull(BookSound.parse("5|0"));
        assertNull(BookSound.parse("1|7"));
    }

    @Test
    public void theOneSpeed_keptInHundredthsWithinThePlayersRange() {
        assertEquals(115, BookSound.hundredths(1.15f));
        assertEquals(400, BookSound.hundredths(9f));
        assertEquals(1.15f, BookSound.speedOf(115), 0.0001f);
        assertEquals(PlaybackSettings.MIN_SPEED, BookSound.speedOf(0), 0f);
    }

    @Test
    public void theOneSpeed_ofASyncIsTakenOnlyInRange() {
        assertTrue(BookSound.isOneValue("100"));
        assertTrue(BookSound.isOneValue("120"));
        assertTrue(BookSound.isOneValue("400"));
        assertFalse(BookSound.isOneValue("401"));
        assertFalse(BookSound.isOneValue("0"));
        assertFalse(BookSound.isOneValue("1.2"));
        assertFalse(BookSound.isOneValue(""));
    }

    @Test
    public void theStepOfOnePressIsTheFinestUnlessChosen() {
        assertEquals(1, BookSound.stepOf(null));
        assertEquals(1, BookSound.stepOf("3"));
        for (int step : new int[] {1, 2, 5}) {
            assertEquals(step, BookSound.stepOf(String.valueOf(step)));
            assertEquals(0, 100 % step + 10 % step); // both grids are whole
        }
    }
}
