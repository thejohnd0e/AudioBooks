package link.intertop.audiobooks.service;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.SonicAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import java.nio.ByteBuffer;

/**
 * Media3's speed and pitch, told of the end of the stream once. The pipeline repeats the end on every pass until a
 * processor has ended, and Sonic takes each call for a new end: at a lowered pitch every one of them may give a few
 * frames more, so the stream never ended. The sink waits for that end to apply a new speed or pitch: the book stood,
 * the playback thread spun and took no command any more.
 */
@OptIn(markerClass = UnstableApi.class)
final class PitchAudioProcessor implements AudioProcessor {

    private final SonicAudioProcessor sonic = new SonicAudioProcessor();
    /** The end of the stream was passed on; until a flush. */
    private boolean ending;

    void setParameters(@NonNull PlaybackParameters parameters) {
        sonic.setSpeed(parameters.speed);
        sonic.setPitch(parameters.pitch);
    }

    /** The media duration that plays in {@code playoutDurationUs}. */
    long getMediaDuration(long playoutDurationUs) {
        return sonic.isActive() ? sonic.getMediaDuration(playoutDurationUs) : playoutDurationUs;
    }

    @Override
    public long getDurationAfterProcessorApplied(long durationUs) {
        return sonic.getDurationAfterProcessorApplied(durationUs);
    }

    @NonNull
    @Override
    public AudioFormat configure(@NonNull AudioFormat inputAudioFormat) throws UnhandledAudioFormatException {
        return sonic.configure(inputAudioFormat);
    }

    @Override
    public boolean isActive() {
        return sonic.isActive();
    }

    @Override
    public void queueInput(@NonNull ByteBuffer input) {
        sonic.queueInput(input);
    }

    @Override
    public void queueEndOfStream() {
        if (!ending) {
            ending = true;
            sonic.queueEndOfStream();
        }
    }

    @NonNull
    @Override
    public ByteBuffer getOutput() {
        return sonic.getOutput();
    }

    @Override
    public boolean isEnded() {
        return sonic.isEnded();
    }

    @Override
    public void flush(@NonNull StreamMetadata streamMetadata) {
        ending = false;
        sonic.flush(streamMetadata);
    }

    @Override
    public void reset() {
        ending = false;
        sonic.reset();
    }
}
