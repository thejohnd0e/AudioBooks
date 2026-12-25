package link.intertop.audiobooks.service;

import android.content.SharedPreferences;
import androidx.annotation.NonNull;

/**
 * «Остановить, если долго не трогать»: the book pauses after it has played this long with nobody touching the player
 * (unlike the sleep timer, nothing has to be started each night). It counts playing time only: a pause by another
 * app or unplugged headphones holds the count, and any action of the listener (play, pause, a seek, a chapter, the
 * speed, the sleep timer) starts it again. The time comes from the caller, so a test can drive it.
 */
final class ForceStop {

    /** The preference: minutes as text, "0" (the default) for never. */
    static final String PREF = "force_stop";

    private long playedMs;
    /** Since when the book plays, on the caller's clock; -1 while it does not. */
    private long playingSince = -1;

    /** The limit set, in milliseconds; 0 for none. */
    static long limitMs(@NonNull SharedPreferences prefs) {
        try {
            long minutes = Long.parseLong(prefs.getString(PREF, "0"));
            return minutes > 0 ? minutes * 60_000L : 0;
        } catch (NumberFormatException | ClassCastException e) {
            return 0;
        }
    }

    /** The listener did something: the count starts over. */
    void touch(long now) {
        playedMs = 0;
        if (playingSince >= 0) {
            playingSince = now;
        }
    }

    /** The book started or stopped playing. */
    void playing(boolean playing, long now) {
        if (playing) {
            if (playingSince < 0) {
                playingSince = now;
            }
        } else if (playingSince >= 0) {
            playedMs += Math.max(0, now - playingSince);
            playingSince = -1;
        }
    }

    boolean isPlaying() {
        return playingSince >= 0;
    }

    /** How long the book has played since the last touch. */
    long playedMs(long now) {
        return playedMs + (playingSince >= 0 ? Math.max(0, now - playingSince) : 0);
    }

    /** How long it may still play before the stop under {@code limitMs}; 0 when the time is up. */
    long leftMs(long now, long limitMs) {
        return Math.max(0, limitMs - playedMs(now));
    }
}
