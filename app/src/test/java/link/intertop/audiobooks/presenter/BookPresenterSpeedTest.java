package link.intertop.audiobooks.presenter;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import link.intertop.audiobooks.pojo.AudioPOJO;
import link.intertop.audiobooks.service.PlaybackSettings;
import java.util.Arrays;
import org.junit.Test;

/** The book screen's speed as text, on the slider (touch) and by minus / plus (TV), and the chapter data fed to BookProgress. */
public class BookPresenterSpeedTest {

    @Test
    public void speedTextUsesACommaAndDropsTrailingZeros() {
        assertEquals("1×", BookPresenter.speedText(1f));
        assertEquals("1,5×", BookPresenter.speedText(1.5f));
        assertEquals("1,25×", BookPresenter.speedText(1.25f));
        assertEquals("1,05×", BookPresenter.speedText(1.05f));
        assertEquals("0,25×", BookPresenter.speedText(0.25f));
        assertEquals("2,5×", BookPresenter.speedText(2.5f));
    }

    @Test
    public void pitchGoesInHalfSemitonesAroundTheRecordingsOwn() {
        assertEquals("0", BookPresenter.pitchText(0f));
        assertEquals("+1,5", BookPresenter.pitchText(1.5f));
        assertEquals("−6", BookPresenter.pitchText(-9f));
        int middle = BookPresenter.pitchStep(PlaybackSettings.MAX_PITCH) / 2;
        assertEquals(0f, BookPresenter.pitchAt(middle), 0f);
        assertEquals(-0.5f, BookPresenter.pitchAt(middle - 1), 0f);
        assertEquals(-PlaybackSettings.MAX_PITCH, BookPresenter.pitchAt(-1), 0f);
        for (int step = 0; step <= 2 * middle; step++) {
            assertEquals(step, BookPresenter.pitchStep(BookPresenter.pitchAt(step)));
        }
    }

    @Test
    public void speedTextShowsTheSpeedPlayed() {
        assertEquals("4×", BookPresenter.speedText(10f));
        assertEquals("0,25×", BookPresenter.speedText(0.1f));
    }

    @Test
    public void theSliderReachesBothEndsOfThePlayersRange() {
        assertEquals(PlaybackSettings.MIN_SPEED, BookPresenter.speedAt(0), 0f);
        int last = BookPresenter.speedStep(PlaybackSettings.MAX_SPEED);
        assertEquals(75, last);
        assertEquals(PlaybackSettings.MAX_SPEED, BookPresenter.speedAt(last), 0f);
    }

    @Test
    public void everyStepIsAFiftiethAndOneIsOnTheWay() {
        assertEquals(1f, BookPresenter.speedAt(BookPresenter.speedStep(1f)), 0f);
        assertEquals(0.3f, BookPresenter.speedAt(1), 0f);
        assertEquals(1.5f, BookPresenter.speedAt(BookPresenter.speedStep(1.5f)), 0f);
        // a speed kept by the old dialog (tenths) is still a position of the slider
        assertEquals(1.1f, BookPresenter.speedAt(BookPresenter.speedStep(1.1f)), 0f);
    }

    private static float held(float value, int direction) {
        return BookPresenter.speedStepped(value, direction, BookPresenter.SPEED_STEPS_PER_UNIT);
    }

    private static float pressed(float value, int direction) {
        return BookPresenter.speedStepped(value, direction, 100);
    }

    @Test
    public void onePressIsAHundredthOfTheSpeed() {
        assertEquals("1,01×", BookPresenter.speedText(pressed(1f, 1)));
        assertEquals("0,99×", BookPresenter.speedText(pressed(1f, -1)));
        assertEquals(1.06f, pressed(1.05f, 1), 0f);
        float value = PlaybackSettings.MIN_SPEED;
        for (int hundredths = 26; hundredths <= 400; hundredths++) {
            value = pressed(value, 1);
            assertEquals(hundredths / 100f, value, 0f);
        }
        assertEquals(PlaybackSettings.MAX_SPEED, pressed(value, 1), 0f);
        for (int hundredths = 399; hundredths >= 25; hundredths--) {
            value = pressed(value, -1);
            assertEquals(hundredths / 100f, value, 0f);
        }
        assertEquals(PlaybackSettings.MIN_SPEED, pressed(value, -1), 0f);
    }

    @Test
    public void onePressIsATenthOfASemitone() {
        float value = -PlaybackSettings.MAX_PITCH;
        for (int tenths = -59; tenths <= 60; tenths++) {
            value = BookPresenter.pitchStepped(value, 1, 10);
            assertEquals(tenths / 10f, value, 0f);
        }
        assertEquals(PlaybackSettings.MAX_PITCH,
                BookPresenter.pitchStepped(value, 1, 10), 0f);
        assertEquals("−0,1", BookPresenter.pitchText(
                BookPresenter.pitchStepped(0f, -1, 10)));
        // held down, it goes to the half semitones
        assertEquals(0.5f, BookPresenter.pitchStepped(0.1f, 1, BookPresenter.PITCH_STEPS_PER_SEMITONE), 0f);
        assertEquals(0f, BookPresenter.pitchStepped(0.1f, -1, BookPresenter.PITCH_STEPS_PER_SEMITONE), 0f);
    }

    @Test
    public void minusAndPlusHeldMoveByTheSlidersStep() {
        assertEquals(1.05f, held(1f, 1), 0f);
        assertEquals(0.95f, held(1f, -1), 0f);
        assertEquals(1.55f, held(1.5f, 1), 0f);
        assertEquals(1.3f, held(1.25f, 1), 0f);
        assertEquals(1.2f, held(1.25f, -1), 0f);
        // a speed kept by the old dialog (tenths) is on the grid too
        assertEquals(1.15f, held(1.1f, 1), 0f);
        assertEquals("1,05×", BookPresenter.speedText(held(1f, 1)));
    }

    @Test
    public void aSpeedOffTheGridGoesToTheNextStep() {
        // as a media controller may set it
        assertEquals(1.25f, held(1.23f, 1), 0f);
        assertEquals(1.2f, held(1.23f, -1), 0f);
        assertEquals(1.25f, held(1.249f, 1), 0f);
        assertEquals(1.2f, held(1.249f, -1), 0f);
        assertEquals(1.3f, held(1.251f, 1), 0f);
        assertEquals(1.25f, held(1.251f, -1), 0f);
    }

    @Test
    public void bothEndsOfThePlayersRangeAreReachedAndKept() {
        assertEquals(PlaybackSettings.MIN_SPEED, held(0.3f, -1), 0f);
        assertEquals(PlaybackSettings.MIN_SPEED, held(PlaybackSettings.MIN_SPEED, -1), 0f);
        assertEquals(0.3f, held(PlaybackSettings.MIN_SPEED, 1), 0f);
        assertEquals(PlaybackSettings.MAX_SPEED, held(3.95f, 1), 0f);
        assertEquals(3.95f, held(PlaybackSettings.MAX_SPEED, -1), 0f);
        assertEquals(PlaybackSettings.MAX_SPEED, held(PlaybackSettings.MAX_SPEED, 1), 0f);
    }

    @Test
    public void pressesDoNotDrift() {
        float value = 1f;
        for (int i = 0; i < 20; i++) {
            value = held(value, 1);
        }
        assertEquals(2f, value, 0f);
        value = PlaybackSettings.MAX_SPEED;
        for (int i = 0; i < 75; i++) {
            value = held(value, -1);
        }
        assertEquals(PlaybackSettings.MIN_SPEED, value, 0f);
    }

    @Test
    public void aSubsetChapterIsCountedInTheFullList() {
        int[] held = {2, 5, 6};
        assertEquals(5, BookPresenter.ordinal(held, 1));
        assertEquals(1, BookPresenter.ordinal(null, 1));
    }

    @Test
    public void chapterSecondsKeepTheirOrderAndUnknownLengths() {
        AudioPOJO first = new AudioPOJO();
        first.setTime(600);
        AudioPOJO unknown = new AudioPOJO();
        assertArrayEquals(new int[]{600, 0}, BookPresenter.secondsOf(Arrays.asList(first, unknown)));
    }
}
