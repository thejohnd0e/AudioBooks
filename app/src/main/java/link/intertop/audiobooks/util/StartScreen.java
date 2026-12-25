package link.intertop.audiobooks.util;

import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import link.intertop.audiobooks.Consts;

/** The section chosen in Settings → start screen ({@code pref_start_screen}). */
public final class StartScreen {

    public static final String KEY = "pref_start_screen";

    private StartScreen() {
    }

    /** The section to open at start; an old stored choice is rewritten as {@link #migrate} reads it. */
    public static int read(@NonNull SharedPreferences pref) {
        String stored = pref.getString(KEY, String.valueOf(Consts.FRAGMENT_HOME));
        String value = migrate(stored);
        if (!value.equals(stored)) {
            pref.edit().putString(KEY, value).apply();
        }
        return Integer.parseInt(value);
    }

    /**
     * «Сохранённые» used to be stored as 7, which is Settings: Settings were never offered as a start screen, so a
     * stored 7 always meant Saved.
     */
    @NonNull
    static String migrate(@NonNull String stored) {
        return String.valueOf(Consts.FRAGMENT_SETTINGS).equals(stored)
                ? String.valueOf(Consts.FRAGMENT_SAVED) : stored;
    }
}
