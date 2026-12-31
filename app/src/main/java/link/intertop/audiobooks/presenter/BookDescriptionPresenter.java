package link.intertop.audiobooks.presenter;


import android.util.Log;
import androidx.annotation.NonNull;
import com.arellomobile.mvp.InjectViewState;
import com.arellomobile.mvp.MvpPresenter;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.BookFragmentException;
import link.intertop.audiobooks.BookRemovedException;
import link.intertop.audiobooks.BookRestrictedException;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.CookesExeption;
import link.intertop.audiobooks.net.RateLimitedException;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.interface_pacatge.book_content.Description;
import link.intertop.audiobooks.interface_pacatge.book_content.DescriptionModel;
import link.intertop.audiobooks.interface_pacatge.book_content.DescriptionPresenter;
import link.intertop.audiobooks.model.BookDescriptionModel;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.DescriptionPOJO;
import link.intertop.audiobooks.source.SoundRefusedException;
import link.intertop.audiobooks.util.DeletionPlanner;
import link.intertop.audiobooks.util.RelatedRows;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.CompositeDisposable;
import io.reactivex.schedulers.Schedulers;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ConnectException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

@InjectViewState
public class BookDescriptionPresenter extends MvpPresenter<Description> implements
        DescriptionPresenter {

    private static final String TAG = "BookDescriptionPresente";

    private final CompositeDisposable mDisposables = new CompositeDisposable();

    private boolean isLoading = false;

    private boolean mBooksLoading = false;

    private boolean mBooksLoaded = false;

    private final BookPOJO mBookPOJO;

    private DescriptionPOJO mDescriptionPOJO;

    private final DescriptionModel mModelDescription;

    public BookDescriptionPresenter(@NonNull BookPOJO bookPOJO) {
        mModelDescription = new BookDescriptionModel(bookPOJO.getUrl());
        mBookPOJO = bookPOJO;
    }

    @Override
    protected void onFirstViewAttach() {
        super.onFirstViewAttach();
        loadDescription();
        loadBooks();
    }

    @Override
    public void attachView(Description view) {
        super.attachView(view);
        // onDestroy() also runs from the fragment's onDestroyView(): restart whatever it cancelled
        if (!isLoading && mDescriptionPOJO == null) {
            loadDescription();
        }
        if (!mBooksLoading && !mBooksLoaded) {
            loadBooks();
        }
    }

    @Override
    public void onDestroy() {
        mDisposables.clear();
        isLoading = false;
        mBooksLoading = false;
    }

    @Override
    public void loadDescription() {
        getViewState().showProgress(true);
        getData();
    }

    private void getData() {
        if (!isLoading) {
            isLoading = true;
            if (DeletionPlanner.hasNoPage(mBookPOJO.getUrl())) {
                showOwnBook();
                return;
            }
            mDisposables.add(mModelDescription.getDescription()
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(this::showDescription, this::onDescriptionError));
        }
    }

    /** A book of the user's own files has no page on any site: what is saved of it is all there is. */
    private void showOwnBook() {
        DescriptionPOJO opened = mBookPOJO.getDescriptionPOJO();
        mDisposables.add(mModelDescription.getSavedDescription()
                .defaultIfEmpty(opened)
                .onErrorReturnItem(opened)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(this::showDescription, e -> showDescription(opened)));
    }

    /**
     * Offline (no network at all) a failed load is no error to report: the saved description shows quietly, and a
     * short offline hint tells what is missing when there is no description text (nothing saved, or only the
     * history row). Online every failure keeps its message, with the saved description as a fallback.
     */
    private void onDescriptionError(Throwable e) {
        Log.w(TAG, "description not loaded", e);
        boolean offline = e instanceof IOException && Consts.isOffline(App.getInstance());
        DescriptionPOJO fallback = mBookPOJO.getDescriptionPOJO();
        mDisposables.add(mModelDescription.getSavedDescription()
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(saved -> {
                            if (!offline) {
                                tell(e);
                            } else if (saved.getDescription() == null || saved.getDescription().isEmpty()) {
                                getViewState().showToast(R.string.offline_description);
                            }
                            showDescription(saved);
                        },
                        error -> {
                            tell(e);
                            showDescription(fallback);
                        },
                        () -> {
                            if (offline) {
                                getViewState().showToast(R.string.offline_description);
                            } else {
                                tell(e);
                            }
                            showDescription(fallback);
                        }));
    }

    /** The failure's message; a site that refused the app but lets a browser in offers its check instead. */
    private void tell(Throwable e) {
        Throwable cause = e instanceof UncheckedIOException && e.getCause() != null ? e.getCause() : e;
        link.intertop.audiobooks.search.Provider site = link.intertop.audiobooks.search.Provider.ofUrl(mBookPOJO.getUrl());
        if (cause instanceof CookesExeption && link.intertop.audiobooks.activity.ActivityCookies.passes(site)) {
            getViewState().showSiteCheckOffer(site);
        } else if (cause instanceof BookRemovedException) {
            getViewState().showLongToast(errorMessage(e));
        } else {
            getViewState().showToast(errorMessage(e));
        }
    }

    private void showDescription(DescriptionPOJO descriptionPOJO) {
        mDescriptionPOJO = descriptionPOJO;
        getViewState().showDescription(mDescriptionPOJO);
        getViewState().showProgress(false);
        isLoading = false;
    }

    /**
     * The message for a failed load, shared with the chapter-load dialog: no network ({@code null}: nothing was asked),
     * a site challenge ({@link CookesExeption}), a rate limit, a book taken down, no answer in time, an HTTP error
     * ({@code HttpStatusException}) or other network failure ({@link IOException}), an unsupported source, a page that
     * is not what the site served before ({@link IllegalStateException}). jsoup's {@link UncheckedIOException} is
     * told by its cause.
     */
    public static int errorMessage(Throwable error) {
        Throwable e = error instanceof UncheckedIOException && error.getCause() != null ? error.getCause() : error;
        if (e == null) {
            return R.string.error_no_network;
        }
        if (e instanceof CookesExeption) {
            return CookesExeption.messageFor(e.getMessage());
        }
        if (e instanceof RateLimitedException) {
            return R.string.site_rate_limited;
        }
        if (e instanceof BookFragmentException) {
            return R.string.book_fragment_only;
        }
        if (e instanceof BookRestrictedException) {
            return R.string.book_restricted;
        }
        if (e instanceof BookRemovedException) {
            return R.string.book_taken_down;
        }
        if (e instanceof UnknownHostException || e instanceof ConnectException) {
            return R.string.error_site_unreachable; // no internet, or the site is down or blocked
        }
        if (e instanceof SocketTimeoutException || e instanceof SocketException) {
            return R.string.error_site_no_answer;
        }
        if (e instanceof IOException) {
            return R.string.error_load_data;
        }
        if (e instanceof IllegalArgumentException) {
            return R.string.worong_data_sorce;
        }
        if (e instanceof SoundRefusedException) {
            return R.string.error_sound_refused;
        }
        if (e instanceof IllegalStateException) {
            return R.string.error_site_changed;
        }
        return R.string.error_display_data;
    }

    private void loadBooks() {
        if (!RelatedRows.shown(App.getInstance())) {
            mBooksLoaded = true; // the page stays as it is, without them: the description does not unfold either
            return;
        }
        if (DeletionPlanner.hasNoPage(mBookPOJO.getUrl())) {
            mBooksLoaded = true;
            getViewState().showOtherBooksLine(false);
            return;
        }
        mBooksLoading = true;
        mDisposables.add(mModelDescription.getBooks()
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(bookPOJOS -> {
                    mBooksLoading = false;
                    mBooksLoaded = true;
                    getViewState().showOtherBooks(bookPOJOS);
                }, e -> {
                    mBooksLoading = false;
                    mBooksLoaded = true;
                    Log.d(TAG, "other books not loaded: " + e);
                    getViewState().showOtherBooksLine(false);
                }));
    }


}
