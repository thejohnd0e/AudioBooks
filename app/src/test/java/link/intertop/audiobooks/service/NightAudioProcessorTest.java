package link.intertop.audiobooks.service;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessingPipeline;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.AudioProcessor.AudioFormat;
import com.google.common.collect.ImmutableList;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.After;
import org.junit.Test;

public class NightAudioProcessorTest {

    @After
    public void off() {
        NightAudioProcessor.setNightSound(false);
    }

    @Test
    public void nightLiftsAWhisperOnBothSidesAndHoldsItSteady() throws Exception {
        NightAudioProcessor processor = processor(2);
        NightAudioProcessor.setNightSound(true);
        short[] whisper = tone(2, 1036); //−30 dBFS
        short[] played = whisper;
        for (int b = 0; b < 240; b++) { //6 s
            played = play(processor, whisper);
        }
        for (int i = 0; i < played.length; i += 2) {
            assertEquals(played[i], played[i + 1]);
            assertEquals(4f * whisper[i], played[i], 1f); //the most it lifts: +12 dB
        }
    }

    @Test
    public void monoIsEvenedAsStereoIs() throws Exception {
        NightAudioProcessor.setNightSound(true);
        NightAudioProcessor mono = processor(1);
        NightAudioProcessor stereo = processor(2);
        for (int b = 0; b < 100; b++) {
            short[] one = play(mono, tone(1, b < 50 ? 1_000 : 25_000));
            short[] two = play(stereo, tone(2, b < 50 ? 1_000 : 25_000));
            assertEquals(two.length, 2 * one.length);
            for (int i = 0; i < one.length; i++) {
                assertEquals(two[2 * i], one[i]);
                assertEquals(two[2 * i + 1], one[i]);
            }
        }
    }

    /** In the sink's order: were the boost evened after it is applied, turning it up would change nothing. */
    @Test
    public void theBoostLiftsTheEvenedSound() throws Exception {
        NightAudioProcessor.setNightSound(true);
        for (int amplitude : new int[] {2_500, 8_000, 30_000}) { //a quiet, a usual and a loud recording
            int plain = evenedAndBoosted(amplitude, 0);
            int twice = evenedAndBoosted(amplitude, 100);
            int four = evenedAndBoosted(amplitude, 300);
            assertEquals(amplitude + "", 2f, twice / (float) plain, .1f);
            assertEquals(amplitude + "", 4f, four / (float) plain, .2f);
        }
    }

    private static int evenedAndBoosted(int amplitude, int boost) throws Exception {
        AudioProcessingPipeline pipeline = new AudioProcessingPipeline(
                ImmutableList.of(new NightAudioProcessor(), new BalanceAudioProcessor(() -> boost)));
        pipeline.configure(new AudioFormat(44_100, 1, C.ENCODING_PCM_16BIT));
        pipeline.flush();
        int peak = 0;
        for (int b = 0; b < 300; b++) {
            ByteBuffer input = ByteBuffer.allocateDirect(2 * FRAMES).order(ByteOrder.nativeOrder());
            for (short sample : tone(1, amplitude)) {
                input.putShort(sample);
            }
            input.flip();
            while (input.hasRemaining()) {
                pipeline.queueInput(input);
                ByteBuffer output = pipeline.getOutput();
                while (output.hasRemaining()) {
                    int sample = Math.abs(output.getShort());
                    peak = b < 250 ? 0 : Math.max(peak, sample);
                }
            }
        }
        return peak;
    }

    @Test
    public void nightKeepsALoudOnsetUnderTheCeilingWithoutAJumpBeforeIt() throws Exception {
        NightAudioProcessor processor = processor(2);
        NightAudioProcessor.setNightSound(true);
        for (int b = 0; b < 240; b++) {
            play(processor, tone(2, 1036)); //lifted 4×
        }
        short[] onset = tone(2, 1036);
        short[] loud = tone(2, Short.MAX_VALUE);
        System.arraycopy(loud, 1400, onset, 1400, onset.length - 1400); //from frame 700, inside a 5 ms block
        onset[1601] = Short.MIN_VALUE;
        short[] played = play(processor, onset);
        for (int i = 2; i < 1400; i++) { //the whisper is turned down smoothly before the onset, not cut
            assertTrue(Math.abs(played[i] - played[i - 2]) < 600);
        }
        assertTrue(peak(played) <= NightAudioProcessor.CEILING + 1);
        for (int b = 0; b < 40; b++) {
            assertTrue(peak(play(processor, loud)) <= NightAudioProcessor.CEILING + 1);
        }
    }

    @Test
    public void nightLeavesPausesAndHissAsTheyAre() throws Exception {
        NightAudioProcessor processor = processor(2);
        NightAudioProcessor.setNightSound(true);
        short[] hiss = new short[2 * FRAMES];
        for (int i = 0; i < hiss.length; i++) {
            hiss[i] = (short) (i * 7919 % 61 - 30); //under −60 dBFS
        }
        for (int b = 0; b < 120; b++) {
            assertArrayEquals(hiss, play(processor, hiss));
        }
    }

    @Test
    public void nightOffGlidesBackToTheSamplesAsTheyAre() throws Exception {
        NightAudioProcessor processor = processor(2);
        NightAudioProcessor.setNightSound(true);
        short[] whisper = tone(2, 1036);
        for (int b = 0; b < 240; b++) {
            play(processor, whisper);
        }
        NightAudioProcessor.setNightSound(false);
        int last = peak(play(processor, whisper));
        assertTrue(last > 3_900); //no jump: it starts at the 4× it had
        for (int b = 0; b < 40; b++) { //1 s
            int peak = peak(play(processor, whisper));
            assertTrue(peak <= last);
            assertTrue(b > 0 || peak > 2 * 1036); //and goes down over a few buffers, not at once
            last = peak;
        }
        assertArrayEquals(whisper, play(processor, whisper));
    }

    @Test
    public void nightOffComesBackExactlyWithFullScaleSamplesToo() throws Exception {
        NightAudioProcessor processor = processor(2);
        NightAudioProcessor.setNightSound(true);
        short[] whisper = tone(2, 1036);
        for (int b = 0; b < 240; b++) {
            play(processor, whisper);
        }
        NightAudioProcessor.setNightSound(false);
        whisper[1001] = Short.MIN_VALUE; //32768 over full scale 32767 must not hold the gain a hair under 1
        for (int b = 0; b < 40; b++) {
            play(processor, whisper);
        }
        assertArrayEquals(whisper, play(processor, whisper));
    }

    /** Frames per buffer, an MP3 frame's. */
    private static final int FRAMES = 1152;

    private static short[] tone(int channels, int amplitude) {
        short[] samples = new short[channels * FRAMES];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (short) Math.round(amplitude * Math.sin(2 * Math.PI * (i / channels) / 100));
        }
        return samples;
    }

    private static int peak(short[] samples) {
        int peak = 0;
        for (short sample : samples) {
            peak = Math.max(peak, Math.abs(sample));
        }
        return peak;
    }

    private static NightAudioProcessor processor(int channels) throws Exception {
        NightAudioProcessor processor = new NightAudioProcessor();
        assertEquals(channels, processor.configure(new AudioFormat(44_100, channels, C.ENCODING_PCM_16BIT)).channelCount);
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT);
        return processor;
    }

    private static short[] play(NightAudioProcessor processor, short[] samples) {
        ByteBuffer input = ByteBuffer.allocateDirect(2 * samples.length).order(ByteOrder.nativeOrder());
        for (short sample : samples) {
            input.putShort(sample);
        }
        input.flip();
        processor.queueInput(input);
        assertFalse(input.hasRemaining());
        ByteBuffer output = processor.getOutput();
        short[] played = new short[output.remaining() / 2];
        for (int i = 0; i < played.length; i++) {
            played[i] = output.getShort();
        }
        return played;
    }
}
