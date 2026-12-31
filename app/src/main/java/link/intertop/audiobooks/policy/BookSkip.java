package link.intertop.audiobooks.policy;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.Url;

/**
 * How many seconds of each chapter a book skips at its beginning and at its end: the music or the announcement some
 * recordings repeat in every file. Set by the listener, a book by itself; a book never set plays whole and has no entry.
 *
 * <p>The first chapter begins whole (it names the book and its reader) and the last one ends whole; so does a chapter too
 * short to lose that much ({@link #isTooShort}).
 *
 * <p>Keyed by the book's {@link Url#canonical} URL, the value "start|end". Synced and backed up as these entries.
 */
public final class BookSkip {

    /** Told on the main thread. */
    public interface Listener {
        /**
         * The seconds of the book {@code key} (its canonical URL) changed; {@code tried}: the listener moves the start and
         * wants to hear where a chapter begins now.
         */
        void onBookSkip(@NonNull String key, boolean tried);
    }

    /** The most that is skipped at either end, in seconds. */
    public static final int MAX = 60;
    /** A chapter shorter than this plays whole. */
    static final long SHORTEST_MS = 60_000;

    private static final String FILE = "book_skip";
    private static final Object LOCK = new Object();
    private static final Set<Listener> LISTENERS = new CopyOnWriteArraySet<>();
    /** Told when the user changed a book's seconds on this device, not when a sync did. */
    @Nullable
    private static volatile Runnable userListener;

    private BookSkip() {
    }

    // ---------------------------------------------------------------- what is skipped

    /** Where a chapter that starts from its beginning starts; {@code lengthMs} 0 when it is not known yet. */
    public static long from(int start, int end, boolean first, long lengthMs) {
        return first || isTooShort(start, end, lengthMs) ? 0 : start * 1000L;
    }

    /** Where the chapter ends; {@link Long#MAX_VALUE} for its own end. */
    public static long until(int start, int end, boolean last, long lengthMs) {
        return end == 0 || last || lengthMs <= 0 || isTooShort(start, end, lengthMs) ? Long.MAX_VALUE
                : lengthMs - end * 1000L;
    }

    /** Whether less than half of the chapter would be left, or it is under a minute: nothing of it is a jingle to spare. */
    private static boolean isTooShort(int start, int end, long lengthMs) {
        return lengthMs > 0 && (lengthMs < SHORTEST_MS || (start + end) * 2000L > lengthMs);
    }

    // ---------------------------------------------------------------- the seconds of a book

    public static int start(@Nullable String bookUrl) {
        return seconds(bookUrl)[0];
    }

    public static int end(@Nullable String bookUrl) {
        return seconds(bookUrl)[1];
    }

    /** Whether the book at {@code bookUrl} skips anything. */
    public static boolean isSet(@Nullable String bookUrl) {
        return start(bookUrl) + end(bookUrl) > 0;
    }

    /** Sets both; two zeroes take the book's entry away. {@code tried}: see {@link Listener}. */
    public static void set(@Nullable String bookUrl, int start, int end, boolean tried) {
        if (bookUrl == null || bookUrl.isEmpty()) {
            return;
        }
        String key = Url.canonical(bookUrl);
        String value = serialize(start, end);
        synchronized (LOCK) {
            if (Objects.equals(prefs().getString(key, null), value)) {
                return;
            }
            prefs().edit().putString(key, value).apply(); // null removes it
        }
        tell(key, tried);
        Runnable listener = userListener;
        if (listener != null) {
            listener.run();
        }
    }

    /** Whether {@code key} (of {@link Listener}) is the book at {@code bookUrl}. */
    public static boolean isOf(@NonNull String key, @Nullable String bookUrl) {
        return bookUrl != null && !bookUrl.isEmpty() && key.equals(Url.canonical(bookUrl));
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

    private static void tell(@NonNull String key, boolean tried) {
        new Handler(Looper.getMainLooper()).post(() -> {
            for (Listener listener : LISTENERS) {
                listener.onBookSkip(key, tried);
            }
        });
    }

    // ---------------------------------------------------------------- the cloud and the backup

    /** Every book's entry: book → "start|end". */
    @NonNull
    public static Map<String, String> entries() {
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, ?> e : prefs().getAll().entrySet()) {
            if (e.getValue() instanceof String && parse((String) e.getValue()) != null) {
                out.put(e.getKey(), (String) e.getValue());
            }
        }
        return out;
    }

    /**
     * Takes a synced state: what {@code merged} changed against {@code mine}, the {@link #entries} the sync read, unless
     * the book's seconds changed here since. An entry this version cannot read is left out.
     */
    public static void applySynced(@NonNull Map<String, String> mine, @NonNull Map<String, String> merged) {
        Set<String> keys = new HashSet<>(mine.keySet());
        keys.addAll(merged.keySet());
        for (String key : keys) {
            String was = mine.get(key), to = merged.get(key);
            if (Objects.equals(was, to) || to != null && parse(to) == null) {
                continue;
            }
            synchronized (LOCK) {
                if (!Objects.equals(prefs().getString(key, null), was)) {
                    continue; // changed here meanwhile: the next sync takes it up
                }
                prefs().edit().putString(key, to).apply();
            }
            tell(key, false);
        }
    }

    /** Adds the entries of a backup being restored to this device's, over its own for the same books. */
    public static void restore(@NonNull Map<String, String> backup) {
        Map<String, String> mine = entries(), merged = new HashMap<>(mine);
        merged.putAll(backup);
        applySynced(mine, merged);
    }

    // ---------------------------------------------------------------- the entry

    /** "start|end" within the range; null for two zeroes, which have no entry. */
    @Nullable
    static String serialize(int start, int end) {
        start = clamp(start);
        end = clamp(end);
        return start + end == 0 ? null : start + "|" + end;
    }

    /** {start, end}; null for none or one of another form. */
    @Nullable
    static int[] parse(@Nullable String value) {
        String[] parts = value == null ? new String[0] : value.split("\\|", -1);
        if (parts.length != 2) {
            return null;
        }
        try {
            int start = Integer.parseInt(parts[0]), end = Integer.parseInt(parts[1]);
            return start == clamp(start) && end == clamp(end) ? new int[] {start, end} : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static int clamp(int seconds) {
        return Math.max(0, Math.min(MAX, seconds));
    }

    private static int[] seconds(@Nullable String bookUrl) {
        int[] seconds = bookUrl == null || bookUrl.isEmpty() ? null
                : parse(prefs().getString(Url.canonical(bookUrl), null));
        return seconds == null ? new int[2] : seconds;
    }

    private static SharedPreferences prefs() {
        return App.getInstance().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
