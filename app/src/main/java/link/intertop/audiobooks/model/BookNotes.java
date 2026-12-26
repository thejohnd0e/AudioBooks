package link.intertop.audiobooks.model;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.Url;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * The listener's note on a book as a whole («бросил на пятой главе», «посоветовал друг»); a bookmark has a note of its
 * own ({@link Bookmarks}). One for a book, by its {@link Url#canonical} URL: shown on its page, in every list it is in,
 * and found by the search in Избранное, История and Загруженные. It stays when the book leaves those lists.
 */
public final class BookNotes {

    /** Told on the main thread when the note of the book {@code key} (its canonical URL) changed. */
    public interface Listener {
        void onBookNote(@NonNull String key);
    }

    public static final int MAX_LENGTH = 2000;

    private static final String FILE = "book_notes";
    private static final Object LOCK = new Object();
    private static final Set<Listener> LISTENERS = new CopyOnWriteArraySet<>();
    /** Told when the user changed a note on this device, not when a sync did. */
    @Nullable
    private static volatile Runnable userListener;

    private BookNotes() {
    }

    /** The note on the book at {@code bookUrl}; null when there is none. */
    @Nullable
    public static String of(@Nullable String bookUrl) {
        return bookUrl == null || bookUrl.isEmpty() ? null : prefs().getString(Url.canonical(bookUrl), null);
    }

    /** Whether {@code key} (of {@link Listener}) is the book at {@code bookUrl}. */
    public static boolean isOf(@NonNull String key, @Nullable String bookUrl) {
        return bookUrl != null && key.equals(Url.canonical(bookUrl));
    }

    /** Writes the note in place of the former one; a blank one takes it off. */
    public static void set(@NonNull String bookUrl, @Nullable String text) {
        String key = Url.canonical(bookUrl), note = clean(text);
        synchronized (LOCK) {
            if (Objects.equals(prefs().getString(key, null), note)) {
                return;
            }
            prefs().edit().putString(key, note).apply(); // null removes it
        }
        tell(key);
        Runnable listener = userListener;
        if (listener != null) {
            listener.run();
        }
    }

    public static void listen(@NonNull Listener listener) {
        LISTENERS.add(listener);
    }

    public static void unlisten(@NonNull Listener listener) {
        LISTENERS.remove(listener);
    }

    /** The one follower of the user's own changes (the sync, which sends them). */
    public static void setUserListener(@Nullable Runnable listener) {
        userListener = listener;
    }

    private static void tell(@NonNull String key) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            for (Listener listener : LISTENERS) {
                listener.onBookNote(key);
            }
        } else {
            new Handler(Looper.getMainLooper()).post(() -> tell(key));
        }
    }

    // ---------------------------------------------------------------- the text

    /** The text as it is kept: no blank edges, at most {@link #MAX_LENGTH} characters; null for a blank one. */
    @Nullable
    static String clean(@Nullable String text) {
        String clean = text == null ? "" : text.replace("\r\n", "\n").trim();
        if (clean.length() > MAX_LENGTH) {
            clean = clean.substring(0, MAX_LENGTH).trim();
        }
        return clean.isEmpty() ? null : clean;
    }

    /** The note in one line, for a row of a list. */
    @NonNull
    public static String line(@NonNull String note) {
        return note.replaceAll("\\s+", " ").trim();
    }

    /** Whether {@code note} has the text {@code query}, whatever the case. */
    public static boolean has(@Nullable String note, @NonNull String query) {
        return note != null && line(note).toLowerCase().contains(line(query).toLowerCase());
    }

    /** The note changed on two devices since they last agreed: neither text is lost. */
    @NonNull
    public static String merged(@NonNull String mine, @NonNull String theirs) {
        return theirs.contains(mine) ? theirs : mine.contains(theirs) ? mine : theirs + "\n" + mine;
    }

    // ---------------------------------------------------------------- the cloud and the backup

    @NonNull
    public static Map<String, String> entries() {
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, ?> e : prefs().getAll().entrySet()) {
            if (e.getValue() instanceof String) {
                out.put(e.getKey(), (String) e.getValue());
            }
        }
        return out;
    }

    /**
     * Takes a synced state: what {@code merged} changed against {@code mine}, the {@link #entries} the sync read,
     * unless the note changed here since.
     */
    public static void applySynced(@NonNull Map<String, String> mine, @NonNull Map<String, String> merged) {
        Set<String> keys = new HashSet<>(mine.keySet()), changed = new HashSet<>();
        keys.addAll(merged.keySet());
        synchronized (LOCK) {
            SharedPreferences.Editor edit = prefs().edit();
            for (String key : keys) {
                String was = mine.get(key), to = merged.get(key);
                if (Objects.equals(was, to) || !Objects.equals(prefs().getString(key, null), was)) {
                    continue; // the same, or changed here meanwhile: the next sync takes it up
                }
                edit.putString(key, to);
                changed.add(key);
            }
            edit.apply();
        }
        for (String key : changed) {
            tell(key);
        }
    }

    /** A backup's notes in place of this device's. */
    public static void restore(@NonNull Map<String, String> backup) {
        applySynced(entries(), backup);
    }

    private static SharedPreferences prefs() {
        return App.getInstance().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
