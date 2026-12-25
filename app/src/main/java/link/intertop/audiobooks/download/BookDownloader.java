package link.intertop.audiobooks.download;

import io.reactivex.Single;
import link.intertop.audiobooks.fragment.NetworkShareDialogFragment;
import link.intertop.audiobooks.util.DeletionPlanner;
import link.intertop.audiobooks.util.NetworkBooks;
import link.intertop.audiobooks.smb.SmbFailure;
import link.intertop.audiobooks.smb.SmbUri;
import android.annotation.SuppressLint;
import android.content.Context;
import android.widget.Toast;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.LoadBook;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.model.AudioModel;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.pojo.AudioPOJO;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.policy.ParentalControl;
import link.intertop.audiobooks.presenter.BookDescriptionPresenter;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.util.DownloadUtil;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.schedulers.Schedulers;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The whole book downloaded from a list's book menu, without its screen (which would hand the book to the player): the
 * chapters are read from the site as the book screen reads them, kept as its rows, and every one not held yet is
 * queued. From there the downloads are the book screen's own: their notification shows the progress, the book joins
 * «Загруженные» when a chapter is in, the book screen shows their state.
 */
public final class BookDownloader {

    /** Books whose chapters are being read; main thread only. */
    private static final Set<String> PREPARING = new HashSet<>();

    private BookDownloader() {
    }

    /** Downloads exist on this device at all: a TV needs a removable drive (its own memory is small). */
    public static boolean available(@NonNull Context context) {
        return !link.intertop.audiobooks.util.Tv.is(context) || StoreLocation.hasRemovable(context);
    }

    /**
     * A site's book the list may download: not imported, not a site's collection, allowed by parental control. A TV
     * downloads only with a removable drive in it (its own memory is small); a phone or a tablet always can.
     */
    public static boolean canDownload(@NonNull Context context, @NonNull BookPOJO book) {
        if (!available(context)) {
            return false;
        }
        String url = book.getUrl();
        return url != null && !url.isEmpty() && !DeletionPlanner.isImportedBook(url)
                && (SmbUri.isBook(url) || Provider.parserOf(url) != null && !LoadBook.opensAsListing(url))
                && ParentalControl.isAllowed(context, book);
    }

    /** Queues every chapter of {@code book} not held yet; says what happened in a toast. */
    @MainThread
    @SuppressLint("CheckResult") // runs to its end whatever screen started it
    public static void downloadAll(@NonNull Context context, @NonNull BookPOJO book) {
        final Context app = context.getApplicationContext();
        final String url = book.getUrl();
        if (!Consts.isNetworkAvailable(app)) {
            toast(app, app.getString(R.string.error_no_network));
            return;
        }
        if (!PREPARING.add(url)) {
            toast(app, app.getString(R.string.download_book_preparing));
            return;
        }
        toast(app, app.getString(R.string.download_book_preparing));
        (SmbUri.isBook(url) ? Single.fromCallable(() -> NetworkBooks.chapters(app, url))
                : new AudioModel(app).getAudio(url).lastOrError())
                .subscribeOn(Schedulers.io())
                .map(chapters -> queue(app, book, chapters))
                .observeOn(AndroidSchedulers.mainThread())
                .doFinally(() -> PREPARING.remove(url))
                .subscribe(
                        added -> toast(app, added > 0 ? app.getString(R.string.download_book_started, book.getName())
                                : app.getString(R.string.download_book_nothing)),
                        error -> toast(app, error instanceof Refusal && error.getMessage() != null
                                ? error.getMessage() : app.getString(error instanceof SmbFailure
                                ? NetworkShareDialogFragment.message(error) : BookDescriptionPresenter.errorMessage(error))));
    }

    /**
     * On a worker: reads the book at {@code url} and queues its chapters not held yet; the number queued. Unlike
     * {@link #downloadAll} it goes on when the app has left the screen (a series takes minutes to read).
     */
    @WorkerThread
    static int queueByUrl(@NonNull Context app, @NonNull String url) throws Exception {
        boolean network = SmbUri.isBook(url); // of a network folder: no page to read, the lists know the book
        BookPOJO book = network ? new BooksDBModel(app).getSomewhere(url) : BookPOJO.getDescription(url).blockingFirst();
        if (book == null || !canDownload(app, book)) {
            throw new Refusal(null);
        }
        List<AudioPOJO> chapters = network ? NetworkBooks.chapters(app, url)
                : new AudioModel(app).getAudio(book.getUrl()).lastOrError().blockingGet();
        return DownloadUtil.addDownloadsAnywhere(app, book, chapters, keep(app, book, chapters));
    }

    /** On a worker: the chapters as the book screen keeps them, then their downloads; the number queued. */
    private static int queue(Context app, BookPOJO book, List<AudioPOJO> chapters) throws Refusal {
        List<String> urls = keep(app, book, chapters);
        try {
            // in the foreground: an app sent to the background meanwhile is refused here, not by a service that
            // could no longer go to the foreground (a crash on Android 12+)
            return DownloadUtil.addDownloads(app, book, chapters, urls, true);
        } catch (IllegalStateException background) {
            throw new Refusal(app.getString(R.string.download_book_background));
        }
    }

    /** Keeps the chapters as the book's rows; their links. */
    private static List<String> keep(Context app, BookPOJO book, List<AudioPOJO> chapters) throws Refusal {
        if (chapters.isEmpty()) {
            throw new Refusal(null);
        }
        AudioPOJO first = chapters.get(0);
        if (chapters.size() == 1 && (first.getUrl() == null || first.getUrl().isEmpty())) {
            throw new Refusal(first.getName()); // the site's own word on why there is nothing to play
        }
        new AudioListDBModel(app).syncChapters(book, chapters);
        List<String> urls = new ArrayList<>(chapters.size());
        for (AudioPOJO chapter : chapters) {
            urls.add(chapter.getUrl());
        }
        return urls;
    }

    private static void toast(Context app, CharSequence text) {
        Toast.makeText(app, text, Toast.LENGTH_SHORT).show();
    }

    /** Nothing was queued, and why: the site's word on a book with no chapter, or the app gone to the background. */
    static final class Refusal extends Exception {

        Refusal(String message) {
            super(message);
        }
    }
}
