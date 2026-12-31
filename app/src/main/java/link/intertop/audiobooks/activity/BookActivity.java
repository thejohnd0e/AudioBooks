package link.intertop.audiobooks.activity;

import link.intertop.audiobooks.Bars;
import static android.view.KeyEvent.KEYCODE_MEDIA_PLAY;
import static android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
import static link.intertop.audiobooks.Consts.handleUserInput;
import static link.intertop.audiobooks.Consts.isServiceRunning;
import static link.intertop.audiobooks.presenter.BookPresenter.Broadcast_SHOW_TITLE;
import static link.intertop.audiobooks.service.MediaPlayerService.countAudioWereShowingRatingPopUp;

import link.intertop.audiobooks.FontScale;
import link.intertop.audiobooks.AppThemes;
import link.intertop.audiobooks.PaletteBinder;
import android.annotation.SuppressLint;
import android.app.UiModeManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextPaint;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.util.Log;
import android.util.Xml;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatSeekBar;
import androidx.appcompat.widget.Toolbar;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.content.ContextCompat;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.media3.common.util.UnstableApi;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.alimuzaffar.lib.pin.PinEntryEditText;
import com.arellomobile.mvp.MvpAppCompatActivity;
import com.arellomobile.mvp.presenter.InjectPresenter;
import com.arellomobile.mvp.presenter.ProvidePresenter;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.PlayerFrame;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.TvSeekBar;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.adapter.AudioAdapter;
import link.intertop.audiobooks.download.DownloadStatus;
import link.intertop.audiobooks.download.DownloadStatusText;
import link.intertop.audiobooks.adapter.SectionsPagerAdapter;
import link.intertop.audiobooks.interface_pacatge.book_content.Activity;
import link.intertop.audiobooks.fragment.BookmarksDialogFragment;
import link.intertop.audiobooks.fragment.SleepTimerDialogFragment;
import link.intertop.audiobooks.fragment.CoverSheet;
import link.intertop.audiobooks.model.ListenedMarks;
import link.intertop.audiobooks.util.ChapterFilter;
import link.intertop.audiobooks.util.Tv;
import link.intertop.audiobooks.room.BookmarkEntity;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.pojo.AudioPOJO;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.OtherArtistPOJO;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.policy.BookSound;
import link.intertop.audiobooks.policy.CustomCover;
import link.intertop.audiobooks.policy.DefaultCover;
import link.intertop.audiobooks.policy.ParentalControl;
import link.intertop.audiobooks.presenter.BookPresenter;
import link.intertop.audiobooks.service.MediaPlayerService;
import link.intertop.audiobooks.service.SeekStep;
import link.intertop.audiobooks.util.BookProgress;
import link.intertop.audiobooks.util.RemainingTime;
import link.intertop.audiobooks.util.SeekTimePlate;
import link.intertop.audiobooks.android_equalizer.DialogEqualizerFragment;
import link.intertop.audiobooks.model.Bookmarks;
import link.intertop.audiobooks.util.BookTimeRows;
import com.google.android.gms.tasks.Task;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.google.android.play.core.review.ReviewInfo;
import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;
import com.bumptech.glide.Glide;
import com.google.gson.GsonBuilder;
import com.squareup.picasso.Picasso;
import com.squareup.picasso.Target;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.xmlpull.v1.XmlPullParser;

public class BookActivity extends MvpAppCompatActivity implements Activity, BookmarksDialogFragment.Host {

    /** The screen at the chosen font scale (FontScale). */
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(FontScale.wrap(newBase));
    }

    private static final String TAG = "BookActivity";

    public static final String Broadcast_SET_IMAGE = "SetImage";
    public static final String Broadcast_SET_PROGRESS = "SetProgress";
    public static final String Broadcast_SET_SELECTION = "SetSelection";
    public static final String Broadcast_SET_TITLE = "SetTitle";
    public static final String Broadcast_SHOW_RATING = "ShowRating";
    public static final String Broadcast_UPDATE_ADAPTER = "UpdateAdapter";
    /** A mark was stored: extras id, url, bookName, name (the chapter) and time (as text). */
    public static final String Broadcast_BOOKMARK_ADDED = "BookmarkAdded";
    /** On a TV: open on the player, not on the book's page. */
    /** A book was finished, or a finished one plays again: the offer of the next one changed (model.NextBook). */
    public static final String Broadcast_NEXT_BOOK = "NextBook";

    private static final String EXTRA_ON_PLAYER = "onPlayer";
    private static final String KEY_CAME_FOR_PLAYER = "cameForPlayer";

    public static final String Broadcast_SHOW_EQUALIZER = "ShowEqualizer";


    private static String showingView;
    /** The screen that set {@link #showingView} last: only it clears it, not one destroyed after the next resumed. */
    private static Object sShowingOwner;
    private final Object mShowingToken = new Object();


    private ImageButton mButtonCollapse;
    private LinearLayout mTopButtonsControls;
    private ViewGroup mPlayer;
    /** On a TV: the player is a screen of its own, shown over the book's page (see {@link #showTvPlayer}). */
    private boolean mTvPlayerShown;
    /** A TV only: the black cover of «Погасить экран». */
    private link.intertop.audiobooks.util.ScreenOff mScreenOff;
    private ImageView mPlayerCover;
    private link.intertop.audiobooks.PlayerColumn mPlayerColumn;
    private View mPlayerTopRow;
    /** The play button over the cover; null where the cover is not a button (a TV). */
    private link.intertop.audiobooks.CoverPlayMark mCoverPlay;
    /** The expanded player's background in the colours of the cover; null where the cover is not a button. */
    private link.intertop.audiobooks.CoverGlow mCoverGlow;
    /** The cover is over the top row (PlayerColumn.isRaised), as the row was bound last. */
    private boolean mCoverRaised;
    /** The notice that the site removed the book, while it is shown ({@link #showLongToast}). */
    private android.app.AlertDialog mRemovedNotice;
    private TextView mRadioAll;
    private ImageButton mSelectionClose;
    /** The top row shows how many chapters are chosen, not the playing chapter (bindSelectionBar). */
    private boolean mShowingCount;
    private ImageButton mDelete;
    private ImageButton mDownland;

    public static String getShowingView() {
        return showingView;
    }

    private static final String ARG_BOOK = "arg_book";
    /** Far beyond the system long press (~500 ms), so a slow tap never switches books by accident. */
    private static final long SWITCH_BOOK_HOLD_MS = 2500;
    /**
     * Holding rewind/forward scrubs at {@code START_SPEED} times real time, doubling every {@code DOUBLING_MS} up to
     * {@code MAX_SPEED}; a chapter of many hours allows up to {@code MAX_SPEED_LONG}, crossing it in about
     * {@code CROSSING_MS}. The scrub stops {@code END_MARGIN_MS} short of the end, so a release there does not end
     * the chapter.
     */
    private static final double SEEK_HOLD_START_SPEED = 10;
    private static final double SEEK_HOLD_DOUBLING_MS = 1500;
    private static final double SEEK_HOLD_MAX_SPEED = 300;
    private static final double SEEK_HOLD_MAX_SPEED_LONG = 600;
    private static final double SEEK_HOLD_CROSSING_MS = 20_000;
    private static final int SEEK_HOLD_END_MARGIN_MS = 1000;
    /** After a scrub's seek, progress this far from its target and this soon is a tick sent before the seek. */
    private static final long SEEK_COMMIT_SETTLE_MS = 1000;
    private static final int SEEK_COMMIT_TOLERANCE_MS = 1500;
    /** How long the time stays over the bar after the remote's key. */
    private static final long SEEK_TIME_LINGER_MS = 1000;
    /** Set once the hint on holding play and the seek buttons was shown; it is shown only once. */
    /** The player's chapter list is folded away (the touch layouts); this device's own, not synced. */
    private static final String PREF_CHAPTERS_HIDDEN = "player_chapters_hidden";
    /** The setting: the book's name over the player's cover. Off: most covers tell it themselves. */
    public static final String PREF_BOOK_NAME = "player_book_name";
    private static final String PREF_HINT_SWITCH_BOOK = "hint_switch_book_shown";
    private boolean mSwitchHintShowing;
    @InjectPresenter
    BookPresenter mPresenter;
    private com.google.android.material.button.MaterialButton mSpeed;
    private RecyclerView mList;
    /** The list of chapters over the player's rows, with what shades the rest and its title; null where it is a row. */
    @Nullable
    private View mChaptersPanel;
    private View mChaptersShade;
    private TextView mChaptersTitle;
    private boolean mChaptersOpen;
    private boolean mChapterSearchOpen;
    private TextView mNameCurent;
    /**
     * The book and its author at the top of the expanded player, for a cover that does not tell them (none, or too
     * small); null in the players that show the book elsewhere.
     */
    private View mPlayerHead;
    /** What the folded player shows, as the bar under the lists does; null where the player is never folded. */
    @Nullable
    private View mFoldedHead;
    private TextView mFoldedTitle;
    private ImageView mFoldedCover;
    /** The book and its picture the folded player's cover was set for. */
    @Nullable
    private String mFoldedCovered;
    /** What {@link #bindSelectionBar} was told last: the player is expanded, or about to be. */
    private boolean mBarShown;
    /** The player shows a cover with the book's name on it, not a mask or a gradient in its place. */
    private boolean mCoverTells;
    private android.content.res.ColorStateList mCollapseTint;
    private String mLastChapterTitle = "";
    private ProgressBar mProgressBar;
    /** The folded player's bar tells the whole book, as the strip under the lists does; the chapter while unknown. */
    private boolean mProgressOfBook;
    /** The book's download status as the chapter list last computed it; drives the status row and the menu title. */
    private DownloadStatus mLastDownloadStatus;
    /** The step back beside the folded player's play button: a tablet's, where there is room for it. */
    @Nullable
    private ImageButton mPreviousTop;
    private ImageButton mPlayTop;
    /** The rewind/forward button being held: it shows its own position meanwhile. */
    @Nullable
    private SeekHold mActiveSeekHold;
    /** The position the last hold sought to, and when. */
    private int mSeekCommitTarget;
    private long mSeekCommitAt;
    private TextView mTimeStart;
    /** Between the two times, of a book of one chapter; null where the times are beside the bar. */
    @Nullable
    private TextView mTimeMiddle;
    /** What the bar shows, in ms. */
    private int mTimeNow, mTimeLength;
    private AppCompatSeekBar mSeekBar;
    /** The time the bar is moved to, while the finger or the remote's key is on it. */
    private SeekTimePlate mSeekTime;
    /** The bar is under the finger: the player's ticks must not take the thumb from it. */
    private boolean mSeekDragging;
    private TextView mTimeEnd;
    /** The whole book's progress under the chapter's: {@link #showBookProgress}. */
    private View mBookProgress;
    private ProgressBar mBookProgressBar;
    private TextView mBookProgressText;
    private TextView mBookProgressPlayed;
    private TextView mBookProgressLeft;
    private TextView mBookProgressSecond;
    /** The chapter lengths {@link #mBookRemaining} was made of, and the text last shown. */
    @Nullable
    private int[] mBookProgressOf;
    @Nullable
    private RemainingTime mBookRemaining;
    @Nullable
    private String mBookProgressShown;
    private final BookProgress.Listener mBookProgressListener = url -> {
        BookPOJO book = BookActivity.this.mBookPOJO; // declared further down
        if (book != null && url.equals(book.getUrl())) {
            showBookProgress();
        }
    };
    /** When the user last moved through the chapters, by hand or with a remote (uptimeMillis): the list then stays. */
    private long mListScrolledAt = -LIST_QUIET_MS;
    /** How long after the user's own scroll a chapter change leaves the list alone. */
    private static final long LIST_QUIET_MS = 15_000;
    /** What the open list over the player shows above the playing chapter: the one before it. */
    private static final int CHAPTERS_BEFORE_DP = 48;
    /** From the edge of the screen to the collapse button over the cover; its ring is 4 dp further in. */
    private static final int COLLAPSE_EDGE_DP = 4;
    /** On a TV: the chapter changed while the remote was in the list, which catches up once the remote rests. */
    private final Runnable mFollowLater = this::followPlayingChapter;
    /** The play button shows pause: the book plays. */
    private boolean mPlayingShown;
    private ImageButton mRewind;
    private ImageButton mPreviousBottom;
    private ImageButton mPlayBottom;
    private ImageButton mNextBottom;
    private ImageButton mForward;
    private TabLayout tabs;
    private SectionsPagerAdapter sectionsPagerAdapter;
    private static final String KEY_TAB = "open_tab";
    private static final String KEY_SERIES = "has_series";
    /** The kind of the tab open before the screen turned, until the page is back at it; -1 when there is none. */
    private int mTabToReturn = -1;
    /** The comments fetch that decides whether their tab shows. */
    private io.reactivex.disposables.Disposable comentsCount;
    private BookPOJO mBookPOJO;
    private BottomSheetBehavior<ViewGroup> bottomSheetBehavior;
    private LinearLayoutManager mLinearLayoutManager;
    private SharedPreferences pref;

    /** The options menu while it exists: its favourite and speed items follow their state in place. */
    @Nullable
    private Menu mMenu;
    /** A remote's focus was on the toolbar's speed text as {@link #rebuildMenu} ran: its new view takes it back. */
    private boolean mSpeedFocused;
    /** The book's and its people's favourite state, shared by the toolbar and the description. */
    private BookFavorites mFavorites;
    private final BookFavorites.Listener mFavoritesListener = this::onBookFavoritesChanged;

    private boolean mNotificationClick;
    /** Opened straight on the player, not folded since: Back returns to the list it was opened from. */
    private boolean mCameForPlayer;

    @SuppressLint("UnsafeOptInUsageError")
    private AudioAdapter mAudioAdapter;
    private final BroadcastReceiver setImage = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int id = intent.getIntExtra("id", R.drawable.ic_play);
            mPresenter.setImageDrawable(id);
        }
    };

    private final BroadcastReceiver sleepTimerUpdate = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            showSleepLeft(intent.getLongExtra("time", 0));
        }
    };

    private final BroadcastReceiver sleepTimerFinish = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            showSleepLeft(0);
        }
    };

    /** The time left the timer button shows; empty while it is an icon only. */
    private String mSleepLeft = "";

    /** The running sleep timer's time left beside the icon of its button; 0 or less: the icon alone. */
    private void showSleepLeft(long remainingMs) {
        com.google.android.material.button.MaterialButton button = findViewById(R.id.player_action_timer);
        String left = remainingMs > 0 ? link.intertop.audiobooks.util.SleepTimerText.shortLeft(this, remainingMs) : "";
        if (button == null || left.equals(mSleepLeft)) {
            return;
        }
        boolean named = button instanceof link.intertop.audiobooks.PlayerAction; // the time in place of its name
        if (!named && left.isEmpty() != mSleepLeft.isEmpty()) {
            float density = getResources().getDisplayMetrics().density;
            boolean on = !left.isEmpty();
            int side = on ? Math.round(9 * density) : 0;
            button.setPadding(side, 0, side, 0);
            button.setIconSize(Math.round((on ? 16 : 22) * density));
            button.setIconPadding(on ? Math.round(4 * density) : 0);
            android.view.ViewGroup.LayoutParams params = button.getLayoutParams();
            params.width = on ? android.view.ViewGroup.LayoutParams.WRAP_CONTENT : Math.round(48 * density);
            button.setLayoutParams(params);
        }
        mSleepLeft = left;
        showAtWork(button, !left.isEmpty());
        button.setText(named && left.isEmpty() ? getString(R.string.player_label_timer) : left);
        button.setContentDescription(left.isEmpty() ? getString(R.string.sleep_timer)
                : getString(R.string.sleep_timer_button_left, left));
    }

    /** A button of the player's lower row, lit while what it opens is at work; the TV's is ringed in the accent then. */
    private void showAtWork(@NonNull com.google.android.material.button.MaterialButton button, boolean on) {
        if (button instanceof link.intertop.audiobooks.PlayerAction) {
            ((link.intertop.audiobooks.PlayerAction) button).setAtWork(on);
        } else {
            button.setStrokeColor(android.content.res.ColorStateList.valueOf(on ? PaletteBinder.accent(this)
                    : com.google.android.material.color.MaterialColors.getColor(button, R.attr.colorTextMuted)));
            button.setStrokeWidth(Math.round((on ? 2 : 1) * getResources().getDisplayMetrics().density));
        }
        androidx.core.view.ViewCompat.setStateDescription(button, on ? getString(R.string.player_action_at_work) : null);
    }

    /** The equalizer's button by the switch of its window, which may be open and just turned. */
    private void showEqualizerAtWork() {
        showAtWork(findViewById(R.id.player_action_equalizer),
                link.intertop.audiobooks.android_equalizer.Settings.isEqualizerEnabled);
    }

    private final BroadcastReceiver equalizerWindow = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            showEqualizerAtWork();
        }
    };

    private final BroadcastReceiver showRating = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            showRatingDialog();
        }
    };

    private final BroadcastReceiver setProgress = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int timeCurrent = intent.getIntExtra("timeCurrent", 0);
            int timeEnd = intent.getIntExtra("timeEnd", 0);
            int buffered = intent.getIntExtra("buffered", 0);
            mPresenter.updateTime(timeCurrent, timeEnd, buffered);
        }
    };
    private final BroadcastReceiver setSelectionBroadcast = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int pos = intent.getIntExtra("postion", -1);
            String name = intent.getStringExtra("name");
            if (name != null) {
                mPresenter.setSelected(pos, name);
            }
        }
    };
    private final BroadcastReceiver setTitleBroadcast = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String title = intent.getStringExtra("title");
            if (title != null) {
                mPresenter.showTitle(title);
            }
        }
    };


    /** The player answered that the equalizer's window may open, while this screen was not resumed. */
    private boolean pendingEqualizer;
    /** The book it plays. */
    @Nullable
    private String pendingEqualizerBook;

    private final BroadcastReceiver showEqualizer = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent.getIntExtra("id", 0) <= 0) {
                return; //nothing plays
            }
            String book = intent.getStringExtra("book");
            if (getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
                showEqualizer(book);
            } else {
                //a dialog cannot be shown now: onResume shows it
                pendingEqualizer = true;
                pendingEqualizerBook = book;
            }
        }
    };

    private void showEqualizer(@Nullable String book) {
        try {
            int textColor = com.google.android.material.color.MaterialColors.getColor(
                    this, R.attr.colorPrimaryText, android.graphics.Color.WHITE);
            DialogEqualizerFragment fragment = DialogEqualizerFragment.newBuilder()
                    .setBook(book)
                    .themeColor(PaletteBinder.surface(this))
                    .textColor(textColor)
                    .setAccentColor(PaletteBinder.accent(this))
                    .build();

            fragment.show(getSupportFragmentManager(), "eq");
        } catch (IllegalStateException ignored) {
        }
    }


    private final BroadcastReceiver chaptersDivided = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (mBookPOJO != null && mBookPOJO.getUrl() != null
                    && mBookPOJO.getUrl().equals(intent.getStringExtra("url"))) {
                mPresenter.takeDividedChapters();
            }
        }
    };
    private final BroadcastReceiver updateAdapter = new BroadcastReceiver() {
        @UnstableApi
        @Override
        public void onReceive(Context context, Intent intent) {
            updateAdapter();
        }
    };


    public static void startNewActivity(@NonNull Context context, @NonNull BookPOJO bookPOJO) {
        startNewActivity(context, bookPOJO, false);
    }

    public static void startNewActivity(@NonNull Context context, @NonNull BookPOJO bookPOJO,
            boolean notificationClick) {
        startNewActivity(context, bookPOJO, notificationClick, false);
    }

    /** The book playing now, at once on its player: the strip at the bottom of the lists, the menu's «Сейчас играет». */
    public static void startOnPlayer(@NonNull Context context, @NonNull BookPOJO bookPOJO) {
        startNewActivity(context, bookPOJO, false, true);
    }

    /** {@code onPlayer}: the book opens on its player, not on its page (the book playing now, «Продолжить»). */
    public static void startNewActivity(@NonNull Context context, @NonNull BookPOJO bookPOJO,
            boolean notificationClick, boolean onPlayer) {
        Intent intent = new Intent(context, BookActivity.class);
        intent.putExtra("notificationClick", notificationClick);
        intent.putExtra(EXTRA_ON_PLAYER, onPlayer);
        String json = new GsonBuilder().serializeNulls().create().toJson(bookPOJO);
        intent.putExtra(ARG_BOOK, json);
        //one policy for every way in; a "notificationClick" extra is never a reason to skip it
        if (!ParentalControl.isAllowed(context, bookPOJO)) {

            XmlPullParser parser = context.getResources().getXml(R.xml.pin_entry);
            try {
                parser.next();
                parser.nextTag();
            } catch (Exception e) {
                Log.d(TAG, "startNewActivity: ", e);
            }

            AttributeSet attr = Xml.asAttributeSet(parser);
            PinEntryEditText editText = new PinEntryEditText(context, attr);


            AlertDialog.Builder builder = new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(context);
            builder.setTitle(R.string.enter_password)
                    .setCancelable(false)
                    .setView(editText)
                    .setNeutralButton(R.string.cancel, null)
                    .setPositiveButton(R.string.confirm, null);

            AlertDialog dialog = builder.create();
            if (context instanceof LoadBook) {
                // its blank loading screen has nothing else to show, whether the book opens or not
                dialog.setOnDismissListener(d -> ((LoadBook) context).finish());
            }
            dialog.setOnShowListener(dialogInterface -> {
                PaletteBinder.applyPaletteToDialog(dialog);
                Objects.requireNonNull(editText.getText()).clear();
                editText.requestFocus();
                Button b = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                b.setEnabled(false);
                b.setOnClickListener(view -> openWithPin(context, editText, dialog, intent));
            });

            editText.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence charSequence, int i, int i1, int i2) {

                }

                @Override
                public void onTextChanged(CharSequence charSequence, int i, int i1, int i2) {

                }

                @Override
                public void afterTextChanged(Editable editable) {
                    int size = Objects.requireNonNull(editText.getText()).toString().length();
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(size == 4);
                }
            });

            editText.setOnPinEnteredListener(str -> openWithPin(context, editText, dialog, intent));

            dialog.show();

        } else {
            context.startActivity(intent);
        }
    }

    /** Opens the book when the PIN is right; otherwise says why not (wrong, or locked for a while). */
    private static void openWithPin(@NonNull Context context, @NonNull PinEntryEditText editText,
            @NonNull AlertDialog dialog, @NonNull Intent intent) {
        ParentalControl.Verdict verdict = ParentalControl.verifyPin(context,
                Objects.requireNonNull(editText.getText()).toString());
        if (verdict.result == ParentalControl.Result.OK) {
            dialog.cancel();
            context.startActivity(intent);
        } else {
            Toast.makeText(context, ParentalControlActivity.pinMessage(context, verdict), Toast.LENGTH_SHORT).show();
            editText.getText().clear();
        }
    }

    /**
     * The player notification's content intent: the book screen from the saved book itself, no page fetch. Single
     * top, so tapping it while this book's screen is on top only brings it forward.
     */
    @NonNull
    public static Intent notificationIntent(@NonNull Context context, @NonNull BookPOJO bookPOJO) {
        Intent intent = new Intent(context, BookActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra("notificationClick", true);
        intent.putExtra(ARG_BOOK, new GsonBuilder().serializeNulls().create().toJson(bookPOJO));
        return intent;
    }

    private static void refreshActivity(@NonNull Context context, @NonNull BookPOJO bookPOJO,
            boolean notificationClick) {
        Intent intent = new Intent(context, BookActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
        intent.putExtra("notificationClick", notificationClick);
        String json = new GsonBuilder().serializeNulls().create().toJson(bookPOJO);
        intent.putExtra(ARG_BOOK, json);
        context.startActivity(intent);
        ((AppCompatActivity) context).finish();
    }


    @ProvidePresenter
    BookPresenter provideBookPresenter() {
        String json = getIntent().getStringExtra(ARG_BOOK);
        if (json == null) throw new NullPointerException();
        return new BookPresenter(BookPOJO.parceJsonToBookPojo(json), getApplicationContext());
    }

    @UnstableApi
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppThemes.apply(this, R.style.AppTheme_NoActionBar, R.style.LightAppTheme_NoActionBar,
                R.style.AppThemeBlack_NoActionBar);
        super.onCreate(savedInstanceState);
        Log.d(TAG, "onCreate: called");

        Intent intent = getIntent();
        String json = intent.getStringExtra(ARG_BOOK);
        if (json == null) throw new NullPointerException();
        mBookPOJO = BookPOJO.parceJsonToBookPojo(json);
        mFavorites = new BookFavorites(this, mBookPOJO);
        mFavorites.addListener(mFavoritesListener);

        pref = PreferenceManager
                .getDefaultSharedPreferences(this);

        UiModeManager uiModeManager = (UiModeManager) getApplicationContext().getSystemService(UI_MODE_SERVICE);
        setContentView(R.layout.activity_book);
        mButtonCollapse = findViewById(R.id.buttonCollapse);
        mTopButtonsControls = findViewById(R.id.topButtonsControls);
        mPlayer = findViewById(R.id.player);
        mTvPlayerShown = false;
        mPlayerCover = findViewById(R.id.playerCover);
        if (mPlayerCover != null) { // it takes the room the rows leave: a sliver of a cover is not worth showing
            int smallest = Math.round(link.intertop.audiobooks.CoverPlayMark.LEAST_COVER_DP
                    * getResources().getDisplayMetrics().density);
            mPlayerCover.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight,
                    oldBottom) -> {
                ((ImageView) view).setImageAlpha(bottom - top < smallest ? 0 : 255);
                if (mPlayBottom != null && mPlayBottom.getVisibility() != playInRow()) {
                    view.post(this::bindPlayButton); // not while the rows are being laid out
                }
            });
        }
        bindPlayerCover();
        TextView playerTitle = findViewById(R.id.playerBookTitle);
        if (playerTitle != null && mBookPOJO != null) {
            playerTitle.setText(mBookPOJO.getName());
        }
        TextView playerAuthor = findViewById(R.id.playerBookAuthor); // the TV's: beside the cover there is room for it
        if (playerAuthor != null && mBookPOJO != null) {
            playerAuthor.setText(link.intertop.audiobooks.policy.PersonNames.show(mBookPOJO.getAutor()));
            if (android.text.TextUtils.isEmpty(mBookPOJO.getAutor())) playerAuthor.setVisibility(View.GONE);
        }
        mPlayerHead = findViewById(R.id.playerHead);
        mPlayerColumn = findViewById(R.id.playerColumn);
        mPlayerTopRow = findViewById(R.id.playerTopRow);
        if (mPlayerTopRow != null) {
            mPlayerTopRow.setOnClickListener(view -> mPlayerCover.performClick()); // the cover's upper part
            mPlayerTopRow.setClickable(false); // the folded player's row opens it
        }
        mRadioAll = findViewById(R.id.radioAll);
        mSelectionClose = findViewById(R.id.selectionClose);
        mDelete = findViewById(R.id.delete);
        mDownland = findViewById(R.id.dowland);
        mSpeed = findViewById(R.id.player_action_speed);
        mList = findViewById(R.id.list);
        mChaptersPanel = findViewById(R.id.chaptersPanel);
        mChaptersShade = findViewById(R.id.chaptersShade);
        mChaptersTitle = findViewById(R.id.chaptersTitle);
        mNameCurent = findViewById(R.id.name_curent);
        mProgressBar = findViewById(R.id.progressBar);
        mPreviousTop = findViewById(R.id.previousTop);
        mFoldedHead = findViewById(R.id.foldedHead);
        mFoldedTitle = findViewById(R.id.foldedTitle);
        mFoldedCover = findViewById(R.id.foldedCover);
        if (mFoldedCover != null) {
            mFoldedCover.setClipToOutline(true);
            mPlayerTopRow.setBackgroundColor(link.intertop.audiobooks.widgets.PlayerStrip.background(this));
        }
        mPlayTop = findViewById(R.id.playTop);
        if (mPlayTop != null && mFoldedCover != null) {
            link.intertop.audiobooks.widgets.PlayerStrip.widen((ViewGroup) mPlayerTopRow, mPlayTop);
        }
        mTimeStart = findViewById(R.id.timeStart);
        mTimeMiddle = findViewById(R.id.timeMiddle);
        mSeekBar = findViewById(R.id.seekBar);
        mSeekTime = new SeekTimePlate(mSeekBar, R.dimen.player_seek_time);
        mTimeEnd = findViewById(R.id.timeEnd);
        mBookProgress = findViewById(R.id.bookProgress);
        mBookProgressBar = findViewById(R.id.bookProgressBar);
        mBookProgressText = findViewById(R.id.bookProgressText);
        mBookProgressPlayed = findViewById(R.id.bookProgressPlayed);
        mBookProgressLeft = findViewById(R.id.bookProgressLeft);
        mBookProgressSecond = findViewById(R.id.bookProgressSecond);
        mRewind = findViewById(R.id.rewind);
        mPreviousBottom = findViewById(R.id.previousBottom);
        mPlayBottom = findViewById(R.id.playBottom);
        mNextBottom = findViewById(R.id.nextBottom);
        mForward = findViewById(R.id.forward);

        MainActivity.setCloseApp(false);

        mNotificationClick = intent.getBooleanExtra("notificationClick", false);

        if (mBookPOJO != null && mBookPOJO.getName() != null) {
            setTitle(mBookPOJO.getName().trim());
        }

        sectionsPagerAdapter = new SectionsPagerAdapter(this, Objects.requireNonNull(mBookPOJO));
        ViewPager2 viewPager = findViewById(R.id.view_pager);
        if (savedInstanceState != null && savedInstanceState.getBoolean(KEY_SERIES)) {
            // the description tells of it, and its tab is not made again while another one is open
            sectionsPagerAdapter.showTab(SectionsPagerAdapter.SERIES);
        }
        viewPager.setAdapter(sectionsPagerAdapter);
        if (savedInstanceState != null) {
            returnToTab(viewPager, savedInstanceState.getInt(KEY_TAB, -1));
        }

        tabs = findViewById(R.id.tabs);
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        new TabLayoutMediator(tabs, viewPager, (tab, position) -> {
            tab.setText(sectionsPagerAdapter.getPageTitle(position));
            PaletteBinder.tabButton(tab);
        }).attach();
        PaletteBinder.bind(this);
        // the comments tab shows only when there are comments; its list reuses this fetch
        comentsCount = link.intertop.audiobooks.model.ComentsModel.shared(mBookPOJO.getUrl(), savedInstanceState == null)
                .observeOn(io.reactivex.android.schedulers.AndroidSchedulers.mainThread())
                .subscribe(comments -> {
                    if (!comments.isEmpty()) {
                        sectionsPagerAdapter.showComents(comments.size());
                    }
                }, e -> Log.d(TAG, "no comments tab: " + e));


        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setHomeButtonEnabled(true);
            actionBar.setDisplayHomeAsUpEnabled(true);
            actionBar.setDisplayShowTitleEnabled(false); // the book's name is on its page
        }

        if (mButtonCollapse != null && mButtonCollapse.getVisibility() != View.INVISIBLE) {
            mButtonCollapse.setVisibility(View.INVISIBLE);
        }





        // decided by the inflated layout, not the screen size: a tablet in portrait has the phones' bottom sheet too
        ViewGroup.LayoutParams playerParams = mPlayer.getLayoutParams();
        if (playerParams instanceof CoordinatorLayout.LayoutParams
                && ((CoordinatorLayout.LayoutParams) playerParams).getBehavior() instanceof BottomSheetBehavior
                && (uiModeManager == null
                || uiModeManager.getCurrentModeType() != Configuration.UI_MODE_TYPE_TELEVISION)) {
            bottomSheetBehavior = BottomSheetBehavior.from(mPlayer);


            bottomSheetBehavior.addBottomSheetCallback(
                    new BottomSheetBehavior.BottomSheetCallback() {
                        @Override
                        public void onStateChanged(@NonNull View bottomSheet, int newState) {
                            if (BottomSheetBehavior.STATE_COLLAPSED == newState) {
                                mCameForPlayer = false; // the listener went on to the book's page
                            }
                            bindDrag(newState);
                            if (actionBar != null) {
                                if (BottomSheetBehavior.STATE_COLLAPSED == newState) {
                                    mPresenter.stateCollapsed();
                                }
                            }

                            if (BottomSheetBehavior.STATE_EXPANDED == newState) {
                                if (mPlayer != null && mPlayer.getParent() instanceof View) {
                                    View parent = (View) mPlayer.getParent();
                                    parent.bringToFront();
                                    androidx.core.view.ViewCompat.setZ(parent, 32f);
                                }
                                mPresenter.stateExpanded();
                            } else {
                                mPresenter.stateElse();
                            }
                        }


                        @Override
                        public void onSlide(@NonNull View bottomSheet, float slideOffset) {
                            float alpha = 1 - slideOffset * 2;
                            showCover(slideOffset);
                            if (mTopButtonsControls != null) {
                                mTopButtonsControls.animate().alpha(alpha).setDuration(0);
                            }
                            if (mProgressBar != null) {
                                mProgressBar.animate().alpha(alpha).setDuration(0);
                            }
                            folded().animate().alpha(alpha).setDuration(0);
                            if (alpha <= 0.0) {
                                mTopButtonsControls.setVisibility(View.GONE);
                                mProgressBar.setVisibility(View.INVISIBLE);
                            } else {
                                mTopButtonsControls.setVisibility(View.VISIBLE);
                                mProgressBar.setVisibility(View.VISIBLE);
                            }

                            if (slideOffset > Consts.COLLAPS_BUTTON_VISIBLE) {
                                bindSelectionBar(true);
                                if (mButtonCollapse != null) {
                                    mButtonCollapse.setRotation(0);
                                    mButtonCollapse.setContentDescription(getString(R.string.collapse));
                                }
                                float alphaCollapse = (float) ((slideOffset - Consts.COLLAPS_BUTTON_VISIBLE)
                                        / Consts.COLLAPS_BUTTON_VISIBLE_STEP);
                                for (View view : new View[] {mButtonCollapse, mSelectionClose, mRadioAll, mDownland,
                                        mDelete, folded(), mPlayerHead}) {
                                    if (view != null) {
                                        view.animate().alpha(alphaCollapse).setDuration(0);
                                    }
                                }
                            } else {
                                showExpandHint(Math.max(0, alpha));
                                bindSelectionBar(false);
                            }
                        }
                    });
            mPlayer.setOnClickListener(
                    view -> {
                        if (BottomSheetBehavior.STATE_COLLAPSED != bottomSheetBehavior.getState()) {
                            return;
                        }
                        BookPOJO other = foldedOther();
                        if (other != null) {
                            startOnPlayer(this, other); // the bar opens the book it names, not this page's
                        } else {
                            bottomSheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                        }
                    });


            mButtonCollapse.setOnClickListener(view -> {
                if (BottomSheetBehavior.STATE_EXPANDED == bottomSheetBehavior.getState()) {
                    bottomSheetBehavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
                } else if (BottomSheetBehavior.STATE_COLLAPSED == bottomSheetBehavior.getState()) {
                    bottomSheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                }
            });
            showExpandHint(1);
        }


        // the chapter selection: all <-> none, close, and the actions, which end it
        mRadioAll.setOnClickListener(view -> mAudioAdapter.setAllSelected(!mAudioAdapter.isAllSelected()));
        mSelectionClose.setOnClickListener(view -> mAudioAdapter.endSelection());
        mDownland.setOnClickListener(view -> {
            if (mAudioAdapter.getSelectedItemsSize() > 0) {
                mPresenter.dowland(mAudioAdapter.getSelectedItems());
                mAudioAdapter.endSelection();
            }
        });

        mDelete.setOnClickListener(view -> {
            if (mAudioAdapter != null && mAudioAdapter.getSelectedItemsSize() > 0) {
                final java.util.HashSet<String> chosen = mAudioAdapter.getSelectedItems();
                new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(this)
                        .setTitle("Удаление загрузок")
                        .setMessage("Вы уверены, что хотите удалить выбранные файлы (" + chosen.size() + ")?")
                        .setPositiveButton("ОК", (dialog, which) -> {
                            mPresenter.delete(chosen);
                            mAudioAdapter.endSelection();
                        })
                        .setNegativeButton("Отмена", null)
                        .show();
            }
        });

        mAudioAdapter = new AudioAdapter();
        mAudioAdapter.setBookUrl(mBookPOJO.getUrl());
        mAudioAdapter.setListener((view, position) -> {
            openChapters(false); // chosen: the cover is back, and «Вернуться» is not over the other chapters
            bindChapterList(); // the chapter's number
            mPresenter.onItemSelected(view, position);
        });
        mAudioAdapter.setStatusListener(this::showDownloadStatus);
        mList.setAdapter(mAudioAdapter);
        mLinearLayoutManager = new LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false);
        mList.setLayoutManager(mLinearLayoutManager);
        mList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    mListScrolledAt = SystemClock.uptimeMillis();
                }
            }
        });
        mAudioAdapter.setSelectedListner(() -> {
            if (mAudioAdapter.isSelecting()) {
                openChapters(true); // and it stays open when the choice is over
            }
            bindSelectionBar(bottomSheetBehavior == null
                    || bottomSheetBehavior.getState() != BottomSheetBehavior.STATE_COLLAPSED);
            bindChapterList(); // chapters are chosen in the list: it is open meanwhile
        });
        View chaptersToggle = findViewById(R.id.chaptersToggle);
        if (chaptersToggle != null) {
            chaptersToggle.setOnClickListener(view -> toggleChapterList());
            if (mChaptersPanel != null) {
                mChaptersShade.setOnClickListener(view -> closeChapters());
                findViewById(R.id.chaptersClose).setOnClickListener(view -> openChapters(false));
                findViewById(R.id.chaptersChoose).setOnClickListener(view -> mAudioAdapter.startEmptySelection());
                findViewById(R.id.chaptersFind).setOnClickListener(view -> openChapterSearch(!mChapterSearchOpen));
            }
            if (mPlayerCover != null) {
                mCoverPlay = new link.intertop.audiobooks.CoverPlayMark(this);
                mPlayerCover.setForeground(mCoverPlay);
                mPlayerCover.setContentDescription(getString(R.string.play));
                mPlayerCover.setOnClickListener(view -> {
                    if (mPlayerCover.getImageAlpha() > 0) { // squeezed to nothing, it is no button
                        mCoverPlay.press();
                        mPresenter.buttomPlayClick(view);
                    }
                });
                new SwitchBookHold().attach(mPlayerCover);
                bindCoverGlow(chaptersToggle);
            }
        }
        bindChapterList();


        mSeekBar.setMax(100);
        if (mProgressBar != null) {
            mProgressBar.setMax(100);
        }

        if (mSeekBar instanceof TvSeekBar) {
            // --- Логика для ТВ ---
            // Безопасно приводим тип и устанавливаем кастомный слушатель
            ((TvSeekBar) mSeekBar).setOnSeekBarChangedByUserListener(new TvSeekBar.OnSeekBarChangedByUserListener() {
                @Override
                public void onProgressChangedByUser(TvSeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) {
                        // Этот код сработает ОДИН РАЗ, когда фокус уйдет с SeekBar на ТВ
                        mPresenter.seekChange(progress);
                        mSeekTime.hideIn(SEEK_TIME_LINGER_MS); // a short press would only flash it
                    }
                }

                @Override
                public void onAdjusting(TvSeekBar seekBar, int progress) {
                    mSeekTime.show(progress, seekBar.getMax());
                }
            });
        } else {
            // --- Логика для Телефона ---
            // Если это обычный SeekBar, устанавливаем стандартный слушатель
            mSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser && mSeekDragging) {
                        mSeekTime.show(progress, seekBar.getMax());
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                    // the drag wins over a button held meanwhile
                    if (mActiveSeekHold != null) {
                        mActiveSeekHold.finish(false);
                    }
                    mSeekDragging = true;
                    mSeekTime.show(seekBar.getProgress(), seekBar.getMax());
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    // Этот код сработает, когда пользователь отпустит палец от SeekBar на телефоне
                    mSeekTime.hide();
                    if (!mSeekDragging) {
                        return; // the chapter ended under the finger: the place was meant in it, not in the next one
                    }
                    mSeekDragging = false;
                    mSeekCommitTarget = seekBar.getProgress();
                    mSeekCommitAt = SystemClock.uptimeMillis();
                    mPresenter.seekChange(mSeekCommitTarget);
                }
            });
        }


        if (mPlayTop != null) {
            mPlayTop.setOnClickListener(view -> mPresenter.buttomPlayClick(view));
            new SwitchBookHold().attach(mPlayTop);
        }
        //icons and descriptions of these two follow the setting in onResume
        if (mPreviousTop != null) {
            mPreviousTop.setVisibility(getResources().getBoolean(R.bool.player_folded_back) ? View.VISIBLE : View.GONE);
            mPreviousTop.setOnClickListener(view -> mPresenter.buttomRewindClick(view));
            new SeekHold(mPreviousTop, false);
        }
        mPlayBottom.setOnClickListener(view -> mPresenter.buttomPlayClick(view));
        new SwitchBookHold().attach(mPlayBottom);
        mPreviousBottom.setOnClickListener(view -> jumpChapter(view, false));
        mNextBottom.setOnClickListener(view -> jumpChapter(view, true));
        mRewind.setOnClickListener(view -> mPresenter.buttomRewindClick(view));
        mForward.setOnClickListener(view -> mPresenter.buttomForwardClick(view));
        new SeekHold(mRewind, false);
        new SeekHold(mForward, true);
        bindLongSeek();
        if (mSpeed != null) {
            mSpeed.setOnClickListener(v -> mPresenter.buttonSpeedClick(v, true));
        }
        findViewById(R.id.player_action_timer).setOnClickListener(v -> showSleepTimer(!Tv.is(this)));
        findViewById(R.id.player_action_equalizer).setOnClickListener(v -> performPlayerAction(R.id.equalizer));
        findViewById(R.id.player_action_car).setOnClickListener(v -> performPlayerAction(R.id.car_mode));
        if (link.intertop.audiobooks.util.Tv.is(this)) {
            // a car mode on a living-room TV is nonsense: its place is the button that blacks the screen out
            mScreenOff = new link.intertop.audiobooks.util.ScreenOff(this);
            com.google.android.material.button.MaterialButton screenOff = findViewById(R.id.player_action_car);
            screenOff.setIconResource(R.drawable.ic_screen_off);
            screenOff.setContentDescription(getString(R.string.screen_off));
            if (screenOff instanceof link.intertop.audiobooks.PlayerAction) { // a box that does not say it is a TV
                screenOff.setText(R.string.player_label_screen);
            }
            screenOff.setOnClickListener(v -> mScreenOff.show());
        }
        findViewById(R.id.player_action_bookmark).setOnClickListener(v -> addBookmarkHere());
        findViewById(R.id.player_action_bookmark).setOnLongClickListener(v -> {
            showBookmarks(!Tv.is(this)); // a remote has no thumb to spare: on a TV in the middle
            return true;
        });
        ViewCompat.replaceAccessibilityAction(findViewById(R.id.player_action_bookmark),
                AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
                getString(R.string.bookmarks_all), null);
        setUpChapterSearch();
        if (getIntent().getBooleanExtra(EXTRA_ON_PLAYER, false)) { // the book playing now: its player, not its page
            if (Tv.is(this)) {
                showTvPlayer(true);
            } else if (savedInstanceState != null) {
                mCameForPlayer = savedInstanceState.getBoolean(KEY_CAME_FOR_PLAYER); // turned
            } else if (bottomSheetBehavior != null) {
                mCameForPlayer = true;
                mPresenter.stateExpanded(); // onResume pulls it out
            }
        }
        getSystemService(AUDIO_SERVICE);




        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (mAudioAdapter.isSelecting()) {
                    mAudioAdapter.endSelection();
                    return;
                }
                if (mChaptersOpen) {
                    openChapters(false);
                    return;
                }
                View nextBook = findViewById(R.id.nextBook);
                if (mTvPlayerShown && nextBook != null && nextBook.hasFocus()) {
                    mPresenter.answerNextBook(); // Back on the card closes the card
                    return;
                }
                if (mTvPlayerShown) {
                    showTvPlayer(false);
                    return;
                }
                if (bottomSheetBehavior != null && !mCameForPlayer
                        && bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_EXPANDED) {
                    bottomSheetBehavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
                    return;
                }

                // only a book alone in its task starts the main screen; screens below it are returned to
                if (mNotificationClick && isTaskRoot()) {
                    Intent intent = new Intent(BookActivity.this, MainActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    intent.putExtra("notificationClick", true);
                    startActivity(intent);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                    setEnabled(true);
                }
            }
        });



    }

    /**
     * The player's cover, shown above the chapters: the book's cover, the mask the parental control puts on it, or the
     * default cover of a site whose covers are never requested. A book with no cover at all keeps the cover's room
     * with nothing but the play button in it: it is the room that holds the buttons at the bottom of the screen.
     */
    private void bindPlayerCover() {
        if (mPlayerCover == null) {
            return;
        }
        mFoldedCovered = null;
        bindFolded();
        String photo = CustomCover.of(mBookPOJO);
        String bookUrl = mBookPOJO == null ? null : mBookPOJO.getUrl();
        boolean empty = photo == null || photo.trim().isEmpty();
        if (empty || DefaultCover.replaces(photo)) {
            mPlayerCover.setVisibility(View.VISIBLE);
            mCoverTells = false;
            mPlayerCover.setImageDrawable(DefaultCover.drawable(this, bookUrl));
            return;
        }
        mPlayerCover.setVisibility(View.VISIBLE);
        // decoded for the largest the cover gets, with the chapters folded away: the view's own size grows later
        int size = Math.min(getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels);
        Drawable mask = ParentalControl.coverMask(this, mBookPOJO);
        mCoverTells = mask == null;
        if (mask != null) {
            Glide.with(this).load(mask).into(mPlayerCover);
        } else if (photo.startsWith("content://")) {
            Glide.with(this).load(Uri.parse(photo)).override(size).into(mPlayerCover);
        } else if (photo.startsWith("/") || photo.contains(":\\")) {
            Glide.with(this).load(new java.io.File(photo)).override(size).into(mPlayerCover);
        } else {
            // through the app's own network, as the book's page: Glide has its own, which gives up where this one gets in
            Picasso.get().load(photo).resize(size, size).centerInside().onlyScaleDown().into(mPlayerCover);
        }
    }

    /** The fields around the cover take its colours, up to the top of the screen and down to the chapters' row. */
    private void bindCoverGlow(@NonNull View chaptersToggle) {
        CoordinatorLayout screen = findViewById(R.id.coordinatorLayout);
        if (bottomSheetBehavior == null || screen == null
                || !(mPlayerCover instanceof link.intertop.audiobooks.PlayerCover)) {
            return;
        }
        link.intertop.audiobooks.CoverGlow glow = new link.intertop.audiobooks.CoverGlow(
                link.intertop.audiobooks.PaletteBinder.background(this));
        mCoverGlow = glow;
        mPlayer.setBackground(glow);
        screen.setStatusBarBackground(glow.statusBar());
        getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT); // the screen draws there itself
        ((link.intertop.audiobooks.PlayerCover) mPlayerCover).setOnPicture(picture -> {
            glow.setPicture(picture);
            bindCoverRise();
        });
        android.graphics.Rect place = new android.graphics.Rect();
        mPlayer.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            place.set(0, 0, 0, 0);
            mPlayer.offsetDescendantRectToMyCoords(underCover(), place);
            int end = place.top;
            place.set(0, 0, mPlayerCover.getWidth(), mPlayerCover.getHeight());
            mPlayer.offsetDescendantRectToMyCoords(mPlayerCover, place);
            androidx.core.view.WindowInsetsCompat insets =
                    androidx.core.view.ViewCompat.getRootWindowInsets(mPlayer);
            int above = insets == null ? 0
                    : insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top;
            boolean seen = mPlayerCover.getVisibility() == View.VISIBLE && mPlayerCover.getImageAlpha() > 0;
            glow.setPlace(above, place.top, seen ? place.bottom : place.top, end);
            int state = bottomSheetBehavior.getState(); // a restored player opens without sliding
            if (state == BottomSheetBehavior.STATE_EXPANDED || state == BottomSheetBehavior.STATE_COLLAPSED) {
                showCover(state == BottomSheetBehavior.STATE_EXPANDED ? 1 : 0);
            }
            boolean raised = mPlayerColumn != null && mPlayerColumn.isRaised();
            if (raised != mCoverRaised) {
                mCoverRaised = raised;
                view.post(() -> bindSelectionBar(mBarShown)); // not while the rows are being laid out
            }
            view.post(this::bindCoverRise); // the download's row may have come or gone
        });
    }

    /** The cover and its colours, in a player pulled out by {@code slide}: in the folded one its top row is over them. */
    private void showCover(float slide) {
        if (mCoverGlow != null) {
            mCoverGlow.setSlide(slide);
            mPlayerCover.setAlpha(Math.max(0, Math.min(1, slide * 2))); // as the folded player's row goes
            if (mPlayerTopRow != null && mPlayerTopRow.getBackground() != null) {
                mPlayerTopRow.getBackground().setAlpha(Math.round(255 * Math.max(0, Math.min(1, 1 - slide * 2))));
            }
        }
        if (mChaptersPanel != null) { // opened for a choice of chapters, it comes with the player
            ((PlayerFrame) findViewById(R.id.player)).slideChapters(Math.max(0, Math.min(1, slide * 2 - 1)));
        }
    }

    /**
     * Gives the cover the place of the top row, whose book's name is on it. The row is needed while another book plays
     * or the cover does not tell the book.
     */
    private void bindCoverRise() {
        if (mPlayerColumn == null || mCoverGlow == null || mPlayerTopRow == null) {
            return;
        }
        boolean free = mCoverTells && mPlayerCover.getDrawable() != null && !isOtherBookInPlayer();
        mPlayerColumn.setRise(free ? mPlayerTopRow.getHeight() : 0);
    }

    @Override
    public void stateCollapsed() {
        if (mTopButtonsControls != null && mTopButtonsControls.getVisibility() != View.GONE) {
            mTopButtonsControls.setVisibility(View.GONE);
        }
        if (mProgressBar != null && mProgressBar.getVisibility() != View.VISIBLE) {
            mProgressBar.setVisibility(
                    View.VISIBLE);
        }
        if (bottomSheetBehavior != null) {
            showExpandHint(1);
        } else if (mButtonCollapse != null && mButtonCollapse.getVisibility() != View.INVISIBLE) {
            mButtonCollapse.setVisibility(View.INVISIBLE);
        }

        mAudioAdapter.endSelection();
        openChapters(false);
        bindSelectionBar(false);
        broadcastSend(new Intent(Broadcast_SHOW_TITLE));
    }

    @UnstableApi
    @Override
    public void stateExpanded() {
        if (mButtonCollapse != null) {
            mButtonCollapse.setRotation(0);
            mButtonCollapse.setContentDescription(getString(R.string.collapse));
        }
        if (mTopButtonsControls != null && mTopButtonsControls.getVisibility() != View.GONE) {
            mTopButtonsControls.setVisibility(View.GONE);
        }
        if (mProgressBar != null && mProgressBar.getVisibility() != View.INVISIBLE) {
            mProgressBar.setVisibility(
                    View.INVISIBLE);
        }
        if (mButtonCollapse != null && mButtonCollapse.getVisibility() != View.VISIBLE
                && !mAudioAdapter.isSelecting()) {
            mButtonCollapse.setVisibility(View.VISIBLE);
        }
        bindSelectionBar(true);

        // the opened player shows the playing chapter first, wherever the list was left
        int selected = mAudioAdapter.getIndexSelected();
        int row = selected == -1 ? -1 : mAudioAdapter.displayOf(selected);
        if (row != -1 && !mAudioAdapter.isSelecting()) {
            mLinearLayoutManager.scrollToPositionWithOffset(row, 0);
        }

    }

    @Override
    public void stateElse() {
        if (mTopButtonsControls != null) {
            mTopButtonsControls.setVisibility(View.VISIBLE);
        }
        if (mProgressBar != null) {
            mProgressBar.setVisibility(View.VISIBLE);
        }
    }

    /** The favourites of this book and its people; the description and the cover's sheet use it too. */
    @NonNull
    public BookFavorites favorites() {
        return mFavorites;
    }

    /** The book or one of its people was marked or unmarked: the toolbar's items follow. */
    private void onBookFavoritesChanged() {
        if (mMenu != null && bindFavoriteItems(mMenu)) {
            rebuildMenu(); //an author or reader item came or went: the toolbar is laid out anew
        }
    }

    /** invalidateOptionsMenu; a remote's focus on the toolbar's speed text goes to the rebuilt menu's new one. */
    private void rebuildMenu() {
        // left on the old view, the focus would drop to the toolbar's Up arrow
        MenuItem speed = mMenu == null ? null : mMenu.findItem(R.id.playbackSpeed);
        mSpeedFocused = speed != null && speed.getActionView() != null && speed.getActionView().isFocused();
        invalidateOptionsMenu();
    }

    /**
     * The book's add/remove pair, and the author and reader items: checked (filled icon) when a person of the field
     * is a favourite, hidden when the book names nobody. True when one of these two was shown or hidden.
     */
    private boolean bindFavoriteItems(@NonNull Menu menu) {
        boolean book = mFavorites.isBook();
        menu.findItem(R.id.addFavorite).setVisible(!book);
        menu.findItem(R.id.removeFavorite).setVisible(book);
        return bindPersonItem(menu.findItem(R.id.favoriteAuthor), FavoritePeople.AUTHOR, R.drawable.ic_favorite_author,
                R.drawable.ic_favorite_author_on)
                | bindPersonItem(menu.findItem(R.id.favoriteReader), FavoritePeople.READER,
                R.drawable.ic_favorite_reader, R.drawable.ic_favorite_reader_on);
    }

    private boolean bindPersonItem(@NonNull MenuItem item, int kind, int offIcon, int onIcon) {
        boolean shown = !mFavorites.people(kind).isEmpty();
        boolean changed = item.isVisible() != shown;
        item.setVisible(shown);
        boolean on = mFavorites.any(kind);
        if (item.isChecked() != on) {
            item.setChecked(on);
            item.setIcon(on ? onIcon : offIcon);
        }
        return changed;
    }

    /**
     * The author or reader item: one person is toggled at once, with a snackbar that can undo it; several are listed
     * in the favourites sheet, one row each.
     */
    private void togglePerson(int kind) {
        List<String> people = mFavorites.people(kind);
        if (people.size() > 1) {
            mFavorites.showSheet(this);
            return;
        }
        if (people.isEmpty()) {
            return;
        }
        String name = people.get(0);
        boolean on = mFavorites.toggle(kind, name);
        Snackbar bar = Bars.make(snackbarHost(),
                getString(on ? R.string.book_fav_added : R.string.book_fav_removed,
                        link.intertop.audiobooks.policy.PersonNames.show(name)), Snackbar.LENGTH_LONG)
                .setAction(R.string.undo, v -> mFavorites.undo(kind, name));
        showBar(bar);
    }

    /** This book's mark changed (here, its undo, the player's start, a cloud sync): the ⋮ item follows. */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener mListenedMarks =
            (prefs, url) -> {
                if (mBookPOJO != null && url != null && url.equals(mBookPOJO.getUrl())) {
                    invalidateOptionsMenu();
                }
            };

    private final CustomCover.Listener mCustomCover = key -> {
        if (mBookPOJO != null && CustomCover.isOf(key, mBookPOJO.getUrl())) {
            bindPlayerCover();
        }
    };

    /** This book's speed or pitch changed by a sync, or by the player's controls (a launcher widget). */
    private final BookSound.Listener mBookSound = key -> {
        if (mBookPOJO != null && BookSound.isOf(key, mBookPOJO.getUrl())) {
            showSpeed(bookSpeed());
        }
    };

    /** This book's speed ({@link BookSound}). */
    private float bookSpeed() {
        return BookSound.speed(mBookPOJO == null ? null : mBookPOJO.getUrl());
    }

    /** The mark was taken off on this page: its item stays, whether or not the book was played to its end. */
    private boolean mUnmarkedHere;

    /** The ⋮ item of the listened mark: its title by the mark, hidden for a book played to its end without one. */
    private void bindListenedItem(@NonNull Menu menu) {
        MenuItem item = menu.findItem(R.id.markListened);
        String url = mBookPOJO == null ? null : mBookPOJO.getUrl();
        if (item == null) {
            return;
        }
        boolean playedToEnd = false;
        for (Fragment fragment : getSupportFragmentManager().getFragments()) {
            if (fragment instanceof link.intertop.audiobooks.fragment.DescriptionBookFragment) {
                playedToEnd |= ((link.intertop.audiobooks.fragment.DescriptionBookFragment) fragment).playedToEnd();
            }
        }
        int shown = url == null || url.isEmpty() ? ListenedMarks.MENU_NONE
                : ListenedMarks.menuItem(ListenedMarks.isMarked(this, url), playedToEnd && !mUnmarkedHere);
        item.setVisible(shown != ListenedMarks.MENU_NONE);
        item.setTitle(shown == ListenedMarks.MENU_UNMARK ? R.string.book_mark_unlistened : R.string.book_mark_listened);
    }

    /** The mark and, with it, the offer of the next book in the player. */
    private void setListened(@NonNull String url, boolean listened) {
        if (listened) {
            ListenedMarks.mark(this, url);
            link.intertop.audiobooks.model.NextBook.offerAfter(this, url);
        } else {
            ListenedMarks.unmark(this, url);
            link.intertop.audiobooks.model.NextBook.withdraw(this, url);
        }
        mPresenter.refreshNextBook();
    }

    /**
     * Marks the book listened or takes the mark off; the place in the book is not touched, nor is the playback: a
     * playing book plays on and loses the mark at its next explicit start. The time line follows by its listener.
     */
    private void toggleListened() {
        String url = mBookPOJO == null ? null : mBookPOJO.getUrl();
        if (url == null || url.isEmpty()) {
            return;
        }
        boolean marked = !ListenedMarks.isMarked(this, url);
        // a book played to its end keeps the item after its mark comes off: on a TV it is the only undo
        mUnmarkedHere = !marked;
        setListened(url, marked);
        Snackbar bar = Bars.make(snackbarHost(),
                marked ? R.string.book_marked_listened : R.string.book_marked_unlistened, Snackbar.LENGTH_LONG);
        if (!Tv.is(this)) {
            // a remote cannot press a bar: on a TV the opposite item in the same menu is the undo
            bar.setAction(R.string.undo, v -> setListened(url, !marked));
        }
        showBar(bar);
    }

    /** The speed item: "Скорость · 1,5×" in the overflow, the text "1,5×" on the toolbar; opens the speed dialog. */
    private void bindSpeedItem(@NonNull Menu menu) {
        MenuItem item = menu.findItem(R.id.playbackSpeed);
        String speed = BookPresenter.speedText(bookSpeed());
        item.setTitle(getString(R.string.book_toolbar_speed, speed));
        View action = item.getActionView();
        if (action instanceof TextView) {
            ((TextView) action).setText(speed);
            action.setContentDescription(getString(R.string.book_toolbar_speed_desc, speed));
            action.setOnClickListener(v -> mPresenter.buttonSpeedClick(mSpeed, false));
        }
    }

    /** The player's speed chip: icon + "1,5×", opening the speed dialog. */
    private void bindSpeedButton() {
        if (mSpeed == null) {
            return;
        }
        String speed = BookPresenter.speedText(bookSpeed());
        mSpeed.setText(speed);
        mSpeed.setContentDescription(getString(R.string.book_toolbar_speed_desc, speed));
        showAtWork(mSpeed, bookSpeed() != 1f || BookSound.pitch(mBookPOJO == null ? null : mBookPOJO.getUrl()) != 0f
                || link.intertop.audiobooks.policy.BookSkip.isSet(mBookPOJO == null ? null : mBookPOJO.getUrl())
                || androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
                        .getBoolean(link.intertop.audiobooks.service.SkipSilenceProcessor.PREF, false));
    }

    @Override
    public void showSpeed(float speed) {
        bindSpeedButton();
        if (mMenu != null) {
            bindSpeedItem(mMenu);
        }
        if (mBookPOJO != null && mBookPOJO.getUrl() != null) {
            BookProgress.refresh(mBookPOJO.getUrl()); // the description's time left is at this speed
        }
    }


    public void showSiries() {
        sectionsPagerAdapter.showTab(SectionsPagerAdapter.SERIES);
        String url = mBookPOJO == null ? null : mBookPOJO.getUrl();
        if (url != null && url.equals(sSeriesTabFor)) {
            sSeriesTabFor = null;
            getWindow().getDecorView().post(this::showSeriesTab); // after the tab is in place
        }
    }

    /** The book whose page opens at its series tab once the series is known (a followed series' row); or null. */
    @Nullable
    private static volatile String sSeriesTabFor;

    /** Opens the book at {@code bookUrl} at its series tab: as LoadBook opens a link, then the tab once it shows. */
    public static void openSeries(@NonNull Context context, @NonNull String bookUrl) {
        String url = link.intertop.audiobooks.Url.canonical(bookUrl);
        sSeriesTabFor = url;
        if (url.equals(showingView)) {
            // the book's screen is under this one (LoadBook would only close): it comes up, at its series tab
            context.startActivity(new Intent(context, BookActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            return;
        }
        context.startActivity(new Intent(context, LoadBook.class).putExtra("url", bookUrl));
    }

    @Override
    public void showOtherSource() {
        sectionsPagerAdapter.setArtistPOJO(mPresenter.getOtherArtistPOJOS());
        sectionsPagerAdapter.showTab(SectionsPagerAdapter.OTHER_SOURCE);
    }

    /** The description says other narrations exist: the presenter loads them and shows the tab only if any. */
    public void loadOtherArtist() {
        mPresenter.loadOtherArtists();
    }

    /** The description already found the other narrations: shown through the presenter's view state, not searched again. */
    public void otherArtistsFound(@NonNull ArrayList<OtherArtistPOJO> artists) {
        mPresenter.otherArtistsLoaded(artists);
    }

    @Override
    public void showOtherArtist(@NonNull ArrayList<OtherArtistPOJO> artists) {
        sectionsPagerAdapter.setOtherArtists(artists);
        sectionsPagerAdapter.showTab(SectionsPagerAdapter.OTHER_ARTIST);
    }

    @UnstableApi
    @Override
    public boolean onOptionsItemSelected(MenuItem menuItem) {
        int id = menuItem.getItemId();
        if (id == R.id.addFavorite || id == R.id.removeFavorite) {
            mFavorites.toggleBook();
            return true;
        } else if (id == R.id.favoriteAuthor || id == R.id.favoriteReader) {
            togglePerson(id == R.id.favoriteAuthor ? FavoritePeople.AUTHOR : FavoritePeople.READER);
            return true;
        } else if (id == R.id.toShelf) {
            if (mBookPOJO != null) {
                link.intertop.audiobooks.dialogs.ShelfDialog.pick(this, java.util.Collections.singletonList(mBookPOJO),
                        mFavorites::refresh);
            }
            return true;
        } else if (id == R.id.bookmarks) {
            showBookmarks();
            return true;
        } else if (id == R.id.bookNoteItem) {
            link.intertop.audiobooks.dialogs.BookNoteDialogFragment.open(getSupportFragmentManager(),
                    mBookPOJO == null ? null : mBookPOJO.getUrl());
            return true;
        } else if (id == R.id.markListened) {
            toggleListened();
            return true;
        } else if (id == R.id.changeCover) {
            if (mBookPOJO != null && getSupportFragmentManager().findFragmentByTag(CoverSheet.TAG) == null) {
                CoverSheet.newInstance(mBookPOJO).show(getSupportFragmentManager(), CoverSheet.TAG);
            }
            return true;
        } else if (id == R.id.playbackSpeed) {
            //the player's own speed button is the dialog's anchor: a view of this screen's theme, not the toolbar's
            mPresenter.buttonSpeedClick(mSpeed, false);
            return true;
        } else if (id == R.id.sleep_timer) {
            showSleepTimer(false);
            return true;
        }
        if (id == android.R.id.home) {
            if (mNotificationClick && isTaskRoot()) {
                Intent intent = new Intent(this, MainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                intent.putExtra("notificationClick", true); // as Back does: not a launch, no last book over it
                startActivity(intent);
            } else {
                finish();
            }
        } else if (menuItem.getItemId() == R.id.download_delete) {
            openDownloadSelection();
        }

        mPresenter.onOptionsMenuItemSelected(menuItem);
        return (super.onOptionsItemSelected(menuItem));
    }

    /** The description's listen button acts on this book, even while the bottom player holds another. */
    public void playThisBook() {
        mPresenter.playThisBook();
        if (Tv.is(this)) {
            showTvPlayer(true);
        }
    }

    /**
     * On a TV the book's page and the player are two screens: the page chooses (listen, favourites, bookmarks,
     * download), the player listens (the whole screen, the focus on Play). Back from the player returns to the page.
     */
    public void showTvPlayer(boolean shown) {
        View appBar = findViewById(R.id.appBar);
        View pager = findViewById(R.id.view_pager);
        if (mPlayer == null || appBar == null || pager == null) {
            return;
        }
        mTvPlayerShown = shown;
        // the side buttons are for the touch: the remote winds with «left»/«right» on Play and changes the chapter by
        // the list or the media keys, so the focus never lands on a button it cannot leave
        for (int id : new int[] {R.id.rewind, R.id.forward, R.id.previousBottom, R.id.nextBottom, R.id.rewindLong,
                R.id.forwardLong}) {
            View side = findViewById(id);
            if (side != null) {
                side.setFocusable(!shown);
            }
        }
        mPlayer.setVisibility(shown ? View.VISIBLE : View.GONE);
        appBar.setVisibility(shown ? View.GONE : View.VISIBLE);
        pager.setVisibility(shown ? View.GONE : View.VISIBLE);
        if (shown && mList != null && mLinearLayoutManager != null && !mAudioAdapter.isSelecting()) {
            showPlayingChapter(); // the opened player shows the playing chapter first, wherever the list was left
        }
        View listen = findViewById(R.id.btnListenBook);
        View target = shown ? findViewById(R.id.playBottom) : listen != null ? listen : pager;
        if (target != null) {
            target.post(target::requestFocus);
        }
    }

    private void performPlayerAction(int id) {
        mPresenter.onPlayerActionSelected(id);
    }

    /** Opens the bottom player sheet and begins chapter selection for download or deletion. */
    public void openDownloadSelection() {
        if (bottomSheetBehavior != null &&
                bottomSheetBehavior.getState() != BottomSheetBehavior.STATE_EXPANDED) {
            bottomSheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
        if (mAudioAdapter != null) {
            mAudioAdapter.startSelection();
        }
    }

    /** A mark the service stored: said with its place, and «Все закладки», where it is first and has its «Заметка». */
    private final BroadcastReceiver bookmarkAdded = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String name = intent.getStringExtra("name");
            String time = intent.getStringExtra("time");
            String url = intent.getStringExtra("url");
            String bookName = intent.getStringExtra("bookName");
            int id = intent.getIntExtra("id", -1);
            String chapter = name != null && !name.isEmpty() && android.text.TextUtils.isDigitsOnly(name)
                    ? getString(R.string.player_chapter_number, name) : (name == null ? "" : name);
            // a mark of the book playing, which may not be the one open: then its book is named
            boolean other = url != null && mBookPOJO != null && !url.equals(mBookPOJO.getUrl());
            String text = other
                    ? getString(R.string.bookmark_added_other, chapter, time, bookName == null ? "" : bookName)
                    : getString(R.string.bookmark_added, chapter, time);
            Snackbar bar = Bars.make(snackbarHost(), text, Snackbar.LENGTH_LONG)
                    .setDuration(6000);
            if (other && id >= 0) {
                bar.setAction(R.string.bookmark_note, v -> BookmarksDialogFragment.editNote(BookActivity.this, id, null));
            } else if (!other) {
                bar.setAction(R.string.bookmarks_all, v -> showBookmarks(!Tv.is(BookActivity.this)
                        && snackbarHost() == mPlayer));
            }
            showBar(bar);
        }
    };

    private final BroadcastReceiver nextBookChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            mPresenter.refreshNextBook();
        }
    };

    /** The card over the controls: the next book of the series, once this one is finished. */
    @Override
    public void showNextBook(@Nullable link.intertop.audiobooks.model.NextBook next) {
        View card = findViewById(R.id.nextBook);
        if (card == null) {
            return;
        }
        boolean focused = card.hasFocus();
        card.setVisibility(next == null ? View.GONE : View.VISIBLE);
        if (Tv.is(this)) {
            // the list and the progress name each other as neighbours: the card stands between them while it is shown
            mList.setNextFocusDownId(next == null ? R.id.seekBar : R.id.nextBookListen);
            mSeekBar.setNextFocusUpId(next == null ? R.id.list : R.id.nextBookListen);
        }
        if (next == null) {
            if (focused) {
                mPlayBottom.requestFocus();
            }
            return;
        }
        ((TextView) findViewById(R.id.nextBookName)).setText(getString(R.string.next_book_name, next.number, next.name));
        TextView note = findViewById(R.id.nextBookNote);
        note.setText(next.several ? R.string.next_book_several : R.string.next_book_held);
        note.setVisibility(next.several || next.held ? View.VISIBLE : View.GONE);
        TextView listen = findViewById(R.id.nextBookListen);
        listen.setText(next.several ? R.string.select : R.string.action_listen);
        listen.setOnClickListener(v -> {
            if (next.several) {
                showSeriesTab();
                return;
            }
            mPresenter.answerNextBook();
            link.intertop.audiobooks.model.NextBook.playOnOpen(next.url);
            startActivity(new Intent(this, LoadBook.class).putExtra("url", next.url));
        });
        View open = findViewById(R.id.nextBookOpen);
        open.setVisibility(next.several ? View.GONE : View.VISIBLE);
        open.setOnClickListener(v -> startActivity(new Intent(this, LoadBook.class).putExtra("url", next.url)));
        findViewById(R.id.nextBookClose).setOnClickListener(v -> mPresenter.answerNextBook());
        View focus = getCurrentFocus();
        if (mTvPlayerShown && (focus == null || focus == mPlayBottom)) {
            listen.post(listen::requestFocus);
        }
    }

    /**
     * Comes back to the tab of {@code kind}: the pager remembers its number only, and that is another one until all the
     * tabs before it are shown again. Not when the listener has gone to another tab meanwhile.
     */
    private void returnToTab(@NonNull ViewPager2 pager, int kind) {
        mTabToReturn = kind;
        sectionsPagerAdapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onItemRangeInserted(int start, int count) {
                pager.post(() -> openTabToReturn()); // after the tab is in place
            }
        });
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageScrollStateChanged(int state) {
                if (state != ViewPager2.SCROLL_STATE_IDLE) {
                    mTabToReturn = -1;
                }
            }
        });
    }

    private void openTabToReturn() {
        int position = mTabToReturn < 0 ? -1 : sectionsPagerAdapter.positionOfKind(mTabToReturn);
        ViewPager2 pager = findViewById(R.id.view_pager);
        if (position >= 0 && pager != null) {
            mTabToReturn = -1;
            pager.setCurrentItem(position, false);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(KEY_CAME_FOR_PLAYER, mCameForPlayer);
        ViewPager2 pager = findViewById(R.id.view_pager);
        if (pager != null && sectionsPagerAdapter != null) {
            outState.putInt(KEY_TAB, mTabToReturn >= 0 ? mTabToReturn : sectionsPagerAdapter.kindAt(pager.getCurrentItem()));
            outState.putBoolean(KEY_SERIES, sectionsPagerAdapter.positionOfKind(SectionsPagerAdapter.SERIES) >= 0);
        }
    }

    @Override
    protected void onRestoreInstanceState(@NonNull Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        openTabToReturn();
    }

    /** The book's page at its series tab, with the player out of the way. */
    private void showSeriesTab() {
        if (mTvPlayerShown) {
            showTvPlayer(false);
        } else if (bottomSheetBehavior != null) {
            bottomSheetBehavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
        }
        setTabPostion(getString(R.string.tab_text_3));
    }

    private int mTvUndoChapter;
    private long mTvUndoMs;
    private long mTvUndoUntil;
    private boolean mTvMenuTaken;

    @Override
    public void showSeekUndo(int chapter, long positionMs, String chapterName) {
        String name = chapterName == null ? "" : chapterName;
        String chapterText = !name.isEmpty() && android.text.TextUtils.isDigitsOnly(name)
                ? getString(R.string.player_chapter_number, name) : name;
        String text = getString(R.string.seek_undo, Bookmarks.time(positionMs), chapterText);
        if (Tv.is(this)) {
            // the remote cannot press a bar: its «Меню» key is the undo, for as long as the bar is shown
            mTvUndoChapter = chapter;
            mTvUndoMs = positionMs;
            mTvUndoUntil = android.os.SystemClock.elapsedRealtime() + 8000;
            text = getString(R.string.seek_undo_tv, text);
        }
        Snackbar bar = Bars.make(snackbarHost(), text, 8000)
                .setAction(R.string.seek_undo_action, v -> mPresenter.undoSeek(chapter, positionMs));
        showBar(bar);
    }

    /** A message with "Отменить" from one of the tabs, above the collapsed player as this screen's own are. */
    public void showUndoable(@NonNull String text, @NonNull Runnable undo) {
        Snackbar bar = Bars.make(snackbarHost(), text, Snackbar.LENGTH_LONG)
                .setAction(R.string.undo, v -> undo.run())
                .setTextMaxLines(3); // a series' name runs long: on one line the message was cut before its end
        showBar(bar);
    }

    /** Over the folded player, which is drawn over the screen's bottom; in the open one over its chapter, time and buttons. */
    private void showBar(@NonNull Snackbar bar) {
        int state = bottomSheetBehavior == null ? BottomSheetBehavior.STATE_HIDDEN : bottomSheetBehavior.getState();
        if (state == BottomSheetBehavior.STATE_COLLAPSED) {
            bar.setAnchorView(mPlayer);
        } else if (state == BottomSheetBehavior.STATE_EXPANDED && mPlayerColumn != null && mTimeStart != null) {
            bar.setAnchorView(underCover());
        }
        bar.show();
    }

    /** The player's own layer is drawn over the screen: a bar made on the screen would be hidden behind the open player. */
    private View snackbarHost() {
        boolean open = bottomSheetBehavior != null && mPlayer != null
                && bottomSheetBehavior.getState() != BottomSheetBehavior.STATE_COLLAPSED
                && bottomSheetBehavior.getState() != BottomSheetBehavior.STATE_HIDDEN;
        return open || mTvPlayerShown ? mPlayer : findViewById(R.id.view_pager);
    }

    /** Marks the place the player is at; with nothing loaded there is no place to mark. */
    @Override
    public void addBookmarkHere() {
        if (MediaPlayerService.currentBookUrl() == null) {
            showToast(R.string.bookmark_none_playing);
            return;
        }
        broadcastSend(new Intent(BookPresenter.Broadcast_ADD_BOOKMARK));
    }

    /** The book's bookmarks: from the menu and the button of a TV's page. */
    public void showBookmarks() {
        showBookmarks(false);
    }

    /** {@code fromPlayer}: over the player's «Закладка» button, not in the middle of the screen. */
    public void showBookmarks(boolean fromPlayer) {
        if (mBookPOJO == null || mBookPOJO.getUrl() == null || isFinishing()
                || getSupportFragmentManager().findFragmentByTag(BookmarksDialogFragment.TAG) != null) {
            return;
        }
        BookmarksDialogFragment.newInstance(mBookPOJO.getUrl(), fromPlayer)
                .show(getSupportFragmentManager(), BookmarksDialogFragment.TAG);
    }

    /** {@code fromPlayer}: over the player's «Таймер» button, not in the middle of the screen. */
    private void showSleepTimer(boolean fromPlayer) {
        if (!isFinishing() && getSupportFragmentManager().findFragmentByTag(SleepTimerDialogFragment.TAG) == null) {
            SleepTimerDialogFragment.newInstance(fromPlayer)
                    .show(getSupportFragmentManager(), SleepTimerDialogFragment.TAG);
        }
    }

    @Override
    public void onBookmarkChosen(@NonNull BookmarkEntity mark) {
        mPresenter.playBookmark(mark);
    }

    /** The player UI listens only while visible; on the way back the service resends chapter, icon and progress. */
    @Override
    protected void onStart() {
        super.onStart();
        ListenedMarks.addListener(this, mListenedMarks);
        CustomCover.listen(mCustomCover);
        bindPlayerCover(); // chosen on another device while away
        bindBookName(); // the setting may have changed
        BookSound.listen(mBookSound);
        showSpeed(bookSpeed()); // set on another device while away
        BookProgress.addListener(mBookProgressListener);
        showBookProgress();
        registerInternalReceiver(setImage, Broadcast_SET_IMAGE);
        registerInternalReceiver(setProgress, Broadcast_SET_PROGRESS);
        registerInternalReceiver(setSelectionBroadcast, Broadcast_SET_SELECTION);
        registerInternalReceiver(setTitleBroadcast, Broadcast_SET_TITLE);
        registerInternalReceiver(showRating, Broadcast_SHOW_RATING);
        registerInternalReceiver(updateAdapter, Broadcast_UPDATE_ADAPTER);
        registerInternalReceiver(chaptersDivided, MediaPlayerService.Broadcast_CHAPTERS_RENAMED);
        mPresenter.takeDividedChapters(); // while away
        registerInternalReceiver(showEqualizer, Broadcast_SHOW_EQUALIZER);
        if (!link.intertop.audiobooks.android_equalizer.Settings.isEditing) {
            new link.intertop.audiobooks.pojo.StorageUtil(this).loadEqualizerSettings(); //no player may have yet
        }
        showEqualizerAtWork();
        registerInternalReceiver(equalizerWindow,
                link.intertop.audiobooks.android_equalizer.EqualizerFragment.Broadcast_EqualizerWindow);
        registerInternalReceiver(bookmarkAdded, Broadcast_BOOKMARK_ADDED);
        registerInternalReceiver(nextBookChanged, Broadcast_NEXT_BOOK);
        registerInternalReceiver(sleepTimerUpdate, SleepTimerActivity.bradcast_UpdateTimer);
        registerInternalReceiver(sleepTimerFinish, SleepTimerActivity.bradcast_FinishTimer);
        if (link.intertop.audiobooks.presenter.SleepTimerPresenter.isTimerStarted()) {
            broadcastSend(new Intent(SleepTimerActivity.Broadcast_UPDATE_TIMER_START));
        } else {
            showSleepLeft(0); // it fired or was cancelled while away
        }
        mPresenter.refreshNextBook();
        if (!MediaPlayerService.isPlay()) {
            //stopped while away (the sleep timer with the screen off): no player is left to answer below
            mPresenter.setImageDrawable(R.drawable.ic_play);
        }
        broadcastSend(new Intent(Broadcast_SHOW_TITLE));
        if (mAudioAdapter != null) mAudioAdapter.startLive();
    }

    @Override
    protected void onStop() {
        ListenedMarks.removeListener(this, mListenedMarks);
        CustomCover.unlisten(mCustomCover);
        BookSound.unlisten(mBookSound);
        BookProgress.removeListener(mBookProgressListener);
        link.intertop.audiobooks.util.WatchNext.sync(this); // the TV home screen's «Продолжить»
        if (mAudioAdapter != null) mAudioAdapter.stopLive();
        unregisterReceiver(setImage);
        unregisterReceiver(setProgress);
        unregisterReceiver(setSelectionBroadcast);
        unregisterReceiver(setTitleBroadcast);
        unregisterReceiver(showRating);
        unregisterReceiver(updateAdapter);
        unregisterReceiver(chaptersDivided);
        unregisterReceiver(showEqualizer);
        unregisterReceiver(equalizerWindow);
        unregisterReceiver(bookmarkAdded);
        unregisterReceiver(nextBookChanged);
        unregisterReceiver(sleepTimerUpdate);
        unregisterReceiver(sleepTimerFinish);
        mPresenter.dismissSpeedDialog();
        mSeekTime.hide();
        mPresenter.onStop();
        super.onStop();
    }

    /** App-internal actions are never exported: other apps must not be able to feed or read the player UI. */
    private void registerInternalReceiver(BroadcastReceiver receiver, String action) {
        ContextCompat.registerReceiver(this, receiver, new IntentFilter(action),
                ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override
    protected void onPause() {
        if (mScreenOff != null) {
            mScreenOff.hide();
            mScreenOff.disarm();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        // a new screen of this same book was resumed first («Обновить», a passed site check): its comments fetch,
        // which replaced this one's under the same URL, must go on
        boolean replaced = sShowingOwner != mShowingToken && Objects.equals(mBookPOJO.getUrl(), showingView);
        if (sShowingOwner == mShowingToken) {
            showingView = "";
            sShowingOwner = null;
        }
        mFavorites.release();
        comentsCount.dispose();
        if (isFinishing() && !replaced) {
            link.intertop.audiobooks.model.ComentsModel.cancel(mBookPOJO.getUrl());
        }
        //Moxy destroys the presenter (and its player binding) when this screen is finished for good
        super.onDestroy();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MenuInflater inflater = getMenuInflater();
        inflater.inflate(R.menu.book_activity_options_menu, menu);
        mMenu = menu;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            menu.findItem(R.id.addMainScreen).setVisible(false);
        }
        bindFavoriteItems(menu);
        bindListenedItem(menu);
        // a TV shows the covers chosen on a phone or a tablet (the cloud sync), it offers no choice itself
        menu.findItem(R.id.changeCover).setVisible(!Tv.is(this));
        menu.findItem(R.id.car_mode).setVisible(!Tv.is(this)); // as its button in the player: nonsense in a living room
        bindSpeedItem(menu);
        View speed = menu.findItem(R.id.playbackSpeed).getActionView();
        if (mSpeedFocused && speed != null) {
            speed.post(speed::requestFocus); // once the rebuilt toolbar holds it, after the old one went
        }
        mSpeedFocused = false;

        mPresenter.onCreateOptionsMenu(menu);
        layoutToolbar();

        return true;
    }

    /** The actions live in the ⋮ menu. A TV's toolbar, whose tabs stand under it, is only as tall as its icons. */
    private void layoutToolbar() {
        Toolbar toolbar = findViewById(R.id.toolbar);
        if (toolbar != null && Tv.is(this)) {
            ViewGroup.LayoutParams params = toolbar.getLayoutParams();
            params.height = getResources().getDimensionPixelSize(R.dimen.book_toolbar_compact);
            toolbar.setLayoutParams(params);
        }
    }

    /** In the folded player the cover stands in the button's place: a touch anywhere opens it. */
    private void showExpandHint(float alpha) {
        if (mButtonCollapse == null || mFoldedCover == null) {
            return;
        }
        mFoldedCover.animate().alpha(alpha).setDuration(0);
        mFoldedCover.setVisibility(View.VISIBLE);
        mButtonCollapse.setVisibility(View.INVISIBLE);
    }

    /** The folded player's texts. */
    @NonNull
    private View folded() {
        return mFoldedHead != null ? mFoldedHead : mNameCurent;
    }

    /** The book the folded player names when it is not this page's: another one plays. */
    @Nullable
    private BookPOJO foldedOther() {
        return mFoldedHead != null && isOtherBookInPlayer() ? MediaPlayerService.currentBook() : null;
    }

    /** The folded bar of another book is not pulled up: under it is the player of this page's book. */
    private void bindDrag(int state) {
        if (bottomSheetBehavior != null) {
            bottomSheetBehavior.setDraggable(state != BottomSheetBehavior.STATE_COLLAPSED || foldedOther() == null);
        }
    }

    /** The book in the player and its place, as the bar under the lists tells them. */
    private void bindFolded() {
        if (mFoldedHead == null || mBookPOJO == null) {
            return;
        }
        BookPOJO other = foldedOther();
        if (bottomSheetBehavior != null) {
            bindDrag(bottomSheetBehavior.getState());
        }
        BookPOJO book = other != null ? other : mBookPOJO;
        String line = other != null ? link.intertop.audiobooks.widgets.PlayerStrip.line(this, other)
                : link.intertop.audiobooks.widgets.PlayerStrip.line(this, mBookPOJO, mLastChapterTitle,
                        mAudioAdapter == null ? -1 : mAudioAdapter.getIndexSelected(),
                        mAudioAdapter == null ? 0 : mAudioAdapter.getDataCount());
        String name = book.getName() == null ? "" : link.intertop.audiobooks.util.BookHeader.title(book.getAutor(), book.getName().trim());
        if (!name.contentEquals(mFoldedTitle.getText())) {
            mFoldedTitle.setText(name);
        }
        if (!line.contentEquals(mNameCurent.getText())) {
            mNameCurent.setText(line);
        }
        mNameCurent.setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
        String wanted = book.getUrl() + "\n" + CustomCover.of(book);
        if (!wanted.equals(mFoldedCovered)) {
            mFoldedCovered = wanted;
            link.intertop.audiobooks.adapter.CoverBinder.bind(mFoldedCover, book);
        }
    }

    /**
     * The previous or next chapter, at once: a stray tap is taken back from the offer that follows it
     * (BookPresenter.offerSeekUndo), so no confirmation costs a second tap every time.
     */
    private void jumpChapter(@NonNull View view, boolean next) {
        if (next) {
            mPresenter.buttomNextClick(view);
        } else {
            mPresenter.buttomPreviousClick(view);
        }
    }

    /** The long step's buttons beside the short one's: the rough move, then the fine one. A TV's player has none. */
    private void bindLongSeek() {
        View back = findViewById(R.id.rewindLong);
        View forward = findViewById(R.id.forwardLong);
        if (back == null || forward == null) {
            return;
        }
        back.setOnClickListener(view -> mPresenter.seekBy(-SeekStep.longSeconds(this) * 1000L));
        forward.setOnClickListener(view -> mPresenter.seekBy(SeekStep.longSeconds(this) * 1000L));
        new SeekHold(back, false);
        new SeekHold(forward, true);
    }

    /** Shows the long step's buttons as the setting asks. */
    private void showLongSeek() {
        ImageButton back = findViewById(R.id.rewindLong);
        ImageButton forward = findViewById(R.id.forwardLong);
        if (back == null || forward == null) {
            return;
        }
        boolean shown = SeekStep.longSeconds(this) > 0;
        back.setVisibility(shown ? View.VISIBLE : View.GONE);
        forward.setVisibility(shown ? View.VISIBLE : View.GONE);
        if (shown) {
            back.setImageResource(SeekStep.longRewindIcon(this));
            back.setContentDescription(SeekStep.longRewindLabel(this));
            forward.setImageResource(SeekStep.longForwardIcon(this));
            forward.setContentDescription(SeekStep.longForwardLabel(this));
        }
    }

    /** The step buttons' numbers and names, by the step set in the settings. */
    private void bindSeekButtons() {
        if (mPreviousTop != null) {
            mPreviousTop.setImageResource(SeekStep.rewindIcon(this));
            mPreviousTop.setContentDescription(SeekStep.rewindLabel(this));
        }
        //a tap seeks by the step set in the settings, and the icons show it
        mRewind.setImageResource(SeekStep.rewindIcon(this));
        mRewind.setContentDescription(SeekStep.rewindLabel(this));
        mForward.setImageResource(SeekStep.forwardIcon(this));
        mForward.setContentDescription(SeekStep.forwardLabel(this));
        showLongSeek();
    }

    @Override
    public void setTabPostion(String title) {
        TabLayout.Tab tab = tabs.getTabAt(sectionsPagerAdapter.positionOf(title));
        if (tab != null) {
            tab.select();
        }
    }

    @Override
    public void refreshActivity() {
        BookActivity.refreshActivity(this, mBookPOJO, mNotificationClick);
    }

    /** The browser check of the book's site, which refused the app: passed, the book screen loads again. */
    private final androidx.activity.result.ActivityResultLauncher<Intent> mSiteCheck = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    refreshActivity();
                }
            });
    /** The «Пройти» offer on screen: the description and the chapters fail on the same page, one offer does. */
    @Nullable
    private Snackbar mSiteCheckOffer;

    @Override
    public void showSiteCheckOffer(@NonNull link.intertop.audiobooks.search.Provider site) {
        if (mSiteCheckOffer != null && mSiteCheckOffer.isShownOrQueued()) {
            return;
        }
        mSiteCheckOffer = Bars.make(findViewById(R.id.view_pager), getString(R.string.site_check_offer, site.title),
                        Snackbar.LENGTH_INDEFINITE)
                .setAction(R.string.site_check_action, v -> mSiteCheck.launch(ActivityCookies.intent(this, site, mBookPOJO.getUrl(), true)));
        showBar(mSiteCheckOffer);
    }

    @NonNull
    public BookPOJO getBook() {
        return mBookPOJO;
    }

    /** «Поделиться» on the book's page. */
    public void share(@NonNull BookLinks.Way way) {
        BookLinks.share(this, mBookPOJO, way);
    }

    @Override
    public void shareTextUrl() {
        BookLinks.show(this, mBookPOJO);
    }


    /** The shortcut's cover load: Picasso holds its target only weakly, a collected one would never deliver. */
    @Nullable
    private Target mShortcutTarget;

    @RequiresApi(api = Build.VERSION_CODES.O)
    @Override
    public void addToMainScreen(BookPOJO pojo) {
        String photo = CustomCover.of(pojo);
        if (photo == null || photo.trim().isEmpty() || DefaultCover.replaces(photo)) {
            pinShortcut(pojo, null); // no cover, or one that is never requested: the app's icon
            return;
        }
        mShortcutTarget = new Target() {
            @Override
            public void onBitmapLoaded(Bitmap bitmap, Picasso.LoadedFrom from) {
                pinShortcut(pojo, bitmap);
            }

            @Override
            public void onBitmapFailed(Exception e, Drawable errorDrawable) {
                pinShortcut(pojo, null); // offline or a broken cover: the shortcut still comes, with the app's icon
            }

            @Override
            public void onPrepareLoad(Drawable placeHolderDrawable) {

            }
        };
        (photo.startsWith("/") ? Picasso.get().load(new java.io.File(photo)) : Picasso.get().load(photo))
                .into(mShortcutTarget);
    }

    /** The book's shortcut with its cover, or the app's icon when {@code cover} is null; pinned where supported. */
    @RequiresApi(api = Build.VERSION_CODES.O)
    private void pinShortcut(@NonNull BookPOJO pojo, @Nullable Bitmap cover) {
        ShortcutManager shortcutManager = getSystemService(ShortcutManager.class);

        Intent intent = link.intertop.audiobooks.util.AppShortcuts.bookIntent(getApplicationContext(), pojo.getUrl());

        ShortcutInfo shortcut = new ShortcutInfo.Builder(getApplicationContext(),
                pojo.getUrl())
                .setShortLabel(pojo.getName())
                .setLongLabel(pojo.getName())
                .setIcon(cover != null ? Icon.createWithBitmap(cover)
                        : Icon.createWithResource(this, R.mipmap.ic_launcher))
                .setIntent(intent)
                .build();

        if (shortcutManager != null) {
            // pinned as it is: published first, it would take the place of the icon's own shortcuts (AppShortcuts)
            if (shortcutManager.isRequestPinShortcutSupported()) {
                shortcutManager.requestPinShortcut(shortcut, null);
            } else {
                shortcutManager.addDynamicShortcuts(Collections.singletonList(shortcut));
            }
        }
    }


    @Override
    public void showToast(int id) {
        if (isNoBookHere(id)) {
            showLongToast(id);
            return;
        }
        Toast.makeText(this, id, Toast.LENGTH_SHORT).show();
    }

    /** Whether the message says that the site has no such book any more, or only a trial of it: others may have it. */
    public static boolean isNoBookHere(int id) {
        return id == R.string.book_taken_down || id == R.string.book_taken_down_partial
                || id == R.string.book_fragment_only || id == R.string.book_fragment_only_partial
                || id == R.string.book_restricted || id == R.string.book_restricted_partial;
    }

    @Override
    public void showToast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void showLoadError(String message, String report,
            @Nullable link.intertop.audiobooks.util.ReportDraft draft) {
        if (!link.intertop.audiobooks.util.ReportSender.isOn(this)) {
            showToast(message);
            return;
        }
        String full = message + "\n\n" + report;
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        // what happened in plain words; the technical report, which scares and says nothing to a listener, only opens
        // under «Подробности», with the button that copies it
        TextView text = new TextView(this);
        text.setText(message);
        text.setTextSize(16);
        text.setPadding(pad * 3 / 2, pad / 2, pad * 3 / 2, 0);
        Button copy = new Button(this, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        copy.setText(R.string.error_report_copy);
        copy.setOnClickListener(v -> {
            android.content.ClipboardManager clipboard =
                    (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
                        getString(R.string.error_report_title), full));
                showToast(R.string.copied);
            }
        });
        TextView details = new TextView(this);
        details.setText(report);
        details.setTextIsSelectable(!Tv.is(this)); // a remote would walk it line by line, not scroll it
        details.setTextSize(12);
        details.setPadding(pad * 3 / 2, 0, pad * 3 / 2, 0);
        copy.setVisibility(View.GONE);
        details.setVisibility(View.GONE);
        Button more = new Button(this, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        more.setText(R.string.error_details);
        more.setOnClickListener(v -> {
            boolean open = details.getVisibility() != View.VISIBLE;
            copy.setVisibility(open ? View.VISIBLE : View.GONE);
            details.setVisibility(open ? View.VISIBLE : View.GONE);
            more.setText(open ? R.string.error_details_hide : R.string.error_details);
        });
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(pad / 2);
        body.addView(more, lp);
        body.addView(copy, new LinearLayout.LayoutParams(lp));
        body.addView(details);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        androidx.appcompat.app.AlertDialog.Builder window = new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(this)
                .setTitle(R.string.error_report_title)
                .setView(scroll)
                .setPositiveButton(R.string.retry, (d, which) -> mPresenter.getAudio())
                .setNegativeButton(R.string.close, null);
        if (draft != null) {
            window.setNeutralButton(R.string.report_send, (d, which) ->
                    link.intertop.audiobooks.dialogs.ReportDialogFragment.open(getSupportFragmentManager(), draft));
        }
        window.show();
    }

    @Override
    public void showLongToast(int id) {
        // the takedown notice: make it unmistakable - large accent-coloured text in a big dialog; the description
        // and the chapters both tell it, and one is enough
        if (isFinishing() || mRemovedNotice != null && mRemovedNotice.isShowing()) {
            return;
        }
        int accent = link.intertop.audiobooks.PaletteBinder.accent(this);
        float density = getResources().getDisplayMetrics().density;

        TextView text = new TextView(this);
        text.setText(id);
        text.setTextColor(accent);
        text.setTextSize(22);
        text.setGravity(android.view.Gravity.CENTER);
        int pad = (int) (24 * density);
        text.setPadding(pad, pad, pad, pad);

        Button find = new Button(this);
        find.setText(R.string.book_find_elsewhere);
        find.setAllCaps(false);
        find.setTextColor(androidx.core.graphics.ColorUtils.calculateLuminance(accent) > 0.18
                ? android.graphics.Color.BLACK : android.graphics.Color.WHITE); // as on «Слушать»
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
        pill.setColor(accent);
        pill.setCornerRadius(28 * density);
        find.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x40FFFFFF), pill, null));
        find.setTextSize(18);
        int btnPad = (int) (12 * density);
        find.setPadding(btnPad * 2, btnPad, btnPad * 2, btnPad);

        Button close = new Button(this, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        close.setText(R.string.close);
        close.setAllCaps(false);
        close.setTextColor(accent);
        close.setTextSize(16);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(android.view.Gravity.CENTER);
        body.addView(text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = android.view.Gravity.CENTER;
        lp.setMargins(0, 0, 0, (int) (8 * density));
        body.addView(find, lp);
        body.addView(close, new LinearLayout.LayoutParams(lp));

        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this).setView(body).create();
        close.setOnClickListener(v -> dialog.dismiss());
        find.setOnClickListener(v -> {
            dialog.dismiss();
            startActivity(SearchableActivity.elsewhereIntent(this, mBookPOJO));
        });
        mRemovedNotice = dialog;
        dialog.show();
        find.requestFocus();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(link.intertop.audiobooks.PaletteBinder.card(this, 16));
        }
    }

    @UnstableApi
    @Override
    public void updateAdapter() {
        if (mAudioAdapter != null) {
            mAudioAdapter.refresh();
        }
    }

    /** What the book's download is doing, as last told by the list of its chapters; its page shows it. */
    @Nullable
    public DownloadStatus downloadStatus() {
        return mLastDownloadStatus;
    }

    private void showDownloadStatus(@NonNull DownloadStatus status) {
        mLastDownloadStatus = status;
        bindChaptersTitle();
        for (Fragment fragment : getSupportFragmentManager().getFragments()) {
            if (fragment instanceof link.intertop.audiobooks.fragment.DescriptionBookFragment) {
                ((link.intertop.audiobooks.fragment.DescriptionBookFragment) fragment).onDownloadsChanged();
            }
        }
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        MenuItem download = menu.findItem(R.id.download_delete);
        if (download != null) {
            String brief = mLastDownloadStatus == null ? null : DownloadStatusText.brief(this, mLastDownloadStatus);
            download.setTitle(brief == null ? getString(R.string.dowland_delete)
                    : getString(R.string.download_menu_status, brief));
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public void startMainActivity(int fragmentId) {
        MainActivity.startMainActivity(this, fragmentId, "");
    }


    public void showRatingDialog() {
        new StorageUtil(this).storeShowRating(false);
    }

    @Override
    public void showProgres(boolean b) {

    }

    @Override
    public void showTitle(@NotNull @NonNull String name) {
        if (!name.isEmpty()) {
            mLastChapterTitle = name;
        }
        if (mFoldedHead != null) {
            bindFolded();
        } else if (!mShowingCount) {
            mNameCurent.setText(whatPlays());
            // the TV player shows the book on its left and marks the playing chapter in the list right below: a
            // chapter title above the list would read as the same line twice, so the row there holds only the count
            if (link.intertop.audiobooks.util.Tv.is(this)) {
                mNameCurent.setVisibility(View.GONE);
            }
        }
        bindPlayerHead();
    }

    /** The chapter in the player, with the name of its book when that is not the book of this screen. */
    @NonNull
    private String whatPlays() {
        BookPOJO playing = MediaPlayerService.currentBook();
        String shown = collapsedPlayerTitle(playing == null ? null : playing.getName(),
                MediaPlayerService.currentBookUrl(),
                mBookPOJO == null ? null : mBookPOJO.getName(),
                mBookPOJO == null ? null : mBookPOJO.getUrl(), numbered(mLastChapterTitle));
        return shown == null ? "" : shown;
    }

    /** A chapter whose name is a number alone says what the number is. */
    @NonNull
    private String numbered(@NonNull String chapter) {
        return !chapter.isEmpty() && android.text.TextUtils.isDigitsOnly(chapter)
                ? getString(R.string.player_chapter_number, chapter) : chapter;
    }

    private boolean isOtherBookInPlayer() {
        String url = MediaPlayerService.currentBookUrl();
        return url != null && mBookPOJO != null && !url.equals(mBookPOJO.getUrl());
    }

    /**
     * What the expanded player says of its book: the line under the book's name at the top (the author, or the other
     * book that plays) and the chapter, in the row that opens the list of them.
     */
    private void bindPlayerHead() {
        TextView line = findViewById(R.id.playerBookLine);
        if (line == null || mBookPOJO == null) {
            return;
        }
        String author = mBookPOJO.getAutor() == null ? "" : mBookPOJO.getAutor().trim();
        String shown = isOtherBookInPlayer() ? getString(R.string.player_other_book, whatPlays())
                : link.intertop.audiobooks.policy.PersonNames.show(author);
        line.setText(shown);
        line.setVisibility(shown.isEmpty() ? View.GONE : View.VISIBLE);
        bindChapterRow();
        bindCoverRise();
    }

    /** Whether the chapters are folded away under their row. */
    private boolean isChapterListHidden() {
        if (mChaptersPanel != null) {
            return !mChaptersOpen;
        }
        return pref.getBoolean(PREF_CHAPTERS_HIDDEN, false) && !(mAudioAdapter != null && mAudioAdapter.isSelecting());
    }

    /**
     * The row over the chapters: the playing one, without the author and the book many sites write into its name, or
     * what the row does, where the chapter is in the top row (a tablet on its side), unknown or another book's.
     */
    private void bindChapterRow() {
        View toggle = findViewById(R.id.chaptersToggle);
        if (toggle == null) {
            return;
        }
        String action = getString(isChapterListHidden() ? R.string.player_chapters_show : R.string.player_chapters_hide);
        String chapter = "";
        if (mPlayerHead != null && mBookPOJO != null && !mLastChapterTitle.isEmpty() && !isOtherBookInPlayer()) {
            chapter = numbered(link.intertop.audiobooks.util.ChapterLine.of(mLastChapterTitle, mBookPOJO.getName(),
                    mBookPOJO.getAutor()));
            if (chapter.isEmpty() && mBookPOJO.getName() != null) {
                chapter = mBookPOJO.getName(); // a book of one file, named as the book
            }
        }
        ((TextView) toggle.findViewById(R.id.chaptersToggleText)).setText(chapter.isEmpty() ? action : chapter);
        CharSequence count = ((TextView) toggle.findViewById(R.id.chaptersToggleCount)).getText();
        toggle.setContentDescription(chapter.isEmpty() ? null : action + ". " + chapter + ". " + count);
    }

    /**
     * The collapse button over the cover: white on a dark circle, whatever the cover, and in the very corner, where a
     * cover seldom has words; the cover plays around it.
     */
    private void bindCollapseOverCover(boolean over) {
        if (mPlayerTopRow == null || mButtonCollapse == null || mPlayerTopRow.isClickable() == over) {
            return;
        }
        mPlayerTopRow.setClickable(over);
        android.widget.FrameLayout.LayoutParams place =
                (android.widget.FrameLayout.LayoutParams) mButtonCollapse.getLayoutParams();
        place.gravity = over ? android.view.Gravity.TOP | android.view.Gravity.START : android.view.Gravity.CENTER;
        place.setMarginStart(over ? Math.round(COLLAPSE_EDGE_DP * getResources().getDisplayMetrics().density)
                - ((View) mButtonCollapse.getParent()).getPaddingStart() : 0);
        mButtonCollapse.setLayoutParams(place);
        if (over) {
            mCollapseTint = mButtonCollapse.getImageTintList();
            mButtonCollapse.setImageTintList(
                    android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE));
            mButtonCollapse.setBackgroundResource(R.drawable.bg_on_cover);
            mButtonCollapse.setImageResource(R.drawable.ic_chevron_down); // the ring is the button's own
            mButtonCollapse.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int room = Math.round(mButtonCollapse.getLayoutParams().width * 0.15f);
            mButtonCollapse.setPadding(room, room, room, room);
        } else {
            mButtonCollapse.setImageTintList(mCollapseTint);
            mButtonCollapse.setImageResource(R.drawable.ic_arrow_down_drop_circle_outline);
            mButtonCollapse.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            mButtonCollapse.setPadding(0, 0, 0, 0);
            android.util.TypedValue ripple = new android.util.TypedValue();
            getTheme().resolveAttribute(androidx.appcompat.R.attr.selectableItemBackgroundBorderless, ripple, true);
            mButtonCollapse.setBackgroundResource(ripple.resourceId);
        }
    }

    /** When another book is in the player, prefix its chapter with that book's name so the row identifies what plays. */
    @Nullable
    public static String collapsedPlayerTitle(@Nullable String activeBookName, @Nullable String activeBookUrl,
            @Nullable String openBookName, @Nullable String openBookUrl, @Nullable String chapter) {
        String cleanChapter = chapter == null ? "" : chapter.trim();
        String cleanActive = activeBookName == null ? "" : activeBookName.trim();
        boolean differentBook = activeBookUrl != null && !activeBookUrl.equals(openBookUrl)
                || activeBookUrl == null && !cleanActive.isEmpty() && !cleanActive.equals(openBookName == null ? "" : openBookName.trim());
        if (differentBook && !cleanActive.isEmpty()) {
            return cleanChapter.isEmpty() ? cleanActive : cleanActive + " · " + cleanChapter;
        }
        return cleanChapter.isEmpty() ? null : cleanChapter;
    }

    /**
     * The top row of the chapter list while chapters are chosen for download/delete (the Download/Delete menu or a
     * long press): close, all/some/none chosen, "N из M" and download and delete stand in place of the collapse
     * button and the playing chapter. Choosing goes on until it is closed, Back, an action or the sheet collapsing,
     * however many chapters are chosen. {@code shown}: the list is open, not a sheet at its collapsed height.
     */
    private void bindSelectionBar(boolean shown) {
        boolean selecting = shown && mAudioAdapter != null && mAudioAdapter.isSelecting();
        int bar = selecting ? View.VISIBLE : View.GONE;
        for (View view : new View[] {mSelectionClose, mRadioAll, mDownland, mDelete}) {
            if (view != null && view.getVisibility() != bar) {
                view.setVisibility(bar);
            }
        }
        if (mButtonCollapse != null && shown && bottomSheetBehavior != null) {
            mButtonCollapse.setVisibility(selecting && mChaptersPanel == null ? View.GONE : View.VISIBLE);
        }
        mBarShown = shown;
        if (mChaptersPanel != null) {
            findViewById(R.id.chaptersChoose).setVisibility(selecting ? View.GONE : View.VISIBLE);
            findViewById(R.id.chaptersClose).setAlpha(selecting ? 0 : 1); // the choice has a cross of its own
            findViewById(R.id.chaptersClose).setEnabled(!selecting);
        }
        if (mPlayerHead != null) {
            boolean open = shown;
            mPlayerHead.setVisibility(open && !mCoverRaised ? View.VISIBLE : View.GONE);
            folded().setVisibility(open ? View.INVISIBLE : View.VISIBLE);
            if (mFoldedCover != null) {
                mFoldedCover.setVisibility(open ? View.INVISIBLE : View.VISIBLE);
            }
            bindCollapseOverCover(open && mCoverRaised);
            bindCoverRise();
        }
        if (!selecting) {
            if (mShowingCount) {
                mShowingCount = false;
                broadcastSend(new Intent(Broadcast_SHOW_TITLE));
            }
            bindChaptersTitle();
            return;
        }
        int chosen = mAudioAdapter.getSelectedChapters();
        int total = mAudioAdapter.getItemCount();
        String count = getString(R.string.selection_count, chosen, total);
        if (mChaptersTitle != null) {
            mChaptersTitle.setText(count);
        } else {
            mShowingCount = true;
            mNameCurent.setText(count);
            mNameCurent.setVisibility(View.VISIBLE);
        }
        boolean all = total > 0 && chosen == total;
        mRadioAll.setCompoundDrawablesRelativeWithIntrinsicBounds(all ? R.drawable.ic_check_circle_outline
                : chosen == 0 ? R.drawable.ic_checkbox_blank_circle_outline : R.drawable.ic_selection_partial, 0, 0, 0);
        mRadioAll.setContentDescription(getString(all ? R.string.selection_clear_all : R.string.selection_select_all));
        boolean any = mAudioAdapter.getSelectedItemsSize() > 0;
        for (ImageButton action : new ImageButton[] {mDownland, mDelete}) {
            action.setEnabled(any);
            action.setImageAlpha(any ? 255 : 97);
        }
    }

    /** Opens the list of chapters over the player, at the playing one, or closes it; nothing where it is a row. */
    private void openChapters(boolean open) {
        if (mChaptersPanel == null || mChaptersOpen == open) {
            return;
        }
        mChaptersOpen = open;
        if (!open) {
            openChapterSearch(false);
        }
        if (bottomSheetBehavior != null) {
            bottomSheetBehavior.setDraggable(!open); // a finger in the list moves the list alone
        }
        bindChapterList();
        bindPlayButton();
        if (open) {
            showPlayingChapter();
        }
    }

    /** A touch beside the list: it ends a choice of chapters first, as Back does. */
    private void closeChapters() {
        if (mAudioAdapter.isSelecting()) {
            mAudioAdapter.endSelection();
        } else {
            openChapters(false);
        }
    }

    /** The search field over the open list, with the keyboard; closed, it leaves all the chapters shown. */
    private void openChapterSearch(boolean open) {
        View field = findViewById(R.id.chapterSearch);
        if (mChaptersPanel == null || mChapterSearchOpen == open || !(field instanceof EditText)) {
            return;
        }
        mChapterSearchOpen = open;
        field.setVisibility(open ? View.VISIBLE : View.GONE);
        android.view.inputmethod.InputMethodManager keyboard =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (open) {
            field.requestFocus();
            field.post(() -> keyboard.showSoftInput(field, 0));
        } else {
            keyboard.hideSoftInputFromWindow(field.getWindowToken(), 0);
            ((EditText) field).setText("");
            field.clearFocus();
        }
    }

    /** "16 глав · скачано 5" over the list, until chapters are chosen in it ({@link #bindSelectionBar}). */
    private void bindChaptersTitle() {
        if (mChaptersTitle == null || mAudioAdapter == null || mAudioAdapter.isSelecting()) {
            return;
        }
        int chapters = mAudioAdapter.getDataCount();
        String title = getResources().getQuantityString(R.plurals.download_chapters_count, chapters, chapters);
        boolean own = mBookPOJO != null
                && link.intertop.audiobooks.util.DeletionPlanner.isImportedBook(mBookPOJO.getUrl());
        int held = own || mLastDownloadStatus == null ? 0 : Math.min(chapters, mLastDownloadStatus.chaptersDone);
        mChaptersTitle.setText(held == 0 ? title
                : held == chapters ? getString(R.string.chapters_all_held, title)
                : getString(R.string.chapters_held, title, held));
    }

    /** The row under the cover: the chapter's, or the bar where a book of one chapter has none. */
    @NonNull
    private View underCover() {
        View toggle = findViewById(R.id.chaptersToggle);
        return toggle != null && toggle.getVisibility() != View.GONE ? toggle : (View) mSeekBar.getParent();
    }

    /** Whether the play button is in the row: the cover is too low for it, or the list of chapters lies over it. */
    private int playInRow() {
        boolean onCover = mCoverPlay != null && !mChaptersOpen && link.intertop.audiobooks.CoverPlayMark.fits(
                mPlayerCover.getHeight(), getResources().getDisplayMetrics().density);
        return onCover ? View.GONE : View.VISIBLE;
    }

    /** For a cover that does not tell its book ({@link #PREF_BOOK_NAME}). */
    private void bindBookName() {
        if (mPlayerCover instanceof link.intertop.audiobooks.PlayerCover) {
            boolean shown = pref.getBoolean(PREF_BOOK_NAME, false) && mBookPOJO != null && mBookPOJO.getName() != null;
            ((link.intertop.audiobooks.PlayerCover) mPlayerCover).setName(shown ? mBookPOJO.getName().trim() : "");
        }
    }

    /** One play button at a time: over the cover, or in the row under it. */
    private void bindPlayButton() {
        if (mCoverPlay != null) {
            mCoverPlay.setCovered(mChaptersOpen);
        }
        mPlayBottom.setVisibility(playInRow());
    }

    /** Folds the chapter list away or opens it again, and keeps that for every book. */
    private void toggleChapterList() {
        if (mAudioAdapter == null || mAudioAdapter.isSelecting()) {
            return;
        }
        if (mChaptersPanel != null) {
            openChapters(!mChaptersOpen);
            return;
        }
        boolean hide = !pref.getBoolean(PREF_CHAPTERS_HIDDEN, false);
        pref.edit().putBoolean(PREF_CHAPTERS_HIDDEN, hide).apply();
        if (hide) {
            View field = findViewById(R.id.chapterSearch);
            if (field != null && field.hasFocus()) {
                ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                        .hideSoftInputFromWindow(field.getWindowToken(), 0);
                field.clearFocus();
            }
        }
        bindChapterList();
        if (!hide) {
            int row = mAudioAdapter.displayOf(mAudioAdapter.getIndexSelected());
            if (row >= 0) {
                mLinearLayoutManager.scrollToPositionWithOffset(row, 0);
            }
        }
    }

    /**
     * The chapter list, open or folded away, and the row that does it, with the playing chapter's number.
     */
    private void bindChapterList() {
        View toggle = findViewById(R.id.chaptersToggle);
        if (toggle == null || mAudioAdapter == null || mList == null) {
            return; // the TV's player: its list is always open
        }
        boolean selecting = mAudioAdapter.isSelecting();
        boolean hidden = isChapterListHidden();
        int chapters = mAudioAdapter.getDataCount();
        if (mChaptersPanel != null) {
            // opened for a choice of chapters, it comes with the player and has its movement
            boolean still = bottomSheetBehavior == null
                    || bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_EXPANDED;
            ((PlayerFrame) findViewById(R.id.player)).showChapters(!hidden, still);
            findViewById(R.id.chaptersFind).setVisibility(chapters > ChapterFilter.SEARCH_FROM ? View.VISIBLE : View.GONE);
            // a book of one chapter has nothing to choose from: "1 из 1" says nothing; none yet: the row's room is kept
            toggle.setVisibility(!hidden || chapters > 1 ? View.VISIBLE : chapters == 0 ? View.INVISIBLE : View.GONE);
            bindChaptersTitle();
        } else {
            mList.setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
            View field = findViewById(R.id.chapterSearch);
            if (field != null) {
                field.setVisibility(chapters <= ChapterFilter.SEARCH_FROM ? View.GONE
                        : hidden ? View.INVISIBLE : View.VISIBLE);
            }
        }
        toggle.setEnabled(!selecting);
        toggle.setAlpha(selecting ? 0.4f : 1f);
        // where it goes: up over the cover and back down; in the row of its own down and back up
        toggle.findViewById(R.id.chaptersToggleArrow).setRotation(hidden == (mChaptersPanel != null) ? 180 : 0);
        int playing = mAudioAdapter.getIndexSelected();
        ((TextView) toggle.findViewById(R.id.chaptersToggleCount)).setText(playing >= 0 && playing < chapters
                && getResources().getConfiguration().screenWidthDp >= 300 // narrower, the words beside it break apart
                ? getString(R.string.selection_count, playing + 1, chapters) : "");
        bindChapterRow();
    }

    /** The search field of a long chapter list: shown from {@link ChapterFilter#SEARCH_FROM} chapters. */
    private void bindChapterSearch(int chapters) {
        View field = findViewById(R.id.chapterSearch);
        if (field == null) {
            return; // a layout without it (the TV's)
        }
        boolean show = chapters > ChapterFilter.SEARCH_FROM;
        if (mChaptersPanel == null) {
            field.setVisibility(show ? View.VISIBLE : View.GONE);
        } else if (!show) {
            openChapterSearch(false);
        }
        if (!show && field instanceof EditText && ((EditText) field).length() > 0) {
            ((EditText) field).setText(""); // the filter goes with the field
        }
        bindChapterList();
    }

    private void setUpChapterSearch() {
        View field = findViewById(R.id.chapterSearch);
        if (!(field instanceof EditText)) {
            return;
        }
        ((EditText) field).addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                if (mAudioAdapter != null) {
                    mAudioAdapter.setFilter(s.toString());
                }
            }
        });
    }

    @UnstableApi
    @Override
    public void showData(@NonNull ArrayList<AudioPOJO> data, @NonNull String bookUrl, int chaptersTotal) {
        if (mAudioAdapter != null) {
            mAudioAdapter.setData(data, chaptersTotal);
            bindChapterSearch(data.size());
            if (mTimeMiddle != null) { // one chapter or many: the times and the line under them differ
                bindTimes();
                showBookProgress();
            }
        }
    }

    /**
     * Says once what the hidden gestures do while another book keeps playing: holding play switches the player to
     * this book ({@link SwitchBookHold}), holding a seek button speeds up ({@link SeekHold}). Spent when dismissed, so
     * a rotation that drops the dialog unread does not spend it.
     */
    @Override
    public void showSwitchBookHint() {
        if (mSwitchHintShowing || pref.getBoolean(PREF_HINT_SWITCH_BOOK, false) || isFinishing()) {
            return;
        }
        mSwitchHintShowing = true; // a reload of the chapters while it is open does not stack a second one
        new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(this)
                .setTitle(R.string.hint_switch_book_title)
                .setMessage(R.string.hint_switch_book)
                .setPositiveButton(R.string.got_it, null)
                .setOnDismissListener(dialog -> pref.edit().putBoolean(PREF_HINT_SWITCH_BOOK, true).apply())
                .show();
    }

    @Override
    public void updateTime(int timeCurent, int timeEnd, int buffered) {
        // the chapter played to its end under a hold: the position held belongs to the one before
        if (mActiveSeekHold != null && timeEnd != mSeekBar.getMax()) {
            mActiveSeekHold.finish(false);
        }
        if (mSeekDragging && timeEnd != mSeekBar.getMax()) {
            mSeekDragging = false;
            mSeekTime.hide();
        }
        // a hold and a drag show their own position; a tick sent before their seek arrived would jump back for a moment
        if (mActiveSeekHold != null || mSeekDragging || (SystemClock.uptimeMillis() - mSeekCommitAt < SEEK_COMMIT_SETTLE_MS
                && Math.abs(timeCurent - mSeekCommitTarget) > SEEK_COMMIT_TOLERANCE_MS)) {
            return;
        }
        showTime(timeCurent, timeEnd, buffered);
    }

    private void showTime(int timeCurent, int timeEnd, int buffered) {
        if (mProgressBar != null && !mProgressOfBook) {
            BookPOJO other = foldedOther();
            int percent = other == null ? -1 : link.intertop.audiobooks.widgets.PlayerStrip.percent(other);
            mProgressBar.setMax(percent < 0 ? timeEnd : 100);
            mProgressBar.setProgress(percent < 0 ? timeCurent : percent);
            mProgressBar.setSecondaryProgress(percent < 0 ? buffered : 0);
        }
        mSeekBar.setMax(timeEnd);
        mSeekBar.setProgress(timeCurent);
        mSeekBar.setSecondaryProgress(buffered);

        mTimeNow = timeCurent;
        mTimeLength = timeEnd;
        if (mTimeMiddle != null) {
            bindTimes();
            return;
        }
        mTimeStart.setText(Bookmarks.time(timeCurent));
        String length = Bookmarks.time(timeEnd);
        if (!length.contentEquals(mTimeEnd.getText())) {
            mTimeEnd.setText(length);
            //as wide from the start as it will get: the bar beside it must not move as the digits grow
            mTimeStart.setMinWidth((int) Math.ceil(mTimeStart.getPaint().measureText(length)));
        }
    }

    private boolean isOneChapter() {
        return mTimeMiddle != null && !getResources().getBoolean(R.bool.player_times_beside) && mAudioAdapter != null && mAudioAdapter.getDataCount() == 1;
    }

    /**
     * The times under the bar: the chapter's place and length. A book of one chapter has no other line under it: here
     * is all that line tells, as far as the width lets it.
     */
    private void bindTimes() {
        String length = Bookmarks.time(mTimeLength);
        String start = Bookmarks.time(mTimeNow), middle = "", end = length;
        if (isOneChapter() && mTimeLength > 0 && !isOtherBookInPlayer()) {
            float speed = BookSound.speed(mBookPOJO == null ? null : mBookPOJO.getUrl());
            long total = mTimeLength / 1000;
            TextPaint paint = mTimeStart.getPaint();
            View row = (View) mTimeStart.getParent();
            int rows = BookTimeRows.of(paint.measureText(bookPlayed(total, total)),
                    paint.measureText(getString(R.string.player_percent, 99)),
                    paint.measureText(bookLeft(RemainingTime.left(total, 0, speed))),
                    row.getWidth() - row.getPaddingStart() - row.getPaddingEnd(), paint.measureText("00"));
            if (rows != BookTimeRows.STACKED) {
                start = bookPlayed(mTimeNow / 1000, total);
                middle = rows == BookTimeRows.ONE
                        ? getString(R.string.player_percent, (int) (100L * mTimeNow / mTimeLength)) : "";
                end = bookLeft(RemainingTime.left(total, mTimeNow / 1000, speed));
            }
        }
        mTimeStart.setText(start);
        mTimeMiddle.setText(middle);
        mTimeEnd.setText(end);
    }

    @Override
    public void setTimeEnd(int timeEnd) {

    }

    @Override
    public void setImageDrawable(int id) {
        String label = getString(id == R.drawable.ic_pause ? R.string.pause : R.string.play);
        if (mPlayTop != null) {
            mPlayTop.setImageResource(id);
            mPlayTop.setContentDescription(label);
        }
        mPlayBottom.setImageResource(id);
        mPlayBottom.setContentDescription(label);
        if (mCoverPlay != null) {
            mCoverPlay.setPaused(id != R.drawable.ic_pause);
            mPlayerCover.setContentDescription(label);
        }
        boolean started = id == R.drawable.ic_pause && !mPlayingShown;
        mPlayingShown = id == R.drawable.ic_pause;
        if (mScreenOff != null) {
            mScreenOff.refresh();
        }
        if (started && mTvPlayerShown) {
            followPlayingChapter(); // play was pressed: the list may have been left elsewhere, the chapter is the same
        }
    }

    @UnstableApi
    @Override
    public void setSelected(int id, String name) {
        if (mAudioAdapter != null) {
            if (id >= 0 && id < mAudioAdapter.getDataCount()) {
                if (mAudioAdapter.getData(id).getName().equals(name)) {
                    int was = mAudioAdapter.getIndexSelected();
                    mAudioAdapter.setIndexSelected(id);
                    bindChapterList();
                    if (was != id) {
                        followPlayingChapter();
                    }
                }
            }
        }
    }

    /**
     * The playing chapter changed (the next one began, the book opened at its place): the list shows it first. Not
     * while the user scrolls the list or chooses chapters. A remote leaves its focus in the list after a chapter is
     * chosen, so on a TV only its recent keys there hold the list, and the list catches up after them.
     */
    private void followPlayingChapter() {
        if (mList == null || mLinearLayoutManager == null) {
            return;
        }
        mList.removeCallbacks(mFollowLater);
        if (mAudioAdapter.isSelecting()) {
            return;
        }
        long quiet = SystemClock.uptimeMillis() - mListScrolledAt;
        boolean moving = quiet < LIST_QUIET_MS && (!mTvPlayerShown || mList.hasFocus());
        if (moving || mList.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) {
            if (mTvPlayerShown) {
                mList.postDelayed(mFollowLater, Math.max(LIST_QUIET_MS - quiet, 500));
            }
            return;
        }
        showPlayingChapter();
    }

    /** The list shows the playing chapter first; a remote's focus in the list goes to it, not away with its old row. */
    private void showPlayingChapter() {
        int row = mAudioAdapter.displayOf(mAudioAdapter.getIndexSelected());
        if (row < 0) {
            return;
        }
        boolean focused = mTvPlayerShown && mList.hasFocus();
        // over the player there is room for the chapter before it
        mLinearLayoutManager.scrollToPositionWithOffset(row, mChaptersPanel == null ? 0
                : Math.round(CHAPTERS_BEFORE_DP * getResources().getDisplayMetrics().density));
        if (focused) {
            mList.post(() -> { // after the layout the scroll asked for
                RecyclerView.ViewHolder playing = mList.findViewHolderForAdapterPosition(row);
                if (playing != null) {
                    playing.itemView.requestFocus();
                }
            });
        }
    }

    /**
     * The whole book under the chapter's progress: how much is behind and in all, the percent, what is left at the speed.
     * Only while this book plays: its chapter lengths and place come from {@link BookProgress}.
     */
    private void showBookProgress() {
        if (mBookProgress == null || mBookPOJO == null || mBookPOJO.getUrl() == null) {
            return;
        }
        String url = mBookPOJO.getUrl();
        int[] seconds = BookProgress.seconds(url);
        if (seconds != null && seconds != mBookProgressOf) {
            mBookProgressOf = seconds;
            mBookRemaining = new RemainingTime(seconds);
        }
        int chapter = BookProgress.chapter(url);
        boolean live = chapter >= 0 && url.equals(MediaPlayerService.currentBookUrl());
        float speed = BookSound.speed(url);
        RemainingTime.Line line = !live || mBookRemaining == null || seconds == null || seconds.length == 0 ? null
                : mBookRemaining.at(chapter, BookProgress.positionMs(url), speed);
        mProgressOfBook = line != null;
        if (line != null && mProgressBar != null) {
            mProgressBar.setMax(1000);
            mProgressBar.setProgress(line.permille);
            mProgressBar.setSecondaryProgress(0);
        }
        if (line == null || isOneChapter()) { // the chapter's own times tell a book of one (bindTimes)
            mBookProgressShown = null;
            mBookProgress.setVisibility(View.GONE);
            return;
        }
        long total = mBookRemaining.total();
        String played = "";
        String middle;
        String left = "";
        String spoken;
        if (line.state == RemainingTime.DONE) {
            middle = getString(R.string.player_book_done);
            spoken = middle;
        } else if (total == 0) { // a chapter of unknown length: no sum to show
            middle = getString(R.string.player_book_chapter,
                    getString(R.string.book_desc_time_chapter, Math.max(1, line.chapter), line.chapters));
            spoken = middle;
        } else {
            long rest = line.state == RemainingTime.LEFT ? RemainingTime.left(total, line.played, speed)
                    : RemainingTime.left(total, 0, speed);
            played = bookPlayed(line.played, total);
            middle = getString(R.string.player_book_percent, line.permille / 10);
            left = bookLeft(rest);
            spoken = bookProgressText(line.permille / 10, line.played, rest, speed);
        }
        View player = (View) mBookProgress.getParent();
        int room = player.getWidth() - mBookProgress.getPaddingStart() - mBookProgress.getPaddingEnd();
        String shown = room + "/" + line.permille + played + middle + left;
        if (shown.equals(mBookProgressShown)) {
            return;
        }
        mBookProgressShown = shown;
        mBookProgress.setVisibility(View.VISIBLE);
        if (room <= 0) {
            //not laid out yet, and a paused book has no next tick: once more with the width known
            OneShotPreDrawListener.add(player, this::showBookProgress);
        }
        int rows = total == 0 || room <= 0 ? BookTimeRows.ONE : bookTimeRows(total, speed, room);
        boolean stacked = rows == BookTimeRows.STACKED && !played.isEmpty();
        mBookProgressPlayed.setText(stacked ? "" : played);
        mBookProgressLeft.setText(stacked ? "" : left);
        mBookProgressText.setText(stacked ? played : rows == BookTimeRows.TWO && !played.isEmpty() ? "" : middle);
        //a second line, where this book will ever need one, is there from the start: the bar above never shifts
        mBookProgressSecond.setVisibility(rows == BookTimeRows.ONE ? View.GONE : View.VISIBLE);
        mBookProgressSecond.setText(played.isEmpty() ? ""
                : stacked ? getString(R.string.player_book_two, middle, left) : middle);
        mBookProgressBar.setProgress(line.permille);
        if (!spoken.contentEquals(mBookProgress.getContentDescription() == null ? ""
                : mBookProgress.getContentDescription())) {
            mBookProgress.setContentDescription(spoken);
        }
    }

    /** How the book's times fit into {@code room}, by the longest they will be: they do not jump as the book plays. */
    private int bookTimeRows(long total, float speed, int room) {
        TextPaint paint = mBookProgressText.getPaint();
        return BookTimeRows.of(paint.measureText(bookPlayed(total, total)),
                paint.measureText(getString(R.string.player_book_percent, 99)),
                paint.measureText(bookLeft(RemainingTime.left(total, 0, speed))), room, paint.measureText("00"));
    }

    private String bookPlayed(long playedSeconds, long totalSeconds) {
        return getString(R.string.player_book_played, Bookmarks.time(playedSeconds * 1000),
                Bookmarks.time(totalSeconds * 1000));
    }

    /** The time left at the book's speed; the speed itself is on its button under it. */
    private String bookLeft(long leftSeconds) {
        return getString(R.string.player_book_left, Bookmarks.time(leftSeconds * 1000));
    }

    /** The same in words. */
    private String bookProgressText(int percent, long playedSeconds, long leftSeconds, float speed) {
        String left = Math.abs(speed - 1f) > 0.005f
                ? getString(R.string.book_desc_time_left_speed, RemainingTime.format(leftSeconds),
                        RemainingTime.speed(speed))
                : getString(R.string.book_desc_time_left, RemainingTime.format(leftSeconds));
        return playedSeconds < 60 ? getString(R.string.player_book_progress_start, percent, left)
                : getString(R.string.player_book_progress, percent,
                        getString(R.string.book_desc_time_played, RemainingTime.format(playedSeconds)), left);
    }

    @Override
    public void broadcastSend(@NotNull Intent intent) {
        intent.setPackage(getPackageName());
        sendBroadcast(intent);
    }

    @Override
    public void activityStart(@NotNull Intent intent) {
        startActivity(intent);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        View currentFocus = getCurrentFocus();
        // the TV's player works as a video player does: on Play, «left» and «right» wind the book by the step (held
        // down, they go on), OK pauses, «up» and «down» move through the chapters, the progress and the buttons
        if (mTvPlayerShown && currentFocus != null) {
            int id = currentFocus.getId();
            boolean inList = mList != null && (currentFocus == mList || mList.findContainingViewHolder(currentFocus) != null);
            boolean inActions = id == R.id.player_action_timer || id == R.id.player_action_equalizer
                    || id == R.id.player_action_speed || id == R.id.player_action_car
                    || id == R.id.player_action_bookmark;
            View to = null;
            if (inList && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                to = mPlayBottom; // out of the long list at once, to the button OK pauses with
            } else if (id == R.id.playBottom && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                to = findViewById(R.id.player_action_speed);
            } else if (inActions && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                to = mPlayBottom;
            }
            if (to != null && to.requestFocus()) {
                return true;
            }
        }
        if (mTvPlayerShown && currentFocus != null && currentFocus.getId() == R.id.playBottom
                && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                mPresenter.buttomRewindClick(currentFocus);
            } else {
                mPresenter.buttomForwardClick(currentFocus);
            }
            return true;
        }
        if (currentFocus != null && tabs != null && !mTvPlayerShown) {
            // the tabs sit between the toolbar's buttons and the page: «down» and «right» from «Back» come to them,
            // «up» from a tab goes back to it (the beam of the focus search jumps over the tabs)
            View toolbar = findViewById(R.id.toolbar);
            View strip = tabs.getChildAt(0);
            // on a phone and a tablet the tabs are in the toolbar themselves
            boolean inToolbar = toolbar != null && currentFocus != toolbar && isInside(currentFocus, toolbar)
                    && !isInside(currentFocus, tabs);
            // «down» from any button of the toolbar («Back», the three dots) comes to the tabs; «right» and «left»
            // between the toolbar's buttons stay the ordinary focus search, so the three dots can be reached
            if (inToolbar && (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_DPAD_LEFT)) {
                // the focus search would jump from the toolbar's buttons to the tabs: go along the toolbar instead
                java.util.ArrayList<View> stops = new java.util.ArrayList<>();
                for (View stop : toolbar.getFocusables(View.FOCUS_DOWN)) {
                    if (stop.isShown()) {
                        stops.add(stop);
                    }
                }
                int at = stops.indexOf(currentFocus);
                int to = at + (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                if (at >= 0 && to >= 0 && to < stops.size() && stops.get(to).requestFocus()) {
                    return true;
                }
            }
            if (inToolbar && keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                    && strip instanceof ViewGroup && ((ViewGroup) strip).getChildCount() > 0) {
                View tab = ((ViewGroup) strip).getChildAt(Math.max(0, tabs.getSelectedTabPosition()));
                if (tab.requestFocus()) {
                    return true;
                }
            }
            if (isTabView(currentFocus) && keyCode == KeyEvent.KEYCODE_DPAD_UP && toolbar != null) {
                java.util.ArrayList<View> stops = toolbar.getFocusables(View.FOCUS_DOWN);
                for (View stop : stops) {
                    if (stop.isShown() && stop.requestFocus()) {
                        return true;
                    }
                }
            }
        }
        if (currentFocus != null && !mTvPlayerShown
                && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            // nothing more on the page to that side: the focus stays, or the page next to it, off the screen, takes it
            View pages = findViewById(R.id.view_pager);
            View next = pages == null || !isInside(currentFocus, pages) ? null : currentFocus.focusSearch(
                    keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : View.FOCUS_RIGHT);
            if (next != null && isInside(next, pages) && !next.getGlobalVisibleRect(new android.graphics.Rect())) {
                return true;
            }
        }
        if (currentFocus!=null){
            if(keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                // --- НАЧАЛО ИСПРАВЛЕНИЯ ---
                // Проверяем, является ли текущий сфокусированный View дочерним элементом нашего TabLayout
                if (isTabView(currentFocus)) {
                    // Находим ViewPager2
                    ViewPager2 viewPager = findViewById(R.id.view_pager);
                    if (viewPager != null) {
                        // Получаем текущую позицию ViewPager2
                        int currentItem = viewPager.getCurrentItem();
                        // Получаем адаптер ViewPager2
                        RecyclerView.Adapter adapter = viewPager.getAdapter();

                        // Проверяем, что адаптер - это наш SectionsPagerAdapter
                        if (adapter instanceof SectionsPagerAdapter) {
                            // Получаем ID фрагмента по его позиции
                            long fragmentId = adapter.getItemId(currentItem);
                            // Находим сам фрагмент по его ID
                            Fragment currentFragment = getSupportFragmentManager().findFragmentByTag("f" + fragmentId);

                            // Если фрагмент найден, передаем фокус его корневому View
                            if (currentFragment != null && currentFragment.getView() != null) {
                                currentFragment.getView().requestFocus();
                            }
                        }
                    }
                    // Возвращаем true, т.к. мы обработали событие
                    return true;
                }
            }else if(keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                View downloadBtn = findViewById(R.id.btnDownloadBook);
                // the last button of the row (Favorite, Bookmarks, Download: whichever is the rightmost shown)
                boolean noDownload = downloadBtn == null || downloadBtn.getVisibility() != View.VISIBLE;
                boolean favoriteIsRightmost = currentFocus.getId() == R.id.btnBookmarksBook && noDownload;
                if (currentFocus.getId()==R.id.genre||currentFocus.getId()==R.id.autorConteiner||currentFocus.getId()==R.id.author||
                        currentFocus.getId()==R.id.artistConteiner||currentFocus.getId()==R.id.artist||currentFocus.getId()==R.id.seriesConteiner||
                        currentFocus.getId()==R.id.series||currentFocus.getId()==R.id.showMore||
                        currentFocus.getId()==R.id.btnListenBook||
                        currentFocus.getId()==R.id.btnDownloadBook||
                        currentFocus.getId()==R.id.bookNote||favoriteIsRightmost) {
                    // the page has nothing to the right of these (the player is its own screen now): the focus stays
                    return true;
                }
            }
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP && !mTvPlayerShown && tabs != null && currentFocus != null
                && !isTabView(currentFocus)) {
            // «up» from the top of the page: to the tabs (the focus search ends there, or goes past them)
            View up = currentFocus.focusSearch(View.FOCUS_UP);
            View strip = tabs.getChildAt(0);
            if ((up == null || up == currentFocus) && strip instanceof ViewGroup
                    && ((ViewGroup) strip).getChildCount() > 0) {
                View tab = ((ViewGroup) strip).getChildAt(Math.max(0, tabs.getSelectedTabPosition()));
                if (tab.requestFocus()) {
                    return true;
                }
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    /**
     * Holding a play button (touch, or the D-pad centre / Enter key) for {@link #SWITCH_BOOK_HOLD_MS} while another
     * book plays switches the player to this one; a shorter press stays an ordinary click.
     */
    private final class SwitchBookHold implements View.OnTouchListener, View.OnKeyListener, Runnable {

        private View mButton;

        private boolean mArmed;

        private boolean mFired;

        void attach(@NonNull View button) {
            mButton = button;
            button.setOnTouchListener(this);
            button.setOnKeyListener(this);
        }

        private void arm() {
            disarm();
            mFired = false;
            if (mPresenter.canSwitchToThisBook()) {
                mArmed = true;
                mButton.postDelayed(this, SWITCH_BOOK_HOLD_MS);
            }
        }

        private void disarm() {
            mArmed = false;
            mButton.removeCallbacks(this);
        }

        /** Ends the press; true when the hold fired, so the click that would follow is swallowed. */
        private boolean release() {
            disarm();
            if (!mFired) {
                return false;
            }
            mFired = false;
            mButton.setPressed(false);
            return true;
        }

        @Override
        public void run() {
            boolean armed = mArmed;
            mArmed = false;
            // still held: a press whose release was missed (focus moved, screen left) ends unpressed
            if (!armed || !mButton.isPressed() || !mButton.hasWindowFocus() || !mPresenter.canSwitchToThisBook()) {
                return;
            }
            mFired = true;
            mButton.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            showToast(R.string.switched_to_this_book);
            mPresenter.switchToThisBook();
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouch(View v, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    arm();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (event.getX() < 0 || event.getY() < 0 || event.getX() > v.getWidth()
                            || event.getY() > v.getHeight()) {
                        disarm();
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    return release();
                default:
                    break;
            }
            return false;
        }

        @Override
        public boolean onKey(View v, int keyCode, KeyEvent event) {
            if (keyCode != KeyEvent.KEYCODE_DPAD_CENTER && keyCode != KeyEvent.KEYCODE_ENTER) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    arm();
                }
                return mFired;
            }
            return event.getAction() == KeyEvent.ACTION_UP && release();
        }
    }

    /**
     * Holding a rewind/forward button (touch, or the D-pad centre) scrubs the shown position, faster and faster
     * the longer it is held, as hardware players do; the player seeks once, on release, so a stream does not
     * rebuffer on the way. A tap stays the ordinary click. The collapsed player's buttons do it only in seek mode.
     */
    private final class SeekHold implements View.OnLongClickListener, View.OnTouchListener, View.OnKeyListener,
            Runnable {

        private final View mButton;

        private final boolean mForward;

        /** The position shown (ms) and the top speed of this hold. */
        private double mPosition;

        private double mMaxSpeed;

        /** The hold's start and its last frame, uptime ms. */
        private long mStart;

        private long mLast;

        private boolean mAtEdge;

        SeekHold(@NonNull View button, boolean forward) {
            mButton = button;
            mForward = forward;
            button.setOnLongClickListener(this);
            button.setOnTouchListener(this);
            button.setOnKeyListener(this);
        }

        /** Any end of the press (a cancel too: the sheet took the gesture) seeks to the position the user saw. */
        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouch(View v, MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                finish(true);
            }
            return false;
        }

        @Override
        public boolean onKey(View v, int keyCode, KeyEvent event) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                finish(true);
            }
            return false;
        }

        @Override
        public boolean onLongClick(View v) {
            int duration = mSeekBar.getMax();
            //no chapter length known yet: nothing to scrub, a tap still seeks
            if (duration <= SEEK_HOLD_END_MARGIN_MS) {
                return false;
            }
            if (mActiveSeekHold != null) {
                mActiveSeekHold.finish(true);
            }
            mActiveSeekHold = this;
            mPosition = mSeekBar.getProgress();
            mMaxSpeed = Math.max(SEEK_HOLD_MAX_SPEED,
                    Math.min(SEEK_HOLD_MAX_SPEED_LONG, duration / SEEK_HOLD_CROSSING_MS));
            mStart = SystemClock.uptimeMillis();
            mLast = mStart;
            mAtEdge = false;
            mButton.postOnAnimation(this);
            return true;
        }

        /** One frame: the position moves by the speed reached so far, times the time since the last frame. */
        @Override
        public void run() {
            if (mActiveSeekHold != this) {
                return;
            }
            //released, slid off, or the screen left while held: the press is over
            if (!mButton.isPressed() || !mButton.hasWindowFocus()) {
                finish(true);
                return;
            }
            long now = SystemClock.uptimeMillis();
            double speed = Math.min(mMaxSpeed,
                    SEEK_HOLD_START_SPEED * Math.pow(2, (now - mStart) / SEEK_HOLD_DOUBLING_MS));
            double next = mPosition + (mForward ? speed : -speed) * (now - mLast);
            mLast = now;
            int end = Math.max(0, mSeekBar.getMax() - SEEK_HOLD_END_MARGIN_MS);
            mPosition = Math.max(0, Math.min(end, next));
            boolean atEdge = next <= 0 || next >= end;
            if (atEdge && !mAtEdge) {
                mButton.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            mAtEdge = atEdge;
            showTime((int) mPosition, mSeekBar.getMax(), mSeekBar.getSecondaryProgress());
            mButton.postOnAnimation(this);
        }

        /** Ends the hold: {@code commit} seeks to the position shown, else the player's own position returns. */
        void finish(boolean commit) {
            if (mActiveSeekHold != this) {
                return;
            }
            mActiveSeekHold = null;
            mButton.removeCallbacks(this);
            if (commit) {
                mSeekCommitTarget = (int) mPosition;
                mSeekCommitAt = SystemClock.uptimeMillis();
                mPresenter.seekChange(mSeekCommitTarget);
                mButton.announceForAccessibility(mTimeStart.getText());
            }
        }
    }

    private static boolean isInside(View view, View ancestor) {
        for (ViewParent p = view.getParent(); p != null; p = p.getParent()) {
            if (p == ancestor) {
                return true;
            }
        }
        return false;
    }

    private boolean isTabView(View view) {
        if (view == null || tabs == null) return false;
        // Каждая вкладка (TabView) является дочерним элементом контейнера внутри TabLayout.
        // Проверяем, совпадает ли родительский View нашего focusedView с контейнером вкладок.
        ViewParent parent = view.getParent();
        // TabLayout содержит дочерний SlidingTabIndicator, который в свою очередь содержит TabView
        return parent != null && parent.getParent() == tabs;
    }

    /** The notification of another book reached this single-top screen: open that book's own screen. */
    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        if (mBookPOJO.getUrl() != null && mBookPOJO.getUrl().equals(sSeriesTabFor)) {
            sSeriesTabFor = null; // brought up by openSeries: its series is known, the tab is there
            getWindow().getDecorView().post(this::showSeriesTab);
            return;
        }
        String json = intent.getStringExtra(ARG_BOOK);
        BookPOJO other = json != null ? BookPOJO.parceJsonToBookPojo(json) : null;
        if (other != null && other.getUrl() != null && !other.getUrl().equals(mBookPOJO.getUrl())) {
            Intent fresh = new Intent(intent);
            fresh.setFlags(intent.getFlags() & ~(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK));
            startActivity(fresh);
        }
    }

    @UnstableApi
    @Override
    protected void onResume() {
        super.onResume();
        if (mScreenOff != null) {
            mScreenOff.arm();
        }
        if (pendingEqualizer) {
            pendingEqualizer = false;
            showEqualizer(pendingEqualizerBook);
        }
        showingView = mBookPOJO.getUrl();
        sShowingOwner = mShowingToken;
        mFavorites.refresh(); //the book may have been (un)marked on another screen meanwhile
        bindSeekButtons();
        rebuildMenu(); //the toolbar settings may have changed meanwhile
        bindSpeedButton(); //the speed may have changed on another book's screen
        View decorView = getWindow().getDecorView();
        int uiOptions = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
        decorView.setSystemUiVisibility(uiOptions);
        mAudioAdapter.refresh();

        if (bottomSheetBehavior != null) {
            bottomSheetBehavior.setState(mPresenter.getState());
        } else {
            bindSelectionBar(true);
        }
    }


    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // on a TV the screen covered black (the player's button, or by itself) comes back with any key
        if (mScreenOff != null && mScreenOff.consume(event)) {
            return true;
        }
        if (mTvPlayerShown && mList != null && mList.hasFocus()) {
            mListScrolledAt = SystemClock.uptimeMillis(); // the remote moves through the chapters
        }
        // on a TV the «Меню» key undoes a jump while its bar is shown (the system would open the book's menu instead)
        if (event.getKeyCode() == KeyEvent.KEYCODE_MENU && Tv.is(this)) {
            boolean offered = android.os.SystemClock.elapsedRealtime() < mTvUndoUntil;
            if (event.getAction() == KeyEvent.ACTION_DOWN && offered && event.getRepeatCount() == 0) {
                mTvUndoUntil = 0;
                mTvMenuTaken = true;
                mPresenter.undoSeek(mTvUndoChapter, mTvUndoMs);
                return true;
            }
            if (mTvMenuTaken) { // the press the undo took: its release must not open the menu
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    mTvMenuTaken = false;
                }
                return true;
            }
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                && (event.getKeyCode() == KEYCODE_MEDIA_PLAY || event.getKeyCode() == KEYCODE_MEDIA_PLAY_PAUSE)
                && !isServiceRunning(getApplicationContext(), MediaPlayerService.class)) {
            mPresenter.buttomPlayClick(mPlayTop);
            return true;
        }
        return handleUserInput(this, event) || super.dispatchKeyEvent(event);
    }


}
