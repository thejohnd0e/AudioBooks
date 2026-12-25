package link.intertop.audiobooks.service;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

/** What the radio does now, for its screen ({@link RadioService#state}). */
public final class RadioState {

    public enum Status {OFF, CONNECTING, PLAYING, PAUSED, FAILED}

    static final RadioState OFF = new RadioState(Status.OFF, null, null, 0, 0);

    @NonNull
    public final Status status;
    @Nullable
    public final RadioStation station;
    @Nullable
    public final RadioProgramme programme;
    /** What went wrong, or that connecting takes long; 0 for nothing. */
    @StringRes
    public final int message;
    /** When the sleep timer stops the radio, epoch milliseconds; 0 without a timer. */
    public final long sleepAt;

    RadioState(@NonNull Status status, @Nullable RadioStation station, @Nullable RadioProgramme programme,
            @StringRes int message, long sleepAt) {
        this.status = status;
        this.station = station;
        this.programme = programme;
        this.message = message;
        this.sleepAt = sleepAt;
    }

    /** Sounds, or is about to. */
    public boolean isOn() {
        return status == Status.CONNECTING || status == Status.PLAYING;
    }
}
