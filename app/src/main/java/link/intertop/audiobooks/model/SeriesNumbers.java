package link.intertop.audiobooks.model;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.annotation.AnyThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.activity.LoadBook;
import link.intertop.audiobooks.download.SeriesShelf;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.SeriesPOJO;
import link.intertop.audiobooks.search.Provider;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The place of a book in its series («цикл»), kept to be seen and sorted by without a network. The sites tell it in the
 * list of the series: every list the app reads leaves its numbers here ({@link #learn}), and the books that have none
 * yet are asked about once ({@link #fill}), one request for a whole series. A few sites write it after the series' name,
 * «Гарри Поттер (1)»: that serves while nothing better is known. A file of its own, not a column of the database: an
 * older version of the app, put back over this one, would drop a newer database with all the lists.
 */
public final class SeriesNumbers {

    /** Told on the main thread that numbers became known; {@code all}: no more are being asked for now. */
    public interface Listener {
        void onSeriesNumbers(boolean all);
    }

    private static final String TAG = "SeriesNumbers";
    private static final String FILE = "series_numbers";
    /** Asked, and the site has none. */
    private static final String NONE = "";
    /** Between two series of a run, as when a series is queued for download. */
    private static final long PAUSE_MS = 1_500;
    /** Series asked for in one run; the next opening of the list goes on. */
    private static final int MOST = 40;
    /** A site that fails this many times in a row is left alone for the run. */
    private static final int FAILURES_IN_A_ROW = 3;
    /** The file is cut to the books of the user's lists when it grows over this. */
    private static final int KEEP = 6_000;

    /** "4", "4.", "#4", "№2.5", and a collection's "1-3". */
    private static final Pattern NUMBER = Pattern.compile(
            "[#№]?\\s*(\\d{1,5}(?:[.,]\\d{1,3})?)(?:\\s*[-–—]\\s*(\\d{1,5}))?\\s*[.)]?");
    /** The number some sites write after the series' name ({@link SeriesShelf#nameOf} drops it). */
    private static final Pattern IN_NAME = Pattern.compile("[(#№]\\s*[#№]?\\s*(\\d{1,3}(?:[.,]\\d+)?)\\s*\\)?\\s*$");

    private static final Set<Listener> LISTENERS = new CopyOnWriteArraySet<>();
    /** The pages that could not be read since the app started: not tried again before its next start. */
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), task -> {
                Thread thread = new Thread(task, "series-numbers");
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            });

    static {
        WORKER.allowCoreThreadTimeOut(true);
    }

    private SeriesNumbers() {
    }

    /** "3", "2.5" or "1–3"; null when the book is in no series or its place is not known. */
    @Nullable
    public static String of(@NonNull BookPOJO book) {
        String name = SeriesShelf.nameOf(book.getSeries());
        if (name == null || book.getUrl() == null) {
            return null;
        }
        SharedPreferences prefs = prefs();
        String kept = prefs == null ? null : prefs.getString(Url.pageKey(book.getUrl()), null);
        return kept != null && !kept.isEmpty() ? kept : inName(book.getSeries());
    }

    // ---------------------------------------------------------------- the text

    /** The site's text as it is shown, null when it is no number. */
    @Nullable
    static String clean(@Nullable String text) {
        Matcher m = NUMBER.matcher(text == null ? "" : text.trim());
        if (!m.matches()) {
            return null;
        }
        String first = m.group(1).replace(',', '.').replaceFirst("^0+(?=\\d)", "");
        return m.group(2) == null ? first : first + "–" + m.group(2);
    }

    @Nullable
    static String inName(@Nullable String series) {
        Matcher m = IN_NAME.matcher(series == null ? "" : series);
        return m.find() && SeriesShelf.nameOf(series) != null ? clean(m.group(1)) : null;
    }

    /** What a number is sorted by: a collection stands at its first book. */
    private static double value(@Nullable String number) {
        return number == null ? Double.MAX_VALUE : Double.parseDouble(number.replaceFirst("–.*", ""));
    }

    // ---------------------------------------------------------------- the order

    /** By series and by the place in it; books of one series without a place follow those with one, books of none go last. */
    @NonNull
    public static Comparator<BookPOJO> order() {
        return order(SeriesNumbers::of);
    }

    @NonNull
    static Comparator<BookPOJO> order(@NonNull Function<BookPOJO, String> numberOf) {
        Map<BookPOJO, String> names = new IdentityHashMap<>();
        Map<BookPOJO, Double> places = new IdentityHashMap<>();
        Function<BookPOJO, String> nameOf = book -> names.computeIfAbsent(book, b -> {
            String name = SeriesShelf.nameOf(b.getSeries());
            return name == null ? "" : name;
        });
        return (a, b) -> {
            String first = nameOf.apply(a), second = nameOf.apply(b);
            if (first.isEmpty() || second.isEmpty()) {
                return Boolean.compare(first.isEmpty(), second.isEmpty());
            }
            int byName = first.compareToIgnoreCase(second);
            return byName != 0 ? byName : Double.compare(places.computeIfAbsent(a, x -> value(numberOf.apply(x))),
                    places.computeIfAbsent(b, x -> value(numberOf.apply(x))));
        };
    }

    // ---------------------------------------------------------------- the lists of the sites

    /** The numbers of {@code series}, the list on the page of {@code bookUrl}, by {@link Url#pageKey}. */
    @NonNull
    static Map<String, String> read(@NonNull String bookUrl, @NonNull List<SeriesPOJO> series) {
        Map<String, String> numbers = new HashMap<>();
        String own = Url.pageKey(bookUrl), unlinked = null;
        int unlinkedCount = 0, zeros = 0;
        for (SeriesPOJO entry : series) {
            String number = clean(entry.getNumber());
            if (entry.getUrl().isEmpty()) { // the open book, where only one entry is so
                unlinked = number;
                unlinkedCount++;
            } else if (number != null) {
                numbers.put(Url.pageKey(entry.getUrl()), number);
            }
            zeros += "0".equals(number) ? 1 : 0;
        }
        if (unlinkedCount == 1 && unlinked != null) {
            numbers.putIfAbsent(own, unlinked);
        }
        if (zeros > 1) { // no number at all, on such a site; one alone is a prequel
            numbers.values().removeIf("0"::equals);
        }
        return numbers;
    }

    /** Keeps the numbers of a list just read. */
    @AnyThread
    static void learn(@NonNull String bookUrl, @NonNull List<SeriesPOJO> series) {
        SharedPreferences prefs = prefs();
        if (prefs == null) {
            return;
        }
        SharedPreferences.Editor edit = null;
        for (Map.Entry<String, String> number : read(bookUrl, series).entrySet()) {
            if (!number.getValue().equals(prefs.getString(number.getKey(), null))) {
                edit = edit == null ? prefs.edit() : edit;
                edit.putString(number.getKey(), number.getValue());
            }
        }
        if (edit != null) {
            edit.apply();
        }
    }

    /** Asks the sites, in the background, for the places of those of {@code books} that have none and were not asked. */
    @AnyThread
    public static void fill(@NonNull Context context, @NonNull List<BookPOJO> books) {
        Context app = context.getApplicationContext();
        List<BookPOJO> list = new ArrayList<>(books);
        WORKER.execute(() -> {
            try {
                ask(app, list);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException e) {
                Log.w(TAG, "places in series not read", e);
            }
        });
    }

    @WorkerThread
    private static void ask(Context app, List<BookPOJO> books) throws InterruptedException {
        SharedPreferences prefs = prefs();
        if (prefs == null) {
            return;
        }
        Map<Provider, Integer> failures = new HashMap<>();
        int asked = 0;
        boolean news = false;
        for (BookPOJO book : books) {
            if (SeriesShelf.nameOf(book.getSeries()) == null || book.getUrl() == null) {
                continue;
            }
            String key = Url.pageKey(book.getUrl()), url = Url.canonical(book.getUrl());
            Provider site = Provider.ofUrl(url);
            if (prefs.contains(key) || FAILED.contains(key) || site == null || LoadBook.opensAsListing(url)
                    || failures.getOrDefault(site, 0) >= FAILURES_IN_A_ROW) {
                continue;
            }
            if (asked == MOST || !Consts.isNetworkAvailable(app)) {
                break;
            }
            if (asked++ > 0) {
                Thread.sleep(PAUSE_MS);
            }
            try {
                boolean found = !read(url, SeriesModel.loadSeries(url)).isEmpty(); // kept by learn
                failures.remove(site);
                if (!prefs.contains(key)) {
                    prefs.edit().putString(key, NONE).apply();
                }
                if (found) {
                    news = true;
                    tell(false);
                }
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "series of " + url + " not read", e);
                FAILED.add(key);
                failures.merge(site, 1, Integer::sum);
            }
        }
        if (news) {
            trim(app, prefs);
            tell(true);
        }
    }

    /** Drops what is known of books that are in none of the user's lists, once there is too much of it. */
    private static void trim(Context app, SharedPreferences prefs) {
        Set<String> known = new HashSet<>(prefs.getAll().keySet());
        if (known.size() <= KEEP) {
            return;
        }
        BooksDBModel lists = new BooksDBModel(app);
        try {
            for (int table : new int[] {Consts.TABLE_SAVED, Consts.TABLE_FAVORITE, Consts.TABLE_HISTORY}) {
                for (String url : lists.getUrls(table)) {
                    known.remove(Url.pageKey(url));
                }
            }
        } finally {
            lists.closeDB();
        }
        SharedPreferences.Editor edit = prefs.edit();
        for (String key : known) {
            edit.remove(key);
        }
        edit.apply();
    }

    // ---------------------------------------------------------------- the screens

    public static void listen(@NonNull Listener listener) {
        LISTENERS.add(listener);
    }

    public static void unlisten(@NonNull Listener listener) {
        LISTENERS.remove(listener);
    }

    private static void tell(boolean all) {
        new Handler(Looper.getMainLooper()).post(() -> {
            for (Listener listener : LISTENERS) {
                listener.onSeriesNumbers(all);
            }
        });
    }

    @Nullable
    private static SharedPreferences prefs() {
        App app = App.getInstance();
        return app == null ? null : app.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
