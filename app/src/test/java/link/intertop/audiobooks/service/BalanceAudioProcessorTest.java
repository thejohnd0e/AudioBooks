package link.intertop.audiobooks.service;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.AudioProcessor.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import org.junit.After;
import org.junit.Test;

public class BalanceAudioProcessorTest {

    private static final short[] SAMPLES = {0, 1, -1, 12345, -12345, Short.MAX_VALUE, Short.MIN_VALUE, 7};

    /** The boost of the player under test. */
    private static int boost;

    @After
    public void centre() {
        BalanceAudioProcessor.setBalance(0);
        BalanceAudioProcessor.setBass(0);
        boost = 0;
    }

    @Test
    public void bassLiftsTheVoiceAndLeavesTheTrebleAsItWas() throws Exception {
        BalanceAudioProcessor.setBass(BalanceAudioProcessor.BASS_MAX);
        assertEquals(2_000 * 2.818, steadyPeak(2, 150, 2_000), 60); //+9 dB
        assertEquals(2_000, steadyPeak(2, 3_000, 2_000), 20); //nothing else is turned down, unlike audiofx BassBoost
        assertEquals(2_000 * 2.818, steadyPeak(1, 150, 2_000), 60);
    }

    @Test
    public void bassThatWouldClipIsHeldJustUnderFullScale() throws Exception {
        BalanceAudioProcessor processor = processor(2);
        BalanceAudioProcessor.setBass(BalanceAudioProcessor.BASS_MAX);
        for (int b = 0; b < 60; b++) {
            short[] played = play(processor, wave(2, 20_000, 150, b)); //lifted to 56 000
            for (int i = 4; i < played.length; i++) { //a sine's top, not the flat top of a clipped one
                assertFalse(Math.abs(played[i]) >= 32_766 && Math.abs(played[i - 2]) >= 32_766
                        && Math.abs(played[i - 4]) >= 32_766);
            }
            assertTrue(b < 20 || peak(played) > 30_000); //held under full scale, not turned down for good
        }
    }

    @Test
    public void bassGoesOffWithoutAClick() throws Exception {
        BalanceAudioProcessor processor = processor(2);
        BalanceAudioProcessor.setBass(BalanceAudioProcessor.BASS_MAX);
        short[] last = new short[0];
        for (int b = 0; b < 80; b++) {
            if (b == 40) {
                BalanceAudioProcessor.setBass(0);
            }
            short[] played = play(processor, wave(2, 2_000, 150, b));
            short[] both = join(last, played);
            for (int i = 2; i < both.length; i++) { //a 150 Hz tone of 5 600 moves at most 120 a sample
                assertTrue(Math.abs(both[i] - both[i - 2]) < 200);
            }
            last = played;
        }
        assertEquals(2_000, peak(last), 2); //and plays as it is again
    }

    @Test
    public void aSideTurnedDownDoesNotHoldTheOtherDown() throws Exception {
        BalanceAudioProcessor processor = processor(2);
        BalanceAudioProcessor.setBass(BalanceAudioProcessor.BASS_MAX);
        BalanceAudioProcessor.setBalance(BalanceAudioProcessor.MAX); //all right
        int right = 0;
        for (int b = 0; b < 60; b++) {
            short[] loud = wave(2, 20_000, 150, b);
            short[] quiet = wave(2, 1_000, 3_000, b);
            for (int i = 1; i < loud.length; i += 2) {
                loud[i] = quiet[i]; //loud bass on the left, a quiet treble on the right
            }
            short[] played = play(processor, loud);
            for (int i = 1; b >= 40 && i < played.length; i += 2) {
                right = Math.max(right, Math.abs(played[i]));
            }
        }
        assertEquals(1_000, right, 20);
    }

    @Test
    public void boostOffPlaysTheSoundAsItIsAgain() throws Exception {
        BalanceAudioProcessor processor = processor(2);
        boost = BalanceAudioProcessor.BOOST_MAX;
        for (int b = 0; b < 40; b++) {
            play(processor, wave(2, 2_000, 1_000, b));
        }
        boost = 0;
        short[] played = new short[0];
        for (int b = 40; b < 100; b++) {
            played = play(processor, wave(2, 2_000, 1_000, b));
        }
        assertEquals(2_000, peak(played), 2);
    }

    @Test
    public void boostChangesWithoutAClick() throws Exception {
        BalanceAudioProcessor processor = processor(2);
        short[] last = new short[0];
        for (int b = 0; b < 80; b++) {
            if (b == 40) {
                boost = BalanceAudioProcessor.BOOST_MAX;
            }
            short[] played = play(processor, wave(2, 1_000, 150, b));
            short[] both = join(last, played);
            for (int i = 2; i < both.length; i++) { //a 150 Hz tone of 8 000 moves at most 171 a sample
                assertTrue(Math.abs(both[i] - both[i - 2]) < 250);
            }
            last = played;
        }
    }

    @Test
    public void theCentrePlaysTheSamplesAsTheyAre() throws Exception {
        assertArrayEquals(SAMPLES, play(processor(2), SAMPLES));
        short[] mono = play(processor(1), SAMPLES);
        for (int i = 0; i < SAMPLES.length; i++) {
            assertEquals(SAMPLES[i], mono[2 * i]);
            assertEquals(SAMPLES[i], mono[2 * i + 1]);
        }
    }

    @Test
    public void monoPlaysAsStereoAndLeansToASide() throws Exception {
        BalanceAudioProcessor.setBalance(-100);
        short[] played = play(processor(1), SAMPLES);
        assertEquals(2 * SAMPLES.length, played.length);
        for (int i = 0; i < SAMPLES.length; i++) {
            assertEquals(SAMPLES[i], played[2 * i]);
            assertEquals(0, played[2 * i + 1]);
        }
    }

    @Test
    public void aChangeWhilePlayingIsSpreadOverOneBuffer() throws Exception {
        BalanceAudioProcessor processor = processor(2);
        short[] loud = new short[200];
        Arrays.fill(loud, (short) 10_000);
        BalanceAudioProcessor.setBalance(50);
        short[] ramp = play(processor, loud);
        assertTrue(ramp[0] < 10_000 && ramp[0] > 9_900);
        assertEquals(5_000, ramp[ramp.length - 2]);
        short[] after = play(processor, loud);
        for (int i = 0; i < after.length; i += 2) {
            //the left is turned down linearly, the right untouched
            assertEquals(5_000, after[i]);
            assertEquals(10_000, ramp[i + 1]);
            assertEquals(10_000, after[i + 1]);
        }
    }

    /** The number shown: four times the samples is 2.3 times as loud. Every place of the bar reads back as itself. */
    @Test
    public void theBoostIsShownAsItIsHeard() {
        assertEquals(0, BalanceAudioProcessor.heard(0));
        assertEquals(52, BalanceAudioProcessor.heard(100));
        assertEquals(130, BalanceAudioProcessor.heard(300));
        assertEquals(BalanceAudioProcessor.HEARD_MAX, BalanceAudioProcessor.heard(BalanceAudioProcessor.BOOST_MAX));
        assertEquals(BalanceAudioProcessor.BOOST_MAX,
                BalanceAudioProcessor.boostHeardAs(BalanceAudioProcessor.HEARD_MAX));
        assertEquals(0, BalanceAudioProcessor.boostHeardAs(-5));
        for (int heard = 0; heard <= BalanceAudioProcessor.HEARD_MAX; heard++) {
            assertEquals(heard, BalanceAudioProcessor.heard(BalanceAudioProcessor.boostHeardAs(heard)));
        }
    }

    @Test
    public void boostLiftsAQuietRecordingByThePercentAskedAndNothingMore() throws Exception {
        boost = BalanceAudioProcessor.BOOST_MAX; //eight times
        assertEquals(16_000, steadyPeak(2, 1_000, 2_000), 160);
        assertEquals(16_000, steadyPeak(1, 1_000, 2_000), 160);
        boost = 50;
        assertEquals(3_000, steadyPeak(2, 1_000, 2_000), 30);
    }

    @Test
    public void aLoudVoiceBoostedEightTimesStaysATone() throws Exception {
        for (int hz : new int[] {110, 220, 1_000}) { //low voices are what a fast gain roughens
            BalanceAudioProcessor processor = processor(2);
            boost = BalanceAudioProcessor.BOOST_MAX;
            short[] all = new short[0];
            for (int b = 0; b < 80; b++) {
                short[] played = play(processor, wave(2, 13_000, hz, b)); //boosted: 104 000, past full scale
                all = b < 40 ? all : join(all, played);
            }
            assertTrue(peak(all) > 32_000); //held near full scale, not turned down for good
            assertTrue(hz + " Hz: " + notTheTone(all, hz), notTheTone(all, hz) < .005);
        }
    }

    @Test
    public void aLoudPlaceIsTurnedDownBeforeItComesNotCutOff() throws Exception {
        BalanceAudioProcessor processor = processor(2);
        boost = 300;
        short[] all = new short[0];
        for (int b = 0; b < 40; b++) { //a quiet voice, a loud one from inside a block, a quiet one again
            short[] in = wave(2, 3_000, 150, b);
            for (int i = 2 * 700; b >= 10 && b < 20 && (b > 10 || i < in.length); i++) {
                in[b > 10 ? i - 2 * 700 : i] *= 10;
                if (b > 10 && i - 2 * 700 == in.length - 1) {
                    break;
                }
            }
            all = join(all, play(processor, in));
        }
        int flat = 0;
        for (int i = 4; i < all.length; i++) { //a sine's top, not the flat top of a clipped one
            if (Math.abs(all[i]) >= 32_766 && Math.abs(all[i - 2]) >= 32_766 && Math.abs(all[i - 4]) >= 32_766) {
                flat++;
            }
        }
        assertEquals(0, flat);
        int quietAgain = peak(Arrays.copyOfRange(all, all.length - 2 * FRAMES, all.length));
        assertEquals(12_000, quietAgain, 400); //and the boost is back
    }

    @Test
    public void nothingIsLostOrRepeatedAsTheBoostComesAndGoes() throws Exception {
        BalanceAudioProcessor processor = processor(1);
        short[] all = new short[0];
        int fed = 0;
        for (int b = 0; b < 120; b++) {
            boost = b >= 20 && b < 60 ? 100 : 0;
            short[] in = new short[300 + b * 7 % 200]; //buffers that end anywhere in a block
            for (int i = 0; i < in.length; i++) {
                in[i] = (short) (1 + fed++ % 5_000);
            }
            all = join(all, play(processor, in));
        }
        processor.queueEndOfStream();
        all = join(all, output(processor));
        assertTrue(processor.isEnded());
        assertEquals(2 * fed, all.length);
        for (int f = 0; f < fed; f++) {
            float times = all[2 * f] / (float) (1 + f % 5_000);
            assertTrue(f + ": " + times, all[2 * f] >= f % 5_000 && all[2 * f] <= 2 * (1 + f % 5_000) + 1);
            assertEquals(all[2 * f], all[2 * f + 1]);
        }
        for (int f = fed - 5_000; f < fed; f++) { //long off: as it is, in its place
            assertEquals(1 + f % 5_000, all[2 * f]);
        }
    }

    @Test
    public void aChapterEndsWithItsLastSamples() throws Exception {
        boost = 100;
        BalanceAudioProcessor processor = processor(2);
        short[] in = new short[2 * 1_000];
        Arrays.fill(in, (short) 1_000);
        short[] played = play(processor, in);
        assertTrue(played.length < in.length); //the line holds the rest
        processor.queueEndOfStream();
        assertFalse(processor.isEnded());
        short[] all = join(played, output(processor));
        assertTrue(processor.isEnded());
        assertEquals(in.length, all.length);
        for (short sample : all) {
            assertEquals(2_000, sample);
        }
    }

    @Test
    public void aSeekForgetsWhatTheLineHeld() throws Exception {
        boost = 100;
        BalanceAudioProcessor processor = processor(2);
        short[] in = new short[2 * 1_000];
        Arrays.fill(in, (short) 1_000);
        play(processor, in);
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT);
        Arrays.fill(in, (short) 3_000);
        for (short sample : play(processor, in)) {
            assertEquals(6_000, sample);
        }
    }

    @Test
    public void bassOffForgetsWhatItLifted() throws Exception {
        BalanceAudioProcessor processor = processor(2);
        BalanceAudioProcessor.setBass(BalanceAudioProcessor.BASS_MAX);
        short[] tone = Arrays.copyOf(wave(2, 10_000, 150, 0), 2 * 220); //220-frame buffers: the fade ends at 0 exactly
        for (int b = 0; b < 20; b++) {
            play(processor, tone);
        }
        BalanceAudioProcessor.setBass(0);
        play(processor, tone);
        short[] silence = new short[2 * 220];
        for (int b = 0; b < 400; b++) { //2 s: the tone has left the line
            play(processor, silence);
        }
        BalanceAudioProcessor.setBass(BalanceAudioProcessor.BASS_MAX);
        for (int b = 0; b < 10; b++) {
            assertEquals(0, peak(play(processor, silence))); //no ringing of the old tone comes back
        }
    }

    @Test
    public void theBoostIsClamped() {
        assertEquals(4f, BalanceAudioProcessor.factor(300), 1e-6f);
        assertEquals(8f, BalanceAudioProcessor.factor(5_000), 1e-6f);
        assertEquals(1.5f, BalanceAudioProcessor.factor(50), 1e-6f);
        assertEquals(1f, BalanceAudioProcessor.factor(-20), 1e-6f);
    }

    /** Frames per buffer, an MP3 frame's. */
    private static final int FRAMES = 1152;

    /** A buffer of a 441 Hz sine (100 frames a period at 44.1 kHz), the same on every channel. */
    private static short[] join(short[] a, short[] b) {
        short[] all = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, all, a.length, b.length);
        return all;
    }

    /** The peak played of a continuous {@code hz} tone after 1 s, once the bass filter has settled. */
    private static int steadyPeak(int channels, double hz, int amplitude) throws Exception {
        BalanceAudioProcessor processor = processor(channels);
        int peak = 0;
        for (int b = 0; b < 60; b++) {
            short[] played = play(processor, wave(channels, amplitude, hz, b));
            if (b >= 40) {
                peak = Math.max(peak, peak(played));
            }
        }
        return peak;
    }

    /** Buffer {@code b} of a continuous {@code hz} tone at 44.1 kHz. */
    private static short[] wave(int channels, int amplitude, double hz, int b) {
        short[] samples = new short[channels * FRAMES];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (short) Math.round(amplitude * Math.sin(2 * Math.PI * hz * (b * FRAMES + i / channels) / 44_100));
        }
        return samples;
    }

    private static short[] tone(int channels, int amplitude) {
        short[] samples = new short[channels * FRAMES];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (short) Math.round(amplitude * Math.sin(2 * Math.PI * (i / channels) / 100));
        }
        return samples;
    }

    /** The share of the left channel of {@code samples} that is not a steady {@code hz} tone: roughness, clipping. */
    private static double notTheTone(short[] samples, double hz) {
        double sin = 0, cos = 0, all = 0;
        int periods = (int) (samples.length / 2 * hz / 44_100);
        int n = (int) Math.round(periods * 44_100 / hz);
        for (int f = 0; f < n; f++) {
            double w = 2 * Math.PI * hz * f / 44_100;
            sin += samples[2 * f] * Math.sin(w);
            cos += samples[2 * f] * Math.cos(w);
            all += (double) samples[2 * f] * samples[2 * f];
        }
        double tone = 2 * (sin * sin + cos * cos) / n;
        return Math.sqrt(Math.max(0, all - tone) / all);
    }

    private static int peak(short[] samples) {
        int peak = 0;
        for (short sample : samples) {
            peak = Math.max(peak, Math.abs(sample));
        }
        return peak;
    }

    private static BalanceAudioProcessor processor(int channels) throws Exception {
        BalanceAudioProcessor processor = new BalanceAudioProcessor(() -> boost);
        assertEquals(2, processor.configure(new AudioFormat(44_100, channels, C.ENCODING_PCM_16BIT)).channelCount);
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT);
        return processor;
    }

    private static short[] play(BalanceAudioProcessor processor, short[] samples) {
        ByteBuffer input = ByteBuffer.allocateDirect(2 * samples.length).order(ByteOrder.nativeOrder());
        for (short sample : samples) {
            input.putShort(sample);
        }
        input.flip();
        processor.queueInput(input);
        assertFalse(input.hasRemaining());
        return output(processor);
    }

    private static short[] output(BalanceAudioProcessor processor) {
        ByteBuffer output = processor.getOutput();
        short[] played = new short[output.remaining() / 2];
        for (int i = 0; i < played.length; i++) {
            played[i] = output.getShort();
        }
        return played;
    }
}
