package link.intertop.audiobooks.service;

import androidx.annotation.NonNull;
import java.util.Arrays;

/**
 * The bands of the equalizer, played by the audio sink as part of {@link BalanceAudioProcessor}, whose guard keeps a
 * raised band under full scale. Its own and not audiofx Equalizer: that one makes room for a raised band by turning
 * everything down, so a curve that brings a voice out left it 6 dB quieter; and it is another one on every device, on
 * some none. The bands are the usual ones of Android's, and so is their width: a saved curve keeps its shape.
 * <p>
 * Each band is a peaking filter; one at level 0 is not run. The levels are the app's ({@link #set}). A change glides,
 * from flat to the end of the range in 90 ms, in steps of a third of a percent, so that neither a finger on a band nor another preset clicks. Nothing allocated; all but
 * {@link #set} is the playback thread's.
 */
public final class BandEqualizer {

    /** The bands' centres. */
    private static final int[] HZ = {60, 230, 910, 3600, 14_000};
    public static final int BANDS = HZ.length;
    /** A band goes from minus this to this, millibels. */
    public static final int MAX_LEVEL = 1500;
    private static final double Q = .96;

    /** Frames to a step of a glide, and the step, millibels. */
    private static final int STEP_FRAMES = 8;
    private static final float STEP = 3;

    private static final int[] FLAT = new int[BANDS];
    /** Never changed in place: a buffer gets the levels of one moment. */
    private static volatile int[] chosen = FLAT;

    /** Each band's level now, going to {@link #to}. */
    private final float[] levels = new float[BANDS];
    private int[] to = FLAT;
    private boolean gliding;
    private int countdown;
    /** −2 cos and sin / 2Q of each band's frequency; 0 and 0 for one this rate has no room for. */
    private final double[] turn = new double[BANDS];
    private final double[] width = new double[BANDS];
    /** b0 b1 b2 a1 a2 of each band, a0 being 1, and its two states for each side. */
    private final double[][] filter = new double[BANDS][5];
    private final double[][] state = new double[BANDS][4];

    /** The last frame, equalized. */
    float left;
    float right;

    /** The centre of {@code band}, Hz. */
    public static int hz(int band) {
        return HZ[band];
    }

    /** Sets the level of every band, millibels, clamped to ±{@link #MAX_LEVEL}; any thread. */
    public static void set(@NonNull int[] millibels) {
        int[] next = new int[BANDS];
        for (int i = 0; i < BANDS && i < millibels.length; i++) {
            next[i] = Math.max(-MAX_LEVEL, Math.min(MAX_LEVEL, millibels[i]));
        }
        chosen = next;
    }

    /** A new stream at {@code sampleRate}: at its levels from the first frame. */
    void flush(int sampleRate) {
        to = chosen;
        gliding = false;
        for (int i = 0; i < BANDS; i++) {
            boolean fits = HZ[i] < sampleRate * .45;
            double w = 2 * Math.PI * HZ[i] / Math.max(1, sampleRate);
            turn[i] = fits ? -2 * Math.cos(w) : 0;
            width[i] = fits ? Math.sin(w) / (2 * Q) : 0;
            levels[i] = to[i];
            Arrays.fill(state[i], 0);
            tune(i);
        }
    }

    /** Takes up the levels for a buffer; returns whether any band is, or was a moment ago, not flat. */
    boolean start() {
        int[] next = chosen;
        if (next != to) {
            to = next;
            for (int i = 0; i < BANDS; i++) {
                gliding |= levels[i] != to[i];
            }
        }
        if (gliding) {
            return true;
        }
        for (float level : levels) {
            if (level != 0) {
                return true;
            }
        }
        return false;
    }

    /** One frame; {@link #left} and {@link #right} are what it becomes. */
    void play(float l, float r) {
        if (gliding && --countdown < 0) {
            glide();
        }
        double x = l, y = r;
        for (int i = 0; i < BANDS; i++) {
            if (levels[i] != 0 && width[i] != 0) {
                double[] f = filter[i], s = state[i];
                double outL = f[0] * x + s[0];
                s[0] = f[1] * x - f[3] * outL + s[1];
                s[1] = f[2] * x - f[4] * outL;
                double outR = f[0] * y + s[2];
                s[2] = f[1] * y - f[3] * outR + s[3];
                s[3] = f[2] * y - f[4] * outR;
                x = outL;
                y = outR;
            }
        }
        left = (float) x;
        right = (float) y;
    }

    private void glide() {
        countdown = STEP_FRAMES - 1;
        gliding = false;
        for (int i = 0; i < BANDS; i++) {
            if (levels[i] == to[i]) {
                continue;
            }
            float way = to[i] - levels[i];
            levels[i] = Math.abs(way) <= STEP ? to[i] : levels[i] + Math.copySign(STEP, way);
            gliding |= levels[i] != to[i];
            tune(i);
            if (levels[i] == 0) { //out: what its filter still held is forgotten, a hair by now
                Arrays.fill(state[i], 0);
            }
        }
    }

    /** RBJ's peaking filter of the band at its level. */
    private void tune(int band) {
        double a = Math.pow(10, levels[band] / 4000), up = width[band] * a, down = width[band] / a;
        double[] f = filter[band];
        f[0] = (1 + up) / (1 + down);
        f[1] = f[3] = turn[band] / (1 + down);
        f[2] = (1 - up) / (1 + down);
        f[4] = (1 - down) / (1 + down);
    }
}
