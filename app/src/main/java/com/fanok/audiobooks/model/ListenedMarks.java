package com.fanok.audiobooks.model;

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

    /** Takes the values of another device where they are later than this one's; true when anything changed. */
    public static boolean merge(@NonNull Context context, @NonNull Map<String, Long> theirs) {
        synchronized (LOCK) {
            SharedPreferences prefs = prefs(context);
            SharedPreferences.Editor editor = null;
            for (Map.Entry<String, Long> e : theirs.entrySet()) {
                Long value = e.getValue();
                if (e.getKey() == null || e.getKey().isEmpty() || value == null || value == 0) {
                    continue;
                }
                long mine = prefs.getLong(e.getKey(), 0);
                if (later(mine, value) != mine) {
                    if (editor == null) {
                        editor = prefs.edit();
                    }
                    editor.putLong(e.getKey(), value);
                }
            }
            if (editor == null) {
                return false;
            }
            editor.apply();
            return true;
        }
    }

    /** Makes the marks exactly {@code marks} (a backup being restored): every other value is dropped. */
    public static void replaceAll(@NonNull Context context, @NonNull Map<String, Long> marks) {
        synchronized (LOCK) {
            SharedPreferences.Editor editor = prefs(context).edit().clear();
            for (Map.Entry<String, Long> e : marks.entrySet()) {
                if (e.getKey() != null && !e.getKey().isEmpty() && e.getValue() != null && e.getValue() != 0) {
                    editor.putLong(e.getKey(), e.getValue());
                }
            }
            editor.commit();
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
