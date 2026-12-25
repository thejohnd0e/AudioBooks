package link.intertop.audiobooks.model;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import androidx.annotation.AnyThread;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.download.SeriesDownloader;
import link.intertop.audiobooks.pojo.SeriesPOJO;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.FinishedBookEntity;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The player's offer of the next book of the series, made once a book is listened to its end (or marked so by hand).
 * Only the finished book is kept, so the offer outlives the app and waits for an answer; which book is next is looked
 * up when it is shown ({@link NextInSeries}). Nothing here starts playing by itself.
 */
public final class NextBook {

    private static final String FILE = "next_book";
    private static final String KEY_AFTER = "after";

    /** A book asked to play as it opens is forgotten after this: its page may not load, or be left. */
    private static final long PLAY_REQUEST_MS = 2 * 60_000L;

    /** In memory, never an intent's extra: the screen that opens links is exported. Main thread only. */
    @Nullable
    private static String playUrl;
    private static long playAskedAt;

    /** The book's name in the list, as the site gives it. */
    public final String name;
    public final String number;
    public final String url;
    /** Every chapter is on the device. */
    public final boolean held;
    /** The series has several recordings of it: the listener chooses. */
    public final boolean several;

    NextBook(String name, String number, String url, boolean held, boolean several) {
        this.name = name;
        this.number = number;
        this.url = url;
        this.held = held;
        this.several = several;
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** The book is finished: what follows it is to be offered. An earlier offer is replaced. */
    @AnyThread
    public static void offerAfter(@NonNull Context context, @NonNull String bookUrl) {
        prefs(context).edit().putString(KEY_AFTER, bookUrl).apply();
    }

    public static boolean isOfferedAfter(@NonNull Context context, @Nullable String bookUrl) {
        return bookUrl != null && bookUrl.equals(prefs(context).getString(KEY_AFTER, null));
    }

    /** Answered, or the book is not finished after all; true when there was an offer after it. */
    @AnyThread
    public static boolean withdraw(@NonNull Context context, @Nullable String bookUrl) {
        if (!isOfferedAfter(context, bookUrl)) {
            return false;
        }
        prefs(context).edit().remove(KEY_AFTER).apply();
        return true;
    }

    /** The book at {@code url} is about to be opened to listen to. */
    @MainThread
    public static void playOnOpen(@NonNull String url) {
        playUrl = url;
        playAskedAt = SystemClock.elapsedRealtime();
    }

    @MainThread
    public static boolean playsOnOpen(@Nullable String url) {
        return url != null && playUrl != null && SystemClock.elapsedRealtime() - playAskedAt < PLAY_REQUEST_MS
                && Url.samePage(playUrl, url);
    }

    /** {@link #playsOnOpen}, once; another book opened meanwhile drops the request. */
    @MainThread
    public static boolean takePlayOnOpen(@Nullable String url) {
        boolean plays = playsOnOpen(url);
        playUrl = null;
        return plays;
    }

    /** Reads the series of {@code bookUrl} from its site; null when nothing follows the book or the order is unknown. */
    @WorkerThread
    @Nullable
    public static NextBook load(@NonNull Context context, @NonNull String bookUrl) throws IOException {
        List<SeriesPOJO> series = SeriesModel.loadSeries(bookUrl);
        if (series.isEmpty()) {
            return null;
        }
        List<String> listened = listened(context);
        List<SeriesPOJO> next = NextInSeries.find(bookUrl, series, url -> {
            for (String book : listened) {
                if (Url.samePage(book, url)) {
                    return true;
                }
            }
            return false;
        });
        if (next.isEmpty()) {
            return null;
        }
        SeriesPOJO book = next.get(0);
        String url = Url.canonical(book.getUrl());
        boolean several = next.size() > 1;
        return new NextBook(book.getName(), book.getNumber().trim().replaceFirst("[.)]$", ""), url,
                !several && SeriesDownloader.isHeld(context, url), several);
    }

    /** The books played to the end or marked by hand, without those whose mark was taken off. */
    private static List<String> listened(Context context) {
        Map<String, Long> marks = ListenedMarks.entries(context);
        List<String> urls = new ArrayList<>();
        for (Map.Entry<String, Long> mark : marks.entrySet()) {
            if (mark.getValue() > 0) {
                urls.add(mark.getKey());
            }
        }
        for (FinishedBookEntity row : AppDatabase.getDatabase(context).finishedBookDao().getAll()) {
            Long mark = marks.get(row.urlBook);
            if (row.urlBook != null && (mark == null || mark > 0)) {
                urls.add(row.urlBook);
            }
        }
        return urls;
    }
}
