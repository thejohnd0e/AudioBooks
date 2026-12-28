package link.intertop.audiobooks;

import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.preference.PreferenceManager;

/**
 * How things move in the app: what opens slides out from where it was called, and goes back there a little faster. One
 * time for all, and one switch, «Оформление → Анимация», for a device too slow for it; the windows' part of it is in
 * the themes (windowMotion, ThemeOverlay.AudioBooks.Still). The player's sheet and the side menu are the system's own
 * and slide in any case.
 */
public final class Motion {

    /** Not synced: a matter of the device. */
    public static final String PREF = "animations";
    /** As in anim/window_in and anim/window_out. */
    private static final long OUT_MS = 300, BACK_MS = 240;

    private Motion() {
    }

    public static boolean on(@NonNull Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF, true);
    }

    /** How long something slides out; 0: it is there at once. */
    public static long out(@NonNull Context context) {
        return on(context) ? OUT_MS : 0;
    }

    /** How long it slides back. */
    public static long back(@NonNull Context context) {
        return on(context) ? BACK_MS : 0;
    }

    /** Whether the device itself lets anything move: its own setting comes first. */
    public static boolean allowed(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return ValueAnimator.areAnimatorsEnabled();
        }
        return Settings.Global.getFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f;
    }
}
