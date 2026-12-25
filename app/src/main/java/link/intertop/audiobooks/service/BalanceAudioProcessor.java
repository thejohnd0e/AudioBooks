package link.intertop.audiobooks.service;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.function.IntSupplier;

/**
 * The equalizer's bands, the left/right balance, the bass, the room and the volume boost of playback, played by the
 * audio sink ({@link EndAwareRenderersFactory}): audiofx has no balance; its BassBoost (AOSP's LVM bundle) turns the whole sound
 * down to make room for the bass — 3 dB at its lowest step, 9 dB at its highest, while the bass gains at most 15 — so
 * the bass mostly wins by the rest losing, and on the phone speaker it plays no bass at all but keeps the cut; its
 * LoudnessEnhancer lets the level go in 15 ms, within two periods of a low voice, and so roughens it. Mono is played
 * as stereo so that it can lean to a side too. The balance and the bass are the app's ({@link #setBalance},
 * {@link #setBass}), the boost is the player's; all are read for every buffer: a change is heard at once, ramped so it
 * does not click. The sink hands it 16-bit PCM (it converts other PCM first while float output is off, as it is here);
 * anything else and more than two channels pass untouched.
 * <p>
 * Volume boost lifts a quiet recording by up to {@link #BOOST_MAX} percent (to eight times): it is part of the channels'
 * gains, ramped like the balance. Bass lifts the body of the voice by up to {@link #BASS_MAX_DB} at {@link #BASS_HZ}:
 * the sound plus a band of it around there, so hum and rumble below gain little and the treble nothing (at full boost
 * +1.3 dB at 50 Hz, +0.3 dB at 1 kHz). The band's filter never changes, only its share does, ramped over a buffer:
 * turning the knob or the equalizer never clicks.
 * <p>
 * The bands ({@link BandEqualizer}) come first, the 3D knob's room ({@link RoomReverb}) after the bass.
 * <p>
 * What any of them adds may not fit under full scale. Cut off, it crackles; so while one is on the sound is held back by
 * {@link #AHEAD} blocks of 5 ms, and the gain goes down over that time <em>before</em> a loud place comes, and back up
 * with τ = 150 ms after it. No sample leaves above full scale, and the gain never moves within a period of the voice as
 * fast as the voice itself: on speech boosted four times 1.1 % of distortion, where a gain that drops as the loud place
 * is reached left 4 %, LoudnessEnhancer 8 % (and 2 dB less volume) and clipping 12 %. The peak is read as it will leave,
 * after the balance, so a side turned down cannot hold the other one down. Nothing is lost or repeated when the line
 * goes in or out; the sound comes up to 20 ms later through it. With none on, the sound plays exactly as it is.
 * <p>
 * Per sample that is the filter, a peak and a few multiplications, no log/exp, nothing allocated.
 */
@OptIn(markerClass = UnstableApi.class)
public final class BalanceAudioProcessor extends BaseAudioProcessor {

    /** The balance runs from all left ({@code -MAX}) through the centre (0) to all right ({@code MAX}). */
    public static final int MAX = 100;
    /** The bass knob's strength runs from 0 (none) to this, {@link #BASS_MAX_DB} of boost. */
    public static final int BASS_MAX = 1000;
    static final float BASS_MAX_DB = 9f;
    /** The band the bass adds: a band-pass at this frequency (Hz) of this Q, peak gain 1. */
    static final double BASS_HZ = 150, BASS_Q = 1.6;
    /** The boost runs from 0 (none) to this many percent more volume, of the samples: 700 is eight times. */
    public static final int BOOST_MAX = 700;
    /** The same end as it is heard ({@link #heard}): three and a half times as loud. */
    public static final int HEARD_MAX = 250;
    /** Loudness goes by the samples to this power: 10 dB more is heard as twice as loud. */
    private static final double HEARING = 2 * Math.log10(2);

    /** Full scale of the 16-bit samples; −32768 is a sample as it is, not one above it. */
    private static final float FULL = 32767f, FIT = 32768f;
    /** Blocks of 5 ms the sound is held back by, and the gain's way back in one: 1 − e^(−5 ms / 150 ms). */
    static final int AHEAD = 3;
    private static final float RECOVER = .0328f;

    /** Gains of the left and right channel, replaced as a pair so a buffer never gets halves of two balances. */
    private static volatile float[] channelGains = {1f, 1f};
    /** The share of the bass band added to the sound, 0 for none: 10^(dB/20) − 1. */
    private static volatile float bassShare;

    /** The boost of what this player plays, in percent more volume. */
    private final IntSupplier boost;

    /** The gains the last buffer ended with, and their steps over this buffer; playback thread, as all below. */
    private float left = 1f;
    private float right = 1f;
    private float leftStep;
    private float rightStep;
    /** The bass band's share the last buffer ended with, and its step over this one. */
    private float bass;
    private float bassStep;
    /** The band-pass: its coefficients (b1 = 0, b2 = −b0), x1 x2 y1 y2 of each channel. */
    private float b0, a1, a2;
    private final float[] state = new float[8];
    private final BandEqualizer bands = new BandEqualizer();
    private final RoomReverb room = new RoomReverb();

    /** Frames per 5 ms. */
    private int block = 1;
    /** The sound goes through the line: something is, or was a moment ago, lifted. */
    private boolean held;
    /** The line: a block being filled and the {@link #AHEAD} before it, stereo; the frames of sound in each. */
    private float[] line = new float[2 * (AHEAD + 1)];
    private final int[] lengths = new int[AHEAD + 1];
    /** The most gain each block of the line can be played at. */
    private final float[] caps = new float[AHEAD + 1];
    private int slot;
    private int filled;
    private float peak;
    /** The gain that fits every block of the line, going back to 1; the last ones, whose mean is the gain played. */
    private float limiter = 1f;
    private final float[] limits = new float[AHEAD];
    private int turn;
    /** The gain the last block played ended with. */
    private float gain = 1f;

    /** @param boost the volume boost, 0 (none) to {@link #BOOST_MAX} percent more; asked on the playback thread */
    BalanceAudioProcessor(@NonNull IntSupplier boost) {
        this.boost = boost;
    }

    /** Sets the balance, clamped to {@code ±MAX}; any thread. */
    public static void setBalance(int balance) {
        channelGains = gains(balance);
    }

    /** Sets the bass from the knob's strength, 0 (none) to {@link #BASS_MAX}, clamped; any thread. */
    public static void setBass(int strength) {
        float db = Math.max(0, Math.min(BASS_MAX, strength)) * BASS_MAX_DB / BASS_MAX;
        bassShare = (float) Math.pow(10, db / 20) - 1;
    }

    /**
     * The left and right gain for {@code balance}: the side it leans away from is turned down linearly, as Android's
     * own audio balance does, the other stays full. The centre is exactly 1 and 1: the samples play as they are.
     */
    static float[] gains(int balance) {
        int b = Math.max(-MAX, Math.min(MAX, balance));
        return new float[]{b > 0 ? 1f - (float) b / MAX : 1f, b < 0 ? 1f + (float) b / MAX : 1f};
    }

    /** How many times louder {@code percent} of boost plays; clamped to {@link #BOOST_MAX}. */
    static float factor(int percent) {
        return 1f + clampBoost(percent) / 100f;
    }

    /**
     * How many percent louder {@code percent} of boost is heard, while the recording has room for it: four times the
     * samples is only 2.3 times as loud, and it is this number the user is shown.
     */
    public static int heard(int percent) {
        return (int) Math.round(100 * (Math.pow(factor(percent), HEARING) - 1));
    }

    /** The boost heard as {@code heard} percent louder; clamped to {@link #BOOST_MAX}. */
    public static int boostHeardAs(int heard) {
        return clampBoost((int) Math.round(100 * (Math.pow(1 + Math.max(0, heard) / 100.0, 1 / HEARING) - 1)));
    }

    /** {@code percent} of boost within 0 to {@link #BOOST_MAX}. */
    public static int clampBoost(int percent) {
        return Math.max(0, Math.min(BOOST_MAX, percent));
    }

    @NonNull
    @Override
    protected AudioFormat onConfigure(@NonNull AudioFormat inputAudioFormat) {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT
                || inputAudioFormat.channelCount < 1 || inputAudioFormat.channelCount > 2) {
            return AudioFormat.NOT_SET;
        }
        return new AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT);
    }

    @Override
    public void queueInput(@NonNull ByteBuffer inputBuffer) {
        int position = inputBuffer.position();
        int limit = inputBuffer.limit();
        int frameSize = inputAudioFormat.bytesPerFrame;
        int frames = (limit - position) / frameSize;
        if (frames == 0) {
            return;
        }
        ByteBuffer buffer = replaceOutputBuffer((pending() + frames) * outputAudioFormat.bytesPerFrame);
        float[] sides = channelGains;
        float factor = factor(boost.getAsInt());
        float toLeft = sides[0] * factor;
        float toRight = sides[1] * factor;
        float share = bassShare;
        boolean lift = share > 0 || bass > 0; //on, or going off
        boolean shaped = bands.start();
        boolean inRoom = room.start(frames);
        if (lift || shaped || inRoom || toLeft > 1f || toRight > 1f || left > 1f || right > 1f) {
            if (!held) {
                hold();
            }
        } else if (held && isCalm()) {
            release(buffer);
        }
        if (!held && frameSize == 4 && left == 1f && right == 1f && toLeft == 1f && toRight == 1f) {
            buffer.put(inputBuffer);
        } else {
            leftStep = (toLeft - left) / frames;
            rightStep = (toRight - right) / frames;
            bassStep = (share - bass) / frames;
            for (int i = position, end = position + frames * frameSize; i < end; i += frameSize) {
                float l = inputBuffer.getShort(i);
                float r = frameSize == 2 ? l : inputBuffer.getShort(i + 2);
                left += leftStep;
                right += rightStep;
                if (shaped) {
                    bands.play(l, r);
                    l = bands.left;
                    r = bands.right;
                }
                if (lift) {
                    bass += bassStep;
                    l += bass * band(0, l);
                    r = frameSize == 2 ? l : r + bass * band(4, r);
                }
                if (inRoom) {
                    room.play(l, r);
                    l += room.left;
                    r += room.right;
                }
                if (held) {
                    hold(l * left, r * right, buffer);
                } else {
                    buffer.putShort(sample(l * left)).putShort(sample(r * right));
                }
            }
            inputBuffer.position(limit);
        }
        if (inRoom) {
            room.end();
        }
        left = toLeft;
        right = toRight;
        if (lift && share == 0) { //off: the band is forgotten, unheard (the ramp may have ended at a hair from 0)
            Arrays.fill(state, 0);
        }
        bass = share;
        buffer.flip();
    }

    // ---------------------------------------------------------------- the line

    /** Puts the line in: empty blocks before the sound to come. */
    private void hold() {
        held = true;
        Arrays.fill(lengths, 0);
        Arrays.fill(caps, 1f);
        Arrays.fill(limits, 1f);
        limiter = 1f;
        gain = 1f;
        slot = 0;
        filled = 0;
        peak = 0;
    }

    /** One frame into the line; a block it fills plays the one {@link #AHEAD} before it. */
    private void hold(float l, float r, ByteBuffer out) {
        int at = 2 * (slot * block + filled);
        line[at] = l;
        line[at + 1] = r;
        peak = Math.max(peak, Math.max(Math.abs(l), Math.abs(r)));
        if (++filled == block) {
            advance(out);
        }
    }

    /**
     * Ends the block being filled and plays the oldest one. The gain at each of its ends is the mean of
     * {@link #AHEAD} limits, every one of which fits the blocks on both sides of that end, so nothing in it leaves
     * above full scale.
     */
    private void advance(ByteBuffer out) {
        lengths[slot] = filled;
        caps[slot] = peak > FIT ? FULL / peak : 1f;
        filled = 0;
        peak = 0;
        float fits = 1f;
        for (float cap : caps) {
            fits = Math.min(fits, cap);
        }
        limiter = Math.min(fits, 1f - limiter < .001f ? 1f : limiter + (1f - limiter) * RECOVER);
        limits[turn] = limiter;
        turn = (turn + 1) % AHEAD;
        float to = 0;
        for (float limit : limits) {
            to += limit;
        }
        to /= AHEAD;
        slot = (slot + 1) % (AHEAD + 1);
        float step = (to - gain) / block;
        for (int i = 2 * slot * block, end = i + 2 * lengths[slot]; i < end; i += 2) {
            gain += step;
            out.putShort(sample(line[i] * gain)).putShort(sample(line[i + 1] * gain));
        }
        lengths[slot] = 0;
        gain = to;
    }

    /** Nothing in the line is, or was just, turned down: the sound goes on without it as with it. */
    private boolean isCalm() {
        for (float cap : caps) {
            if (cap < 1f) {
                return false;
            }
        }
        for (float limit : limits) {
            if (limit < 1f) {
                return false;
            }
        }
        return peak <= FIT && gain == 1f;
    }

    /** Plays what the line holds and takes it out. */
    private void release(ByteBuffer out) {
        for (int i = 0; i <= AHEAD; i++) {
            advance(out);
        }
        held = false;
    }

    /** The frames in the line. */
    private int pending() {
        int frames = 0;
        if (held) {
            frames = filled;
            for (int length : lengths) {
                frames += length;
            }
        }
        return frames;
    }

    @Override
    protected void onQueueEndOfStream() {
        int frames = pending();
        if (frames > 0) {
            ByteBuffer buffer = replaceOutputBuffer(frames * outputAudioFormat.bytesPerFrame);
            release(buffer);
            buffer.flip();
        }
        held = false;
    }

    // ---------------------------------------------------------------- the samples

    /** One sample of channel {@code c} (its state from {@code c}) through the bass band-pass. */
    private float band(int c, float x) {
        float y = b0 * (x - state[c + 1]) - a1 * state[c + 2] - a2 * state[c + 3];
        state[c + 1] = state[c];
        state[c] = x;
        state[c + 3] = state[c + 2];
        state[c + 2] = y;
        return y;
    }

    @Override
    protected void onFlush(@NonNull StreamMetadata streamMetadata) {
        //a new stream starts at the balance, the boost and the bass, no ramp
        float[] sides = channelGains;
        float factor = factor(boost.getAsInt());
        left = sides[0] * factor;
        right = sides[1] * factor;
        bass = bassShare;
        bands.flush(inputAudioFormat.sampleRate);
        room.flush(inputAudioFormat.sampleRate);
        held = false;
        block = Math.max(1, inputAudioFormat.sampleRate / 200);
        if (line.length < 2 * block * (AHEAD + 1)) {
            line = new float[2 * block * (AHEAD + 1)];
        }
        Arrays.fill(state, 0);
        //RBJ's band-pass of peak gain 1 at this stream's rate, computed once in double
        double w = 2 * Math.PI * BASS_HZ / Math.max(1, inputAudioFormat.sampleRate);
        double alpha = Math.sin(w) / (2 * BASS_Q);
        b0 = (float) (alpha / (1 + alpha));
        a1 = (float) (-2 * Math.cos(w) / (1 + alpha));
        a2 = (float) ((1 - alpha) / (1 + alpha));
    }

    @Override
    protected void onReset() {
        held = false;
    }

    /** Saturated: a ramp's float steps may end a hair above 1, and 32768 would wrap to -32768 (a click). */
    private static short sample(float value) {
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(value)));
    }
}
