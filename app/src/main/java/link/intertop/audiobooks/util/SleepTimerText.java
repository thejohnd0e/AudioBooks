package link.intertop.audiobooks.util;

import android.content.Context;
import androidx.annotation.NonNull;
import link.intertop.audiobooks.R;

/** The sleep timer's time left in the few characters the player's timer button has room for. */
public final class SleepTimerText {

    private SleepTimerText() {
    }

    /** «24 мин», and in the last minute «45 с». */
    @NonNull
    public static String shortLeft(@NonNull Context context, long remainingMs) {
        return inSeconds(remainingMs) ? context.getString(R.string.sleep_timer_short_seconds, seconds(remainingMs))
                : context.getString(R.string.sleep_timer_short_minutes, minutes(remainingMs));
    }

    static boolean inSeconds(long remainingMs) {
        return seconds(remainingMs) < 60;
    }

    /** Rounded up: a timer just set to 30 minutes reads 30, and nothing reads 0 before it is over. */
    static long seconds(long remainingMs) {
        return (Math.max(0, remainingMs) + 999) / 1000;
    }

    static long minutes(long remainingMs) {
        return (seconds(remainingMs) + 59) / 60;
    }
}
