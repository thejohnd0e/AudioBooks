package com.fanok.audiobooks.download;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.fanok.audiobooks.Consts;
import com.fanok.audiobooks.R;
import com.fanok.audiobooks.Url;
import com.fanok.audiobooks.activity.ClearSavedActivity;
import com.fanok.audiobooks.activity.LoadBook;
import com.fanok.audiobooks.dialogs.PaletteDialogBuilder;
import com.fanok.audiobooks.model.AudioListDBModel;
import com.fanok.audiobooks.model.SeriesModel;
import com.fanok.audiobooks.net.RateLimitedException;
import com.fanok.audiobooks.pojo.SeriesPOJO;
import com.fanok.audiobooks.presenter.BookDescriptionPresenter;
import com.fanok.audiobooks.room.BooksAudioEntity;
import com.fanok.audiobooks.search.Provider;
import com.fanok.audiobooks.util.DownloadStorageHelper;
import com.fanok.audiobooks.util.DownloadUtil;
import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.schedulers.Schedulers;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * A whole series ("цикл") downloaded at once: after a confirmation that says how many books there are, each book not
 * held yet is read from the site, one at a time with a pause between them (a site answers a burst of requests with a
 * block), and its chapters join the download queue as {@link BookDownloader} queues one book. One series at a time.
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

    /** A series on its way to the queue. */
    public static final class Run {
        private final List<String> series;
        public final int total;
        /** Books dealt with so far; main thread only. */
        public int done;
        private volatile boolean stopped;

        Run(List<String> series, int total) {
            this.series = series;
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
        return running != null && contains(running.series, bookUrl) ? running : null;
    }

    /** No more books are added; those already queued stay in the queue. */
    @MainThread
    public static void stop(@NonNull Run run) {
        run.stopped = true;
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
        Single.fromCallable(() -> plan(app, bookUrl,
                        series != null ? series : new SeriesModel().getSeries(bookUrl).blockingFirst()))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doFinally(() -> asking = false)
                .subscribe(plan -> confirm(activity, plan, series == null),
                        error -> toast(app, app.getString(BookDescriptionPresenter.errorMessage(cause(error)))));
    }

    /** What the confirmation tells and its button starts. */
    private static final class Plan {
        final List<String> books;
        final List<String> missing = new ArrayList<>();
        final long free;

        Plan(List<String> books, long free) {
            this.books = books;
            this.free = free;
        }
    }

    private static Plan plan(Context app, String bookUrl, List<SeriesPOJO> series) {
        Plan plan = new Plan(books(bookUrl, series),
                new File(DownloadStorageHelper.getDownloadPath(app)).getUsableSpace());
        for (String url : plan.books) {
            if (!isHeld(app, url)) {
                plan.missing.add(url);
            }
        }
        return plan;
    }

    /** Every chapter the app knows of the book has its file; a book never opened has none known. Worker only. */
    private static boolean isHeld(Context app, String url) {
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
        if (plan.books.isEmpty()) {
            toast(activity, activity.getString(R.string.download_series_empty));
            return;
        }
        if (plan.missing.isEmpty()) {
            toast(activity, activity.getString(R.string.download_series_held));
            return;
        }
        StringBuilder text = new StringBuilder(activity.getString(R.string.download_series_count, plan.books.size()));
        int held = plan.books.size() - plan.missing.size();
        if (held > 0) {
            text.append('\n').append(activity.getString(R.string.download_series_count_held, held));
        }
        if (plan.free > 0) {
            text.append('\n').append(activity.getString(R.string.download_series_free,
                    DownloadStatusText.bytes(activity.getResources(), plan.free)));
        }
        text.append("\n\n").append(activity.getString(R.string.download_series_explain));
        new PaletteDialogBuilder(activity)
                .setTitle(R.string.download_series_title)
                .setMessage(text)
                .setPositiveButton(R.string.action_download, (dialog, which) -> {
                    start(activity, plan);
                    if (openDownloads) {
                        ClearSavedActivity.startActivity(activity);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @MainThread
    @SuppressLint("CheckResult") // runs to its end whatever screen started it
    private static void start(Context context, Plan plan) {
        final Context app = context.getApplicationContext();
        if (running != null) {
            toast(app, app.getString(R.string.download_series_busy));
            return;
        }
        final Run run = new Run(plan.books, plan.missing.size());
        running = run;
        changed();
        toast(app, app.getString(R.string.download_series_started));
        Single.fromCallable(() -> queueAll(plan.missing, new Steps() {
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
                        new Handler(Looper.getMainLooper()).post(() -> {
                            run.done = books;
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
                    changed();
                })
                .subscribe(result -> toast(app, summary(app, run, result)),
                        error -> toast(app, app.getString(BookDescriptionPresenter.errorMessage(cause(error)))));
    }

    /**
     * Queues the books one after another. A book that fails is counted and passed over; the rest is not tried once
     * the site limits requests or fails {@link #FAILURES_IN_A_ROW} books in a row.
     */
    @NonNull
    static Result queueAll(@NonNull List<String> urls, @NonNull Steps steps) throws InterruptedException {
        Result result = new Result();
        int inARow = 0;
        for (int i = 0; i < urls.size() && !steps.stopped(); i++) {
            if (i > 0) {
                steps.pause();
                if (steps.stopped()) {
                    break;
                }
            }
            try {
                if (steps.queue(urls.get(i)) > 0) {
                    result.queued++;
                }
                inARow = 0;
            } catch (Exception e) {
                Throwable cause = cause(e);
                result.error = cause;
                if (cause instanceof BookDownloader.Refusal) {
                    result.failed++; // this book only: nothing to play on its page, or not allowed
                } else if (cause instanceof RateLimitedException || ++inARow >= FAILURES_IN_A_ROW) {
                    result.failed += urls.size() - i;
                    break;
                } else {
                    result.failed++;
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
        String text = result.queued > 0
                ? app.getResources().getQuantityString(R.plurals.download_series_queued, result.queued, result.queued)
                : app.getString(result.failed > 0 || run.stopped
                        ? R.string.download_series_none : R.string.download_series_nothing_new);
        if (result.failed > 0) {
            text += "\n" + app.getString(R.string.download_series_failed, result.failed);
            if (result.error != null && !(result.error instanceof BookDownloader.Refusal)) {
                text += "\n" + app.getString(BookDescriptionPresenter.errorMessage(result.error));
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
