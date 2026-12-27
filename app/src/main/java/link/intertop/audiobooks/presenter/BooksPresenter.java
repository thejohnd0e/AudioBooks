package link.intertop.audiobooks.presenter;


import static androidx.preference.PreferenceManager.getDefaultSharedPreferences;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.arellomobile.mvp.InjectViewState;
import com.arellomobile.mvp.MvpPresenter;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.CookesExeption;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.adapter.BookSheetDownload;
import link.intertop.audiobooks.adapter.BookSheetPeople;
import link.intertop.audiobooks.dialogs.HideBook;
import link.intertop.audiobooks.fragment.BooksFragment;
import link.intertop.audiobooks.interface_pacatge.books.BooksView;
import link.intertop.audiobooks.model.AutorsModel;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.model.BooksModel;
import link.intertop.audiobooks.model.GenreModel;
import link.intertop.audiobooks.net.AppProxy;
import link.intertop.audiobooks.net.RouteOffer;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.GenrePOJO;
import link.intertop.audiobooks.policy.AuthorFacts;
import link.intertop.audiobooks.policy.CustomCover;
import link.intertop.audiobooks.policy.DefaultCover;
import link.intertop.audiobooks.policy.Era;
import link.intertop.audiobooks.policy.HiddenBooks;
import link.intertop.audiobooks.policy.HideRules;
import link.intertop.audiobooks.policy.ParentalControl;
import link.intertop.audiobooks.search.Genre;
import link.intertop.audiobooks.search.GenrePicks;
import link.intertop.audiobooks.search.GenreSort;
import link.intertop.audiobooks.search.ListingCursor;
import link.intertop.audiobooks.search.ListingFilters;
import link.intertop.audiobooks.search.PeopleIndex;
import link.intertop.audiobooks.search.PlayableCheck;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.search.Sources;
import link.intertop.audiobooks.source.Sort;
import link.intertop.audiobooks.search.ProviderPage;
import link.intertop.audiobooks.search.SearchUrls;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.squareup.picasso.Picasso;
import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.CompositeDisposable;
import io.reactivex.schedulers.Schedulers;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@InjectViewState
public class BooksPresenter extends MvpPresenter<BooksView> implements
        link.intertop.audiobooks.interface_pacatge.books.BooksPresenter {

    /**
     * Preference holding the {@link ListingFilters.Duration#key} of the range the user filters book listings by
     * (older versions stored a preset's enum name; {@link ListingFilters.Duration#of(String)} reads both).
     */
    private static final String PREF_DURATION = "listing_duration_filter";
    /** {@link Era#key} of the years and the country the books, and apart from them the authors, are narrowed to. */
    private static final String PREF_BOOK_ERA = "listing_era_filter";
    private static final String PREF_AUTHOR_ERA = "author_era_filter";
    private static final String PREF_GENRE_SORT = "genre_sort";
    private static final String PREF_AUTHOR_SORT = "author_sort";
    private static final String PREF_PERFORMER_SORT = "performer_sort";

    private boolean isLoading = false;
    private boolean isRefreshing = false;
    private final int mModelId;
    private final String mSubTitle;
    /** The cards shown: the cursor's cards that pass the duration filter. */
    private ArrayList<BookPOJO> books;
    private ArrayList<GenrePOJO> genre;
    private ListingCursor<BookPOJO> mBookCursor = new ListingCursor<>(b -> Url.canonical(b.getUrl()));
    private final ListingCursor<GenrePOJO> mGenreCursor = new ListingCursor<>(GenrePOJO::getUrl);
    private final CompositeDisposable mDisposables = new CompositeDisposable();
    private link.intertop.audiobooks.interface_pacatge.books.BooksModel mModelBook;
    private link.intertop.audiobooks.interface_pacatge.books.GenreModel mModelGenre;
    private final BooksDBModel mBooksDBModel;
    private final Context mContext;
    private final Provider mProvider;
    private ListingFilters.Duration mDuration = ListingFilters.Duration.ANY;
    private Era mEra = Era.ANY;
    /** The author, reader or series the listing is of: its books are not weighed against {@link #mEra}. */
    private String mListing = "";
    /** Whether each author judged so far is of {@link #mEra}. */
    private Map<GenrePOJO, Boolean> mOfEra = new IdentityHashMap<>();
    /** The local order of a genre list ({@link #genre} is the cursor's genres in this order). */
    private GenreSort mGenreSort = GenreSort.NONE;
    /** The genre picks {@link #genre} was last sorted with: a pick made since re-sorts it on return. */
    private Map<String, ?> mPicks = Collections.emptyMap();
    /** The genre list's toolbar search: only the genres whose names contain it are shown. */
    private String mGenreQuery = "";
    /** A genre list opened from Избранное → Жанры shows only the site genres that name this one; null shows all. */
    @Nullable
    private final Genre mGenreFilter;
    /** Cards shown and pages fetched since the user's last action, bounding the automatic hunt for matches. */
    private int mHuntBaseShown;
    private int mHuntPages;
    /**
     * The period the listing is ranked by, as the user chose it; baza-knig's URL holds it only as an absolute
     * date, rebuilt from today for every page-1 request ({@link #refreshPeriodDate}).
     */
    private ListingFilters.Period mPeriod;


    /** The listing URL; a period or a server-side duration chosen in the filter bar rewrites it in place. */
    private String mUrl;

    /** What the listener does not want to see, on this listing. */
    private HideRules mRules = HideRules.NONE;
    /** Why each card fetched so far is hidden, null when it is not: a card is judged once. */
    private final Map<BookPOJO, HideRules.Reason> mReasons = new IdentityHashMap<>();
    /** Hidden cards among those that pass the filters; they are in {@link #books} when revealed. */
    private int mHidden;
    private boolean mRevealed;
    /** The reasons under the hidden books in the list, by URL. */
    private Map<String, String> mHiddenNotes = Collections.emptyMap();

    /**
     * @param period the period kept with a rewritten URL ({@link BooksView#rememberUrl}), or null
     * @param genre  the genre a genre list is narrowed to, or null
     */
    public BooksPresenter(@NonNull String url, int modelId, @NonNull String subTitle,
            ListingFilters.Period period, @Nullable Genre genreFilter, @NonNull Context context) {
        mUrl = Url.canonical(url); // a link on a former or mobile host lists from the current one
        mModelId = modelId;
        mGenreFilter = genreFilter;
        mSubTitle = subTitle;
        mBooksDBModel = new BooksDBModel(context);
        mProvider = Provider.ofUrl(url);
        switch (mModelId) {
            case Consts.MODEL_BOOKS:
                books = new ArrayList<>();
                mRules = HiddenBooks.rules(context).forListing(listingName(context));
                mModelBook = new BooksModel();
                mDuration = ListingFilters.Duration.of(
                        getDefaultSharedPreferences(context).getString(PREF_DURATION, ""));
                // idempotent: a URL restored from the fragment arguments already carries the bound
                mUrl = ListingFilters.withDuration(mProvider, mUrl, mDuration);
                mListing = listingName(context);
                mEra = Era.of(getDefaultSharedPreferences(context).getString(PREF_BOOK_ERA, ""));
                // baza-knig's URL holds only the absolute date: the kept choice, else one read back from it
                mPeriod = period != null && ListingFilters.periods(mProvider, mUrl).contains(period)
                        ? period : ListingFilters.periodOf(mProvider, mUrl, today());
                break;
            case Consts.MODEL_GENRE:
                genre = new ArrayList<>();
                mModelGenre = new GenreModel();
                mGenreSort = GenreSort.of(getDefaultSharedPreferences(context).getString(PREF_GENRE_SORT, ""));
                break;
            case Consts.MODEL_AUTOR:
            case Consts.MODEL_ARTIST:
                mGenreSort = GenreSort.of(getDefaultSharedPreferences(context).getString(sortPref(), ""));
                if (mGenreSort == GenreSort.FAVORITE) {
                    mGenreSort = GenreSort.NONE;
                }
                genre = new ArrayList<>();
                AutorsModel autorsModel = new AutorsModel();
                if (mModelId == Consts.MODEL_ARTIST) {
                    autorsModel.setPerformerMode(true);
                } else {
                    mEra = Era.of(getDefaultSharedPreferences(context).getString(PREF_AUTHOR_ERA, ""));
                }
                mModelGenre = autorsModel;
                break;
        }
        mContext = context;

    }

    @Override
    public void onDestroy() {
        cancel();
        mBooksDBModel.closeDB();
    }

    /** Cancels the running load and resets the loading state with it, so no spinner or flag stays stuck. */
    private void cancel() {
        mDisposables.clear();
        mJudging = false;
        isLoading = false;
        isRefreshing = false;
        getViewState().showProgres(false);
        getViewState().showRefreshing(false);
    }

    @Override
    protected void onFirstViewAttach() {
        super.onFirstViewAttach();
        loadBoks();
        showFilterBar();
    }

    @Override
    public void attachView(BooksView view) {
        super.attachView(view);
        // a listing whose load was cancelled before anything arrived starts again
        if (!isLoading && !cursor().isEnd() && cursor().items().isEmpty()) {
            loadBoks();
        } else if (mGenreSort == GenreSort.FAVORITE && !cursor().items().isEmpty()
                && !GenrePicks.all(mContext).equals(mPicks)) {
            showGenres();
        }
        if (mModelId == Consts.MODEL_BOOKS) {
            followRules();
            HiddenBooks.refresh(mContext, this::followRules); // a book may have been listened to the end since
        }
    }

    private ListingCursor<?> cursor() {
        return mModelId == Consts.MODEL_BOOKS ? mBookCursor : mGenreCursor;
    }

    @Override
    public void loadBoks() {
        if (!cursor().isEnd() && !isLoading) {
            startHunt(shownCount());
            if (cursor().nextPage() == 1) {
                refreshPeriodDate();
            }
            getViewState().showProgres(true);
            getData(cursor().nextPage());
            showFilterBar();
        } else {
            getViewState().showRefreshing(false);
        }
    }

    /** Longer than a long toast (3.5 s): the error toasts of a scrolled failing listing never pile up. */
    private static final long SCROLL_RETRY_MS = 4000;
    /** {@link SystemClock#elapsedRealtime()} of the last failed page; 0 after a page arrived. */
    private long mFailedAt;

    /** The scroll asks for the next page; a page that just failed is not asked again on every frame. */
    public void loadOnScroll() {
        if (mFailedAt == 0 || SystemClock.elapsedRealtime() - mFailedAt >= SCROLL_RETRY_MS) {
            loadBoks();
        }
    }

    // ---------------------------------------------------------------- duration and period filters

    @NonNull
    public GenreSort getGenreSort() {
        return mGenreSort;
    }

    /** The setting that keeps the order of this list: genres, authors and performers each have their own. */
    @NonNull
    private String sortPref() {
        return mModelId == Consts.MODEL_AUTOR ? PREF_AUTHOR_SORT
                : mModelId == Consts.MODEL_ARTIST ? PREF_PERFORMER_SORT : PREF_GENRE_SORT;
    }

    /**
     * Re-sorts the loaded genres, authors or performers in place of a reload: the order is local, the pages stay as
     * fetched, and each page loaded later takes its place in it.
     */
    public void onGenreSortSelected(@NonNull GenreSort sort) {
        mGenreSort = sort;
        getDefaultSharedPreferences(mContext).edit().putString(sortPref(), sort.name()).apply();
        showGenres();
        getViewState().setPosition(0);
    }

    @NonNull
    public String getGenreQuery() {
        return mGenreQuery;
    }

    public void onGenreQuery(@NonNull String query) {
        String normalized = query.trim().toLowerCase(Locale.ROOT).replace('ё', 'е');
        if (normalized.equals(mGenreQuery)) {
            return;
        }
        mGenreQuery = normalized;
        showGenres();
        getViewState().setPosition(0);
    }

    /** The loaded genres in the chosen order, narrowed to the favourite genre and the search. */
    private void showGenres() {
        mPicks = GenrePicks.all(mContext);
        List<GenrePOJO> shown = GenrePicks.narrowed(mGenreCursor.items(), mGenreFilter);
        if (!mGenreQuery.isEmpty()) { // narrowed before it is sorted: a built-in list holds tens of thousands
            ArrayList<GenrePOJO> matching = new ArrayList<>();
            for (GenrePOJO item : shown) {
                String name = item.getName();
                if (name != null && name.toLowerCase(Locale.ROOT).replace('ё', 'е').contains(mGenreQuery)) {
                    matching.add(item);
                }
            }
            shown = matching;
        }
        if (!mEra.isAny()) {
            List<GenrePOJO> unjudged = new ArrayList<>();
            for (GenrePOJO item : mGenreCursor.items()) {
                if (!mOfEra.containsKey(item)) {
                    unjudged.add(item);
                }
            }
            if (unjudged.size() > JUDGED_AT_ONCE) {
                judge(unjudged); // a built-in list: shown when all of them are
                return;
            }
            mOfEra.putAll(ofEra(unjudged, mEra));
            ArrayList<GenrePOJO> matching = new ArrayList<>();
            for (GenrePOJO item : shown) {
                if (Boolean.TRUE.equals(mOfEra.get(item))) {
                    matching.add(item);
                }
            }
            shown = matching;
        }
        genre = mGenreSort.sorted(shown, mPicks);
        getViewState().showDataGenres(genre);
        showFilterBar();
    }

    /** An author takes some microseconds to find; a page of a site's list has tens of them, a built-in list thousands. */
    private static final int JUDGED_AT_ONCE = 300;

    @NonNull
    private Map<GenrePOJO, Boolean> ofEra(@NonNull List<GenrePOJO> authors, @NonNull Era era) {
        Map<GenrePOJO, Boolean> out = new IdentityHashMap<>();
        if (!authors.isEmpty()) {
            AuthorFacts facts = AuthorFacts.get(mContext);
            for (GenrePOJO author : authors) {
                out.put(author, era.of(facts, author.getName(), null).answer == Era.Answer.YES);
            }
        }
        return out;
    }

    /** Authors are being judged in the background: the list is not empty, it is on its way. */
    private boolean mJudging;

    private void judge(@NonNull List<GenrePOJO> authors) {
        Era era = mEra;
        mJudging = true;
        getViewState().showProgres(true);
        mDisposables.add(Single.fromCallable(() -> ofEra(authors, era))
                .subscribeOn(Schedulers.computation())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(judged -> {
                    if (era.equals(mEra)) { // else another choice is being judged
                        mJudging = false;
                        mOfEra.putAll(judged);
                        showGenres();
                        getViewState().showProgres(isLoading);
                    }
                }, e -> {
                    mJudging = false;
                    getViewState().showProgres(isLoading);
                }));
    }

    @Override
    public void onDurationChipClick() {
        getViewState().showDurationPicker(mDuration);
    }

    @Override
    public void onDurationSelected(@NonNull ListingFilters.Duration duration) {
        if (mModelId != Consts.MODEL_BOOKS || duration.equals(mDuration)) {
            return;
        }
        mDuration = duration;
        getDefaultSharedPreferences(mContext).edit().putString(PREF_DURATION, duration.key()).apply();
        String url = ListingFilters.withDuration(mProvider, mUrl, duration);
        if (!url.equals(mUrl)) {
            // the server bounds the duration itself: a different listing. Not kept in the fragment arguments:
            // the constructor re-applies the stored duration on a restore, and the arguments stay those of the
            // screen as opened, so re-opening it from the menu is not taken for another listing
            mUrl = url;
            reload();
            return;
        }
        // the cards are already here: re-filter them, then hunt for more when the filter hid most of them;
        // a new filter counts every card it shows, not only the ones fetched from now on
        showBooks();
        startHunt(0);
        huntOn();
        showFilterBar();
    }

    public void onEraClick() {
        getViewState().showEraPicker(mEra);
    }

    /** The years and the country chosen for this kind of lists: the cards are here already, only shown anew. */
    public void onEraSelected(@NonNull Era era) {
        if (era.equals(mEra) || mModelId != Consts.MODEL_BOOKS && mModelId != Consts.MODEL_AUTOR) {
            return;
        }
        mEra = era;
        getDefaultSharedPreferences(mContext).edit()
                .putString(mModelId == Consts.MODEL_BOOKS ? PREF_BOOK_ERA : PREF_AUTHOR_ERA, era.key()).apply();
        if (mModelId == Consts.MODEL_BOOKS) {
            showBooks();
        } else {
            mOfEra = new IdentityHashMap<>();
            showGenres();
        }
        getViewState().setPosition(0);
        startHunt(0);
        huntOn();
        showFilterBar();
    }

    /** Of the chosen years and country; a page of an author or of a series is shown whole, as it was opened for that. */
    private boolean isOfEra(@NonNull BookPOJO book) {
        return mEra.isAny() || !mListing.isEmpty() && (HideRules.isOneName(mListing, book.getAutor())
                || HideRules.series(mListing).equals(HideRules.series(book.getSeries())))
                || mEra.of(AuthorFacts.get(mContext), book.getAutor(), book.getName()).answer == Era.Answer.YES;
    }

    @Override
    public void onPeriodSelected(@NonNull ListingFilters.Period period) {
        if (!ListingFilters.periods(mProvider, mUrl).contains(period)) {
            return;
        }
        mPeriod = period;
        if (setUrl(ListingFilters.withPeriod(mProvider, mUrl, period, today()))) {
            reload();
        }
    }

    /** Rewrites the listing URL and has the fragment keep it and the period for a restore; false when unchanged. */
    private boolean setUrl(String url) {
        if (url.equals(mUrl)) {
            return false;
        }
        mUrl = url;
        getViewState().rememberUrl(url, mPeriod);
        return true;
    }

    /** The period the filter menu shows checked: baza-knig's stored choice, else what the URL carries. */
    private ListingFilters.Period period() {
        if (ListingFilters.periodsAreDates(mProvider) && mPeriod != null
                && !ListingFilters.periods(mProvider, mUrl).isEmpty()) {
            return mPeriod;
        }
        return ListingFilters.periodOf(mProvider, mUrl, today());
    }

    /** Before a page-1 request: baza-knig's date bound counted back from today, never mid-paging. */
    private void refreshPeriodDate() {
        if (ListingFilters.periodsAreDates(mProvider) && mPeriod != null) {
            setUrl(ListingFilters.withPeriod(mProvider, mUrl, mPeriod, today()));
        }
    }

    @Override
    public void onFilterMore() {
        loadBoks();
    }

    /** Starts the listing over from page 1 of the (rewritten) URL with an empty list. */
    private void reload() {
        cancel();
        mBookCursor = new ListingCursor<>(b -> Url.canonical(b.getUrl()));
        mReasons.clear();
        showBooks();
        getViewState().setPosition(0);
        loadBoks();
        showFilterBar();
    }

    /** The stored duration filter where the cards carry a duration; ANY on a listing whose cards carry none. */
    private ListingFilters.Duration effectiveDuration() {
        return ListingFilters.listsDuration(mProvider, mUrl) ? mDuration : ListingFilters.Duration.ANY;
    }

    /**
     * The cards that pass the duration filter and, on a ranking narrowed to a genre, are of that genre; without the
     * books the listener does not want to see, unless revealed.
     */
    private ArrayList<BookPOJO> filtered(ArrayList<BookPOJO> items) {
        ArrayList<BookPOJO> matching = new ArrayList<>();
        for (BookPOJO book : ListingFilters.filter(items, effectiveDuration(),
                ListingFilters.cardGenre(mProvider, mUrl))) {
            if (!PlayableCheck.isGone(mContext, book.getUrl())) { // answered after its page was shown, or opened since
                matching.add(book);
            }
        }
        if (!mEra.isAny()) {
            ArrayList<BookPOJO> ofEra = new ArrayList<>();
            for (BookPOJO book : matching) {
                if (isOfEra(book)) {
                    ofEra.add(book);
                }
            }
            matching = ofEra;
        }
        mHidden = 0;
        mHiddenNotes = Collections.emptyMap();
        if (mRules.isEmpty()) {
            return matching;
        }
        ArrayList<BookPOJO> shown = new ArrayList<>();
        Map<String, String> notes = new HashMap<>();
        for (BookPOJO book : matching) {
            HideRules.Reason reason = hiddenReason(book);
            if (reason != null) {
                mHidden++;
                notes.put(book.getUrl(), HideBook.reason(mContext, reason));
            }
            if (reason == null || mRevealed) {
                shown.add(book);
            }
        }
        if (mRevealed) {
            mHiddenNotes = notes;
        }
        return shown;
    }

    @Nullable
    private HideRules.Reason hiddenReason(@NonNull BookPOJO book) {
        if (!mReasons.containsKey(book)) {
            mReasons.put(book, mRules.reason(book));
        }
        return mReasons.get(book);
    }

    /** Filters the fetched cards anew and shows them. */
    private void showBooks() {
        books = filtered(mBookCursor.items());
        getViewState().showHiddenReasons(mHiddenNotes);
        getViewState().showDataBooks(books);
    }

    /** The lists of «Не показывать» or the favourites may have changed: the list follows without a request. */
    private void followRules() {
        mRules = HiddenBooks.rules(mContext).forListing(listingName(mContext));
        mReasons.clear();
        ArrayList<BookPOJO> before = books;
        Map<String, String> notesBefore = mHiddenNotes;
        int hiddenBefore = mHidden;
        if (mRevealed && mRules.isEmpty()) {
            mRevealed = false;
        }
        books = filtered(mBookCursor.items());
        if (!sameCards(before, books) || !notesBefore.equals(mHiddenNotes)) {
            getViewState().showHiddenReasons(mHiddenNotes);
            getViewState().showDataBooks(books);
        }
        if (hiddenBefore != mHidden) {
            startHunt(0);
            huntOn();
            showFilterBar();
        }
    }

    private static boolean sameCards(@NonNull List<BookPOJO> a, @NonNull List<BookPOJO> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (a.get(i) != b.get(i)) {
                return false;
            }
        }
        return true;
    }

    /** «Показать» / «Скрыть снова»: the hidden books join the list in their places, each with its reason. */
    public void onHiddenToggle() {
        mRevealed = !mRevealed;
        showBooks();
        startHunt(0);
        huntOn();
        showFilterBar();
    }

    private void onHiddenChanged(@NonNull String text, @NonNull Runnable undo) {
        followRules();
        getViewState().showUndoable(text, () -> {
            undo.run();
            followRules();
        });
    }

    /**
     * The list ends on screen, so no scroll asks for more: the next page, unless a duration or genre filter is on —
     * its hunt fetches within its own budget and the filter strip offers the rest.
     */
    public void loadToFill() {
        if (filtering() || isLoading || cursor().isEnd()) {
            return;
        }
        int count = cursor().items().size();
        // a site that keeps sending pages without a card: a few, then scrolling or a refresh decides
        mFillsWithoutCards = count == mFillCount ? mFillsWithoutCards + 1 : 0;
        mFillCount = count;
        if (mFillsWithoutCards <= MAX_FILLS_WITHOUT_CARDS) {
            loadBoks();
        }
    }

    private static final int MAX_FILLS_WITHOUT_CARDS = 3;
    /** The list size the last {@link #loadToFill} saw, and how many fills in a row found it unchanged. */
    private int mFillCount = -1;
    private int mFillsWithoutCards;

    /** Something keeps fetched cards out of the list: a duration, a genre, or what the listener does not want to see. */
    private boolean filtering() {
        return !mEra.isAny() || !effectiveDuration().isAny() || ListingFilters.cardGenre(mProvider, mUrl) != null
                || mHidden > 0 && !mRevealed;
    }

    /** Starts a hunt that counts the matches beyond {@code baseShown} cards. */
    private void startHunt(int baseShown) {
        mHuntBaseShown = baseShown;
        mHuntPages = 0;
    }

    /** After a page of a filtered book listing: fetches the next one while the hunt budget allows. */
    private void huntOn() {
        int shown = shownCount();
        if (mModelId != Consts.MODEL_BOOKS && mModelId != Consts.MODEL_AUTOR || isLoading || !filtering()
                || cursor().isEnd() || !ListingFilters.keepHunting(shown - mHuntBaseShown, shown, mHuntPages)) {
            return;
        }
        getViewState().showProgres(true);
        getData(cursor().nextPage());
    }

    private int shownCount() {
        return mModelId == Consts.MODEL_BOOKS ? books == null ? 0 : books.size() : genre == null ? 0 : genre.size();
    }

    private void showFilterBar() {
        getViewState().showFilterBar(ListingFilters.bar(mModelId == Consts.MODEL_BOOKS, mProvider, mUrl, mDuration,
                mModelId == Consts.MODEL_BOOKS ? period() : null,
                mModelId == Consts.MODEL_BOOKS || mModelId == Consts.MODEL_AUTOR ? mEra : null, shownCount(),
                cursor().items().size(), cursor().isEnd(), isLoading, mHidden, mRevealed));
    }

    private static Calendar today() {
        return Calendar.getInstance();
    }

    /** The listing URL of {@code page} in the provider's own scheme; genre and built-in people lists have one page. */
    private String pageUrl(int page) {
        if (mModelId == Consts.MODEL_GENRE || PeopleIndex.isBuiltIn(mUrl)) {
            return mUrl;
        }
        // an unknown host lists nothing
        return mProvider == null ? mUrl : mProvider.parser.pageUrl(mUrl, page);
    }

    @Override
    public void onBookItemLongClick(View view, int position, LayoutInflater layoutInflater) {

        @SuppressLint("InflateParams") View layout = layoutInflater.inflate(
                R.layout.bootom_sheet_books_menu, null);
        final BottomSheetDialog dialog = new BottomSheetDialog(view.getContext());
        dialog.setContentView(layout);

        TextView open = layout.findViewById(R.id.open);
        TextView add = layout.findViewById(R.id.addFavorite);
        TextView remove = layout.findViewById(R.id.removeFavorite);
        TextView genre = layout.findViewById(R.id.genre);
        TextView author = layout.findViewById(R.id.author);
        TextView artist = layout.findViewById(R.id.artist);
        TextView series = layout.findViewById(R.id.series);

        Drawable mask = ParentalControl.coverMask(view.getContext(), books.get(position));
        if (mask != null) {
            ImageView imageView = layout.findViewById(R.id.imageView);
            imageView.setImageDrawable(mask);
        } else if (DefaultCover.replaces(CustomCover.of(books.get(position)))) {
            ImageView imageView = layout.findViewById(R.id.imageView);
            imageView.setImageDrawable(DefaultCover.drawable(imageView.getContext(), books.get(position).getUrl()));
        } else if (CustomCover.of(books.get(position)) != null) {
            ImageView imageView = layout.findViewById(R.id.imageView);
            Picasso.get()
                    .load(CustomCover.of(books.get(position)))
                    .error(android.R.drawable.ic_menu_gallery)
                    .placeholder(android.R.drawable.ic_menu_gallery)
                    .into(imageView);
        }

        TextView title = layout.findViewById(R.id.title);
        title.setText(books.get(position).getName());

        TextView authorName = layout.findViewById(R.id.authorName);
        if (books.get(position).getAutor() != null) {
            authorName.setText(link.intertop.audiobooks.policy.PersonNames.show(books.get(position).getAutor()));
            authorName.setVisibility(View.VISIBLE);
        } else {
            authorName.setVisibility(View.GONE);
        }

        if (books.get(position).getSeries() == null || books.get(position).getUrlSeries() == null) {
            series.setVisibility(View.GONE);
        } else {
            series.setVisibility(View.VISIBLE);
        }

        if (mBooksDBModel.inFavorite(books.get(position))) {
            add.setVisibility(View.GONE);
            remove.setVisibility(View.VISIBLE);
        } else {
            add.setVisibility(View.VISIBLE);
            remove.setVisibility(View.GONE);
        }

        open.setOnClickListener(view1 -> {
            dialog.dismiss();
            open(books.get(position));
        });

        add.setOnClickListener(view1 -> {
            dialog.dismiss();
            BookPOJO book = books.get(position);
            Schedulers.io().scheduleDirect(() -> mBooksDBModel.addFavorite(book)); // off the main thread
        });

        remove.setOnClickListener(view1 -> {
            dialog.dismiss();
            BookPOJO book = books.get(position);
            Schedulers.io().scheduleDirect(() -> mBooksDBModel.removeFavorite(book)); // off the main thread
        });

        if (books.get(position).getUrlGenre() != null) {
            genre.setVisibility(View.VISIBLE);
            genre.setOnClickListener(view1 -> {
                dialog.dismiss();
                GenrePicks.record(mContext, books.get(position).getGenre());
                getViewState().showFragment(BooksFragment.newInstance(
                        books.get(position).getUrlGenre(),
                        R.string.menu_audiobooks,
                        books.get(position).getGenre(), Consts.MODEL_BOOKS),
                        "genreBooks");
            });
        } else {
            genre.setVisibility(View.GONE);
        }

        if (books.get(position).getUrlAutor() != null) {
            author.setVisibility(View.VISIBLE);
            author.setOnClickListener(view1 -> {
                dialog.dismiss();
                if (!books.get(position).getUrlAutor().isEmpty()) {
                    getViewState().showFragment(BooksFragment.newInstance(
                            books.get(position).getUrlAutor(),
                            R.string.menu_audiobooks,
                            books.get(position).getAutor(), Consts.MODEL_BOOKS),
                            "autorBooks");
                }
            });
        } else {
            author.setVisibility(View.GONE);
        }

        if (books.get(position).getUrlArtist() != null) {
            artist.setVisibility(View.VISIBLE);
            artist.setOnClickListener(view1 -> {
                dialog.dismiss();
                getViewState().showFragment(BooksFragment.newInstance(
                        books.get(position).getUrlArtist(),
                        R.string.menu_audiobooks,
                        books.get(position).getArtist(), Consts.MODEL_BOOKS),
                        "artistBooks");
            });
        } else {
            artist.setVisibility(View.GONE);
        }

        series.setOnClickListener(view12 -> {
            dialog.dismiss();
            getViewState().showFragment(BooksFragment.newInstance(
                    books.get(position).getUrlSeries(),
                    R.string.menu_audiobooks,
                    books.get(position).getSeries(), Consts.MODEL_BOOKS),
                    "seriesBooks");
        });
        BookSheetPeople.bind(layout, books.get(position));
        BookSheetDownload.bind(layout, books.get(position), dialog);
        link.intertop.audiobooks.dialogs.ShelfDialog.bindRow(layout, books.get(position), dialog, null);
        link.intertop.audiobooks.dialogs.BookNoteDialogFragment.bindRow(layout, books.get(position).getUrl(), dialog);
        HideBook.bindRow(layout, books.get(position), hiddenReason(books.get(position)), dialog, this::onHiddenChanged);
        dialog.show();
    }

    /** The author, series or genre the listing is of: its title without the label of a sort; "" for a catalog. */
    @NonNull
    private String listingName(@NonNull Context context) {
        String name = mSubTitle == null ? "" : mSubTitle;
        for (Sort label : Sort.values()) {
            String text = context.getString(label.label);
            if (name.equals(text)) {
                name = "";
            } else {
                name = name.replace(" " + text, "");
            }
        }
        return name.trim();
    }

    @SuppressLint("ApplySharedPref")
    @Override
    public void onOptionItemSelected(int itemId) {
        // the label of the sort the listing was opened with is replaced, not appended to
        String subTitle = listingName(mContext);
        Sort sort = Sort.ofMenuId(itemId);

        Provider source = BooksFragment.sourceOf(itemId);
        if (source != null) {
            SharedPreferences pref = getDefaultSharedPreferences(Objects.requireNonNull(mContext));
            SharedPreferences.Editor editor = pref.edit();
            editor.putString("sorce_books", source.prefValue);
            editor.apply();
            // Обновляем статическое поле сразу — процесс не перезапускается
            Consts.setSOURCE(source.prefValue);
            getViewState().recreate();
        }

        String url = sort == null ? null : ListingFilters.sorted(mProvider, sort, mUrl);
        if (url == null && itemId != R.id.app_bar_search) {
            // a source switch, a submenu parent or an item this site has no listing for
            return;
        }
        if (itemId == R.id.app_bar_search) {
            boolean noPerformerSearch = mModelId == Consts.MODEL_ARTIST && mProvider != null
                    && SearchUrls.url(mProvider, SearchUrls.Category.PERFORMERS, "q", 1) == null;
            if (mModelId == Consts.MODEL_GENRE || noPerformerSearch) {
                // no site searches its genres, some none of their performers: there the search is the book search
                getViewState().showSearchActivity(Consts.MODEL_BOOKS);
            } else {
                getViewState().showSearchActivity(mModelId);
            }
        } else if (sort != null) {
            String nextSubTitle = subTitle.isEmpty() ? getStringById(sort.label)
                    : subTitle + " " + getStringById(sort.label);
            getViewState().showFragment(BooksFragment.newInstance(url, R.string.menu_audiobooks,
                    nextSubTitle, Consts.MODEL_BOOKS), sort.tag);
        }
    }


    @Override
    public void onGenreItemClick(View view, int position) {
        String tag;
        switch (mModelId) {
            case Consts.MODEL_GENRE:
                tag = "genreBooks";
                break;
            case Consts.MODEL_AUTOR:
                tag = "autorBooks";
                break;
            case Consts.MODEL_ARTIST:
                tag = "artistBooks";
                break;
            default:
                return;
        }

        if (genre != null && genre.size() - 1 >= position) {
            if (mModelId == Consts.MODEL_GENRE) {
                GenrePicks.record(mContext, genre.get(position).getName());
            }
            String url = genre.get(position).getUrl();
            getViewState().showFragment(BooksFragment.newInstance(
                    url,
                    R.string.menu_audiobooks,
                    genre.get(position).getName(), Consts.MODEL_BOOKS), tag);
        }
    }

    @Override
    public void onBookItemClick(View view, int position) {
        open(books.get(position));
    }

    /** A book opens its page; a card that is a list of books (a site's collection) opens as a listing. */
    private void open(BookPOJO book) {
        Provider provider = Provider.ofUrl(book.getUrl());
        if (provider != null && provider.parser.opensAsListing(book.getUrl())) {
            getViewState().showFragment(BooksFragment.newInstance(book.getUrl(), R.string.menu_audiobooks,
                    book.getName(), Consts.MODEL_BOOKS), "collectionBooks");
        } else {
            getViewState().showBooksActivity(book);
        }
    }

    @Override
    public void onRefresh() {
        if (!isLoading) {
            isRefreshing = true;
            startHunt(0); // page 1 replaces the list
            refreshPeriodDate();
            getViewState().showRefreshing(true);
            getData(1); // the cursor moves only when page 1 arrives
        } else {
            getViewState().showRefreshing(false);
        }
    }


    private void getData(int page) {
        if (isLoading) {
            return;
        }
        isLoading = true;
        int request = ++mRequest;
        mRequestDirect = mProvider != null && AppProxy.isDirect(mProvider);
        String url = pageUrl(page);
        if (mModelId == Consts.MODEL_BOOKS) {
            mDisposables.add(mModelBook.getBooks(url, page)
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(result -> {
                                ListingCursor<BookPOJO> cursor = mBookCursor;
                                onPage(request, page, result, cursor, () -> {
                                    if (page <= 1) {
                                        mHuntBaseShown = 0; // page 1 replaced the list the hunt counted from
                                    }
                                    if (page <= 1) {
                                        mReasons.clear();
                                    }
                                    showBooks();
                                });
                                if (!result.isFailure()) {
                                    mHuntPages++;
                                    huntOn();
                                }
                                showFilterBar();
                            },
                            e -> {
                                onPage(request, page, ProviderPage.<BookPOJO>failed(e), mBookCursor, null);
                                showFilterBar();
                            }));
        } else {
            mDisposables.add(mModelGenre.getBooks(url, page)
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(result -> {
                                onPage(request, page, result, mGenreCursor, () -> {
                                    if (page <= 1) {
                                        mHuntBaseShown = 0;
                                    }
                                    showGenres();
                                });
                                if (!result.isFailure()) {
                                    mHuntPages++;
                                    huntOn();
                                }
                                showFilterBar();
                            },
                            e -> {
                                onPage(request, page, ProviderPage.<GenrePOJO>failed(e), mGenreCursor, null);
                                showFilterBar();
                            }));
        }
    }

    /**
     * Applies one page: a failure (of a refresh too) keeps cursor and list and re-asks the same page next
     * time; a success moves the cursor, page 1 replacing the list and its dedupe set ({@link ListingCursor}).
     */
    private <T> void onPage(int request, int page, ProviderPage<T> result, ListingCursor<T> cursor, Runnable show) {
        try {
            RouteAttempt tried = takeRetry(request);
            // the site lets a browser in: the user passes its check there, the app then uses that session; a plain 403/503
            // (an outage, a refusal) is no check a browser could pass
            boolean check = result.isFailure() && result.challenge
                    && link.intertop.audiobooks.activity.ActivityCookies.passes(mProvider);
            getViewState().showFailed(result.isFailure(),
                    !check ? null : result.challengedUrl != null ? result.challengedUrl : mUrl,
                    check || !link.intertop.audiobooks.util.ReportSender.isOn(mContext) ? null
                            : link.intertop.audiobooks.util.ReportDraft.of(link.intertop.audiobooks.util.ReportDraft.LIST,
                                    result.error, mUrl));
            if (result.isFailure()) {
                mFailedAt = SystemClock.elapsedRealtime();
                if (tried != null) {
                    routeFailed(tried, result);
                } else if (mRoute != null && mRoute.deferred) {
                    return; // the accepted offer retries below, on the other route
                } else if (check) {
                    offerSiteCheck(result);
                } else if (!offerRoute(result)) {
                    showFailure(result);
                }
                return;
            }
            mFailedAt = 0;
            mRoute = null; // the site answers: an unanswered offer is moot
            if (tried != null) {
                getViewState().showToast(mContext.getString(
                        tried.wasDirect ? R.string.route_works_proxy : R.string.route_works_direct, mProvider.title));
            }
            cursor.apply(page, result);
            show.run();
            if (isRefreshing) {
                getViewState().setPosition(0);
            }
        } finally {
            isLoading = false;
            isRefreshing = false;
            getViewState().showProgres(mJudging);
            getViewState().showRefreshing(false);
            RouteAttempt deferred = mRoute;
            if (deferred != null && deferred.deferred && request == mRequest) {
                mRoute = null;
                if (result.isFailure()) {
                    switchAndRetry(deferred);
                }
            }
        }
    }

    /**
     * True for a section root (catalog, genres, authors, readers) of a site that is no longer active: opened from the
     * source menu before the site was switched off. A listing reached from a book of such a site is not a root.
     */
    public boolean isInactiveSourceRoot() {
        if (mProvider == null || Sources.isActive(mProvider)) {
            return false;
        }
        for (String root : new String[]{mProvider.index, mProvider.sections, mProvider.authors, mProvider.performers}) {
            if (root != null && Url.canonical(root).equals(mUrl)) {
                return true;
            }
        }
        return false;
    }

    private void showFailure(ProviderPage<?> result) {
        if (result.status == ProviderPage.Status.RATE_LIMITED) {
            getViewState().showToast(rateLimited(result));
        } else if (result.status == ProviderPage.Status.BLOCKED) {
            getViewState().showToast(CookesExeption.messageFor(mUrl));
        } else if (!nothingListed()) { // an empty list says it itself (showFailed)
            getViewState().showToast(R.string.error_load_data);
        }
    }

    /** A list with rows offers the check in a bar; an empty one says it itself (showFailed). */
    private void offerSiteCheck(ProviderPage<?> result) {
        if (!nothingListed()) {
            getViewState().showSiteCheckOffer(mProvider, result.challengedUrl);
        }
    }

    private boolean nothingListed() {
        return mModelId == Consts.MODEL_BOOKS ? books == null || books.isEmpty() : mGenreCursor.items().isEmpty();
    }

    /** "Retry" of a list that got nothing: the page that failed is asked for again. */
    public void onRetry() {
        if (cursor().isEnd()) {
            onRefresh(); // the refresh of a list that had ended failed
        } else {
            loadBoks();
        }
    }

    /** "Akniga просит не спешить: … через 30 с" (429): a wait, not a fault of the site or of its route. */
    private String rateLimited(ProviderPage<?> result) {
        String site = mProvider != null ? mProvider.title : Url.hostOf(mUrl);
        return result.retryAfterSeconds > 0
                ? mContext.getString(R.string.site_rate_limited_after, site, result.retryAfterSeconds)
                : mContext.getString(R.string.site_rate_limited_site, site);
    }

    // ---------------------------------------------------------------- route offer

    /**
     * A route offer for the listing's site: whether the failed page was a refresh, the site's route then, and the
     * retry's request once accepted (0 while the offer is unanswered).
     */
    private static final class RouteAttempt {
        final boolean refresh;
        final boolean wasDirect;
        int request;
        /** Accepted while another page was loading: that page decides (an answer drops the offer). */
        boolean deferred;

        RouteAttempt(boolean refresh, boolean wasDirect) {
            this.refresh = refresh;
            this.wasDirect = wasDirect;
        }
    }

    /** Numbers the page requests, so a retry's result is told apart from a newer request's. */
    private int mRequest;
    /** The route of the site when the latest request went out: a failure is offered the other route only. */
    private boolean mRequestDirect;
    private RouteAttempt mRoute;

    /** The accepted attempt whose retry this result answers; a newer request replaced any other, kept as it is. */
    private RouteAttempt takeRetry(int request) {
        RouteAttempt retry = mRoute;
        if (retry == null || retry.request == 0) {
            return null;
        }
        mRoute = null;
        return retry.request == request ? retry : null;
    }

    /**
     * A site that fails while the device is online: offers its other route once, in place of the error toast. A
     * blocked site with the proxy off keeps the cookie hint: a challenge, not a route, is the likelier cause. A rate
     * limit (429) is never a route's fault: the site asks to wait, and going round it would only ask more.
     */
    private boolean offerRoute(ProviderPage<?> result) {
        if (mProvider == null || !Consts.isNetworkAvailable(mContext)
                || result.status == ProviderPage.Status.RATE_LIMITED) {
            return false;
        }
        boolean wasDirect = AppProxy.isDirect(mProvider);
        if (wasDirect != mRequestDirect) {
            return false; // the route changed while the page was loading: the failure says nothing of the new one
        }
        RouteOffer.Kind kind = RouteOffer.of(AppProxy.MODE_OFF.equals(AppProxy.mode()), wasDirect,
                AppProxy.proxyUsable());
        if (kind == RouteOffer.Kind.NONE || kind == RouteOffer.Kind.ENABLE_PROXY
                && result.status == ProviderPage.Status.BLOCKED || !RouteOffer.claim(mProvider)) {
            return false;
        }
        if (kind == RouteOffer.Kind.ENABLE_PROXY) {
            getViewState().showRouteOffer(R.string.route_offer_enable, mProvider.title,
                    R.string.route_offer_enable_action, true);
        } else {
            boolean toProxy = kind == RouteOffer.Kind.TO_PROXY;
            mRoute = new RouteAttempt(isRefreshing, wasDirect);
            getViewState().showRouteOffer(toProxy ? R.string.route_offer_proxy : R.string.route_offer_direct,
                    mProvider.title, toProxy ? R.string.route_offer_proxy_action : R.string.route_offer_direct_action,
                    false);
        }
        return true;
    }

    /** Moves the site to its other route and asks the failed page again the way it was asked: one try only. */
    public void onRouteOfferAccepted() {
        RouteAttempt offer = mRoute;
        if (offer == null || offer.request != 0 || mProvider == null) {
            return;
        }
        if (isLoading) {
            offer.deferred = true; // the page on its way decides (onPage)
            return;
        }
        mRoute = null;
        switchAndRetry(offer);
    }

    /** The site's other route, and the failed page asked again on it: the offer's one try. */
    private void switchAndRetry(RouteAttempt offer) {
        AppProxy.setDirect(getDefaultSharedPreferences(mContext), mProvider, !offer.wasDirect);
        int before = mRequest;
        if (offer.refresh) {
            onRefresh();
        } else {
            loadBoks();
        }
        if (mRequest != before) {
            offer.request = mRequest;
            mRoute = offer;
        }
    }

    /** A declined offer is not made again for the site in this process ({@link RouteOffer#claim}). */
    public void onRouteOfferDismissed() {
        if (mRoute != null && mRoute.request == 0 && !mRoute.deferred) {
            mRoute = null;
        }
    }

    /** Neither route answers: back to the user's route, unless the user changed it meanwhile. */
    private void routeFailed(RouteAttempt tried, ProviderPage<?> result) {
        if (AppProxy.isDirect(mProvider) != tried.wasDirect) {
            AppProxy.setDirect(getDefaultSharedPreferences(mContext), mProvider, tried.wasDirect);
        }
        if (result.status == ProviderPage.Status.RATE_LIMITED) {
            getViewState().showToast(rateLimited(result));
        } else if (result.challenge && link.intertop.audiobooks.activity.ActivityCookies.passes(mProvider)) {
            offerSiteCheck(result);
        } else if (result.status == ProviderPage.Status.BLOCKED) {
            getViewState().showToast(CookesExeption.messageFor(mUrl)); // the cookie hint is what can help
        } else {
            getViewState().showToast(mContext.getString(R.string.route_none, mProvider.title));
        }
    }

    private String getStringById(int id) {
        return mContext.getString(id);
    }

    @Override
    public void onActivityResult(@NonNull Intent intent) {
        String url = intent.getStringExtra("url");
        String name = intent.getStringExtra("name");
        int modelId = intent.getIntExtra("modelId", 0);
        String tag = intent.getStringExtra("tag");

        if (url != null) {
            Fragment fragment = BooksFragment.newInstance(url,
                    R.string.menu_audiobooks, name, modelId);
            getViewState().showFragment(fragment, tag);
        }

    }
}
