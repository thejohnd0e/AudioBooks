package link.intertop.audiobooks.model;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Books the user marked listened by hand (the book page's and Continue listening's ⋮). The place in the book is not
 * touched: a marked book reads as listened everywhere, and taking the mark off leaves it where it was.
 *
 * <p>A mark is keyed by the exact book URL that the history and the player use and holds when it changed: the time it
 * was put (positive) or taken off (negative). A taken-off mark is kept with its time, so that a cloud sync of another
 * device's older mark does not bring it back; of two values of a book the later one wins ({@link #later}).
 */
public final class ListenedMarks {

    /** The SharedPreferences file. */
    static final String FILE = "listened_marks";

    private static final Object LOCK = new Object();

    private ListenedMarks() {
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

    /** Marks the book listened, now. */
    public static void mark(@NonNull Context context, @NonNull String bookUrl) {
        synchronized (LOCK) {
            prefs(context).edit().putLong(bookUrl, now()).apply();
        }
    }

    /** Takes the mark off, now; true when the book was marked. */
    public static boolean unmark(@NonNull Context context, @NonNull String bookUrl) {
        synchronized (LOCK) {
            SharedPreferences prefs = prefs(context);
            if (prefs.getLong(bookUrl, 0) <= 0) {
                return false;
            }
            prefs.edit().putLong(bookUrl, -now()).apply();
            return true;
        }
    }

    /** The book's stored value: when its mark was put (positive) or taken off (negative), 0 for none. */
    public static long value(@NonNull Context context, @NonNull String bookUrl) {
        return prefs(context).getLong(bookUrl, 0);
    }

    /**
     * Takes the mark off, now, only if it is still the mark {@code expected} (a value of {@link #value}): one put or
     * changed since stays. True when it was taken off.
     */
    public static boolean unmarkIf(@NonNull Context context, @NonNull String bookUrl, long expected) {
        synchronized (LOCK) {
            SharedPreferences prefs = prefs(context);
            if (expected <= 0 || prefs.getLong(bookUrl, 0) != expected) {
                return false;
            }
            prefs.edit().putLong(bookUrl, -now()).apply();
            return true;
        }
    }

    public static boolean isMarked(@NonNull Context context, @NonNull String bookUrl) {
        return prefs(context).getLong(bookUrl, 0) > 0;
    }

    /** One snapshot of the marked URLs, for one read of a list. */
    @NonNull
    public static Set<String> marked(@NonNull Context context) {
        Set<String> urls = new HashSet<>();
        for (Map.Entry<String, ?> e : prefs(context).getAll().entrySet()) {
            if (e.getValue() instanceof Long && (Long) e.getValue() > 0) {
                urls.add(e.getKey());
            }
        }
        return urls;
    }

    /** Every book's value, marks and taken-off marks, signed as stored: what a cloud sync sends. */
    @NonNull
    public static Map<String, Long> entries(@NonNull Context context) {
        Map<String, Long> out = new HashMap<>();
        for (Map.Entry<String, ?> e : prefs(context).getAll().entrySet()) {
            if (e.getValue() instanceof Long) {
                out.put(e.getKey(), (Long) e.getValue());
            }
        }
        return out;
    }

    /**
     * Makes the marked books those of {@code backup} (a backup being restored). A book whose state changes is stamped
     * now: the backup's old times would lose to newer ones in the cloud and the next sync would undo the restore.
     */
    public static void restore(@NonNull Context context, @NonNull Map<String, Long> backup) {
        synchronized (LOCK) {
            SharedPreferences prefs = prefs(context);
            Set<String> urls = new HashSet<>(backup.keySet());
            urls.addAll(entries(context).keySet());
            SharedPreferences.Editor editor = prefs.edit();
            long now = now();
            for (String url : urls) {
                if (url == null || url.isEmpty()) {
                    continue;
                }
                Long wanted = backup.get(url);
                boolean marked = wanted != null && wanted > 0;
                if (marked != prefs.getLong(url, 0) > 0) {
                    editor.putLong(url, marked ? now : -now);
                }
            }
            editor.commit();
        }
    }

    /**
     * Takes a synced state: each book of {@code merged} whose value differs from {@code mine}, the values the sync
     * read, unless it changed here since (then the change made here stays, for the next sync). Nothing is removed.
     */
    public static void applySynced(@NonNull Context context, @NonNull Map<String, Long> mine,
            @NonNull Map<String, Long> merged) {
        synchronized (LOCK) {
            SharedPreferences prefs = prefs(context);
            SharedPreferences.Editor editor = null;
            for (Map.Entry<String, Long> e : merged.entrySet()) {
                Long value = e.getValue();
                Long was = mine.get(e.getKey());
                long read = was == null ? 0 : was;
                if (e.getKey() == null || e.getKey().isEmpty() || value == null || value == 0 || value == read
                        || prefs.getLong(e.getKey(), 0) != read) {
                    continue;
                }
                if (editor == null) {
                    editor = prefs.edit();
                }
                editor.putLong(e.getKey(), value);
            }
            if (editor != null) {
                editor.apply();
            }
        }
    }

    /**
     * Of two values of a book, the one that changed later (by their absolute times; 0 = none). A tie keeps
     * {@code mine}.
     */
    public static long later(long mine, long theirs) {
        return Math.abs(theirs) > Math.abs(mine) ? theirs : mine;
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

    /** {@link #menuItem}: no item. */
    public static final int MENU_NONE = 0;
    /** {@link #menuItem}: «Отметить как прослушанную». */
    public static final int MENU_MARK = 1;
    /** {@link #menuItem}: «Отметить как непрослушанную». */
    public static final int MENU_UNMARK = 2;

    /**
     * The book page's ⋮ item for a book: a marked one offers to take the mark off; an unmarked one played to its end
     * offers nothing (it is listened already, and its place is not touched); any other offers the mark.
     */
    public static int menuItem(boolean marked, boolean playedToEnd) {
        if (marked) {
            return MENU_UNMARK;
        }
        return playedToEnd ? MENU_NONE : MENU_MARK;
    }

    /** The time of a change: never 0, which stands for "no value". */
    private static long now() {
        return Math.max(1, System.currentTimeMillis());
    }
}
