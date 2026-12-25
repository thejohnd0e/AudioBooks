package link.intertop.audiobooks.service;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.After;
import org.junit.Test;

public class BandEqualizerTest {

    private static final int FRAMES = 1152;

    @After
    public void flat() {
        BandEqualizer.set(new int[0]);
    }

    @Test
    public void aBandMovesItsFrequencyByItsLevel_andLeavesTheFarOnesAlone() {
        for (int rate : new int[] {22_050, 44_100, 48_000}) {
            for (int band = 0; band < BandEqualizer.BANDS; band++) {
                if (BandEqualizer.hz(band) > rate * .45) {
                    continue;
                }
                for (int level : new int[] {-1500, -300, 600, 1500}) {
                    int[] levels = new int[BandEqualizer.BANDS];
                    levels[band] = level;
                    BandEqualizer.set(levels);
                    String at = band + " at " + rate + " by " + level;
                    assertEquals(at, level / 100.0, gainDb(rate, BandEqualizer.hz(band)), .1);
                    int far = band < 2 ? 3 : 0;
                    assertEquals(at, 0, gainDb(rate, BandEqualizer.hz(far)), 1.2);
                }
            }
        }
    }

    /** A narrow recording has no 14 kHz: that band does nothing there, the others play as ever. */
    @Test
    public void aBandAboveTheRecordingIsNotPlayed() {
        BandEqualizer.set(new int[] {0, 0, 0, 0, 1500});
        assertEquals(0, gainDb(22_050, 9_000), .001);
        BandEqualizer.set(new int[] {0, 0, 0, 600, 1500});
        assertEquals(6, gainDb(22_050, 3_600), .1);
    }

    @Test
    public void flatIsTheSoundExactly_alsoAfterACurve() throws Exception {
        BalanceAudioProcessor processor = processor();
        short[] in = new short[0], out = new short[0];
        for (int b = 0; b < 40; b++) {
            BandEqualizer.set(b < 15 ? new int[] {600, 0, 200, 400, 100} : new int[BandEqualizer.BANDS]);
            in = tone(b, 440, 9_000);
            out = play(processor, in);
        }
        assertArrayEquals(in, out);
    }

    /** From one end of every band to the other while a tone plays: it swells and falls, but never jumps. */
    @Test
    public void aChangeGlides() throws Exception {
        BalanceAudioProcessor processor = processor();
        int last = 0, before = 0;
        for (int b = 0; b < 60; b++) {
            int level = b % 20 < 10 ? 0 : b < 40 ? 1200 : -1500;
            BandEqualizer.set(new int[] {level, level, level, level, level});
            short[] out = play(processor, tone(b, 200, 3_000));
            for (int i = 0; i < out.length; i += 2) {
                // the tone at its loudest bends by 12 a sample; a click bends by its own height
                assertTrue("buffer " + b + ": " + (out[i] - 2 * last + before), b == 0 || Math.abs(out[i] - 2 * last + before) < 60);
                before = last;
                last = out[i];
            }
        }
    }

    @Test
    public void raisedBandsAreNotCutOff() throws Exception {
        BandEqualizer.set(new int[] {1500, 1500, 1500, 1500, 1500});
        BalanceAudioProcessor processor = processor();
        int flat = 0, max = 0;
        for (int b = 0; b < 60; b++) {
            short[] out = play(processor, tone(b, 230, 32_000));
            for (int i = 2; i < out.length; i++) {
                max = Math.max(max, Math.abs(out[i]));
                flat += Math.abs(out[i]) >= 32_767 && out[i] == out[i - 2] ? 1 : 0;
            }
        }
        assertTrue(max > 30_000);
        assertTrue("" + flat, flat < 60); // the round top of a tone at full scale, not a cut one
    }

    // ----------------------------------------------------------------

    /** What a tone of {@code hz} gains, dB. */
    private static double gainDb(int rate, int hz) {
        BandEqualizer equalizer = new BandEqualizer();
        equalizer.flush(rate);
        if (!equalizer.start()) {
            return 0;
        }
        double in = 0, out = 0;
        for (int i = 0; i < 2 * rate; i++) {
            float x = (float) (1_000 * Math.sin(2 * Math.PI * hz * i / rate));
            equalizer.play(x, -x);
            if (i >= rate) {
                in += x * x;
                out += equalizer.left * equalizer.left;
                assertEquals(equalizer.left, -equalizer.right, .01);
            }
        }
        assertFalse(Double.isNaN(out));
        return 10 * Math.log10(out / in);
    }

    private static BalanceAudioProcessor processor() throws Exception {
        BalanceAudioProcessor processor = new BalanceAudioProcessor(() -> 0);
        processor.configure(new AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT));
        processor.flush();
        return processor;
    }

    private static short[] tone(int buffer, int hz, int height) {
        short[] out = new short[2 * FRAMES];
        for (int i = 0; i < FRAMES; i++) {
            out[2 * i] = out[2 * i + 1] =
                    (short) Math.round(height * Math.sin(2 * Math.PI * hz * (buffer * FRAMES + i) / 44_100.0));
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
