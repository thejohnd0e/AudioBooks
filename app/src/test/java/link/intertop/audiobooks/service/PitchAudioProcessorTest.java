package link.intertop.audiobooks.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.audio.AudioProcessingPipeline;
import androidx.media3.common.audio.AudioProcessor;
import com.google.common.collect.ImmutableList;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import org.junit.Test;

/** The sink's whole chain, ended at any moment, as a change of speed or pitch ends it. */
public class PitchAudioProcessorTest {

    private static final int BLOCK = 1024;

    @Test
    public void theStreamEndsAtEveryPitchWithAndWithoutSkipSilence() throws Exception {
        for (int rate : new int[]{24_000, 44_100}) {
            for (boolean skip : new boolean[]{false, true}) {
                endsAtEveryPitch(rate, skip);
            }
        }
    }

    private static void endsAtEveryPitch(int rate, boolean skip) throws Exception {
        short[] voice = voice(rate, 60);
        Random random = new Random(9);
        SkipSilenceProcessor skipper = new SkipSilenceProcessor();
        skipper.setEnabled(skip);
        PitchAudioProcessor pitch = new PitchAudioProcessor();
        int[] boost = {0};
        AudioProcessingPipeline pipeline = new AudioProcessingPipeline(
                ImmutableList.of(skipper, new NightAudioProcessor(), new BalanceAudioProcessor(() -> boost[0]), pitch));
        float[] speeds = {1f, 1.1f, 1.5f, 2f};
        int at = 0;
        for (int turn = 0; turn < 400; turn++) {
            boost[0] = random.nextInt(3) * 150;
            float semitones = (random.nextInt(25) - 12) / 2f;
            float speed = speeds[random.nextInt(speeds.length)];
            pitch.setParameters(new PlaybackParameters(speed, PlaybackSettings.pitchFactor(semitones)));
            skipper.setSpeed(speed);
            pipeline.configure(new AudioProcessor.AudioFormat(rate, 1, C.ENCODING_PCM_16BIT));
            pipeline.flush();
            if (!pipeline.isOperational()) {
                continue;
            }
            String what = rate + " Hz, skip " + skip + ", turn " + turn + ", " + semitones + " st, " + speed + "x";
            long in = 0;
            long out = 0;
            for (int block = 20 + random.nextInt(100); block > 0; block--) {
                ByteBuffer input = ByteBuffer.allocateDirect(2 * BLOCK).order(ByteOrder.nativeOrder());
                for (int i = 0; i < BLOCK; i++) {
                    input.putShort(voice[at++ % voice.length]);
                }
                input.flip();
                in += BLOCK;
                while (input.hasRemaining()) {
                    pipeline.queueInput(input);
                    out += play(pipeline);
                }
            }
            pipeline.queueEndOfStream();
            for (int pass = 0; !pipeline.isEnded(); pass++) {
                assertTrue("never ends: " + what, pass < 100);
                out += play(pipeline);
            }
            if (!skip) { //nothing lost, nothing added
                assertEquals(what, in / speed, out / 2. / pipelineChannels(pipeline), rate / 50.);
            }
        }
    }

    private static int pipelineChannels(AudioProcessingPipeline pipeline) {
        return pipeline.getOutputAudioFormat().channelCount;
    }

    /** The bytes of one output buffer, taken. */
    private static int play(AudioProcessingPipeline pipeline) {
        ByteBuffer output = pipeline.getOutput();
        int bytes = output.remaining();
        output.position(output.limit());
        return bytes;
    }

    /** A voice-like tone with pauses and a little noise. */
    private static short[] voice(int rate, int seconds) {
        Random random = new Random(5);
        short[] samples = new short[rate * seconds];
        double phase = 0;
        for (int i = 0; i < samples.length; i++) {
            double t = (double) i / rate;
            phase += 2 * Math.PI * (120 + 40 * Math.sin(t * 3)) / rate;
            double sample = random.nextInt(40) - 20;
            if (t % 4 < 2.6) {
                for (int h = 1; h < 8; h++) {
                    sample += Math.sin(phase * h) / h * 4000 * (.6 + .4 * Math.sin(t * 25));
                }
            }
            samples[i] = (short) sample;
        }
        return samples;
    }
}
