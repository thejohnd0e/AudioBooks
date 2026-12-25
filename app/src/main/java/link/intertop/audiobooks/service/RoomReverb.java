package link.intertop.audiobooks.service;

import java.util.Arrays;

/**
 * The room of the equalizer's 3D knob, played by the audio sink as part of {@link BalanceAudioProcessor}, whose guard
 * keeps the two together under full scale. Its own and not audiofx PresetReverb: as a send effect that one belongs to
 * the output all apps share, so it needs a permission and an output of a form it takes, and sounds otherwise on every
 * device; on the player's own session it replaces the dry sound.
 * <p>
 * What it adds to the dry sound is a few echoes of the walls, then a tail: a feedback network of {@link #LINES} delay
 * lines, mixed by a Hadamard matrix, which neither adds nor loses energy, so each line's gain alone sets how long the
 * tail lasts; in every line the treble dies sooner, as in air. Two all-pass filters before it thicken the first
 * moments. The room hears both channels as one, without the hum below {@link #LOW_CUT_HZ}, and answers each side in its
 * own way: mono gets width too. The tail is at a set level under the voice whatever the room, so that words stay clear.
 * <p>
 * The setting is the app's ({@link #set}), taken up at every buffer; a change fades the old room out over a buffer
 * and the new one in over the next. Per frame about a hundred additions and multiplications, nothing allocated. All
 * but {@link #set} is the playback thread's.
 */
public final class RoomReverb {

    /** Rooms of the knob, 1 to this; 0 is none. */
    public static final int ROOMS = 6;

    private static final int LINES = 8, ALLPASSES = 2, TAPS = 4;
    /** Of a room twice as big, ms: no two in a simple ratio, or their echoes would ring at one pitch. */
    private static final double[] LINE_MS = {31.3, 34.7, 38.9, 41.3, 45.7, 49.1, 54.1, 59.3};
    private static final double[] ALLPASS_MS = {4.7, 1.73};
    private static final float ALLPASS_GAIN = .6f;
    /** The echoes of the walls, ms in a room of size 1: left, then right; each {@link #TAP_GAINS} as loud. */
    private static final double[][] TAP_MS = {{7.1, 15.7, 23.9, 34.1}, {9.7, 13.3, 27.1, 38.3}};
    private static final float[] TAP_GAINS = {.5f, -.42f, .33f, -.26f};
    private static final double LOW_CUT_HZ = 180;

    // small, medium and large room, medium and large hall, plate
    /** The size of the room, which scales the times above. */
    private static final double[] SIZE = {.32, .5, .75, 1, 1.4, .45};
    /** How long before the tail starts, ms. */
    private static final double[] BEFORE_MS = {2, 6, 12, 20, 30, 1};
    /** Seconds until the tail is 60 dB down. */
    static final double[] SECONDS = {.35, .6, .9, 1.4, 2.2, 1.3};
    /** What the tail and the echoes keep of the treble at each turn: the smaller, the darker. */
    private static final double[] BRIGHT = {.75, .7, .65, .6, .55, .92};
    /** The level of all that is added, dB to a steady sound. */
    static final double[] LEVEL_DB = {-9, -9.5, -10, -10.5, -11, -10};

    private static volatile int chosen;

    /** The room being played, 0 for none, and its loudness: what the last frame had, the step to the next. */
    private int room;
    private float wet;
    private float wetStep;
    private float wetEnd;
    private int rate;

    private final float[][] lines = new float[LINES][0];
    private final int[] lengths = new int[LINES];
    private final int[] at = new int[LINES];
    private final float[] gains = new float[LINES];
    private final float[] damped = new float[LINES];
    private final float[] mix = new float[LINES];
    private float bright;
    private final float[][] passes = new float[ALLPASSES][0];
    private final int[] passLengths = new int[ALLPASSES];
    private final int[] passAt = new int[ALLPASSES];
    /** What went in, for the echoes and the tail's start; its length is a power of two. */
    private float[] past = new float[0];
    private int pastAt;
    private final int[][] taps = new int[2][TAPS];
    private int before;
    private float lowCut;
    private float low;
    private float tailGain;
    private float echoGain;

    /** What the room adds to the last frame played. */
    float left;
    float right;

    /** Sets the room, 0 (none) to {@link #ROOMS}, clamped; any thread. */
    public static void set(int room) {
        chosen = Math.max(0, Math.min(ROOMS, room));
    }

    /** A new stream at {@code sampleRate}: an empty room, at its loudness from the first frame. */
    void flush(int sampleRate) {
        rate = Math.max(1, sampleRate);
        room = chosen;
        wetEnd = wet = room == 0 ? 0 : 1;
        wetStep = 0;
        if (room != 0) {
            build();
        }
    }

    /** Takes up the setting for a buffer of {@code frames}; returns whether the room is heard in it. */
    boolean start(int frames) {
        int next = chosen;
        if (next != room && wet == 0) {
            room = next;
            if (room != 0) {
                build();
            }
        }
        if (room == 0) {
            return false;
        }
        wetEnd = next == room ? 1 : 0;
        wetStep = (wetEnd - wet) / frames;
        return true;
    }

    /** The end of the buffer: exactly at the loudness it went to. */
    void end() {
        wet = wetEnd;
        left = right = 0;
    }

    /** Whether nothing is heard of the room, nor will be before the setting changes. */
    boolean isOff() {
        return chosen == 0 && wet == 0;
    }

    /** One frame of the dry sound; {@link #left} and {@link #right} are the room's answer. */
    void play(float l, float r) {
        float x = (l + r) * .5f;
        low += lowCut * (x - low);
        wet += wetStep;
        int mask = past.length - 1;
        past[pastAt] = (x - low) * wet; //a room that comes in amid the sound: its echoes start from silence, no click
        float echoL = 0, echoR = 0;
        for (int i = 0; i < TAPS; i++) {
            echoL += TAP_GAINS[i] * past[(pastAt - taps[0][i]) & mask];
            echoR += TAP_GAINS[i] * past[(pastAt - taps[1][i]) & mask];
        }
        float in = past[(pastAt - before) & mask];
        pastAt = (pastAt + 1) & mask;
        for (int i = 0; i < ALLPASSES; i++) {
            float[] pass = passes[i];
            int p = passAt[i];
            float delayed = pass[p];
            float kept = in - ALLPASS_GAIN * delayed;
            pass[p] = kept;
            passAt[i] = p + 1 == passLengths[i] ? 0 : p + 1;
            in = delayed + ALLPASS_GAIN * kept;
        }
        float[] m = mix;
        for (int i = 0; i < LINES; i++) {
            damped[i] += bright * (lines[i][at[i]] - damped[i]);
            m[i] = damped[i] * gains[i];
        }
        float tailL = m[0] - m[2] + m[4] - m[6] + (m[1] - m[3]) * .5f;
        float tailR = m[1] - m[3] + m[5] - m[7] + (m[0] - m[2]) * .5f;
        for (int half = LINES / 2; half > 0; half >>= 1) { //the Hadamard matrix, as a fast transform
            for (int i = 0; i < LINES; i += half << 1) {
                for (int j = i; j < i + half; j++) {
                    float a = m[j], b = m[j + half];
                    m[j] = a + b;
                    m[j + half] = a - b;
                }
            }
        }
        for (int i = 0; i < LINES; i++) {
            //the hair added keeps a tail that has died from becoming denormal numbers, slow on some processors
            lines[i][at[i]] = m[i] * .35355339f + in + 1e-15f;
            at[i] = at[i] + 1 == lengths[i] ? 0 : at[i] + 1;
        }
        left = wet * (echoGain * echoL + tailGain * tailL);
        right = wet * (echoGain * echoR + tailGain * tailR);
    }

    /** The chosen room, empty, for this stream's rate. */
    private void build() {
        int r = room - 1;
        double perMs = rate / 1000.0;
        double energy = 0;
        bright = (float) atRate(BRIGHT[r]);
        for (int i = 0; i < LINES; i++) {
            lengths[i] = Math.max(1, (int) Math.round(LINE_MS[i] * SIZE[r] * perMs));
            lines[i] = emptied(lines[i], lengths[i]);
            double gain = Math.pow(10, -3.0 * lengths[i] / rate / SECONDS[r]);
            gains[i] = (float) gain;
            energy += gain * gain / LINES;
        }
        Arrays.fill(at, 0);
        Arrays.fill(damped, 0);
        for (int i = 0; i < ALLPASSES; i++) {
            passLengths[i] = Math.max(1, (int) Math.round(ALLPASS_MS[i] * perMs));
            passes[i] = emptied(passes[i], passLengths[i]);
        }
        Arrays.fill(passAt, 0);
        int longest = before = (int) Math.round(BEFORE_MS[r] * perMs);
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < TAPS; i++) {
                taps[side][i] = Math.max(1, (int) Math.round(TAP_MS[side][i] * SIZE[r] * perMs));
                longest = Math.max(longest, taps[side][i]);
            }
        }
        past = emptied(past, Integer.highestOneBit(longest) << 1);
        pastAt = 0;
        lowCut = (float) (1 - Math.exp(-2 * Math.PI * LOW_CUT_HZ / rate));
        low = 0;
        //what the lines hold of a steady sound is 1 / (1 − energy) of what goes in; a third of the added is the echoes
        double level = Math.pow(10, LEVEL_DB[r] / 20);
        double echoes = 0;
        for (float gain : TAP_GAINS) {
            echoes += gain * gain;
        }
        echoGain = (float) (level * Math.sqrt(1 / 3.0 / echoes));
        tailGain = (float) (level * Math.sqrt(2 / 3.0 * (1 - energy) / (4.5 * energy)));
    }

    /** A one-pole filter's share given for 44.1 kHz, at this stream's rate. */
    private double atRate(double share) {
        return 1 - Math.pow(1 - share, 44_100.0 / rate);
    }

    /** {@code line} emptied, or a new one if it is shorter than {@code length}; for {@link #past}, exactly as long. */
    private float[] emptied(float[] line, int length) {
        if (line == past ? line.length != length : line.length < length) {
            return new float[length];
        }
        Arrays.fill(line, 0);
        return line;
    }
}
