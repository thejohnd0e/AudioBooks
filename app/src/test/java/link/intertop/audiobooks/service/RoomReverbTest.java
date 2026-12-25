package link.intertop.audiobooks.service;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import org.junit.After;
import org.junit.Test;

public class RoomReverbTest {

    private static final int[] RATES = {22_050, 44_100, 48_000};

    @After
    public void none() {
        RoomReverb.set(0);
    }

    @Test
    public void everyRoomDiesAwayInItsTimeAtEveryRate() {
        for (int rate : RATES) {
            for (int room = 1; room <= RoomReverb.ROOMS; room++) {
                RoomReverb.set(room);
                RoomReverb reverb = new RoomReverb();
                reverb.flush(rate);
                double seconds = RoomReverb.SECONDS[room - 1];
                float[] voice = voice(rate, rate / 2);
                int window = rate / 50;
                double[] db = new double[(int) (seconds * 50)]; // the sound after the voice stops, by 20 ms
                reverb.start(voice.length + db.length * window);
                for (float x : voice) {
                    reverb.play(x, x);
                }
                for (int i = 0; i < db.length; i++) {
                    double sum = 0;
                    for (int j = 0; j < window; j++) {
                        reverb.play(0, 0);
                        sum += reverb.left * reverb.left + reverb.right * reverb.right;
                    }
                    db[i] = 10 * Math.log10(sum + 1e-9);
                }
                int from = db.length / 6, to = db.length * 2 / 3; // past the echoes, along the tail
                double measured = -60 / (slope(db, from, to) * 50);
                assertEquals("room " + room + " at " + rate, seconds, measured, seconds * .25);
            }
        }
    }

    @Test
    public void everyRoomIsAtItsLevelUnderTheVoiceAtEveryRate() {
        for (int rate : RATES) {
            for (int room = 1; room <= RoomReverb.ROOMS; room++) {
                RoomReverb.set(room);
                RoomReverb reverb = new RoomReverb();
                reverb.flush(rate);
                float[] voice = voice(rate, 6 * rate);
                reverb.start(voice.length);
                double dry = 0, wet = 0;
                for (int i = 0; i < voice.length; i++) {
                    reverb.play(voice[i], voice[i]);
                    if (i > 3 * rate) { // the room is full by now
                        dry += 2 * voice[i] * voice[i];
                        wet += reverb.left * reverb.left + reverb.right * reverb.right;
                    }
                }
                assertEquals("room " + room + " at " + rate, RoomReverb.LEVEL_DB[room - 1],
                        10 * Math.log10(wet / dry), 2);
            }
        }
    }

    /** One voice in the middle: the room around it comes from both sides, each in its own way. */
    @Test
    public void monoGetsWidth() {
        for (int room = 1; room <= RoomReverb.ROOMS; room++) {
            RoomReverb.set(room);
            RoomReverb reverb = new RoomReverb();
            reverb.flush(44_100);
            float[] voice = voice(44_100, 3 * 44_100);
            reverb.start(voice.length);
            double both = 0, left = 0, right = 0;
            for (float x : voice) {
                reverb.play(x, x);
                both += reverb.left * reverb.right;
                left += reverb.left * reverb.left;
                right += reverb.right * reverb.right;
            }
            assertTrue("room " + room, Math.abs(both / Math.sqrt(left * right)) < .5);
            assertEquals("room " + room, 1, Math.sqrt(left / right), .15);
        }
    }

    @Test
    public void theLoudestRecordingIsNotClippedByTheRoom() throws Exception {
        RoomReverb.set(3);
        BalanceAudioProcessor processor = processor();
        float[] voice = voice(44_100, 2 * 44_100);
        float peak = 0;
        for (float x : voice) {
            peak = Math.max(peak, Math.abs(x));
        }
        int flat = 0, max = 0;
        for (int at = 0; at + FRAMES <= voice.length; at += FRAMES) {
            short[] played = play(processor, stereo(voice, at, 32_767 / peak));
            for (int i = 2; i < played.length; i++) {
                max = Math.max(max, Math.abs(played[i]));
                flat += Math.abs(played[i]) >= 32_767 && played[i] == played[i - 2] ? 1 : 0;
            }
        }
        assertTrue(max > 28_000);
        assertEquals(0, flat);
    }

    /** Turned on, to another room and off while a voice plays: no jump, and afterwards the sound exactly as it is. */
    @Test
    public void theKnobTurnsWithoutAClick_andOffIsOff() throws Exception {
        BalanceAudioProcessor processor = processor();
        float[] tone = new float[120 * FRAMES];
        for (int i = 0; i < tone.length; i++) {
            tone[i] = (float) (6_000 * Math.sin(2 * Math.PI * 200 * i / 44_100));
        }
        int last = 0, before = 0;
        short[] in = new short[0], out = new short[0];
        for (int b = 0; b < 120; b++) {
            if (b % 20 == 10) {
                RoomReverb.set(new int[] {4, 1, 6, 2, 0, 0}[b / 20]);
            }
            in = stereo(tone, b * FRAMES, 1);
            out = play(processor, in);
            for (int i = 0; i < out.length && b < 111; i += 2) { // the tone's own bend is 5 a sample, a click's its height
                assertTrue("buffer " + b, b == 0 || Math.abs(out[i] - 2 * last + before) < 40);
                before = last;
                last = out[i];
            }
        }
        assertArrayEquals(in, out);
    }

    @Test
    public void aSeekLeavesNoTailOfTheOldPlace() throws Exception {
        RoomReverb.set(5);
        BalanceAudioProcessor processor = processor();
        float[] voice = voice(44_100, 44_100);
        for (int at = 0; at + FRAMES <= voice.length; at += FRAMES) {
            play(processor, stereo(voice, at, 1));
        }
        processor.flush();
        for (int b = 0; b < 10; b++) {
            for (short sample : play(processor, new short[2 * FRAMES])) {
                assertEquals(0, sample);
            }
        }
        assertFalse(processor.isEnded());
    }

    // ----------------------------------------------------------------

    private static final int FRAMES = 1152;

    /** Noise where a voice is: 300 to 2 000 Hz. */
    private static float[] voice(int rate, int frames) {
        Random random = new Random(7);
        float[] out = new float[frames];
        double high = 1 - Math.exp(-2 * Math.PI * 2_000 / rate), low = 1 - Math.exp(-2 * Math.PI * 300 / rate);
        double a = 0, b = 0, c = 0, d = 0;
        for (int i = 0; i < frames; i++) {
            a += high * (random.nextGaussian() * 6_000 - a);
            b += high * (a - b);
            c += low * (b - c);
            d += low * (b - c - d);
            out[i] = (float) (b - c - d);
        }
        return out;
    }

    /** The straight line through {@code y} from {@code from} to {@code to}: its rise per step. */
    private static double slope(double[] y, int from, int to) {
        double n = to - from, sx = 0, sy = 0, sxx = 0, sxy = 0;
        for (int i = from; i < to; i++) {
            sx += i;
            sy += y[i];
            sxx += (double) i * i;
            sxy += i * y[i];
        }
        return (n * sxy - sx * sy) / (n * sxx - sx * sx);
    }

    private static BalanceAudioProcessor processor() throws Exception {
        BalanceAudioProcessor processor = new BalanceAudioProcessor(() -> 0);
        processor.configure(new AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT));
        processor.flush();
        return processor;
    }

    private static short[] stereo(float[] mono, int at, float gain) {
        short[] out = new short[2 * FRAMES];
        for (int i = 0; i < FRAMES; i++) {
            out[2 * i] = out[2 * i + 1] = (short) Math.round(mono[at + i] * gain);
        }
        return out;
    }

    private static short[] play(BalanceAudioProcessor processor, short[] samples) {
        ByteBuffer input = ByteBuffer.allocateDirect(2 * samples.length).order(ByteOrder.nativeOrder());
        input.asShortBuffer().put(samples);
        processor.queueInput(input);
        ByteBuffer output = processor.getOutput();
        short[] played = new short[output.remaining() / 2];
        output.asShortBuffer().get(played);
        output.position(output.limit());
        return played;
    }
}
