package link.intertop.audiobooks.android_equalizer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.service.BandEqualizer;
import org.junit.Test;

public class SettingsTest {

    @Test
    public void theSwitchHoldsTheBoostToo() {
        boolean enabled = Settings.isEqualizerEnabled;
        try {
            Settings.isEqualizerEnabled = true;
            assertEquals(300, Settings.playedBoost(300));
            Settings.isEqualizerEnabled = false;
            assertEquals(0, Settings.playedBoost(300));
        } finally {
            Settings.isEqualizerEnabled = enabled;
        }
    }

    /** Every preset has all the bands and its own place in the list; "custom" has the user's. */
    @Test
    public void aPresetHasItsBandsAndItsPlace() {
        int[] saved = Settings.seekbarpos;
        try {
            Settings.seekbarpos = new int[] {100, -200, 300, 0, 1500};
            assertArrayEquals(new int[] {100, -200, 300, 0, 1500}, Settings.levels(0));
            assertArrayEquals(new int[] {600, 0, 200, 400, 100}, Settings.levels(3)); // Dance
            assertArrayEquals(Settings.levels(0), Settings.levels(Settings.MUSIC.length + 1));
            for (int preset = Settings.VOICE; preset <= Settings.MUSIC.length; preset++) {
                assertEquals(BandEqualizer.BANDS, Settings.levels(preset).length);
                assertEquals(preset, Settings.presetAt(Settings.placeOf(preset)));
            }
            assertEquals(0, Settings.placeOf(0));
            assertEquals(1, Settings.placeOf(Settings.VOICE));
            Settings.seekbarpos = new int[10]; // of a device whose equalizer had ten bands
            assertEquals(BandEqualizer.BANDS, Settings.bandLevels().length);
        } finally {
            Settings.seekbarpos = saved;
        }
    }

    @Test
    public void everyBassStepReadsBackAndOnlyZeroIsOff() {
        for (int step = 0; step <= Settings.BASS_STEPS; step++) {
            assertEquals(step, Settings.bassStep(Settings.bassStrength(step)));
        }
        assertEquals(1000, Settings.bassStrength(Settings.BASS_STEPS));
        boolean enabled = Settings.isEqualizerEnabled;
        try {
            Settings.isEqualizerEnabled = true;
            assertFalse(Settings.isBassOn(Settings.bassStrength(0)));
            assertTrue(Settings.isBassOn(Settings.bassStrength(1)));
            // the old knob's minimum, 1000/19 * 1, is the new knob's "off"
            assertFalse(Settings.isBassOn((short) 52));
            assertFalse(Settings.isBassOn((short) -1));
            Settings.isEqualizerEnabled = false;
            assertFalse(Settings.isBassOn((short) 1000));
        } finally {
            Settings.isEqualizerEnabled = enabled;
        }
    }
}
