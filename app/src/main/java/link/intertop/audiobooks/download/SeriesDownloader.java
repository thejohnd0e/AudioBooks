package link.intertop.audiobooks.download;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.activity.ClearSavedActivity;
import link.intertop.audiobooks.activity.LoadBook;
import link.intertop.audiobooks.dialogs.PaletteDialogBuilder;
import link.intertop.audiobooks.fragment.NetworkShareDialogFragment;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.model.SeriesModel;
import link.intertop.audiobooks.model.Shelves;
import link.intertop.audiobooks.net.RateLimitedException;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.SeriesPOJO;
import link.intertop.audiobooks.presenter.BookDescriptionPresenter;
import link.intertop.audiobooks.room.BooksAudioEntity;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.smb.SmbFailure;
import link.intertop.audiobooks.util.DeletionPlanner;
import link.intertop.audiobooks.util.DownloadStorageHelper;
import link.intertop.audiobooks.util.DownloadUtil;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.schedulers.Schedulers;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A whole series ("цикл"), or the books of a shelf ({@link Shelves}), downloaded at once: after a confirmation that
 * says how many books there are, each book not held yet is read from the site, one at a time with a pause between
 * them (a site answers a burst of requests with a block), and its chapters join the download queue as
 * {@link BookDownloader} queues one book. One series or shelf at a time.
 * The books not queued yet are kept on disk ({@link Saved}): a process the system ends meanwhile goes on with them at
 * its next start ({@link #resumeIfLeft}), the book it was at again (its chapters are not queued twice).
 */
public final class SeriesDownloader {

    /** Between two books: each takes a request or more for its page and its chapters. */
    private static final long PAUSE_MS = 1_500;
    /** A site that fails this many books in a row is not asked for the rest. */
    static final int FAILURES_IN_A_ROW = 3;

    /** The series being queued, else null; main thread only. */
    @Nullable
    private static Run running;
    /** A confirmation being prepared; main thread only. */
    private static boolean asking;
    @Nullable
    private static Runnable listener;

    private SeriesDownloader() {
    }

    /** The file of the series being queued. */
    private static final String STORE = "series_download";
    private static final String KEY_RUN = "run";

    /** What is left of a series on its way to the queue, as kept on disk. */
    static final class Saved {
        /** The whole series, for the screen that shows the run. */
        @SerializedName("series")
        List<String> series = new ArrayList<>();
        /** The id of the shelf these books are from; null: they are a series. */
        @Nullable
        @SerializedName("shelf")
        String shelf;
        /** The books to queue at the start, and those queued (or passed over) since. */
        @SerializedName("total")
        int total;
        @SerializedName("done")
        int done;
        /** The books not queued yet, in order; the first may be half done. */
        @SerializedName("left")
        List<String> left = new ArrayList<>();

        /** The same series with {@code done} books dealt with and {@code left} still to queue. */
        @NonNull
        Saved after(int done, @NonNull List<String> left) {
            Saved next = new Saved();
            next.series = series;
            next.shelf = shelf;
            next.total = total;
            next.done = done;
            next.left = new ArrayList<>(left);
            return next;
        }

        @NonNull
        String encode() {
            return new Gson().toJson(this);
        }

        /** The saved run, or null when there is none, nothing is left in it, or it cannot be read. */
        @Nullable
        static Saved decode(@Nullable String text) {
            if (text == null || text.isEmpty()) {
                return null;
            }
            try {
                Saved saved = new Gson().fromJson(text, Saved.class);
                return saved != null && saved.series != null && saved.left != null && !saved.left.isEmpty() ? saved
                        : null;
            } catch (JsonParseException e) {
                return null;
            }
        }
    }

    private static SharedPreferences store(Context app) {
        return app.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    /** On a worker the write is made at once: the process may be ended right after it. */
    private static void save(Context app, @Nullable Saved saved, boolean now) {
        SharedPreferences.Editor editor = saved == null || saved.left.isEmpty()
                ? store(app).edit().remove(KEY_RUN) : store(app).edit().putString(KEY_RUN, saved.encode());
        if (now) {
            editor.commit();
        } else {
            editor.apply();
        }
    }

    /**
     * Goes on with a series a former process did not finish queueing: called as the app's process starts, whatever
     * started it (the download service resumes on its own). Without a network the series waits for the next start.
     */
    @MainThread
    public static void resumeIfLeft(@NonNull Context context) {
        Context app = context.getApplicationContext();
        if (running != null) {
            return;
        }
        Saved saved = Saved.decode(store(app).getString(KEY_RUN, null));
        if (saved == null) {
            save(app, null, false);
            return;
        }
        if (!Consts.isNetworkAvailable(app)) {
            return;
        }
        start(app, saved, true);
    }

    /** A series on its way to the queue. */
    public static final class Run {
        private final List<String> series;
        /** The shelf being queued, or null for a series. */
        @Nullable
        private final String shelf;
        public final int total;
        /** Books dealt with so far; main thread only. */
        public int done;
        private volatile boolean stopped;
        @Nullable
        private Context app;

        Run(List<String> series, @Nullable String shelf, int total) {
            this.series = series;
            this.shelf = shelf;
            this.total = total;
        }

        public boolean isStopped() {
            return stopped;
        }
    }

    /** How the books fared. */
    static final class Result {
        int queued;
        int failed;
        /** Why the rest was not tried, or the last failure; null when every book went through. */
        @Nullable
        Throwable error;
    }

    /** What the loop needs of the world around it. */
    interface Steps {
        /** The number of chapters queued for the book. */
        int queue(String url) throws Exception;

        boolean stopped();

        void done(int books);

        void pause() throws InterruptedException;
    }

    /** Told on the main thread that {@link #runningFor} changed: the series tab on the screen. */
    @MainThread
    public static void setListener(@NonNull Runnable onChange) {
        listener = onChange;
    }

    /** Only its own: the next screen starts, and listens, before the previous one stops. */
    @MainThread
    public static void clearListener(@NonNull Runnable onChange) {
        if (listener == onChange) {
            listener = null;
        }
    }

    /** The run of the series {@code bookUrl} belongs to, else null. */
    @MainThread
    @Nullable
    public static Run runningFor(@NonNull String bookUrl) {
        return running != null && running.shelf == null && contains(running.series, bookUrl) ? running : null;
    }

    /** No more books are added; those already queued stay in the queue. */
    @MainThread
    public static void stop(@NonNull Run run) {
        run.stopped = true;
        if (run.app != null) {
            save(run.app, null, false); // not taken up again at the next start
        }
    }

    /**
     * The books of the series in its order, each once: an entry without a link is the open book ({@code bookUrl});
     * links to lists and to sites the app does not read are dropped.
     */
    @NonNull
    public static List<String> books(@NonNull String bookUrl, @NonNull List<SeriesPOJO> series) {
        List<String> books = new ArrayList<>();
        for (SeriesPOJO entry : series) {
            boolean current = entry.getUrl().isEmpty() || Url.samePage(entry.getUrl(), bookUrl);
            String url = current ? bookUrl : Url.canonical(entry.getUrl());
            if (Provider.parserOf(url) != null && !LoadBook.opensAsListing(url) && !contains(books, url)) {
                books.add(url);
            }
        }
        return books;
    }

    private static boolean contains(List<String> books, String url) {
        for (String book : books) {
            if (book.equals(url) || Url.samePage(book, url)) {
                return true;
            }
        }
        return false;
    }

    /** Asks whether to download the series of {@code bookUrl}; {@code series} is null when it is not read yet. */
    @MainThread
    @SuppressLint("CheckResult") // its dialog is dropped when the screen is gone
    public static void ask(@NonNull Activity activity, @NonNull String bookUrl, @Nullable List<SeriesPOJO> series) {
        final Context app = activity.getApplicationContext();
        if (!Consts.isNetworkAvailable(app)) {
            toast(app, app.getString(R.string.error_no_network));
            return;
        }
        if (running != null) {
            toast(app, app.getString(R.string.download_series_busy));
            return;
        }
        if (asking) {
            return;
        }
        asking = true;
        if (series == null) {
            toast(app, app.getString(R.string.download_series_reading));
        }
        Single.fromCallable(() -> plan(app, books(bookUrl,
                        series != null ? series : new SeriesModel().getSeries(bookUrl).blockingFirst()), null))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doFinally(() -> asking = false)
                .subscribe(plan -> confirm(activity, plan, series == null),
                        error -> toast(app, app.getString(BookDescriptionPresenter.errorMessage(cause(error)))));
    }

    /**
     * Asks whether to download the books of the shelf {@code id}; while they are being queued, whether to stop that.
     */
    @MainThread
    @SuppressLint("CheckResult") // its dialog is dropped when the screen is gone
    public static void askShelf(@NonNull Activity activity, @NonNull String id) {
        final Context app = activity.getApplicationContext();
        final Run run = running;
        if (run != null) {
            if (id.equals(run.shelf) && !run.stopped) {
                confirmStop(activity, run);
            } else {
                toast(app, app.getString(R.string.download_series_busy));
            }
            return;
        }
        if (!Consts.isNetworkAvailable(app)) {
            toast(app, app.getString(R.string.error_no_network));
            return;
        }
        if (asking) {
            return;
        }
        asking = true;
        Single.fromCallable(() -> {
                    List<String> books = new ArrayList<>();
                    for (BookPOJO book : Shelves.only(new BooksDBModel(app).getAllFavorite(), id)) {
                        // the user's own files are here already; what no site or folder gives any more is passed over
                        if (DeletionPlanner.isImportedBook(book.getUrl()) || BookDownloader.canDownload(app, book)) {
                            books.add(book.getUrl());
                        }
                    }
                    return plan(app, books, id);
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doFinally(() -> asking = false)
                .subscribe(plan -> confirm(activity, plan, true),
                        error -> toast(app, app.getString(R.string.error_load_data)));
    }

    private static void confirmStop(Activity activity, Run run) {
        new PaletteDialogBuilder(activity)
                .setTitle(R.string.download_shelf_running)
                .setMessage(activity.getString(R.string.download_shelf_running_count, run.done, run.total))
                .setPositiveButton(R.string.download_shelf_stop, (dialog, which) -> stop(run))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** What the confirmation tells and its button starts. */
    private static final class Plan {
        final List<String> books;
        final List<String> missing = new ArrayList<>();
        /** The shelf of the books, or null for a series. */
        @Nullable
        final String shelf;
        final long free;

        Plan(List<String> books, @Nullable String shelf, long free) {
            this.books = books;
            this.shelf = shelf;
            this.free = free;
        }
    }

    private static Plan plan(Context app, List<String> books, @Nullable String shelf) {
        Plan plan = new Plan(books, shelf, new File(DownloadStorageHelper.getDownloadPath(app)).getUsableSpace());
        for (String url : plan.books) {
            if (!DeletionPlanner.isImportedBook(url) && !isHeld(app, url)) {
                plan.missing.add(url);
            }
        }
        return plan;
    }

    /** Every chapter the app knows of the book has its file; a book never opened has none known. Worker only. */
    public static boolean isHeld(Context app, String url) {
        List<String> chapters = new ArrayList<>();
        for (BooksAudioEntity row : new AudioListDBModel(app).getRows(url)) {
            chapters.add(row.urlAudio);
        }
        return !chapters.isEmpty() && DownloadUtil.exportedChapters(app, url, chapters).size() == chapters.size();
    }

    /** {@code openDownloads}: asked from a book's menu, where nothing shows the progress; «Загрузки» does. */
    private static void confirm(Activity activity, Plan plan, boolean openDownloads) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        boolean shelf = plan.shelf != null;
        if (plan.books.isEmpty()) {
            toast(activity, activity.getString(shelf ? R.string.download_shelf_empty : R.string.download_series_empty));
            return;
        }
        if (plan.missing.isEmpty()) {
            toast(activity, activity.getString(shelf ? R.string.download_shelf_held : R.string.download_series_held));
            return;
        }
        StringBuilder text = new StringBuilder(activity.getString(shelf ? R.string.download_shelf_count
                : R.string.download_series_count, plan.books.size()));
        int held = plan.books.size() - plan.missing.size();
        if (held > 0) {
            text.append('\n').append(activity.getString(shelf ? R.string.download_shelf_count_held
                    : R.string.download_series_count_held, held));
        }
        if (plan.free > 0) {
            text.append('\n').append(activity.getString(R.string.download_series_free,
                    DownloadStatusText.bytes(activity.getResources(), plan.free)));
        }
        text.append("\n\n").append(activity.getString(R.string.download_series_explain));
        new PaletteDialogBuilder(activity)
                .setTitle(shelf ? R.string.download_shelf_title : R.string.download_series_title)
                .setMessage(text)
                .setPositiveButton(R.string.action_download, (dialog, which) -> {
                    Saved saved = new Saved();
                    saved.series = plan.books;
                    saved.shelf = plan.shelf;
                    saved.total = plan.missing.size();
                    saved.left = plan.missing;
                    start(activity, saved, false);
                    if (openDownloads) {
                        ClearSavedActivity.startActivity(activity);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @MainThread
    @SuppressLint("CheckResult") // runs to its end whatever screen started it
    private static void start(Context context, Saved saved, boolean resumed) {
        final Context app = context.getApplicationContext();
        if (running != null) {
            toast(app, app.getString(R.string.download_series_busy));
            return;
        }
        final Run run = new Run(saved.series, saved.shelf, saved.total);
        final boolean shelf = saved.shelf != null;
        run.app = app;
        run.done = saved.done;
        final int doneBefore = saved.done;
        final List<String> left = new ArrayList<>(saved.left);
        running = run;
        save(app, saved, false);
        changed();
        toast(app, resumed
                ? app.getResources().getQuantityString(shelf ? R.plurals.download_shelf_resumed
                        : R.plurals.download_series_resumed, left.size(), left.size())
                : app.getString(shelf ? R.string.download_shelf_started : R.string.download_series_started));
        Single.fromCallable(() -> queueAll(left, new Steps() {
                    @Override
                    public int queue(String url) throws Exception {
                        return BookDownloader.queueByUrl(app, url);
                    }

                    @Override
                    public boolean stopped() {
                        return run.stopped;
                    }

                    @Override
                    public void done(int books) {
                        if (!run.stopped) {
                            save(app, saved.after(doneBefore + books, left.subList(books, left.size())), true);
                        }
                        new Handler(Looper.getMainLooper()).post(() -> {
                            run.done = doneBefore + books;
                            changed();
                        });
                    }

                    @Override
                    public void pause() throws InterruptedException {
                        Thread.sleep(PAUSE_MS);
                    }
                }))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doFinally(() -> {
                    running = null;
                    save(app, null, false); // queued, stopped, or given up: nothing to take up again
                    changed();
                })
                .subscribe(result -> toast(app, summary(app, run, result)),
                        error -> toast(app, app.getString(BookDescriptionPresenter.errorMessage(cause(error)))));
    }

    /**
     * Queues the books one after another. A book that fails is counted and passed over; the rest of its site is not
     * tried once the site limits requests or fails {@link #FAILURES_IN_A_ROW} books in a row (a shelf has books of
     * many sites, the others go on).
     */
    @NonNull
    static Result queueAll(@NonNull List<String> urls, @NonNull Steps steps) throws InterruptedException {
        Result result = new Result();
        Map<String, Integer> inARow = new HashMap<>();
        Set<String> leftAlone = new HashSet<>();
        boolean asked = false;
        for (int i = 0; i < urls.size() && !steps.stopped(); i++) {
            String site = String.valueOf(Url.hostOf(urls.get(i)));
            if (leftAlone.contains(site)) {
                result.failed++;
                steps.done(i + 1);
                continue;
            }
            if (asked) {
                steps.pause();
                if (steps.stopped()) {
                    break;
                }
            }
            asked = true;
            try {
                if (steps.queue(urls.get(i)) > 0) {
                    result.queued++;
                }
                inARow.remove(site);
            } catch (Exception e) {
                Throwable cause = cause(e);
                result.error = cause;
                result.failed++;
                // a refusal is of this book only: nothing to play on its page, or not allowed
                if (!(cause instanceof BookDownloader.Refusal) && (cause instanceof RateLimitedException
                        || inARow.merge(site, 1, Integer::sum) >= FAILURES_IN_A_ROW)) {
                    leftAlone.add(site);
                }
            }
            steps.done(i + 1);
        }
        return result;
    }

    /** The exception itself, out of the runtime one a blocking RxJava call wraps it in. */
    @NonNull
    private static Throwable cause(@NonNull Throwable error) {
        return error.getClass() == RuntimeException.class && error.getCause() != null ? error.getCause() : error;
    }

    private static String summary(Context app, Run run, Result result) {
        boolean shelf = run.shelf != null;
        String text = result.queued > 0
                ? app.getResources().getQuantityString(shelf ? R.plurals.download_shelf_queued
                        : R.plurals.download_series_queued, result.queued, result.queued)
                : app.getString(result.failed == 0 && !run.stopped ? R.string.download_series_nothing_new
                        : shelf ? R.string.download_shelf_none : R.string.download_series_none);
        if (result.failed > 0) {
            text += "\n" + app.getString(R.string.download_series_failed, result.failed);
            if (result.error != null && !(result.error instanceof BookDownloader.Refusal)) {
                text += "\n" + app.getString(result.error instanceof SmbFailure
                        ? NetworkShareDialogFragment.message(result.error)
                        : BookDescriptionPresenter.errorMessage(result.error));
            }
        }
        return text;
    }

    private static void changed() {
        if (listener != null) {
            listener.run();
        }
    }

    private static void toast(Context context, CharSequence text) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show();
    }
}
