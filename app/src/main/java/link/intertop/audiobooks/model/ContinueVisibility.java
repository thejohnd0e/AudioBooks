package link.intertop.audiobooks.model;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Books the user took out of «Продолжить слушать» on this device. A mark is keyed by the exact book URL that the
 * history and the player use and holds an opaque token, so an undo or a playback start that captured an older token
 * cannot take off a newer hide. The marks stay on this device: the file is left out of backup and device transfer.
 * History, places, bookmarks and downloads are not touched.
 */
public final class ContinueVisibility {

    /** The SharedPreferences file; named in backup_rules.xml and data_extraction_rules.xml. */
    static final String FILE = "continue_visibility";

    private static final Object LOCK = new Object();

    private ContinueVisibility() {
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /**
     * Starts loading the file in the background (SharedPreferences loads it on its own thread), so a later read on the
     * main thread does not wait for the disk.
     */
    public static void preload(@NonNull Context context) {
        prefs(context);
    }

    /** Hides the book and returns the new token of this hide; a later hide of the same book replaces it. */
    @NonNull
    public static String hide(@NonNull Context context, @NonNull String bookUrl) {
        String token = UUID.randomUUID().toString();
        synchronized (LOCK) {
            prefs(context).edit().putString(bookUrl, token).apply();
        }
        return token;
    }

    /** The token of the book's current hide, or null when it is not hidden. */
    @Nullable
    public static String hiddenToken(@NonNull Context context, @NonNull String bookUrl) {
        return prefs(context).getString(bookUrl, null);
    }

    /** Takes off the mark only if it is still the hide of {@code expectedToken}; true when it did. */
    public static boolean reveal(@NonNull Context context, @NonNull String bookUrl, @Nullable String expectedToken) {
        if (expectedToken == null) {
            return false;
        }
        synchronized (LOCK) {
            SharedPreferences prefs = prefs(context);
            if (!expectedToken.equals(prefs.getString(bookUrl, null))) {
                return false;
            }
            prefs.edit().remove(bookUrl).apply();
            return true;
        }
    }

    /** One snapshot of the hidden URLs, for one read of the list. */
    @NonNull
    static Set<String> hiddenUrls(@NonNull Context context) {
        return new HashSet<>(prefs(context).getAll().keySet());
    }

    /**
     * Calls {@code listener} on the main thread with the URL whose mark changed. SharedPreferences keeps listeners
     * weakly: the caller holds a strong reference until {@link #removeListener}.
     */
    public static void addListener(@NonNull Context context,
            @NonNull SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs(context).registerOnSharedPreferenceChangeListener(listener);
    }

    public static void removeListener(@NonNull Context context,
            @NonNull SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener);
    }
}
