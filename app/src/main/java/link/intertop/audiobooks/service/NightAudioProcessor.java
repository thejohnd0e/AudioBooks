package link.intertop.audiobooks.service;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import java.nio.ByteBuffer;

/**
 * Night sound, played by the audio sink ({@link EndAwareRenderersFactory}): it evens the level for listening quietly,
 * however loud the recording is. It comes before the bass and the boost ({@link BalanceAudioProcessor}), which so lift
 * the evened sound; after them it would even them away, and turning the boost up would change nothing. Mono or stereo.
 * Every 5 ms block, a slow leveler steers the speech peaks to {@link #TARGET} (lifting
 * whispers by up to 12 dB, taking shouts down by up to 12 dB) and a limiter keeps every sample under {@link #CEILING}.
 * Blocks under {@link #GATE} (pauses, hiss) leave the level as it is instead of raising it. The block's peak is read
 * before it is played, so the gain goes down before the first sample that would be too loud, not after it; within a
 * block it moves linearly. Per sample that is a peak pass and a multiplication, nothing allocated. The level is kept
 * over seeks and chapters, which then start at the gain they left off with. The setting is the app's
 * ({@link #setNightSound}), read for every buffer; switched off, the gain glides back to 1 and the sound then plays
 * exactly as it is.
 */
@OptIn(markerClass = UnstableApi.class)
public final class NightAudioProcessor extends BaseAudioProcessor {

    /** Levels in 16-bit sample units: −12, −6, −40 dBFS and full scale; the leveler's gain is within ±12 dB. */
    static final float TARGET = 8192f, CEILING = 16384f, GATE = 328f, FULL = 32767f, GAIN_MIN = .25f, GAIN_MAX = 4f;
    /**
     * Steps per 5 ms block, 1 − e^(−5 ms / τ): the level follows louder peaks with τ = 100 ms and quieter ones with
     * τ = 1.5 s; the limiter, and the gain going back to 1 once night sound is off, recover with τ = 100 ms.
     */
    private static final float ATTACK = .0488f, RELEASE = .00333f, RECOVER = .0488f;

    private static volatile boolean nightSound;

    /** Playback thread: frames per 5 ms, smoothed peak, limiter, the gain the last block ended with. */
    private int block = 1;
    /** Bytes per frame: 2 for mono, 4 for stereo. */
    private int frameSize = 4;
    private float env = TARGET;
    private float limiter = 1f;
    private float gain = 1f;
    private boolean wasNight;

    /** Turns the night sound on or off; any thread. */
    public static void setNightSound(boolean on) {
        nightSound = on;
    }

    @NonNull
    @Override
    protected AudioFormat onConfigure(@NonNull AudioFormat inputAudioFormat) {
        return inputAudioFormat.encoding == C.ENCODING_PCM_16BIT
                && inputAudioFormat.channelCount >= 1 && inputAudioFormat.channelCount <= 2
                ? inputAudioFormat : AudioFormat.NOT_SET;
    }

    @Override
    public void queueInput(@NonNull ByteBuffer inputBuffer) {
        int position = inputBuffer.position();
        int limit = inputBuffer.limit();
        int frames = (limit - position) / frameSize;
        if (frames == 0) {
            return;
        }
        ByteBuffer buffer = replaceOutputBuffer(limit - position);
        boolean night = nightSound;
        if (night && !wasNight) { //starts at the gain it has and adapts from there
            env = TARGET;
            limiter = 1f;
        }
        wasNight = night;
        if (!night && gain == 1f) {
            buffer.put(inputBuffer);
        } else {
            for (int i = position, end = position + frames * frameSize; i < end; ) {
                i = level(inputBuffer, buffer, i, Math.min(block, (end - i) / frameSize), night);
            }
            inputBuffer.position(limit);
        }
        buffer.flip();
    }

    /**
     * Plays one block of {@code frames} frames from {@code i} at the night gain, or, with night sound off, at a gain
     * going back to 1; returns the index after it. Both ends of every ramp are at most the block's cap, so no sample
     * leaves above the ceiling (but for a rounding step of the float ramps).
     */
    private int level(ByteBuffer in, ByteBuffer out, int i, int frames, boolean night) {
        float ceiling = night ? CEILING : FULL;
        float loud = ceiling / gain; //a sample above it would leave too loud at the gain the last block ended with
        float peak = 0;
        int over = frames;
        for (int f = 0, j = i; f < frames; f++, j += frameSize) {
            float a = Math.abs((float) in.getShort(j));
            if (frameSize == 4) {
                a = Math.max(a, Math.abs((float) in.getShort(j + 2)));
            }
            if (a > peak) {
                peak = a;
                if (a > loud && over == frames) {
                    over = f;
                }
            }
        }
        float cap = ceiling / Math.max(1, peak);
        float k = (float) frames / block; //a buffer's short last block moves the level less
        float next;
        if (night) {
            if (peak > GATE) {
                env += (peak - env) * (peak > env ? ATTACK : RELEASE) * k;
            }
            float slow = Math.max(GAIN_MIN, Math.min(GAIN_MAX, TARGET / env));
            limiter = Math.min(limiter + (1f - limiter) * RECOVER * k, cap / slow);
            next = slow * limiter;
        } else { //back to 1, exactly: only a gain still above it is held under full scale
            cap = Math.max(1f, cap);
            next = Math.min(cap, Math.abs(gain - 1f) < .001f ? 1f : gain + (1f - gain) * RECOVER * k);
        }
        int f = 0;
        if (over < frames) { //down to the cap by the first sample that would be too loud
            play(in, out, i, over, gain, cap);
            f = over;
            gain = cap;
        }
        play(in, out, i + frameSize * f, frames - f, gain, next);
        gain = next;
        return i + frameSize * frames;
    }

    /** Plays {@code frames} frames from {@code i}, the gain going from {@code from} to {@code to}. */
    private void play(ByteBuffer in, ByteBuffer out, int i, int frames, float from, float to) {
        float step = (to - from) / frames;
        float g = from;
        for (int end = i + frameSize * frames; i < end; i += frameSize) {
            g += step;
            for (int j = i; j < i + frameSize; j += 2) {
                out.putShort(scale(in.getShort(j), g));
            }
        }
    }

    @Override
    protected void onFlush(@NonNull StreamMetadata streamMetadata) {
        block = Math.max(1, inputAudioFormat.sampleRate / 200);
        frameSize = inputAudioFormat.bytesPerFrame;
    }

    @Override
    protected void onReset() {
        gain = 1f;
        wasNight = false;
    }

    private static short scale(float sample, float gain) {
        //saturated: a ramp's float steps may end a hair above 1, and 32768 would wrap to -32768 (a click)
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(sample * gain)));
    }
}
