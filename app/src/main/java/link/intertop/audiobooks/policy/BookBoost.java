package link.intertop.audiobooks.policy;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.gson.Gson;
import java.util.Objects;
import java.util.Set;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.pojo.EqualizerSettings;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.service.BalanceAudioProcessor;

/**
 * The volume boost of each book: recordings differ in how loud they are, so a book keeps what was set in it, and a new
 * book starts without one. A book without a boost has no entry.
 *
 * <p>Keyed by the book's {@link Url#canonical} URL, the value the percent more volume ("150": 2.5 times). This device's
 * alone, neither synced nor backed up: a boost made for a phone's speaker would be far too loud on a TV. A change is
 * told to the listeners of {@link BookSound}, as one of the book's sound.
 */
public final class BookBoost {

    private static final String FILE = "book_boost";
    /** The one boost of every book that came before: copied once onto the books begun then. */
    private static final String KEY_MOVED = "book_boost_moved";

    private static final Object LOCK = new Object();

    private BookBoost() {
    }

    /** The boost of the book at {@code bookUrl}, in percent more volume; 0 for a book never set, or none. */
    public static int percent(@Nullable String bookUrl) {
        return bookUrl == null || bookUrl.isEmpty() ? 0 : parse(prefs().getString(Url.canonical(bookUrl), null));
    }

    /** Sets it, clamped to the player's range; 0 takes the book's entry away. */
    public static void set(@Nullable String bookUrl, int percent) {
        if (bookUrl == null || bookUrl.isEmpty()) {
            return;
        }
        String key = Url.canonical(bookUrl);
        String value = serialize(percent);
        synchronized (LOCK) {
            if (Objects.equals(prefs().getString(key, null), value)) {
                return;
            }
            store(prefs().edit(), key, value).apply();
        }
        BookSound.tell(key);
    }

    /** Whether any book is boosted. */
    public static boolean any() {
        for (Object value : prefs().getAll().values()) {
            if (value instanceof String && parse((String) value) > 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Once, on the first start of a version with a boost per book: the one boost every book had until then goes to the
     * books begun by then, so none of them plays quieter than it did. It stays the radio's.
     */
    public static void moveOldBoost(@NonNull Context context) {
        SharedPreferences storage = context.getSharedPreferences(StorageUtil.STORAGE, Context.MODE_PRIVATE);
        if (storage.getBoolean(KEY_MOVED, false)) {
            return;
        }
        String value = null;
        try {
            EqualizerSettings old = new Gson().fromJson(storage.getString("equalizer", "{}"), EqualizerSettings.class);
            value = old == null ? null : serialize(old.boost);
        } catch (RuntimeException ignored) {
            // unreadable settings: no boost
        }
        if (value != null) {
            Set<String> begun = BookSound.begunBooks(context, storage);
            synchronized (LOCK) {
                SharedPreferences.Editor edit = prefs().edit();
                for (String key : begun) {
                    if (!prefs().contains(key)) {
                        edit.putString(key, value);
                    }
                }
                edit.apply();
            }
        }
        storage.edit().putBoolean(KEY_MOVED, true).apply();
    }

    /** The entry of {@code percent}; null for none, which has no entry. */
    @Nullable
    static String serialize(int percent) {
        int clamped = BalanceAudioProcessor.clampBoost(percent);
        return clamped == 0 ? null : String.valueOf(clamped);
    }

    /** The percent of an entry; 0 for none or one of another form. */
    static int parse(@Nullable String value) {
        try {
            int percent = value == null ? 0 : Integer.parseInt(value);
            return percent == BalanceAudioProcessor.clampBoost(percent) ? percent : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static SharedPreferences.Editor store(SharedPreferences.Editor edit, String key, @Nullable String value) {
        return value == null ? edit.remove(key) : edit.putString(key, value);
    }

    private static SharedPreferences prefs() {
        return App.getInstance().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
