package link.intertop.audiobooks.pojo;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import org.junit.Test;

/** Settings saved while the switch did not cover the balance, the night sound and the boost. */
public class EqualizerSettingsTest {

    private static EqualizerSettings read(String json) {
        return new Gson().fromJson(json, EqualizerSettings.class);
    }

    /** The night sound played with the switch off: it still plays, and the bands held back do not come in. */
    @Test
    public void heardWithTheSwitchOff_soundsTheSame() {
        EqualizerSettings s = read("{\"equalizerEnabled\":false,\"nightSound\":true,\"presetPos\":3,\"bassStrength\":500,"
                + "\"reverbPreset\":2,\"seekbarpos\":[900,0,0,0,900]}");
        assertTrue(s.takeWholeSwitch(false));
        assertTrue(s.equalizerEnabled && s.nightSound);
        assertArrayEquals(new int[5], s.seekbarpos);
        assertEquals(0, s.presetPos + s.bassStrength + s.reverbPreset);
        s.equalizerEnabled = false; // the user turns it off: off it stays
        assertFalse(read(new Gson().toJson(s)).takeWholeSwitch(true));
    }

    @Test
    public void aBalanceOrABoostCountsToo() {
        assertTrue(read("{\"balance\":-40}").takeWholeSwitch(false));
        assertTrue(read("{\"boost\":50}").takeWholeSwitch(false));
        assertTrue(read("{}").takeWholeSwitch(true));
    }

    @Test
    public void nothingHeard_orSwitchedOn_staysAsItIs() {
        EqualizerSettings off = read("{\"presetPos\":3}");
        assertFalse(off.takeWholeSwitch(false));
        assertFalse(off.equalizerEnabled);
        assertEquals(3, off.presetPos);
        EqualizerSettings on = read("{\"equalizerEnabled\":true,\"nightSound\":true,\"presetPos\":3}");
        assertFalse(on.takeWholeSwitch(true));
        assertEquals(3, on.presetPos);
    }

    /** The knob was up and did nothing: the echo must not come in by itself; turned up again, it stays. */
    @Test
    public void aRoomNeverHeard_goesToNoneOnce() {
        EqualizerSettings s = read("{\"equalizerEnabled\":true,\"presetPos\":3,\"reverbPreset\":3}");
        assertTrue(s.takeWholeSwitch(false));
        assertEquals(0, s.reverbPreset);
        assertTrue(s.equalizerEnabled && s.presetPos == 3);
        s.reverbPreset = 2;
        EqualizerSettings saved = read(new Gson().toJson(s));
        assertFalse(saved.takeWholeSwitch(false));
        assertEquals(2, saved.reverbPreset);
    }
}
