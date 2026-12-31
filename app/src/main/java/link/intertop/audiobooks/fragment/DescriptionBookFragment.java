package link.intertop.audiobooks.fragment;

import static android.content.Context.CLIPBOARD_SERVICE;

import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.AttrRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.PopupMenu;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.arellomobile.mvp.MvpAppCompatFragment;
import com.arellomobile.mvp.presenter.InjectPresenter;
import com.arellomobile.mvp.presenter.ProvidePresenter;
import android.content.Context;
import link.intertop.audiobooks.AppThemes;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.MarginItemDecoration;
import link.intertop.audiobooks.FontScale;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.BookActivity;
import link.intertop.audiobooks.activity.BookFavorites;
import link.intertop.audiobooks.activity.ImageFullScreenActivity;
import link.intertop.audiobooks.activity.MainActivity;
import link.intertop.audiobooks.activity.SourceActivity;
import link.intertop.audiobooks.adapter.BooksOtherAdapter;
import link.intertop.audiobooks.adapter.ExpandableText;
import link.intertop.audiobooks.view.PageSlide;
import link.intertop.audiobooks.view.PlayBar;
import link.intertop.audiobooks.adapter.FavoriteText;
import link.intertop.audiobooks.interface_pacatge.book_content.Description;
import link.intertop.audiobooks.model.AiQuestions;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.activity.ClearSavedActivity;
import link.intertop.audiobooks.download.BookDownloader;
import link.intertop.audiobooks.download.DownloadIds;
import link.intertop.audiobooks.download.DownloadMonitor;
import link.intertop.audiobooks.download.DownloadStatus;
import link.intertop.audiobooks.download.DownloadStatusText;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.DescriptionPOJO;
import link.intertop.audiobooks.pojo.OtherArtistPOJO;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.policy.CustomCover;
import link.intertop.audiobooks.dialogs.BookNoteDialogFragment;
import link.intertop.audiobooks.model.BookNotes;
import link.intertop.audiobooks.model.Bookmarks;
import link.intertop.audiobooks.policy.DefaultCover;
import link.intertop.audiobooks.policy.EmbeddedCover;
import link.intertop.audiobooks.policy.HiddenBooks;
import link.intertop.audiobooks.presenter.BookDescriptionPresenter;
import link.intertop.audiobooks.search.GenrePicks;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.model.ListenedMarks;
import link.intertop.audiobooks.service.Checkpoint;
import link.intertop.audiobooks.service.MediaPlayerService;
import link.intertop.audiobooks.smb.SmbUri;
import link.intertop.audiobooks.util.DeletionPlanner;
import link.intertop.audiobooks.view.StarSpan;
import link.intertop.audiobooks.util.AskAi;
import link.intertop.audiobooks.util.BookHeader;
import link.intertop.audiobooks.util.BookProgress;
import link.intertop.audiobooks.util.RelatedRows;
import link.intertop.audiobooks.util.RemainingTime;
import link.intertop.audiobooks.util.SeriesPeek;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.gson.Gson;
import com.squareup.picasso.Picasso;
import java.util.ArrayList;
import java.util.List;

public class DescriptionBookFragment extends MvpAppCompatFragment
        implements Description, BookProgress.Listener, BookFavorites.Listener, DownloadMonitor.Listener {

    private static final String TAG = "DescriptionBookFragment";
    private static final String ARG_BOOK_POJO = "arg_book_pojo";
    private static final String KEY_ASK_AI = "ask_ai_open", KEY_AUTHOR = "author_open";
    private static final int MAX_LINES = 4;

    private TextView mTitle;
    private ImageView mImageView;
    /** The default cover is shown: the one read from the book's audio replaces it when it comes. */
    private boolean mDefaultCoverShown;
    /** The site's cover and title, as the description gave them. */
    @Nullable
    private String mSitePoster;
    @Nullable
    private String mSiteTitle;
    private final CustomCover.Listener mCustomCover = key -> {
        if (CustomCover.isOf(key, bookUrl())) {
            bindCover();
        }
    };
    /** The listener's note on the book; gone while there is none. */
    @Nullable
    private TextView mNote;
    private final BookNotes.Listener mNotes = key -> {
        if (BookNotes.isOf(key, bookUrl())) {
            bindNote();
        }
    };
    private final EmbeddedCover.Listener mEmbeddedCover = (key, cover) -> {
        if (mDefaultCoverShown && mImageView != null && EmbeddedCover.isOf(key, bookUrl())) {
            mImageView.setImageBitmap(cover);
        }
    };
    private TextView mGenre;
    private TextView mTime;
    private TextView mAuthor;
    private TextView mArtist;
    /** After the names, none on a TV: filled while the person (one of several) is a favourite. */
    @Nullable
    private ImageButton mAuthorStar;
    @Nullable
    private ImageButton mArtistStar;
    private ImageButton mSeriesStar;
    private TextView mSeries;
    /** The Автор (a TV's page only) and Чтец labels toggle that person as a favourite; the Серия one opens the series. */
    @Nullable
    private TextView mAuthorLabel;
    private TextView mArtistLabel;
    private TextView mSeriesLabel;
    /** Under the time of a started book: how much is behind, and a note beside it (the speed, or the chapter). */
    private View mTimeProgressRow;
    private ProgressBar mTimeProgress;
    /** On a TV's page only: elsewhere the note stands under the line. */
    @Nullable
    private TextView mTimeNote;

    /** Under the progress line of a started book: "прослушано 5 ч. 10 мин." and "осталось 50 мин. при 1,1×". */
    private View mTimeSplit;

    private TextView mTimePlayed;

    private TextView mTimeLeft;
    private LinearLayout mSeriesConteiner;
    /** The book's site beside the cover, which opens its card. */
    private TextView mSource;
    private TextView mDesc;
    private TextView mShowMore;
    /** Copies the description; beside "show less" only, absent on TV. */
    @Nullable
    private RecyclerView mRecommendedBooks;
    private TextView mRecommendedBooksTitle;
    private ScrollView mScrollView;
    private ProgressBar mProgressBar;
    /** What the site's listeners think of the book: on a TV's page only. */
    /** The card around the description, on a TV the line over it: gone without a text. */
    private View mDescLine;
    /** «Об авторе»; null on a TV. */
    @Nullable
    private AuthorBlock mAuthorBlock;
    @Nullable
    private View mOtherBookLine;
    @Nullable
    private MaterialButton mBtnListen;
    /** The text and icon the listen button shows: set again only when they change, since every set lays the page
     *  out anew and, on a TV, nudges its scroll each second while the book plays. */
    @Nullable
    private String mListenShown;
    @Nullable
    private MaterialButton mBtnFavorite;
    @Nullable
    private MaterialButton mBtnDownload;
    /** The play button with the download and the sharing at its ends; null on a TV. */
    @Nullable
    private PlayBar mPlayBar;
    private View mDownload;
    private TextView mDownloadText;
    private ProgressBar mDownloadBar;
    private MaterialButton mBtnBookmarks;
    @Nullable
    private AskAiList mAskAi;
    @Nullable
    private ShareList mShare;
    /** What the site said of the book: its reader and series, which the page's own book may lack. */
    @Nullable
    private DescriptionPOJO mSiteBook;
    private final BroadcastReceiver mPlaybackReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            bindListenButton();
        }
    };
    @InjectPresenter
    BookDescriptionPresenter mPresenter;
    private BooksOtherAdapter mAdapterBooksRecomended;
    /** The rows after the first one of the recommended books (a title and a list each), added by {@link #showOtherBooks}. */
    private final List<View> mRelatedExtra = new ArrayList<>();
    /** The last row of the recommended books: «вниз» on its last book goes to the player (TV). */
    private RecyclerView mLastRelatedRow;
    /** Whether the description is unfolded; survives re-binds of the same view. */
    private boolean descExpanded;
    /** The bound description, for unfolding it once there are no recommendations below. */
    @Nullable
    private String descText;
    private boolean mTv;
    /** Keeps the page at its top while the remote is on «Слушать» (keepPageTop). */
    private android.view.ViewTreeObserver.OnGlobalLayoutListener mTopGuard;
    private android.view.ViewTreeObserver.OnScrollChangedListener mTopGuardScroll;
    @Nullable
    private String mBookUrl;
    /** The header's parts: the author field (may be empty) and the title without it. */
    private String mHeaderAuthor = "";
    private String mHeaderTitle = "";
    private String mReaders = "";
    private String mSeriesName = "";
    /** The site's length of the book, shown until it is started. */
    @Nullable
    private String mSiteTime;
    /** Where the book was left, read once per resume; the playing book's position comes from BookProgress. */
    @Nullable
    private Checkpoint mCheckpoint;
    /** The time line shows the book played to its end, without a mark (the ⋮ menu offers no mark then). */
    private boolean mPlayedToEnd;

    /** This book marked listened or unmarked (the menu here, the player, a cloud sync): the time line follows. */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener mMarks = (prefs, url) -> {
        if (url != null && url.equals(mBookUrl)) {
            showTime();
        }
    };
    @Nullable
    private RemainingTime mRemaining;
    @Nullable
    private int[] mRemainingOf;
    /** What the time line shows now: it is set again only when this changes, about once a minute. */
    @Nullable
    private String mTimeShown;
    @Nullable
    private SeriesPeek mSeriesPeek;

    public static DescriptionBookFragment newInstance(@NonNull BookPOJO pojo) {
        Bundle args = new Bundle();
        args.putString(ARG_BOOK_POJO, new Gson().toJson(pojo));
        DescriptionBookFragment fragment = new DescriptionBookFragment();
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    private String getLocalCoverFallback() {
        try {
            Bundle args = getArguments();
            if (args != null && args.containsKey(ARG_BOOK_POJO)) {
                BookPOJO pojo = new Gson().fromJson(args.getString(ARG_BOOK_POJO), BookPOJO.class);
                if (pojo != null && getContext() != null) {
                    String cover = link.intertop.audiobooks.util.DownloadStorageHelper.findLocalCoverForBook(getContext(), pojo);
                    if (cover != null && !cover.isEmpty()) {
                        return cover;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** The book's page URL, which its list item's default cover is keyed by; {@code poster} when unknown. */
    private String coverKey(String poster) {
        String url = bookUrl();
        return url != null ? url : poster;
    }

    private void bindNote() {
        if (mNote == null) {
            return;
        }
        String note = BookNotes.of(bookUrl());
        if (note == null && mNote.isFocused() && mBtnFavorite != null) {
            mBtnFavorite.requestFocus(); // the remote would drop on the toolbar with the card gone
        }
        mNote.setText(note);
        mNote.setVisibility(note == null ? View.GONE : View.VISIBLE);
        android.graphics.drawable.Drawable icon = androidx.core.content.ContextCompat.getDrawable(requireContext(),
                R.drawable.ic_note);
        if (icon != null) {
            icon = icon.mutate();
            icon.setTint(PaletteBinder.accent(requireContext()));
            mNote.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
        }
    }

    @Nullable
    private String bookUrl() {
        try {
            Bundle args = getArguments();
            if (args != null && args.containsKey(ARG_BOOK_POJO)) {
                BookPOJO pojo = new Gson().fromJson(args.getString(ARG_BOOK_POJO), BookPOJO.class);
                if (pojo != null) {
                    return pojo.getUrl();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** The book's site under the duration, opening the site's card; a phone's page says where the listener's own files are. */
    private void bindSource() {
        Provider provider = Provider.ofUrl(bookUrl());
        boolean own = provider == null && !mTv;
        mSource.setVisibility(provider != null || own ? View.VISIBLE : View.GONE);
        if (provider != null) {
            mSource.setText(provider.title);
            mSource.setContentDescription(getString(R.string.sources_book_site, provider.title));
            mSource.setOnClickListener(view -> SourceActivity.start(requireContext(), provider));
        } else if (own) {
            mSource.setText(SmbUri.isBook(bookUrl()) ? R.string.book_page_network : R.string.book_page_own);
        }
    }

    /** The book screen's favourites (BookActivity's), which the labels, the header and the cover act on. */
    @Nullable
    private BookFavorites favorites() {
        return getActivity() instanceof BookActivity ? ((BookActivity) getActivity()).favorites() : null;
    }

    private void bindFavoriteControls() {
        if (mAuthorLabel != null) {
            mAuthorLabel.setOnClickListener(view -> togglePeople(FavoritePeople.AUTHOR, view));
        }
        mArtistLabel.setOnClickListener(view -> togglePeople(FavoritePeople.READER, view));
        mSeriesLabel.setOnClickListener(view -> {
            if (mTv) { // its star; the name opens the series
                togglePeople(FavoritePeople.SERIES, view);
            } else {
                openSeries();
            }
        });
        if (!mTv) {
            mTitle.setOnClickListener(view -> toggleBook());
            // a tap opens the person's books
            mAuthor.setOnLongClickListener(view -> togglePeople(FavoritePeople.AUTHOR, view));
            mArtist.setOnLongClickListener(view -> togglePeople(FavoritePeople.READER, view));
            mAuthorStar.setOnClickListener(view -> togglePeople(FavoritePeople.AUTHOR, view));
            mArtistStar.setOnClickListener(view -> togglePeople(FavoritePeople.READER, view));
            mSeriesStar.setOnClickListener(view -> togglePeople(FavoritePeople.SERIES, view));
        }
        // the favourites panel; a handled long press gives its haptic feedback itself
        mImageView.setOnLongClickListener(view -> {
            BookFavorites favorites = favorites();
            if (favorites == null) {
                return false;
            }
            favorites.showSheet(requireActivity());
            return true;
        });
        mTitle.setOnLongClickListener(view -> {
            copy("title", mHeaderAuthor.isEmpty() ? mHeaderTitle : mHeaderAuthor + " — " + mHeaderTitle);
            return true;
        });
        BookFavorites favorites = favorites();
        if (favorites != null) {
            favorites.addListener(this);
        }
    }

    /** The labels and the header in the colours of what is a favourite now. */
    private void bindFavorites() {
        if (mTitle == null) {
            return;
        }
        BookFavorites favorites = favorites();
        bindFavoriteButton(favorites != null && favorites.isBook());
        if (mTv && favorites != null) {
            bindLabel(mAuthorLabel, favorites, FavoritePeople.AUTHOR);
            bindLabel(mArtistLabel, favorites, FavoritePeople.READER);
            bindLabel(mSeriesLabel, favorites, FavoritePeople.SERIES); // a followed series
        }
        if (mHeaderTitle.isEmpty()) {
            return; // as before: no title, no header
        }
        boolean book = favorites != null && favorites.isBook();
        if (!mTv) {
            bindTitle(favorites == null ? null : book);
            bindStar(mAuthorStar, mHeaderAuthor, FavoritePeople.AUTHOR, favorites);
            bindStar(mArtistStar, mReaders, FavoritePeople.READER, favorites);
            bindStar(mSeriesStar, mSeriesName, FavoritePeople.SERIES, favorites);
            mAuthor.setText(FavoriteText.of(requireContext(), FavoritePeople.AUTHOR, mHeaderAuthor));
            mArtist.setText(FavoriteText.of(requireContext(), FavoritePeople.READER, mReaders));
            mArtistLabel.setText(FavoriteText.readsWord(mReaders));
            mSeries.setText(FavoriteText.of(requireContext(), FavoritePeople.SERIES, mSeriesName));
            return;
        }
        SpannableStringBuilder header = new SpannableStringBuilder();
        if (!mHeaderAuthor.isEmpty()) {
            appendPart(header, link.intertop.audiobooks.policy.PersonNames.show(mHeaderAuthor),
                    favorites != null && favorites.any(FavoritePeople.AUTHOR));
            header.append(" — ");
        }
        appendPart(header, mHeaderTitle, book);
        mTitle.setText(header);
    }

    /** The title with the book's own star, both pressed as one; {@code favorite} null: not known yet, no star. */
    private void bindTitle(@Nullable Boolean favorite) {
        boolean on = Boolean.TRUE.equals(favorite);
        Drawable star = favorite == null ? null : AppCompatResources.getDrawable(mTitle.getContext(),
                on ? R.drawable.ic_star_toggle_on : R.drawable.ic_star_toggle_off);
        mTitle.setText(star == null ? mHeaderTitle : StarSpan.after(mHeaderTitle, star));
        mTitle.setTextColor(headerColor(on));
        mTitle.setContentDescription(mHeaderTitle);
        ViewCompat.setStateDescription(mTitle, on ? getString(R.string.action_in_favorites) : null);
        ViewCompat.replaceAccessibilityAction(mTitle, AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                getString(on ? R.string.remove_favorite : R.string.add_to_favorite), null);
    }

    /** By the size of its name, as the title's star is: the book's is the largest, then the author's, the reader's. */
    private static void sizeStar(@NonNull ImageButton star, @NonNull TextView name) {
        int side = Math.max(0, Math.round((star.getLayoutParams().width
                - name.getTextSize() * StarSpan.BESIDE_NAME) / 2)); // the finger's room stays
        star.setPadding(side, 0, side, 0);
        star.setScaleType(ImageView.ScaleType.FIT_CENTER);
    }

    /** The star after {@code shown}, the names the page tells: none where it tells none, though the card knew them. */
    private void bindStar(ImageButton star, String shown, int kind, @Nullable BookFavorites favorites) {
        List<String> names = favorites == null || shown.isEmpty() ? java.util.Collections.emptyList()
                : favorites.people(kind);
        star.setVisibility(names.isEmpty() ? View.GONE : View.VISIBLE);
        if (names.isEmpty()) {
            return;
        }
        boolean on = favorites.any(kind);
        star.setActivated(on);
        String text = getString(on ? R.string.people_star_remove_name : R.string.people_star_add_name,
                kind == FavoritePeople.SERIES ? names.get(0)
                        : link.intertop.audiobooks.policy.PersonNames.show(android.text.TextUtils.join(", ", names)));
        star.setContentDescription(text);
        TooltipCompat.setTooltipText(star, text);
    }

    private int headerColor(boolean favorite) {
        return MaterialColors.getColor(mTitle, favorite ? R.attr.favoriteColor : R.attr.colorPrimaryText);
    }

    /** A favourite: the label in favoriteColor with a star for its icon, so it reads without colour too. */
    private void bindLabel(TextView label, BookFavorites favorites, int kind) {
        boolean on = favorites.any(kind);
        label.setTextColor(MaterialColors.getColor(label, on ? R.attr.favoriteColor : R.attr.subTextColor));
        label.setCompoundDrawablesRelativeWithIntrinsicBounds(
                on ? R.drawable.ic_favorite_label : R.drawable.ic_favorite_label_off, 0, 0, 0);
        label.setContentDescription(getString(on ? R.string.book_desc_label_on : R.string.book_desc_label_off,
                label.getText()));
    }

    /** A part of the TV's header, in favoriteColor while a favourite. */
    private void appendPart(SpannableStringBuilder header, String text, boolean favorite) {
        int start = header.length();
        header.append(text);
        header.setSpan(new ForegroundColorSpan(headerColor(favorite)), start, header.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** One person in the field is toggled at once; several are offered as a checkable list. */
    private boolean togglePeople(int kind, View anchor) {
        BookFavorites favorites = favorites();
        List<String> names = favorites == null ? java.util.Collections.emptyList() : favorites.people(kind);
        if (names.size() == 1) {
            toggle(favorites, kind, names.get(0));
        } else if (names.size() > 1) {
            PopupMenu popup = new PopupMenu(anchor.getContext(), anchor);
            for (int i = 0; i < names.size(); i++) {
                popup.getMenu().add(Menu.NONE, i, i, link.intertop.audiobooks.policy.PersonNames.show(names.get(i)))
                        .setCheckable(true)
                        .setChecked(favorites.has(kind, names.get(i)));
            }
            popup.setOnMenuItemClickListener(item -> {
                toggle(favorites, kind, names.get(item.getItemId()));
                return true;
            });
            popup.show();
        }
        return !names.isEmpty();
    }

    private void toggle(BookFavorites favorites, int kind, String name) {
        boolean on = favorites.toggle(kind, name);
        int text = kind == FavoritePeople.AUTHOR
                ? on ? R.string.book_desc_author_on : R.string.book_desc_author_off
                : kind == FavoritePeople.SERIES
                ? on ? R.string.series_follow_on : R.string.series_follow_off
                : on ? R.string.book_desc_reader_on : R.string.book_desc_reader_off;
        undoable(getString(text, kind == FavoritePeople.SERIES ? name : link.intertop.audiobooks.policy.PersonNames.show(name)),
                () -> favorites.undo(kind, name));
    }

    private void toggleBook() {
        BookFavorites favorites = favorites();
        if (favorites == null) {
            return;
        }
        boolean on = favorites.toggleBook();
        undoable(getString(on ? R.string.book_desc_book_on : R.string.book_desc_book_off), favorites::toggleBook);
    }

    /** Every toggle here can be taken back; the views follow BookFavorites' change events. */
    private void undoable(String text, Runnable undo) {
        if (getActivity() instanceof BookActivity) {
            ((BookActivity) getActivity()).showUndoable(text, undo); // over the player's strip, not under it
        }
    }

    private void openSeries() {
        BookActivity activity = (BookActivity) getActivity();
        if (activity != null) {
            activity.setTabPostion(getString(R.string.tab_text_3));
        }
    }

    /**
     * The time line: the book's length until it is started, then what is left at the current speed, with a progress
     * line; a listened book (played to its end or marked listened by hand), or the chapter when a chapter's length is
     * unknown. It follows the progress the screen already receives for the playing book and is computed once from its
     * checkpoint otherwise; views change only when the shown text does, about once a minute.
     */
    private void showTime() {
        if (mTime == null) {
            return;
        }
        String url = mBookUrl;
        int[] seconds = url == null ? null : BookProgress.seconds(url);
        if (seconds != null && seconds != mRemainingOf) { // evicted lengths: keep the last known ones
            mRemainingOf = seconds;
            mRemaining = new RemainingTime(seconds);
        }
        boolean live = url != null && url.equals(MediaPlayerService.currentBookUrl()) && BookProgress.chapter(url) >= 0;
        int chapter = live ? BookProgress.chapter(url) : mCheckpoint != null ? mCheckpoint.chapterIndex : -1;
        long position = live ? BookProgress.positionMs(url) : mCheckpoint != null ? mCheckpoint.positionMs : 0;
        float speed = link.intertop.audiobooks.policy.BookSound.speed(url);
        RemainingTime.Line line = mRemaining == null ? null : mRemaining.at(chapter, position, speed);
        long sum = mRemaining == null ? 0 : mRemaining.total();
        String total = mSiteTime != null && !mSiteTime.isEmpty() ? mSiteTime
                : sum > 0 ? RemainingTime.format(sum) : "";
        // a book marked by hand is listened whatever its place: the place stays for when the mark comes off
        boolean marked = url != null && ListenedMarks.isMarked(requireContext(), url);
        int state = marked ? RemainingTime.DONE : line == null ? RemainingTime.TOTAL : line.state;
        int permille = marked ? 1000 : line == null ? 0 : line.permille;
        boolean playedToEnd = !marked && line != null && line.state == RemainingTime.DONE;
        if (playedToEnd != mPlayedToEnd) {
            mPlayedToEnd = playedToEnd;
            requireActivity().invalidateOptionsMenu(); // the ⋮ item «Отметить как прослушанную» follows
        }
        if (!mTv) {
            showProgress(state, line, permille, total, speed);
            return;
        }
        String text = total;
        String note = null;
        String played = null;
        String left = null;
        switch (state) {
            case RemainingTime.LEFT:
                // the chapters' sum, not the site's length: the time behind and the length are of one scale
                text = RemainingTime.format(sum);
                played = line.played < 60 ? getString(R.string.book_desc_time_played_short)
                        : getString(R.string.book_desc_time_played, RemainingTime.format(line.played));
                left = Math.abs(speed - 1f) > 0.005f
                        ? getString(R.string.book_desc_time_left_speed, RemainingTime.format(line.left),
                                RemainingTime.speed(speed))
                        : getString(R.string.book_desc_time_left, RemainingTime.format(line.left));
                break;
            case RemainingTime.DONE:
                text = getString(R.string.listened_label);
                note = total.isEmpty() ? null : getString(R.string.book_desc_time_of, total);
                break;
            case RemainingTime.CHAPTER:
                note = getString(R.string.book_desc_time_chapter, line.chapter, line.chapters);
                if (total.isEmpty()) {
                    text = note;
                    note = null;
                }
                break;
            default:
                break;
        }
        String shown = state + text + '\n' + note + '\n' + played + '\n' + left;
        if (shown.equals(mTimeShown)) {
            return;
        }
        mTimeShown = shown;
        mTime.setText(text);
        mTime.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        mTime.setContentDescription(!text.isEmpty() && (state == RemainingTime.TOTAL || state == RemainingTime.LEFT)
                ? getString(R.string.book_desc_time_total, text) : null);
        mTime.setCompoundDrawablesRelativeWithIntrinsicBounds(
                state == RemainingTime.DONE ? R.drawable.ic_book_listened : R.drawable.ic_clock, 0, 0, 0);
        boolean progress = (line != null || marked) && state != RemainingTime.TOTAL && !text.isEmpty();
        mTimeProgressRow.setVisibility(progress ? View.VISIBLE : View.GONE);
        if (progress) {
            mTimeProgress.setProgress(permille);
        }
        mTimeNote.setText(note);
        mTimeNote.setVisibility(note == null ? View.GONE : View.VISIBLE);
        mTimeSplit.setVisibility(played == null ? View.GONE : View.VISIBLE);
        mTimePlayed.setText(played);
        mTimeLeft.setText(left);
    }

    /**
     * A phone's and a tablet's page: the length and the chapters stand beside the cover whatever is listened to; under
     * it a started or a listened book has a line of how far it is.
     */
    private void showProgress(int state, @Nullable RemainingTime.Line line, int permille, String total, float speed) {
        int[] seconds = mRemainingOf;
        int chapters = seconds == null ? 0 : seconds.length;
        String count = chapters < 2 ? "" : getResources().getQuantityString(R.plurals.download_chapters_count, chapters,
                chapters);
        String length = total.isEmpty() || count.isEmpty() ? total + count : total + " · " + count;
        String played = "";
        String left = "";
        if (state == RemainingTime.LEFT && line != null) {
            played = line.played < 60 ? getString(R.string.book_desc_time_played_short)
                    : getString(R.string.book_page_played, getString(R.string.book_desc_time_played,
                            RemainingTime.format(line.played)), permille / 10);
            left = Math.abs(speed - 1f) > 0.005f
                    ? getString(R.string.book_desc_time_left_speed, RemainingTime.format(line.left),
                            RemainingTime.speed(speed))
                    : getString(R.string.book_desc_time_left, RemainingTime.format(line.left));
        } else if (state == RemainingTime.DONE) {
            played = getString(R.string.player_book_done);
        } else if (state == RemainingTime.CHAPTER && line != null) {
            played = getString(R.string.book_desc_time_chapter, line.chapter, line.chapters);
        }
        String shown = permille + "/" + length + '\n' + played + '\n' + left;
        if (shown.equals(mTimeShown)) {
            return;
        }
        mTimeShown = shown;
        mTime.setText(length);
        mTime.setVisibility(length.isEmpty() ? View.GONE : View.VISIBLE);
        mTime.setContentDescription(total.isEmpty() ? null : getString(R.string.book_desc_time_total, length));
        mTimeProgressRow.setVisibility(played.isEmpty() ? View.GONE : View.VISIBLE);
        mTimeProgress.setProgress(permille);
        mTimePlayed.setText(capital(played));
        mTimeLeft.setText(capital(left));
    }

    @NonNull
    private static String capital(@NonNull String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {


        Context themeContext = new androidx.appcompat.view.ContextThemeWrapper(requireContext(),
                AppThemes.paletteStyle(requireContext()));
        LayoutInflater localInflater = inflater.cloneInContext(themeContext);
        View view = localInflater.inflate(R.layout.fragment_book_description, container, false);
        PaletteBinder.bindView(view, requireContext());

        mTitle = view.findViewById(R.id.title);
        mImageView = view.findViewById(R.id.imageView);
        EmbeddedCover.listen(mEmbeddedCover);
        CustomCover.listen(mCustomCover);
        BookNotes.listen(mNotes);
        mGenre = view.findViewById(R.id.genre);
        mTime = view.findViewById(R.id.time);
        mAuthor = view.findViewById(R.id.author);
        mArtist = view.findViewById(R.id.artist);
        mAuthorStar = view.findViewById(R.id.authorStar);
        mArtistStar = view.findViewById(R.id.artistStar);
        mSeriesStar = view.findViewById(R.id.seriesStar);
        for (TextView words : new TextView[] {mTitle, mAuthor, mArtist}) {
            if (words != null) {
                link.intertop.audiobooks.util.LongWords.hyphenate(words);
            }
        }
        mSeries = view.findViewById(R.id.series);
        mAuthorLabel = view.findViewById(R.id.authorLabel);
        mArtistLabel = view.findViewById(R.id.artistLabel);
        mSeriesLabel = view.findViewById(R.id.seriesLabel);
        mTv = link.intertop.audiobooks.util.Tv.is(requireContext());
        if (mTv) {
            FontScale.grow(mAuthorLabel, mArtistLabel, mSeriesLabel); // their fixed width keeps the values in a column
            int side = Math.round(6 * getResources().getDisplayMetrics().density);
            for (View label : new View[] {mAuthorLabel, mArtistLabel, mSeriesLabel}) {
                // room for the remote's ring before the star, which stays in line with the title
                ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) label.getLayoutParams();
                params.width += side;
                params.setMarginStart(-side);
                label.setLayoutParams(params);
                label.setPadding(side, label.getPaddingTop(), 0, label.getPaddingBottom());
                ((ViewGroup) label.getParent()).setClipChildren(false);
            }
            // that ring, and the genre's, are a little outside their column
            for (ViewParent p = mAuthorLabel.getParent(); p instanceof ViewGroup && p != view; p = p.getParent()) {
                if (((ViewGroup) p).getId() == R.id.scrollView) {
                    break;
                }
                ((ViewGroup) p).setClipChildren(false);
            }
            reachStar(mAuthorLabel, view.findViewById(R.id.author));
            reachStar(mArtistLabel, view.findViewById(R.id.artist));
            reachStar(mSeriesLabel, mSeries);
        } else {
            sizeStar(mAuthorStar, mAuthor);
            sizeStar(mArtistStar, mArtist);
            sizeStar(mSeriesStar, mSeries);
            mImageView.setClipToOutline(true);
        }
        mTimeProgressRow = view.findViewById(R.id.timeProgressRow);
        mTimeProgress = view.findViewById(R.id.timeProgress);
        mTimeNote = view.findViewById(R.id.timeNote);
        mTimeSplit = view.findViewById(R.id.timeSplit);
        mTimePlayed = view.findViewById(R.id.timePlayed);
        mTimeLeft = view.findViewById(R.id.timeLeft);
        mSeriesConteiner = view.findViewById(R.id.seriesConteiner);
        mSource = view.findViewById(R.id.bookSource);
        mDesc = view.findViewById(R.id.desc);
        mShowMore = view.findViewById(R.id.showMore);
        mRecommendedBooks = view.findViewById(R.id.recommendedBooks);
        mRecommendedBooksTitle = view.findViewById(R.id.recommendedBooksTitle);
        mScrollView = view.findViewById(R.id.scrollView);
        if (mTv) {
            // a TV: a safe margin at the screen's edge (some sets cut it off)
            float density = getResources().getDisplayMetrics().density;
            mScrollView.setClipToPadding(false);
            mScrollView.setPadding(mScrollView.getPaddingLeft(), mScrollView.getPaddingTop(),
                    Math.round(48 * density), mScrollView.getPaddingBottom());
        }
        mProgressBar = view.findViewById(R.id.progressBar);
        mDescLine = view.findViewById(R.id.descLine);
        ViewGroup authorBlock = view.findViewById(R.id.authorBlock);
        mAuthorBlock = authorBlock == null ? null : new AuthorBlock(authorBlock, mScrollView,
                savedInstanceState == null ? null : savedInstanceState.getIntegerArrayList(KEY_AUTHOR));
        mOtherBookLine = view.findViewById(R.id.otherBookLine);
        if (mOtherBookLine != null && !RelatedRows.shown(view.getContext())) {
            mOtherBookLine.setVisibility(View.GONE);
        }

        mBtnListen = view.findViewById(R.id.btnListenBook);
        mListenShown = null;
        if (mBtnListen != null) {
            mBtnListen.setOnClickListener(v -> {
                if (getActivity() instanceof BookActivity) {
                    ((BookActivity) getActivity()).playThisBook();
                }
            });
        }

        mPlayBar = view.findViewById(R.id.playBar);
        if (mPlayBar != null) { // none on a TV
            mShare = new ShareList(this, view);
        }

        mBtnFavorite = view.findViewById(R.id.btnFavoriteBook);
        if (mBtnFavorite != null) {
            mBtnFavorite.setOnClickListener(v -> toggleBook());
        }

        mAskAi = view.findViewById(R.id.askAi) == null ? null // none on a TV
                : new AskAiList(this, view, savedInstanceState != null && savedInstanceState.getBoolean(KEY_ASK_AI));
        if (mAskAi != null && mShare != null) {
            FoldList.oneAtATime(mAskAi, mShare);
        }

        mBtnBookmarks = view.findViewById(R.id.btnBookmarksBook);
        if (mBtnBookmarks != null) {
            mBtnBookmarks.setOnClickListener(v -> {
                if (getActivity() instanceof BookActivity) {
                    ((BookActivity) getActivity()).showBookmarks();
                }
            });
        }

        mNote = view.findViewById(R.id.bookNote);
        mNote.setOnClickListener(v -> BookNoteDialogFragment.open(getParentFragmentManager(), bookUrl()));
        bindNote();

        mDownload = view.findViewById(R.id.bookDownload);
        mDownloadText = view.findViewById(R.id.bookDownloadText);
        mDownloadBar = view.findViewById(R.id.bookDownloadBar);
        mDownload.setOnClickListener(v -> ClearSavedActivity.startActivity(requireActivity()));
        View ownMark = view.findViewById(R.id.ownFilesMark);
        if (ownMark != null) { // a TV tells it in words only
            ownMark.setVisibility(DeletionPlanner.isImportedBook(bookUrl()) ? View.VISIBLE : View.GONE);
            TooltipCompat.setTooltipText(ownMark, getString(R.string.book_page_own));
        }
        mBtnDownload = view.findViewById(R.id.btnDownloadBook);
        if (mBtnDownload != null) {
            BookPOJO book = book();
            if (!BookDownloader.canDownload(requireContext(), book)) {
                mBtnDownload.setVisibility(View.GONE); // a site's collection or an imported book: nothing to download
            } else {
                mBtnDownload.setOnClickListener(v -> downloadBook(book));
            }
        }

        mAdapterBooksRecomended = new BooksOtherAdapter();
        mRecommendedBooks.setAdapter(mAdapterBooksRecomended);
        // On a touch screen the list never takes the focus: shown after the description, it was handed the focus and
        // the page scrolled down to it, the title going under the tabs. RecyclerView sets this in its constructor.
        mRecommendedBooks.setFocusableInTouchMode(false);
        mRecommendedBooks.setLayoutManager(
                new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        int margin = (int) requireContext().getResources().getDimension(R.dimen.books_other_margin);
        mRecommendedBooks.addItemDecoration(new MarginItemDecoration(margin));
        mLastRelatedRow = mRecommendedBooks;
        mBookUrl = bookUrl();
        bindFavoriteControls();
        if (mTv) {
            mRecommendedBooks.setOnKeyListener(this::onRelatedRowKey);
        }
        return view;
    }

    /** The book was played to its end and is not marked: listened without a mark. */
    public boolean playedToEnd() {
        return mPlayedToEnd;
    }

    @Override
    public void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(BookActivity.Broadcast_SET_IMAGE);
        filter.addAction(BookActivity.Broadcast_SET_TITLE);
        filter.addAction(BookActivity.Broadcast_SET_SELECTION);
        ContextCompat.registerReceiver(requireContext(), mPlaybackReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        DownloadMonitor.get().addListener(this);
        ListenedMarks.addListener(requireContext(), mMarks);
        bindDownloadButton();
        if (mAuthorBlock != null) {
            mAuthorBlock.refresh();
        }
        if (mAskAi != null) {
            mAskAi.start();
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(KEY_ASK_AI, mAskAi != null && mAskAi.isOpen());
        if (mAuthorBlock != null) {
            outState.putIntegerArrayList(KEY_AUTHOR, mAuthorBlock.open());
        }
    }

    @Override
    public void onStop() {
        if (mAskAi != null) {
            mAskAi.stop();
        }
        if (mShare != null) {
            mShare.stop();
        }
        DownloadMonitor.get().removeListener(this);
        ListenedMarks.removeListener(requireContext(), mMarks);
        requireContext().unregisterReceiver(mPlaybackReceiver);
        super.onStop();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mBookUrl != null) {
            mCheckpoint = new StorageUtil(requireContext()).loadCheckpoint(mBookUrl);
            BookProgress.addListener(this);
        }
        bindListenButton();
        bindFavorites();
        bindDownloadButton();
        showTime();
        if (mSeriesPeek != null) {
            mSeriesPeek.schedule();
        }
    }

    @Override
    public void onPause() {
        // another tab, the screen off or another screen: no updates and no motion until it is back
        BookProgress.removeListener(this);
        if (mSeriesPeek != null) {
            mSeriesPeek.cancel();
        }
        super.onPause();
    }

    @Override
    public void onBookProgress(@NonNull String bookUrl) {
        if (bookUrl.equals(mBookUrl)) {
            bindListenButton();
            showTime();
        }
    }

    @Override
    public void onFavoritesChanged() {
        bindFavorites();
    }

    @Override
    public void onDownloadsChanged() {
        bindDownloadButton();
    }

    /** The book screen's one «Пройти» offer: the chapters fail on the same page and offer it too. */
    @Override
    public void showSiteCheckOffer(link.intertop.audiobooks.search.Provider site) {
        if (getActivity() instanceof BookActivity) {
            ((BookActivity) getActivity()).showSiteCheckOffer(site);
        }
    }

    @Override
    public void onDestroyView() {
        removeTopGuard();
        mAskAi = null;
        mShare = null;
        // the presenter outlives this view: drop every reference to the destroyed tree (UI-12)
        BookFavorites favorites = favorites();
        if (favorites != null) {
            favorites.removeListener(this);
        }
        if (mSeriesPeek != null) {
            mSeriesPeek.cancel();
            mSeriesPeek = null;
        }
        mTimeShown = null;
        if (mImageView != null) {
            Picasso.get().cancelRequest(mImageView);
        }
        EmbeddedCover.unlisten(mEmbeddedCover);
        CustomCover.unlisten(mCustomCover);
        BookNotes.unlisten(mNotes);
        mNote = null;
        mDefaultCoverShown = false;
        mTitle = null;
        mImageView = null;
        mGenre = null;
        mTime = null;
        mAuthor = null;
        mArtist = null;
        mAuthorStar = null;
        mArtistStar = null;
        mSeriesStar = null;
        mSeries = null;
        mAuthorLabel = null;
        mArtistLabel = null;
        mSeriesLabel = null;
        mTimeProgressRow = null;
        mTimeProgress = null;
        mTimeNote = null;
        mTimeSplit = null;
        mTimePlayed = null;
        mTimeLeft = null;
        mSeriesConteiner = null;
        mSource = null;
        mDesc = null;
        mShowMore = null;
        mRecommendedBooks = null;
        mRecommendedBooksTitle = null;
        mScrollView = null;
        mProgressBar = null;
        mDescLine = null;
        if (mAuthorBlock != null) {
            mAuthorBlock.close();
            mAuthorBlock = null;
        }
        mOtherBookLine = null;
        mBtnListen = null;
        mBtnFavorite = null;
        mBtnDownload = null;
        mPlayBar = null;
        mDownload = null;
        mBtnBookmarks = null;
        mSiteBook = null;
        mAdapterBooksRecomended = null;
        mRelatedExtra.clear();
        mLastRelatedRow = null;
        super.onDestroyView();
    }

    /**
     * On a TV the text links (genre, author, reader, series) get room around the text, equal above and below, so the
     * focus ring neither touches the letters nor sits above them (the phone layout pads only the top); the labels
     * before them get the same, so a row stays on one line. The recommended books get room below for their ring.
     */
    private void shapeTextLinks() {
        float density = getResources().getDisplayMetrics().density;
        int side = Math.round(6 * density);
        int bar = Math.round(4 * density);
        for (View label : new View[] {mAuthorLabel, mArtistLabel, mSeriesLabel}) {
            if (label != null) {
                label.setPadding(label.getPaddingLeft(), bar, label.getPaddingRight(), bar);
            }
        }
        for (View name : new View[] {mAuthor, mArtist, mSeries}) {
            if (name == null) {
                continue;
            }
            name.setPadding(side, bar, side, bar);
            if (name.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) name.getLayoutParams();
                params.setMarginStart(0); // the padding is the gap now
                name.setLayoutParams(params);
            }
        }
        if (mGenre != null) {
            mGenre.setPadding(side, Math.round(3 * density), side, Math.round(3 * density));
            if (mGenre.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) mGenre.getLayoutParams();
                params.setMarginStart(-side); // the text stays in line with the title
                mGenre.setLayoutParams(params);
            }
        }
        if (mRecommendedBooks != null) {
            mRecommendedBooks.setPadding(mRecommendedBooks.getPaddingLeft(), mRecommendedBooks.getPaddingTop(),
                    mRecommendedBooks.getPaddingRight(), Math.round(24 * density));
        }
    }

    /** A TV: «left» from a name comes to its star, «up» and «down» go along the names and pass the stars by. */
    private static void reachStar(@NonNull View star, @NonNull View name) {
        star.setFocusable(false);
        star.setOnFocusChangeListener((view, focused) -> {
            if (!focused) {
                view.setFocusable(false);
            }
        });
        name.setOnKeyListener((view, key, event) -> {
            if (key != KeyEvent.KEYCODE_DPAD_LEFT || event.getAction() != KeyEvent.ACTION_DOWN) {
                return false;
            }
            star.setFocusable(true);
            return star.requestFocus();
        });
    }

    /** The soft fill of a focused text; a background resets the padding of its view, which the layout set: kept. */
    private static void focusFill(@NonNull View view) {
        int left = view.getPaddingLeft();
        int top = view.getPaddingTop();
        int right = view.getPaddingRight();
        int bottom = view.getPaddingBottom();
        view.setBackgroundResource(R.drawable.focusable);
        view.setPadding(left, top, right, bottom);
    }

    /** The book's cover and the tap that opens it: the one the user chose, else the saved book's file, else the site's. */
    private void bindCover() {
        if (mImageView == null) {
            return;
        }
        String chosen = CustomCover.of(bookUrl(), null);
        String localCover = chosen != null ? chosen : getLocalCoverFallback();
        String poster = localCover != null && !localCover.isEmpty() ? localCover : mSitePoster;
        mDefaultCoverShown = poster != null && DefaultCover.replaces(poster);
        Picasso.get().cancelRequest(mImageView);
        if (poster == null || poster.trim().isEmpty()) {
            mImageView.setImageDrawable(DefaultCover.drawable(mImageView.getContext(), bookUrl()));
        } else if (mDefaultCoverShown) {
            mImageView.setImageDrawable(DefaultCover.drawable(mImageView.getContext(), coverKey(poster)));
        } else {
            (poster.startsWith("/") || poster.contains(":\\") ? Picasso.get().load(new java.io.File(poster))
                    : Picasso.get().load(poster))
                    .placeholder(android.R.drawable.ic_menu_gallery)
                    .error(DefaultCover.gradient(mImageView.getContext(), coverKey(poster)))
                    .into(mImageView);
        }
        BookActivity activity = (BookActivity) getActivity();
        String full = chosen != null ? chosen : mSitePoster;
        if (activity != null && full != null && !full.trim().isEmpty()) {
            mImageView.setOnClickListener(view ->
                    ImageFullScreenActivity.start(activity, full, mSiteTitle, mImageView, coverKey(full)));
        } else {
            mImageView.setOnClickListener(null);
            mImageView.setClickable(false);
        }
    }

    @Override
    public void showDescription(@NonNull DescriptionPOJO description) {
        if (mTitle == null) {
            return; // no view attached; Moxy re-delivers on the next attach
        }
        mSiteBook = description;

        if (mTv) {
            // Устанавливаем наш селектор в качестве фона для всех интерактивных элементов
            // Система сама будет показывать/скрывать рамку при смене фокуса.
            focusFill(mGenre);
            focusFill(mAuthor);
            focusFill(mArtist);
            focusFill(mSeries);
            focusFill(mAuthorLabel);
            focusFill(mArtistLabel);
            focusFill(mSeriesLabel);
            focusFill(mShowMore);
            shapeTextLinks();
            for (MaterialButton button : new MaterialButton[] {mBtnListen, mBtnFavorite, mBtnBookmarks, mBtnDownload}) {
                if (button != null) {
                }
            }
        }
        try {
            BookFavorites favorites = favorites();
            if (favorites != null) {
                favorites.setPeople(description);
            }
            mHeaderAuthor = trimmed(description.getAutor());
            mHeaderTitle = BookHeader.title(mHeaderAuthor, description.getTitle());
            mReaders = trimmed(description.getArtist());
            mSeriesName = trimmed(description.getSeries());
            bindFavorites();

            mSitePoster = description.getPoster();
            mSiteTitle = description.getTitle();
            bindCover();
            BookActivity activity = (BookActivity) getActivity();
            if (mTv) {
                mImageView.setFocusable(false); // not a stop for the remote
            }

            if (description.getGenre() != null && !description.getGenre().isEmpty()) {
                mGenre.setText(description.getGenre());
            } else if (mGenre.getVisibility() != View.GONE) {
                mGenre.setVisibility(View.GONE);
            }

            mSiteTime = description.getTime();
            mTimeShown = null;
            showTime();


            // the user's own files name neither author nor reader
            showPeople(mHeaderAuthor, mAuthor, mAuthorLabel);
            showPeople(mReaders, mArtist, mArtistLabel);

            String seriesStr = description.getSeries();
            if (seriesStr != null && !seriesStr.isEmpty()) {
                if (mTv) {
                    mSeries.setText(seriesStr);
                }
                if (activity != null) {
                    activity.showSiries();
                }
                // a cut name scrolls once now and then; a long press shows it again
                if (mSeriesPeek == null) {
                    mSeriesPeek = new SeriesPeek(mSeries, mBookUrl != null ? mBookUrl : seriesStr);
                }
                if (isResumed()) {
                    mSeriesPeek.schedule();
                }
                mSeries.setOnLongClickListener(view -> mSeriesPeek != null && mSeriesPeek.play());
            } else if (mSeriesConteiner.getVisibility() != View.GONE) {
                mSeriesConteiner.setVisibility(View.GONE);
            }

            bindSource();

            if (description.isOtherReader() && activity != null) {
                ArrayList<OtherArtistPOJO> otherReaders = description.getOtherReaders();
                if (otherReaders != null && !otherReaders.isEmpty()) {
                    activity.otherArtistsFound(otherReaders); // the description search found them
                } else {
                    activity.loadOtherArtist();
                }
            }


            descText = description.getDescription();
            final String text = descText;
            CharSequence displayText = text;
            if (text != null && Provider.ofUrl(bookUrl()) == Provider.AKNIGA) {
                SpannableStringBuilder styled = new SpannableStringBuilder(text);
                java.util.regex.Matcher headings = java.util.regex.Pattern.compile(
                        "(?m)^(Входит в подборки|Другие названия|Другое название)$").matcher(text);
                while (headings.find()) {
                    styled.setSpan(new StyleSpan(Typeface.BOLD), headings.start(), headings.end(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                int collectionAt = text.indexOf("Входит в подборки\n");
                int nextSection = collectionAt < 0 ? -1 : text.indexOf("\n\n", collectionAt);
                int searchFrom = collectionAt < 0 ? text.length() : collectionAt + "Входит в подборки\n".length();
                int sectionEnd = nextSection < 0 ? text.length() : nextSection;
                for (OtherArtistPOJO collection : description.getCollectionLinks()) {
                    String name = collection.getName();
                    int start = text.indexOf(name, searchFrom);
                    if (start < 0 || start + name.length() > sectionEnd) continue;
                    final String url = collection.getUrl();
                    styled.setSpan(new ClickableSpan() {
                        @Override public void onClick(@NonNull View widget) {
                            MainActivity.startMainActivity(requireContext(), Consts.FRAGMENT_AUDIOBOOK, url);
                        }
                    }, start, start + name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    searchFrom = start + name.length();
                }
                displayText = styled;
            }
            final CharSequence formattedText = displayText;
            ExpandableText.bind(mDesc, mShowMore, formattedText, MAX_LINES, descExpanded, !mTv);
            mDesc.setMovementMethod(description.getCollectionLinks().isEmpty() ? null : LinkMovementMethod.getInstance());
            mShowMore.setOnClickListener(view1 -> {
                boolean open = !descExpanded;
                descExpanded = open;
                Runnable change = () -> {
                    if (mDesc != null) {
                        ExpandableText.bind(mDesc, mShowMore, formattedText, MAX_LINES, open, !mTv);
                        if (!open) {
                            ExpandableText.backTo(mScrollView, mDescLine);
                        }
                    }
                };
                if (mTv) {
                    change.run();
                } else if (open) {
                    PageSlide.out(mScrollView, mDescLine, change);
                } else {
                    PageSlide.back(mScrollView, mDescLine, change);
                }
            });
            mDescLine.setVisibility(text == null || text.isEmpty() ? View.GONE : View.VISIBLE);
            if (mAuthorBlock != null) {
                mAuthorBlock.show(known(description.getAutor(), book().getAutor()),
                        known(description.getTitle(), book().getName()));
            }
            if (mTv) {
            }

            if (description.getGenreUrl() != null && !description.getGenreUrl().isEmpty()) {
                mGenre.setOnClickListener(view -> {
                    GenrePicks.record(requireContext(), description.getGenre());
                    MainActivity.startMainActivity(requireContext(), Consts.FRAGMENT_AUDIOBOOK,
                            description.getGenreUrl());
                });
            }

            if (description.getAutorUrl() != null && !description.getAutorUrl().isEmpty()) {
                mAuthor.setOnClickListener(
                        view -> MainActivity.startMainActivity(requireContext(),
                                Consts.FRAGMENT_AUDIOBOOK, description.getAutorUrl()));
            }

            if (description.getArtistUrl() != null && !description.getArtistUrl().isEmpty()) {
                mArtist.setOnClickListener(
                        view -> MainActivity.startMainActivity(requireContext(),
                                Consts.FRAGMENT_AUDIOBOOK, description.getArtistUrl()));
            }

            mSeries.setOnClickListener(view -> openSeries());
        } catch (RuntimeException e) {
            // a bad field must not take the screen down, and never restart it: the same data would come back
            Log.e(TAG, "showDescription: ", e);
            showToast(R.string.error_load_data);
        }
    }

    @NonNull
    private static String trimmed(@Nullable String text) {
        return text == null ? "" : text.trim();
    }

    private void showPeople(@NonNull String names, @NonNull TextView view, @Nullable TextView label) {
        int shown = names.isEmpty() ? View.GONE : View.VISIBLE;
        if (mTv) { // elsewhere bindFavorites sets it, in its colours
            view.setText(link.intertop.audiobooks.policy.PersonNames.show(names));
        }
        view.setVisibility(shown);
        if (label != null) {
            label.setVisibility(shown);
        }
    }

    /**
     * The recommended books in rows by where the site took them from: similar, the author's, the reader's, the
     * series ({@link RelatedRows}). The layout's title and list are the first row; the others are made like them.
     */
    public void showOtherBooks(@NonNull ArrayList<BookPOJO> data) {
        if (mAdapterBooksRecomended == null || mRecommendedBooks == null) {
            return;
        }
        removeRelatedExtra();
        List<RelatedRows.Row> rows = RelatedRows.of(RelatedRows.visible(data, HiddenBooks.rules(requireContext())));
        if (rows.isEmpty()) {
            mAdapterBooksRecomended.setData(new ArrayList<>());
            mRecommendedBooks.setVisibility(View.GONE);
            mRecommendedBooksTitle.setVisibility(View.GONE);
            showOtherBooksLine(false);
            return;
        }
        mRecommendedBooksTitle.setText(RelatedRows.title(rows.get(0).kind));
        mAdapterBooksRecomended.setData(rows.get(0).books);
        mRecommendedBooks.setVisibility(View.VISIBLE);
        mRecommendedBooksTitle.setVisibility(View.VISIBLE);
        mLastRelatedRow = mRecommendedBooks;
        if (mRecommendedBooks.getParent() instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) mRecommendedBooks.getParent();
            int at = parent.indexOfChild(mRecommendedBooks) + 1;
            for (int i = 1; i < rows.size(); i++) {
                TextView title = relatedTitle(rows.get(i).kind);
                RecyclerView list = relatedList(rows.get(i).books);
                parent.addView(title, at++);
                parent.addView(list, at++);
                mRelatedExtra.add(title);
                mRelatedExtra.add(list);
                mLastRelatedRow = list;
            }
        }
        showOtherBooksLine(true);
    }

    /** Asks an AI about this book, by the page's own details or else the site's ({@link AskAiList}). */
    public void ask(@NonNull AiQuestions.Question question) {
        if (getActivity() == null) {
            return;
        }
        BookPOJO book = book();
        DescriptionPOJO site = mSiteBook != null ? mSiteBook : new DescriptionPOJO();
        String text = AiQuestions.fill(question.text, known(book.getName(), site.getTitle()),
                known(book.getAutor(), site.getAutor()), known(book.getArtist(), site.getArtist()),
                known(book.getSeries(), site.getSeries()));
        android.content.SharedPreferences prefs =
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(requireContext());
        AskAi.App own = AskAi.App.of(question.app);
        AskAi.ask(requireActivity(), prefs, own != null ? own : AskAi.remembered(prefs), text);
    }

    @Nullable
    private static String known(@Nullable String own, @Nullable String site) {
        return own == null || own.trim().isEmpty() ? site : own;
    }

    private void removeRelatedExtra() {
        for (View row : mRelatedExtra) {
            if (row.getParent() instanceof ViewGroup) {
                ((ViewGroup) row.getParent()).removeView(row);
            }
        }
        mRelatedExtra.clear();
    }

    /** A row's title, as the layout's first one but with room above it. */
    @NonNull
    private TextView relatedTitle(int kind) {
        TextView title = new TextView(requireContext());
        title.setText(RelatedRows.title(kind));
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, mRecommendedBooksTitle.getTextSize());
        title.setTypeface(mRecommendedBooksTitle.getTypeface());
        title.setTextColor(mRecommendedBooksTitle.getTextColors());
        title.setPadding(mRecommendedBooksTitle.getPaddingLeft(), 0, mRecommendedBooksTitle.getPaddingRight(), 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = Math.round(16 * getResources().getDisplayMetrics().density);
        params.bottomMargin = ((ViewGroup.MarginLayoutParams) mRecommendedBooksTitle.getLayoutParams()).bottomMargin;
        title.setLayoutParams(params);
        return title;
    }

    /** A row's list of books, as the layout's first one. */
    @NonNull
    private RecyclerView relatedList(@NonNull ArrayList<BookPOJO> books) {
        RecyclerView list = new RecyclerView(requireContext());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (mRecommendedBooks.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            params.topMargin = ((ViewGroup.MarginLayoutParams) mRecommendedBooks.getLayoutParams()).topMargin;
        }
        list.setLayoutParams(params);
        list.setPadding(mRecommendedBooks.getPaddingLeft(), mRecommendedBooks.getPaddingTop(),
                mRecommendedBooks.getPaddingRight(), mRecommendedBooks.getPaddingBottom());
        list.setClipToPadding(mRecommendedBooks.getClipToPadding());
        list.setOverScrollMode(mRecommendedBooks.getOverScrollMode());
        list.setFocusableInTouchMode(false); // as the first row: a touch screen never scrolls the page to it
        list.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        list.addItemDecoration(new MarginItemDecoration(
                (int) requireContext().getResources().getDimension(R.dimen.books_other_margin)));
        BooksOtherAdapter adapter = new BooksOtherAdapter();
        adapter.setData(books);
        list.setAdapter(adapter);
        if (mTv) {
            list.setOnKeyListener(this::onRelatedRowKey);
        }
        return list;
    }

    /** TV: «вниз» on the last book of the last row goes to the player. */
    private boolean onRelatedRowKey(View row, int keyCode, KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN || keyCode != KeyEvent.KEYCODE_DPAD_DOWN
                || row != mLastRelatedRow) {
            return false;
        }
        RecyclerView.LayoutManager layoutManager = ((RecyclerView) row).getLayoutManager();
        View focused = layoutManager == null ? null : layoutManager.getFocusedChild();
        if (focused == null || layoutManager.getPosition(focused) != layoutManager.getItemCount() - 1) {
            return false;
        }
        View player = requireActivity().findViewById(R.id.player);
        if (player != null) {
            player.requestFocus();
        }
        return true;
    }

    private void copy(@NonNull String label, @Nullable CharSequence text) {
        ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(CLIPBOARD_SERVICE);
        if (clipboard == null || text == null) {
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text.toString()));
        // Android 13+ confirms a copy itself
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(requireContext(), R.string.copied, Toast.LENGTH_SHORT).show();
        }
    }

    /** Nothing is recommended below: the description unfolds instead of leaving the space below empty. */
    private void expandDescription() {
        if (descExpanded) {
            return;
        }
        descExpanded = true;
        if (mDesc != null && descText != null) {
            ExpandableText.bind(mDesc, mShowMore, descText, MAX_LINES, true, !mTv);
        }
    }

    /**
     * The page of a book opens at its title. The ScrollView scrolls to the focused «Слушать» in its first layout, when its
     * height is not final yet, and the page stayed scrolled down (the title and the author out of sight): while the
     * remote is still on «Слушать», every layout that scrolled the page puts it back at the top.
     */
    private void keepPageTop() {
        if (mScrollView == null || mBtnListen == null) {
            return;
        }
        removeTopGuard();
        mTopGuard = () -> {
            if (mScrollView == null || mBtnListen == null || !mBtnListen.hasFocus()) {
                removeTopGuard();
            } else if (mScrollView.getScrollY() != 0) {
                mScrollView.scrollTo(0, 0);
            }
        };
        mTopGuardScroll = mTopGuard::onGlobalLayout;
        android.view.ViewTreeObserver observer = mScrollView.getViewTreeObserver();
        observer.addOnGlobalLayoutListener(mTopGuard);
        observer.addOnScrollChangedListener(mTopGuardScroll); // also a scroll animation that ends after the layouts
        mScrollView.postDelayed(this::removeTopGuard, 4000);
    }

    private void removeTopGuard() {
        if (mScrollView != null && mScrollView.getViewTreeObserver().isAlive()) {
            if (mTopGuard != null) {
                mScrollView.getViewTreeObserver().removeOnGlobalLayoutListener(mTopGuard);
            }
            if (mTopGuardScroll != null) {
                mScrollView.getViewTreeObserver().removeOnScrollChangedListener(mTopGuardScroll);
            }
        }
        mTopGuard = null;
        mTopGuardScroll = null;
    }

    @Override
    public void showProgress(boolean b) {
        if (mProgressBar == null) {
            return;
        }
        if (b) {
            mProgressBar.setVisibility(View.VISIBLE);
            mScrollView.setVisibility(View.INVISIBLE);
        } else {
            mProgressBar.setVisibility(View.GONE);
            mScrollView.setVisibility(View.VISIBLE);
            if (link.intertop.audiobooks.util.Tv.is(requireContext()) && mBtnListen != null) {
                // the book's page on a TV opens with the remote on «Слушать», not on the cover or a link
                mBtnListen.post(() -> {
                    if (mBtnListen != null) {
                        mBtnListen.requestFocus();
                        keepPageTop();
                    }
                });
            }
        }
    }

    @Override
    public void showToast(final int id) {
        if (BookActivity.isNoBookHere(id)) {
            showLongToast(id);
            return;
        }
        Toast.makeText(getContext(), getResources().getText(id),
                Toast.LENGTH_LONG).show();
    }

    @Override
    public void showLongToast(final int id) {
        // the screen's own notice: the chapters of the same book fail the same way, and one is enough
        if (getActivity() instanceof BookActivity) {
            ((BookActivity) getActivity()).showLongToast(id);
        }
    }

    @Override
    public void showOtherBooksLine(boolean b) {
        if (mOtherBookLine != null) {
            mOtherBookLine.setVisibility(b ? View.VISIBLE : View.GONE);
        }
        if (!b) {
            expandDescription(); // the recommendations came empty or failed
        }
    }

    /**
     * The description's СКАЧАТЬ button downloads the book — every chapter that is not on the device
     * yet — instead of only opening the player's chapter selection. While a download of this book
     * runs, it leads to «Загрузки», where the progress and the controls are.
     */
    private void downloadBook(@NonNull BookPOJO book) {
        Context context = requireContext();
        DownloadStatus status = currentDownloadStatus();
        if (isRunning(status)) {
            ClearSavedActivity.startActivity(requireActivity());
            return;
        }
        if (status.isCompleteBook()) {
            if (getActivity() instanceof BookActivity) {
                ((BookActivity) getActivity()).openDownloadSelection();
            }
            return;
        }
        BookDownloader.downloadAll(context, book);
    }

    /** Downloads under way, paused or waiting: a new tap would only queue them again. */
    private static boolean isRunning(@NonNull DownloadStatus status) {
        switch (status.state) {
            case DownloadStatus.DOWNLOADING:
            case DownloadStatus.STALLED:
            case DownloadStatus.QUEUED:
            case DownloadStatus.WAITING_NETWORK:
            case DownloadStatus.PAUSED:
                return true;
            default:
                return false;
        }
    }

    public static final int ACTION_START_THIS = 1;
    public static final int ACTION_TOGGLE_ACTIVE = 2;

    public static final class ListenAction {
        @StringRes public final int textRes;
        @DrawableRes public final int iconRes;
        public final int action;

        ListenAction(@StringRes int textRes, @DrawableRes int iconRes, int action) {
            this.textRes = textRes;
            this.iconRes = iconRes;
            this.action = action;
        }
    }

    public static final class FavoriteAction {
        @StringRes public final int textRes;
        @DrawableRes public final int iconRes;
        @AttrRes public final int tintAttr;

        FavoriteAction(@StringRes int textRes, @DrawableRes int iconRes, @AttrRes int tintAttr) {
            this.textRes = textRes;
            this.iconRes = iconRes;
            this.tintAttr = tintAttr;
        }
    }

    @NonNull
    public static ListenAction listenAction(@Nullable String bookUrl, @Nullable String activeBookUrl,
            boolean isPlaying, @Nullable Checkpoint checkpoint) {
        return listenAction(bookUrl, activeBookUrl, isPlaying, checkpoint, -1, 0);
    }

    @NonNull
    public static ListenAction listenAction(@Nullable String bookUrl, @Nullable String activeBookUrl,
            boolean isPlaying, @Nullable Checkpoint checkpoint, int liveChapter, long livePositionMs) {
        boolean thisActive = bookUrl != null && bookUrl.equals(activeBookUrl);
        boolean hasProgress = checkpoint != null && (checkpoint.chapterIndex > 0 || checkpoint.positionMs > 0)
                || liveChapter > 0 || livePositionMs > 0;
        if (thisActive && isPlaying) {
            return new ListenAction(R.string.pause, R.drawable.ic_pause, ACTION_TOGGLE_ACTIVE);
        }
        if (thisActive) {
            //the page loads its book into the player paused: without a place reached that is still «Слушать»
            return new ListenAction(hasProgress ? R.string.action_resume : R.string.action_listen,
                    R.drawable.ic_play, ACTION_TOGGLE_ACTIVE);
        }
        return new ListenAction(hasProgress ? R.string.action_resume : R.string.action_listen,
                R.drawable.ic_play, ACTION_START_THIS);
    }

    @NonNull
    public static FavoriteAction favoriteAction(boolean favorite) {
        return favorite
                ? new FavoriteAction(R.string.action_in_favorites, R.drawable.ic_star_toggle_on, R.attr.favoriteColor)
                : new FavoriteAction(R.string.action_to_favorites, R.drawable.ic_favorite_add, R.attr.colorAccentPrimary);
    }

    private void bindListenButton() {
        if (mBtnListen == null) {
            return;
        }
        int liveChapter = mBookUrl == null ? -1 : BookProgress.chapter(mBookUrl);
        long livePos = mBookUrl == null ? 0 : BookProgress.positionMs(mBookUrl);
        ListenAction state = listenAction(mBookUrl, MediaPlayerService.currentBookUrl(),
                MediaPlayerService.isPlay(), mCheckpoint, liveChapter, livePos);
        String text = getString(state.textRes);
        long place = livePos > 0 || liveChapter > 0 ? livePos : mCheckpoint == null ? 0 : mCheckpoint.positionMs;
        if (!mTv && state.textRes == R.string.action_resume && place >= 1000) {
            text = getString(R.string.book_page_resume_at, Bookmarks.time(place));
        }
        String shown = state.iconRes + text;
        if (shown.equals(mListenShown)) {
            return;
        }
        mListenShown = shown;
        mBtnListen.setText(text);
        mBtnListen.setIconResource(mPlayBar == null ? state.iconRes
                : state.iconRes == R.drawable.ic_pause ? R.drawable.ic_bar_pause : R.drawable.ic_bar_play);
        mBtnListen.setContentDescription(text);
    }

    private void bindFavoriteButton(boolean favorite) {
        if (mBtnFavorite == null) {
            return;
        }
        FavoriteAction state = favoriteAction(favorite);
        mBtnFavorite.setText(state.textRes);
        mBtnFavorite.setIconResource(state.iconRes);
        int iconColor = state.tintAttr == R.attr.colorAccentPrimary
                ? PaletteBinder.accent(requireContext()) : MaterialColors.getColor(mBtnFavorite, state.tintAttr);
        mBtnFavorite.setIconTint(ColorStateList.valueOf(iconColor));
        if (mTv) { // elsewhere the star alone tells it, the frames are alike (view.ButtonRow)
            mBtnFavorite.setStrokeColor(ColorStateList.valueOf(favorite
                    ? iconColor : MaterialColors.getColor(mBtnFavorite, R.attr.colorTextMuted)));
        }
        mBtnFavorite.setContentDescription(getString(favorite ? R.string.remove_favorite : R.string.add_to_favorite));
    }

    public static final class DownloadAction {
        public final boolean visible;
        @StringRes public final int textRes;
        @Nullable public final String text;
        @DrawableRes public final int iconRes;
        public final boolean highlighted;
        public final boolean opensDownloads;

        DownloadAction(boolean visible, @StringRes int textRes, @Nullable String text,
                @DrawableRes int iconRes, boolean highlighted, boolean opensDownloads) {
            this.visible = visible;
            this.textRes = textRes;
            this.text = text;
            this.iconRes = iconRes;
            this.highlighted = highlighted;
            this.opensDownloads = opensDownloads;
        }
    }

    @NonNull
    public static DownloadAction downloadAction(boolean canDownload, @Nullable DownloadStatus status,
            @Nullable String word) {
        if (!canDownload) {
            return new DownloadAction(false, R.string.action_download, null, R.drawable.ic_download, false, false);
        }
        if (status == null || status.state == DownloadStatus.NONE) {
            return new DownloadAction(true, R.string.action_download, null, R.drawable.ic_download, false, false);
        }
        if (status.isCompleteBook()) {
            return new DownloadAction(true, R.string.action_downloaded, null,
                    R.drawable.ic_check_circle_outline, true, false);
        }
        boolean running = isRunning(status);
        return new DownloadAction(true, R.string.action_download, word,
                running ? R.drawable.ic_progress_download : R.drawable.ic_download,
                running || status.state == DownloadStatus.COMPLETE, running);
    }

    @NonNull
    private DownloadStatus currentDownloadStatus() {
        if (getActivity() instanceof BookActivity) {
            DownloadStatus status = ((BookActivity) getActivity()).downloadStatus();
            if (status != null) {
                return status;
            }
        }
        return DownloadMonitor.get().statusOfBook(DownloadIds.bookKey(mBookUrl == null ? book().getUrl() : mBookUrl));
    }

    private void bindDownloadButton() {
        if (mBtnDownload == null || getContext() == null) {
            return;
        }
        BookPOJO book = book();
        boolean canDownload = BookDownloader.canDownload(requireContext(), book);
        DownloadStatus status = canDownload ? currentDownloadStatus() : null;
        bindDownloadLine(status);
        String word = status == null || !isRunning(status) ? null : DownloadStatusText.state(requireContext(), status);
        DownloadAction state = downloadAction(canDownload, status, word);
        mBtnDownload.setVisibility(state.visible ? View.VISIBLE : View.GONE);
        if (!state.visible) {
            return;
        }
        String label = state.text != null ? state.text : getString(state.textRes);
        if (mPlayBar != null) { // no word there; the line under the buttons tells the rest
            mBtnDownload.setIconResource(
                    state.iconRes == R.drawable.ic_download ? R.drawable.ic_bar_download : state.iconRes);
            mPlayBar.setEnd(mBtnDownload, label, status != null && status.state == DownloadStatus.DOWNLOADING
                    && status.percent() >= 0 ? status.percent() + "%" : "");
            return;
        }
        mBtnDownload.setIconResource(state.iconRes);
        mBtnDownload.setContentDescription(label);
        mBtnDownload.setText(label);
        int accent = PaletteBinder.accent(requireContext());
        int muted = MaterialColors.getColor(mBtnDownload, R.attr.colorTextMuted);
        mBtnDownload.setIconTint(ColorStateList.valueOf(accent));
        mBtnDownload.setStrokeColor(ColorStateList.valueOf(state.highlighted ? accent : muted));
    }

    /** Under the buttons: chapters, megabytes, the speed and the time left, or what of the book is held. */
    private void bindDownloadLine(@Nullable DownloadStatus status) {
        if (mDownload == null) {
            return;
        }
        String line = status == null ? "" : DownloadStatusText.line(requireContext(), status);
        mDownload.setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
        if (!line.isEmpty()) {
            mDownloadText.setText(line);
            mDownloadBar.setProgress(status.percent());
            mDownloadBar.setVisibility(status.state == DownloadStatus.COMPLETE ? View.GONE : View.VISIBLE);
        }
    }

    /** The book this page describes, as the pager passed it in. */
    @NonNull
    private BookPOJO book() {
        BookPOJO pojo = new Gson().fromJson(
                requireArguments().getString(ARG_BOOK_POJO), BookPOJO.class);
        if (pojo == null) {
            throw new NullPointerException();
        }
        return pojo;
    }

    @ProvidePresenter
    BookDescriptionPresenter provide() {
        BookPOJO pojo = new Gson().fromJson(
                requireArguments().getString(ARG_BOOK_POJO), BookPOJO.class);
        if (pojo == null) {
            throw new NullPointerException();
        }
        return new BookDescriptionPresenter(pojo);
    }
}
