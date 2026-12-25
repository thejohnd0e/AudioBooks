package link.intertop.audiobooks.service;

import android.content.Context;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.R;

/**
 * The step of a tap on rewind/forward, the "seek_step" setting (10, 20, 30 or 45 s; 30 by default), with the icons
 * that show it: the player screen, the notification and the headset and car keys all seek by it.
 */
public final class SeekStep {

    public static final String PREF = "seek_step";
    private static final int[] SECONDS = {10, 20, 30, 45};
    private static final int DEFAULT = 2;
    private static final int[] REWIND = {R.drawable.ic_rewind_10, R.drawable.ic_rewind_20, R.drawable.ic_rewind_30,
            R.drawable.ic_rewind_45};
    private static final int[] FORWARD = {R.drawable.ic_fast_forward_10, R.drawable.ic_fast_forward_20,
            R.drawable.ic_fast_forward_30, R.drawable.ic_fast_forward_45};
    private static final int[] NOTIFICATION_REWIND = {R.drawable.ic_notification_rewind_10,
            R.drawable.ic_notification_rewind_20, R.drawable.ic_notification_rewind_30,
            R.drawable.ic_notification_rewind_45};
    private static final int[] NOTIFICATION_FORWARD = {R.drawable.ic_notification_fast_forward_10,
            R.drawable.ic_notification_fast_forward_20, R.drawable.ic_notification_fast_forward_30,
            R.drawable.ic_notification_fast_forward_45};

    /**
     * The step of the player's outer buttons in seconds, 0: no such buttons. Each device has its own, it is not synced:
     * a phone's screen is not a tablet's. Until it is chosen, a tablet has a minute and a phone none.
     */
    public static final String PREF_LONG = "seek_step_long";
    private static final int[] LONG_SECONDS = {0, 60, 120, 300};
    private static final int[] LONG_REWIND = {0, R.drawable.ic_rewind_1m, R.drawable.ic_rewind_2m,
            R.drawable.ic_rewind_5m};
    private static final int[] LONG_FORWARD = {0, R.drawable.ic_fast_forward_1m, R.drawable.ic_fast_forward_2m,
            R.drawable.ic_fast_forward_5m};

    /**
     * What the "next" and "previous" keys of a headset, a steering wheel or a remote do: 0 changes the chapter (the
     * default), else they seek by so many seconds. The buttons on a screen do not follow it.
     */
    public static final String PREF_KEYS = "media_keys_step";
    private static final int[] KEYS_SECONDS = {0, 10, 30, 60};

    private SeekStep() {
    }

    /** The position of the setting in {@link #SECONDS}; anything unknown is the default. */
    private static int index(@NonNull Context context) {
        String value = PreferenceManager.getDefaultSharedPreferences(context).getString(PREF, null);
        for (int i = 0; i < SECONDS.length; i++) {
            if (String.valueOf(SECONDS[i]).equals(value)) {
                return i;
            }
        }
        return DEFAULT;
    }

    private static int longIndex(@NonNull Context context) {
        String value = PreferenceManager.getDefaultSharedPreferences(context).getString(PREF_LONG, null);
        for (int i = 0; i < LONG_SECONDS.length; i++) {
            if (String.valueOf(LONG_SECONDS[i]).equals(value)) {
                return i;
            }
        }
        return context.getResources().getInteger(R.integer.isTablet) != 0 ? 1 : 0;
    }

    /** The step of the "next" and "previous" keys in milliseconds, 0 when they change the chapter. */
    public static long keysMillis(@NonNull Context context) {
        return keysMillis(PreferenceManager.getDefaultSharedPreferences(context).getString(PREF_KEYS, null));
    }

    /** {@link #keysMillis(Context)} of the setting's {@code value}; anything unknown changes the chapter. */
    static long keysMillis(@Nullable String value) {
        for (int seconds : KEYS_SECONDS) {
            if (String.valueOf(seconds).equals(value)) {
                return seconds * 1000L;
            }
        }
        return 0;
    }

    /** The long step in seconds, 0 when its buttons are off. */
    public static int longSeconds(@NonNull Context context) {
        return LONG_SECONDS[longIndex(context)];
    }

    /** The icon of the long step back; only while {@link #longSeconds} is not 0, as the three below. */
    @DrawableRes
    public static int longRewindIcon(@NonNull Context context) {
        return LONG_REWIND[longIndex(context)];
    }

    @DrawableRes
    public static int longForwardIcon(@NonNull Context context) {
        return LONG_FORWARD[longIndex(context)];
    }

    @NonNull
    public static String longRewindLabel(@NonNull Context context) {
        int minutes = longSeconds(context) / 60;
        return context.getResources().getQuantityString(R.plurals.seek_back_minutes, minutes, minutes);
    }

    @NonNull
    public static String longForwardLabel(@NonNull Context context) {
        int minutes = longSeconds(context) / 60;
        return context.getResources().getQuantityString(R.plurals.seek_forward_minutes, minutes, minutes);
    }

    public static int seconds(@NonNull Context context) {
        return SECONDS[index(context)];
    }

    public static long millis(@NonNull Context context) {
        return seconds(context) * 1000L;
    }

    @DrawableRes
    public static int rewindIcon(@NonNull Context context) {
        return REWIND[index(context)];
    }

    @DrawableRes
    public static int forwardIcon(@NonNull Context context) {
        return FORWARD[index(context)];
    }

    @DrawableRes
    public static int notificationRewindIcon(@NonNull Context context) {
        return NOTIFICATION_REWIND[index(context)];
    }

    @DrawableRes
    public static int notificationForwardIcon(@NonNull Context context) {
        return NOTIFICATION_FORWARD[index(context)];
    }

    @NonNull
    public static String rewindLabel(@NonNull Context context) {
        return context.getString(R.string.seek_back_n, seconds(context));
    }

    @NonNull
    public static String forwardLabel(@NonNull Context context) {
        return context.getString(R.string.seek_forward_n, seconds(context));
    }
}
