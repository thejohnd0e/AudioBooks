package link.intertop.audiobooks.android_equalizer;

import link.intertop.audiobooks.service.BalanceAudioProcessor;
import link.intertop.audiobooks.service.BandEqualizer;
import link.intertop.audiobooks.service.NightAudioProcessor;
import link.intertop.audiobooks.service.RoomReverb;

public class Settings {
    /**
     * The switch at the top of the equalizer's window: off, nothing in the window is heard, and the recording plays as
     * it is. The player's sound reads it too.
     */
    public static volatile boolean isEqualizerEnabled = true;
    /** The bands of "custom", millibels; {@link #bandLevels}. */
    public static int[] seekbarpos = new int[0];
    /** The bands' preset: 0 "custom" (the levels), {@link #VOICE}, or n, {@link #MUSIC}'s n - 1. */
    public static int presetPos;
    public static short reverbPreset = -1, bassStrength = -1;
    /** Left/right balance, -100 (left) to 100 (right), 0 centre. */
    public static int balance;
    /** Night sound: an even, quiet level. */
    public static boolean nightSound;
    /**
     * The radio's volume boost, 0 (none) to {@link BalanceAudioProcessor#BOOST_MAX} percent more; a book has its own
     * ({@link link.intertop.audiobooks.policy.BookBoost}).
     */
    public static volatile int boost;
    public static EqualizerModel equalizerModel;
    public static double ratio = 1.0;
    /** The window is open: the settings here are its, saved when it closes. */
    public static boolean isEditing = false;

    /** The app's own preset, for a reader's voice: "custom" is 0, the ones for music 1 and up. */
    public static final int VOICE = -1;
    /**
     * Its bands, dB: less rumble below a voice, its body as it is, more of the range the consonants are told apart by,
     * no more hiss. A voice comes out clearer and a little (1 to 1.5 dB) louder.
     */
    private static final int[] VOICE_DB = {-6, 0, 4, 5, -1};
    /** The presets Android's own equalizer has, in its order, and their bands, dB. */
    static final String[] MUSIC = {"Normal", "Classical", "Dance", "Flat", "Folk", "Heavy Metal", "Hip Hop", "Jazz",
            "Pop", "Rock"};
    private static final int[][] MUSIC_DB = {{3, 0, 0, 0, 3}, {5, 3, -2, 4, 4}, {6, 0, 2, 4, 1}, {0, 0, 0, 0, 0},
            {3, 0, 0, 2, -1}, {4, 1, 9, 3, 0}, {5, 3, 0, 1, 3}, {4, 2, -2, 2, 5}, {-1, 2, 5, 1, -2}, {5, 3, -1, 3, 5}};

    /** The bands of "custom", one for each of {@link BandEqualizer}'s, kept in the model too. */
    public static int[] bandLevels() {
        if (seekbarpos == null || seekbarpos.length != BandEqualizer.BANDS) {
            seekbarpos = new int[BandEqualizer.BANDS]; //none, or those of a device whose equalizer had others
        }
        if (equalizerModel != null) {
            equalizerModel.setSeekbarpos(seekbarpos);
        }
        return seekbarpos;
    }

    /** The bands of a preset, millibels; those of "custom" for 0 and for one there is not. */
    static int[] levels(int preset) {
        if (preset != VOICE && (preset <= 0 || preset > MUSIC.length)) {
            return bandLevels().clone();
        }
        int[] levels = (preset == VOICE ? VOICE_DB : MUSIC_DB[preset - 1]).clone();
        for (int i = 0; i < levels.length; i++) {
            levels[i] *= 100;
        }
        return levels;
    }

    /** A preset's place in the window's list: "custom", the voice, then the music's. */
    static int placeOf(int preset) {
        return preset == VOICE ? 1 : preset > 0 ? preset + 1 : 0;
    }

    /** The preset at a place of the window's list. */
    static int presetAt(int place) {
        return place == 1 ? VOICE : Math.max(0, place - 1);
    }

    /** Steps of the bass knob above 0, "off". */
    public static final int BASS_STEPS = 19;

    /** The bass knob's step of a strength (0..1000); a strength below the first step is "off". */
    public static int bassStep(short strength) {
        return Math.max(0, Math.min(BASS_STEPS, strength * BASS_STEPS / 1000));
    }

    /** The strength of a bass knob step, the smallest that reads back as that step. */
    public static short bassStrength(int step) {
        return (short) Math.ceil(step * 1000.0 / BASS_STEPS);
    }

    /** Bass boost runs only above "off": at the knob's minimum the effect is disabled, not run at a low strength. */
    public static boolean isBassOn(short strength) {
        return isEqualizerEnabled && bassStep(strength) > 0;
    }

    /**
     * Plays the knob's bass while the equalizer is on: the sink's ({@link BalanceAudioProcessor}), not audiofx
     * BassBoost, which turns everything else down by up to 9 dB to make room for it.
     */
    public static void applyBass(short strength) {
        BalanceAudioProcessor.setBass(isBassOn(strength) ? strength : 0);
    }

    /** Plays all of the window's settings but the boost, none of them while its switch is off. */
    public static void applySink() {
        BandEqualizer.set(isEqualizerEnabled ? levels(presetPos) : new int[0]);
        BalanceAudioProcessor.setBalance(isEqualizerEnabled ? balance : 0);
        NightAudioProcessor.setNightSound(isEqualizerEnabled && nightSound);
        applyBass(equalizerModel == null ? 0 : equalizerModel.getBassStrength());
        RoomReverb.set(isEqualizerEnabled && equalizerModel != null ? equalizerModel.getReverbPreset() : 0);
    }

    /** What plays of a book's or the radio's boost: none while the switch is off. */
    public static int playedBoost(int percent) {
        return isEqualizerEnabled ? percent : 0;
    }
}
