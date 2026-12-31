package link.intertop.audiobooks.presenter;

import link.intertop.audiobooks.util.NetworkBooks;
import link.intertop.audiobooks.smb.SmbUri;
import link.intertop.audiobooks.fragment.NetworkShareDialogFragment;
import io.reactivex.Completable;
import static link.intertop.audiobooks.Consts.getAttributeColor;
import static link.intertop.audiobooks.util.DownloadUtil.getDownloadManager;

import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.IBinder;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AlertDialog;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadIndex;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.preference.PreferenceManager;
import com.arellomobile.mvp.InjectViewState;
import com.arellomobile.mvp.MvpPresenter;
import link.intertop.audiobooks.BookRemovedException;
import link.intertop.audiobooks.CookesExeption;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.policy.BookSkip;
import link.intertop.audiobooks.policy.BookSound;
import link.intertop.audiobooks.policy.DefaultCover;
import link.intertop.audiobooks.policy.EmbeddedCover;
import link.intertop.audiobooks.EncodingExeption;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.activity.ActivityCookies;
import link.intertop.audiobooks.activity.CarModeActivity;
import link.intertop.audiobooks.adapter.ListFocus;
import link.intertop.audiobooks.search.BookAvailability;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.interface_pacatge.book_content.Activity;
import link.intertop.audiobooks.interface_pacatge.book_content.ActivityPresenter;
import link.intertop.audiobooks.interface_pacatge.book_content.AudioModelInterfece;
import link.intertop.audiobooks.model.NextBook;
import link.intertop.audiobooks.model.AudioDBModel;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.model.AudioModel;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.model.Bookmarks;
import link.intertop.audiobooks.room.BookmarkEntity;
import link.intertop.audiobooks.model.OtherArtistModel;
import link.intertop.audiobooks.model.OtherSourceModel;
import link.intertop.audiobooks.net.RateLimitedException;
import link.intertop.audiobooks.pojo.AudioListPOJO;
import link.intertop.audiobooks.pojo.AudioPOJO;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.OtherArtistPOJO;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.service.Checkpoint;
import link.intertop.audiobooks.service.MediaPlayerService;
import link.intertop.audiobooks.service.PlaybackSettings;
import link.intertop.audiobooks.service.SkipSilenceProcessor;
import link.intertop.audiobooks.util.BookProgress;
import link.intertop.audiobooks.util.ChapterLengths;
import link.intertop.audiobooks.util.DeletionPlanner;
import link.intertop.audiobooks.util.DownloadUtil;
import link.intertop.audiobooks.util.ErrorReport;
import link.intertop.audiobooks.util.OwnBookTags;
import link.intertop.audiobooks.util.OwnChapters;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import io.reactivex.Observer;
import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.CompositeDisposable;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;


@InjectViewState
public class BookPresenter extends MvpPresenter<Activity> implements ActivityPresenter {
    private static final String TAG = "BookPresenter";

    public static final String Broadcast_PLAY_PREVIOUS = "PlayPriveos";
    public static final String Broadcast_PLAY_NEXT = "PlayNext";
    /** Toggles: the play/pause button and the PLAY_PAUSE key. */
    public static final String Broadcast_PLAY = "Play";
    /** The PLAY key: plays, never pauses. */
    public static final String Broadcast_RESUME = "Resume";
    /** The playing chapter was chosen in the list: it goes on from its place; once the book is finished, again. */
    public static final String Broadcast_PLAY_CHAPTER = "PlayChapter";
    /** The PAUSE key: pauses, never plays. */
    public static final String Broadcast_PAUSE = "Pause";
    public static final String Broadcast_SEEK_TO = "SeekTo";
    public static final String Broadcast_SEEK_NEXT_30 = "SeekToNext30";
    /** The app asks the service to mark the place now; the service answers with BookActivity.Broadcast_BOOKMARK_ADDED. */
    public static final String Broadcast_ADD_BOOKMARK = "AddBookmark";

    public static final String Broadcast_SEEK_PREVIOUS_10 = "SeekToPrevious10";

    public static final String Broadcast_SHOW_TITLE = "SHOW_TITLE";

    public static final String Broadcast_SET_SPEED = "SET_SPEED";

    public static final String Broadcast_Equalizer = "Equalizer";

    private final BookPOJO mBookPOJO;

    private AudioDBModel mAudioDBModel;

    private AudioListDBModel mAudioListDBModel;

    private final OtherSourceModel mOtherSourceModel;

    private AudioModelInterfece mAudioModel;

    private ArrayList<AudioPOJO> mAudioPOJO;

    /** Index of each chapter of {@link #mAudioPOJO} in the book's full list when it is the offline subset, else null. */
    private int[] mOrdinals;

    /** The playing chapter's index in the book's full list while the player holds this book, else -1. */
    private int mPlayingChapter = -1;
    /** Where the player stands in this book (the chapter's index in the list, the position in it), as last heard. */
    private int mPlaceChapter = -1;
    private int mPlaceMs;
    /**
     * Whether {@link #mPlaceMs} came from the player for {@link #mPlaceChapter}. Not yet when the screen opens on a
     * paused book of a player just started again (the app was closed by the system, the phone restarted): the place
     * is then the book's saved one.
     */
    private boolean mPlaceTimed;
    /** Takes back a seek made by mistake (util.SeekUndo). */
    private final link.intertop.audiobooks.util.SeekUndo mSeekUndo = new link.intertop.audiobooks.util.SeekUndo();

    /** Legacy last-chapter title, shown until the chapter list is loaded; never used to resume. */
    private String last = "";

    private BooksDBModel mBooksDBModel;

    private final CompositeDisposable mDisposables = new CompositeDisposable();

    /**
     * The speed dialog's steps for the slider (touch screens) and for minus and plus held down, 0.05x and half a
     * semitone. One press of them goes by the setting {@link BookSound#PREF_STEP}.
     */
    static final int SPEED_STEPS_PER_UNIT = 20, PITCH_STEPS_PER_SEMITONE = 2;
    /** So often a held minus or plus takes its next step. */
    private static final long HELD_STEP_MS = 200;

    /** The open speed dialog, or null; it belongs to the current screen and goes with it. */
    private android.app.Dialog mSpeedDialog;

    private boolean mIsOfflineFallback = false;

    private Throwable mLastError = null;

    /** Numbers the chapter loads: an offline result is dropped once a newer load started or the screen is gone. */
    private int mAudioLoadId;

    /** The chapter load and the other-readers lookup under way: a repeated {@link #getAudio} replaces them. */
    private Disposable mAudioLoad;
    private Disposable mOtherArtistLoad;

    /** The next book of the series is being looked up, or was: {@link #mNextBook} is the answer, null for none. */
    private Disposable mNextBookLoad;
    private boolean mNextBookLoaded;
    @Nullable
    private NextBook mNextBook;

    private final ServiceConnection serviceConnection;

    //the context the service was bound through; unbinding must use the very same one
    private Context bindContext;

    private Context mContext;

    private boolean error = false;

    private SharedPreferences pref;

    /** The same book on other sites, in the order the sites answered. */
    private final ArrayList<OtherArtistPOJO> mOtherArtistPOJOS = new ArrayList<>();

    /** The other narrators are being loaded or were loaded; the description asks on every show. */
    private boolean mOtherArtistsRequested = false;
    private int mOtherArtistsCount = 0;

    private int state = BottomSheetBehavior.STATE_COLLAPSED;

    public int getState() {
        return state;
    }

    public BookPresenter(@NonNull BookPOJO bookPOJO, @NonNull Context context) {
        mBookPOJO = bookPOJO;
        mBooksDBModel = new BooksDBModel(context);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    mBooksDBModel.addHistory(mBookPOJO);
                } catch (Exception ignored) {}
            }
        }).start();
        mAudioDBModel = new AudioDBModel(context);
        mAudioModel = new AudioModel(context);
        mAudioListDBModel = new AudioListDBModel(context);
        mOtherSourceModel = new OtherSourceModel();
        pref = PreferenceManager.getDefaultSharedPreferences(context);
        mContext = context;

        //commands go through MediaPlayerService.start and broadcasts; the binding only ties the service to this screen
        serviceConnection = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
            }
        };
    }

    public ArrayList<OtherArtistPOJO> getOtherArtistPOJOS() {
        return mOtherArtistPOJOS;
    }

    /** Loads the book's other narrations once; their tab is shown only when there is at least one. */
    public void loadOtherArtists() {
        if (mOtherArtistsRequested) {
            return;
        }
        mOtherArtistsRequested = true;
        mDisposables.add(new OtherArtistModel().getOtherArtist(mBookPOJO)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(artists -> {
                    if (!artists.isEmpty()) {
                        mOtherArtistsCount = artists.size();
                        getViewState().showOtherArtist(artists);
                    }
                }, e -> {
                    Log.d(TAG, "other narrators not loaded: " + e.getMessage());
                    mOtherArtistsRequested = false; // the next description show tries again
                }));
    }

    /** Other narrations found elsewhere (the description's own search): shown once, updated if a larger list arrives. */
    public void otherArtistsLoaded(@NonNull ArrayList<OtherArtistPOJO> artists) {
        if (artists.isEmpty() || (mOtherArtistsRequested && artists.size() <= mOtherArtistsCount)) {
            return;
        }
        mOtherArtistsRequested = true;
        mOtherArtistsCount = artists.size();
        getViewState().showOtherArtist(artists);
    }

    /** The speed this book plays at ({@link BookSound}). */
    private float speed() {
        return BookSound.speed(mBookPOJO.getUrl());
    }

    /** This book's pitch, in semitones, 0 the recording's own. */
    private float pitch() {
        return BookSound.pitch(mBookPOJO.getUrl());
    }

    private void setSpeed(float value) {
        BookSound.setSpeed(mBookPOJO.getUrl(), value);
        sendSound();
        getViewState().showSpeed(speed());
    }

    private void setPitch(float value) {
        BookSound.setPitch(mBookPOJO.getUrl(), value);
        sendSound();
    }

    /** "+1,5", "0", "−2": semitones from the recording's own pitch. */
    static String pitchText(float value) {
        int tenths = Math.round(PlaybackSettings.clampPitch(value) * 10);
        int size = Math.abs(tenths);
        return (tenths > 0 ? "+" : tenths < 0 ? "−" : "") + size / 10 + (size % 10 == 0 ? "" : "," + size % 10);
    }

    /** The pitch slider's position of {@code value}; its middle is 0. */
    static int pitchStep(float value) {
        return Math.round((PlaybackSettings.clampPitch(value) + PlaybackSettings.MAX_PITCH) * PITCH_STEPS_PER_SEMITONE);
    }

    static float pitchAt(int step) {
        return PlaybackSettings.clampPitch((float) step / PITCH_STEPS_PER_SEMITONE - PlaybackSettings.MAX_PITCH);
    }

    /** "1,5×", "1×", "0,25×": the speed as the book's toolbar and menu show it. */
    public static String speedText(float value) {
        int hundredths = Math.round(PlaybackSettings.clampSpeed(value) * 100);
        int fraction = hundredths % 100;
        String text = String.valueOf(hundredths / 100);
        if (fraction != 0) {
            text += "," + (fraction % 10 == 0 ? String.valueOf(fraction / 10) : (fraction < 10 ? "0" : "") + fraction);
        }
        return text + "×";
    }

    /** The speed dialog's slider position of {@code value}. */
    static int speedStep(float value) {
        return Math.round((PlaybackSettings.clampSpeed(value) - PlaybackSettings.MIN_SPEED) * SPEED_STEPS_PER_UNIT);
    }

    /** The speed at a slider position, rounded to hundredths. */
    static float speedAt(int step) {
        float value = PlaybackSettings.MIN_SPEED + (float) step / SPEED_STEPS_PER_UNIT;
        return PlaybackSettings.clampSpeed(Math.round(value * 100) / 100f);
    }

    /**
     * The speed a step of the dialog's minus ({@code direction} -1) or plus (+1) away, {@code perUnit} steps in 1x: the
     * next one strictly below or above (by 0,05× 1,25× goes to 1,2× or 1,3×; 1,23× to 1,2× or 1,25×), within the
     * player's range.
     */
    static float speedStepped(float value, int direction, int perUnit) {
        return PlaybackSettings.clampSpeed(stepped(PlaybackSettings.clampSpeed(value), direction, perUnit));
    }

    /** The same for the pitch, {@code perSemitone} steps in a semitone. */
    static float pitchStepped(float value, int direction, int perSemitone) {
        return PlaybackSettings.clampPitch(stepped(PlaybackSettings.clampPitch(value), direction, perSemitone));
    }

    /** A value off a step only by float rounding counts as on it; the result is always a whole step, no drift. */
    private static float stepped(float value, int direction, int perUnit) {
        double steps = value * (double) perUnit;
        int next = direction > 0 ? (int) Math.floor(steps + 1e-3) + 1 : (int) Math.ceil(steps - 1e-3) - 1;
        return next / (float) perUnit;
    }

    /** The player takes up its book's speed and pitch as they are now: this book's, when it is the one playing. */
    private void sendSound() {
        getViewState().broadcastSend(new Intent(Broadcast_SET_SPEED));
    }

    @Override
    protected void onFirstViewAttach() {
        super.onFirstViewAttach();
        if (mAudioDBModel.isset(mBookPOJO.getUrl())) {
            last = mAudioDBModel.getName(mBookPOJO.getUrl());
        }

        if (!MediaPlayerService.isPlay()) {
            if (!last.isEmpty()) {
                showOwnTitle(last);
            }
        } else {
            getViewState().setImageDrawable(R.drawable.ic_pause);
            Intent broadcastIntent = new Intent(Broadcast_SHOW_TITLE);
            getViewState().broadcastSend(broadcastIntent);
        }
        getAudio();
    }

    /** The favourite items follow BookActivity's BookFavorites, which reads the book's state off the main thread. */
    @Override
    public void onCreateOptionsMenu(Menu menu) {
    }

    @Override
    public void onStop() {
        //the service binding is released in unbindPlayerService() when the screen is really finished:
        //unbinding on every stop (rotation, opening another screen) would release a paused player
    }

    @Override
    public void onCreate(final Context context) {
        if (mBooksDBModel == null || mContext == null) {
            mBooksDBModel = new BooksDBModel(context);
        }
        if (mAudioDBModel == null || mContext == null) {
            mAudioDBModel = new AudioDBModel(context);
        }
        if (mAudioModel == null || mContext == null) {
            mAudioModel = new AudioModel(context);
        }
        if (mAudioListDBModel == null || mContext == null) {
            mAudioListDBModel = new AudioListDBModel(context);
        }
        if (pref == null || mContext == null) {
            pref = PreferenceManager.getDefaultSharedPreferences(context);
        }
        mContext = context;
    }

    @Override
    public void onItemSelected(View view, int position) {
        if (mAudioPOJO != null && position >= 0 && position < mAudioPOJO.size()) {
            last = mAudioPOJO.get(position).getName();
            getViewState().showTitle(last);
            if (playsThisBook()) {
                if (mPlayingChapter >= 0 && position == mPlaceChapter) {
                    // the chapter the player is in: a touch never loses the place in it
                    getViewState().broadcastSend(new Intent(Broadcast_PLAY_CHAPTER));
                    return;
                }
            } else {
                Checkpoint left = resumePoint();
                if (position == left.chapterIndex) {
                    playAudio(position, left.positionMs, true); // the chapter the book was left in
                    return;
                }
            }
            offerSeekUndo(position, 0);
            playAudio(position, 0, true);
        }
    }

    @Override
    public void onOptionsMenuItemSelected(MenuItem item) {
        onPlayerActionSelected(item.getItemId());
    }

    @Override
    public void onPlayerActionSelected(int itemId) {
        //the favourite items, the speed and the sleep timer are BookActivity's
        if (itemId == R.id.refresh) {
            getViewState().refreshActivity();
        } else if (itemId == R.id.share) {
            getViewState().shareTextUrl();
        } else if (itemId == R.id.addMainScreen) {
            getViewState().addToMainScreen(mBookPOJO);
        } else if (itemId == R.id.openSite) {
            Intent browserIntent = new Intent(Intent.ACTION_VIEW,
                    Uri.parse(mBookPOJO.getUrl()));
            getViewState().activityStart(browserIntent);
        } else if (itemId == R.id.car_mode) {
            //it drives the player, so the player must hold a book (this screen loads its own into it)
            if (MediaPlayerService.currentBook() == null) {
                getViewState().showToast(R.string.car_mode_no_book);
            } else {
                getViewState().activityStart(new Intent(mContext, CarModeActivity.class));
            }
        } else if (itemId == R.id.equalizer) {
            Intent breadCast = new Intent(Broadcast_Equalizer);
            getViewState().broadcastSend(breadCast);
        } else if (itemId == R.id.settings) {
            getViewState().startMainActivity(Consts.FRAGMENT_SETTINGS);
        }
    }

    /** Called by Moxy when the screen is gone for good; playback is the service's business and goes on. */
    @Override
    public void onDestroy() {
        mAudioLoadId++; // an offline load still running finds nothing to hand its chapters to
        mDisposables.dispose();
        unbindPlayerService();
        mAudioDBModel.closeDB();
        mAudioListDBModel.closeDB();
        mBooksDBModel.closeDB();
        super.onDestroy();
    }

    private void onCompleteAudio() {
        if (mAudioPOJO != null && !mAudioPOJO.isEmpty()) {
            if (mAudioPOJO.size() == 1 && mAudioPOJO.get(0).getUrl() != null && mAudioPOJO.get(0).getUrl().isEmpty()) {
                getViewState().showToast(mAudioPOJO.get(0).getName());
                return;
            }
            Log.d(TAG, "onComplete");
            // a book of files has no page: its list is the stored one, which their chapters may just now divide
            if (!error && !mIsOfflineFallback && !DeletionPlanner.hasNoPage(mBookPOJO.getUrl())) {
                try {
                    mAudioListDBModel.syncChapters(mBookPOJO, mAudioPOJO);
                } catch (android.database.sqlite.SQLiteException e) {
                    // the device's storage is full (or failing): the book still opens and plays from the list read,
                    // only its chapters are not kept; a crash here closed the app on every book opened
                    Log.w(TAG, "chapters not kept", e);
                    if (e instanceof android.database.sqlite.SQLiteFullException) {
                        getViewState().showToast(R.string.storage_full_chapters);
                    }
                }
            }

            boolean asked = NextBook.takePlayOnOpen(mBookPOJO.getUrl());
            String restoring = MediaPlayerService.restoringBookUrl();
            if (mBookPOJO.getUrl().equals(MediaPlayerService.currentBookUrl())
                    || mBookPOJO.getUrl().equals(restoring)) {
                //the player already holds this book (e.g. opened from the notification), or reads it from the
                //database to play («Слушать последнюю книгу» at start): show it, never restart it
                getViewState().broadcastSend(new Intent(Broadcast_SHOW_TITLE));
                getViewState().showProgres(false);
                if (asked && restoring == null && !MediaPlayerService.isPlay()) {
                    playThisBook();
                }
                return;
            }

            if (asked) {
                // "listen" of the next book's offer: an explicit start, whatever the settings say of opening a book
                startThisBookFromCheckpoint();
                getViewState().showProgres(false);
                return;
            }

            Checkpoint checkpoint = resumePoint();
            int curentTrack = checkpoint.chapterIndex;
            AudioPOJO pojo = mAudioPOJO.get(curentTrack);
            //another book plays, or is read from the database to play
            boolean otherPlays = MediaPlayerService.isPlay() || restoring != null;
            if (!otherPlays) {
                showOwnTitle(pojo.getName());
            }

            boolean keepOtherBook = pref.getBoolean("reproductionPref", true) && otherPlays;
            if (!keepOtherBook) {
                //one command; autoplay decides the intent, nothing toggles afterwards
                // the autoplay is the app's own start: a listened mark stays
                playAudio(curentTrack, checkpoint.positionMs, pref.getBoolean("autoPlayPref", false), true);
            } else {
                //play now toggles the other book: say once how to switch to this one
                getViewState().showSwitchBookHint();
            }
            getViewState().setSelected(curentTrack, pojo.getName());
            if (keepOtherBook) {
                showOwnPlace();
            }

            getViewState().showProgres(false);
        }
    }

    /**
     * The time line of this book while the player holds another one: where it was left, in the length of that chapter
     * as far as known; a book never played at 00:00.
     */
    private void showOwnPlace() {
        if (mAudioPOJO == null || mAudioPOJO.isEmpty()) {
            getViewState().updateTime(0, 0, 0);
            return;
        }
        Checkpoint place = resumePoint();
        int seconds = mAudioPOJO.get(place.chapterIndex).getTime();
        int end = Math.max(0, seconds) * 1000;
        int at = (int) Math.max(0, end > 0 ? Math.min(place.positionMs, end) : place.positionMs);
        getViewState().updateTime(at, Math.max(end, at), 0);
    }

    /** Where to resume this book: its checkpoint, mapped onto the loaded (possibly offline) chapter list. */
    private Checkpoint resumePoint() {
        String url = mBookPOJO.getUrl();
        Checkpoint saved = new StorageUtil(mContext.getApplicationContext()).loadCheckpoint(url);
        if (saved == null) {
            return new Checkpoint(url, 0, 0);
        }
        if (mOrdinals == null) {
            return OwnChapters.within(saved.clampTo(mAudioPOJO.size()), mAudioPOJO);
        }
        for (int i = 0; i < mOrdinals.length; i++) {
            if (mOrdinals[i] == saved.chapterIndex) {
                return new Checkpoint(url, i, saved.positionMs);
            }
        }
        //the chapter has no offline copy: start the first one that has, from its beginning
        return new Checkpoint(url, 0, 0);
    }

    /**
     * The speed and the pitch: each with minus and plus, and on a touch screen a slider between them (a remote moves a
     * slider in big jumps). Under them skip silence, one for all books, and the seconds of the jingles this book skips:
     * each has its own checkbox, so the reset leaves them. A change is heard and kept at once, so back or a tap outside only close.
     */
    @Override
    public void buttonSpeedClick(View view, boolean over) {
        Context context = view.getContext();
        final boolean tv = ListFocus.isTv(context);
        dismissSpeedDialog();

        View content = LayoutInflater.from(context).inflate(R.layout.dialog_speed, null);
        ViewGroup blocks = content.findViewById(R.id.speedRows);
        for (int i = 0; i < blocks.getChildCount(); i++) {
            android.graphics.drawable.GradientDrawable block = new android.graphics.drawable.GradientDrawable();
            block.setCornerRadius(12 * context.getResources().getDisplayMetrics().density);
            block.setColor(link.intertop.audiobooks.PaletteBinder.blockSurface(context));
            blocks.getChildAt(i).setBackground(block);
            blocks.getChildAt(i).setClipToOutline(true); //the touch of its row keeps to the corners
        }
        final Runnable showSpeed = bindSound(content.findViewById(R.id.speedRow), tv,
                new int[] {BookSound.isOne() ? R.string.sound_speed_one : R.string.sound_speed,
                        R.string.speed_down, R.string.speed_up},
                speedStep(PlaybackSettings.MAX_SPEED), () -> speedStep(speed()), () -> speedText(speed()),
                step -> setSpeed(speedAt(step)),
                direction -> setSpeed(speedStepped(speed(), direction, 100 / BookSound.step())),
                direction -> setSpeed(speedStepped(speed(), direction, SPEED_STEPS_PER_UNIT)));
        final Runnable showPitch = bindSound(content.findViewById(R.id.pitchRow), tv,
                new int[] {R.string.sound_pitch, R.string.pitch_down, R.string.pitch_up},
                pitchStep(PlaybackSettings.MAX_PITCH), () -> pitchStep(pitch()), () -> pitchText(pitch()),
                step -> setPitch(pitchAt(step)),
                direction -> setPitch(pitchStepped(pitch(), direction, 10 / BookSound.step())),
                direction -> setPitch(pitchStepped(pitch(), direction, PITCH_STEPS_PER_SEMITONE)));
        bindSkipSilence(content, tv);
        bindSkipJingles(content, tv);
        final Runnable reset = () -> {
            setSpeed(1f);
            setPitch(0f);
            showSpeed.run();
            showPitch.run();
        };
        if (over && !tv) {
            showSpeedOver(view, content, reset);
            return;
        }

        AlertDialog.Builder builder = new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(context)
                .setIcon(R.drawable.ic_speedometer)
                .setTitle(R.string.title_set_speed_popup)
                .setView(content)
                .setNeutralButton(R.string.sound_reset, null)
                .setOnDismissListener(dialog -> mSpeedDialog = null);
        if (tv) {
            builder.setPositiveButton(R.string.close, null);
        }
        AlertDialog dialog = builder.show();
        mSpeedDialog = dialog;
        if (tv) { // not on "Close", where it would start
            content.findViewById(R.id.speedRow).findViewById(R.id.soundUp).requestFocus();
        }
        // set on the button itself: the dialog stays open to show what the reset did
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(button -> reset.run());
    }

    /**
     * The speed window over the player's button, its blocks from the thumb up: the speed, the pitch, the jingles, skip
     * silence.
     */
    private void showSpeedOver(View button, View content, Runnable reset) {
        Context context = button.getContext();
        ViewGroup rows = content.findViewById(R.id.speedRows);
        for (int id : new int[] {R.id.pitchBlock, R.id.speedBlock}) {
            View row = rows.findViewById(id);
            rows.removeView(row);
            rows.addView(row);
        }
        android.widget.LinearLayout card = (android.widget.LinearLayout)
                LayoutInflater.from(context).inflate(R.layout.dialog_speed_over, null);
        card.addView(content, new android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        android.app.Dialog dialog =
                new link.intertop.audiobooks.dialogs.OverButtonDialog(context, card, () -> button);
        card.findViewById(R.id.speedClose).setOnClickListener(v -> dialog.dismiss());
        card.findViewById(R.id.speedReset).setOnClickListener(v -> reset.run());
        dialog.setOnDismissListener(d -> mSpeedDialog = null);
        mSpeedDialog = dialog;
        // on a low screen the rows scroll: the speed, the last of them, is the one in sight
        content.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (bottom - top != oldBottom - oldTop) {
                v.scrollTo(0, rows.getHeight());
            }
        });
        android.content.res.Configuration screen = context.getResources().getConfiguration();
        if (screen.screenWidthDp / screen.fontScale < 260) { // no room for the title beside it: Back or a tap closes
            card.findViewById(R.id.speedClose).setVisibility(View.GONE);
        }
        dialog.show();
    }

    /** «Пропуск тишины» in the speed dialog, and its level while it is on; the player hears of both by the settings. */
    private void bindSkipSilence(View content, boolean tv) {
        final SharedPreferences settings =
                PreferenceManager.getDefaultSharedPreferences(content.getContext());
        final String[] levels = content.getResources().getStringArray(R.array.skip_silence_levels);
        final java.util.function.IntSupplier level = () -> Math.max(0, Math.min(levels.length - 1,
                settings.getInt(SkipSilenceProcessor.PREF_LEVEL, SkipSilenceProcessor.DEFAULT_LEVEL)
                        - SkipSilenceProcessor.MIN_LEVEL));
        final Step set = step -> settings.edit().putInt(SkipSilenceProcessor.PREF_LEVEL,
                SkipSilenceProcessor.MIN_LEVEL + Math.max(0, Math.min(levels.length - 1, step))).apply();
        final View levelRow = content.findViewById(R.id.skipSilenceLevelRow);
        bindSound(levelRow, tv, new int[] {R.string.skip_silence_level, R.string.skip_silence_level_down,
                        R.string.skip_silence_level_up},
                levels.length - 1, level, () -> levels[level.getAsInt()], set,
                direction -> set.to(level.getAsInt() + direction), null);

        final View row = content.findViewById(R.id.skipSilenceRow);
        final android.widget.CheckBox toggle = content.findViewById(R.id.skipSilence);
        link.intertop.audiobooks.PaletteBinder.tintControls(toggle,
                link.intertop.audiobooks.PaletteBinder.accent(content.getContext()));
        toggle.setChecked(settings.getBoolean(SkipSilenceProcessor.PREF, false));
        levelRow.setVisibility(toggle.isChecked() ? View.VISIBLE : View.GONE);
        row.setOnClickListener(v -> {
            boolean on = !toggle.isChecked();
            toggle.setChecked(on);
            settings.edit().putBoolean(SkipSilenceProcessor.PREF, on).apply();
            levelRow.setVisibility(on ? View.VISIBLE : View.GONE);
            getViewState().showSpeed(speed()); //its button shows that something is at work
        });
    }

    /**
     * «Пропуск заставок»: this book's seconds at the beginning and at the end of a chapter, while it is on. Taken off, they
     * wait here for the tick to come back while the dialog is open. The player hears of them by {@link BookSkip}.
     */
    private void bindSkipJingles(View content, boolean tv) {
        final String url = mBookPOJO.getUrl();
        final Context context = content.getContext();
        final int[] seconds = {BookSkip.start(url), BookSkip.end(url)};
        final View[] rows = {content.findViewById(R.id.skipJinglesStartRow), content.findViewById(R.id.skipJinglesEndRow)};
        final int[] names = {R.string.skip_jingles_start, R.string.skip_jingles_end};
        final android.widget.CheckBox toggle = content.findViewById(R.id.skipJingles);
        link.intertop.audiobooks.PaletteBinder.tintControls(toggle,
                link.intertop.audiobooks.PaletteBinder.accent(context));
        toggle.setChecked(BookSkip.isSet(url));
        for (int i = 0; i < rows.length; i++) {
            final int at = i;
            final Step set = value -> {
                seconds[at] = BookSkip.clamp(value);
                BookSkip.set(url, seconds[0], seconds[1], at == 0);
                getViewState().showSpeed(speed()); //its button shows that something is at work
            };
            final Step step = direction -> set.to(seconds[at] + direction);
            bindSound(rows[at], tv, new int[] {names[at], R.string.skip_jingles_down, R.string.skip_jingles_up},
                    BookSkip.MAX, () -> seconds[at],
                    () -> context.getString(R.string.skip_jingles_seconds, seconds[at]), set, step, step);
            rows[at].setVisibility(toggle.isChecked() ? View.VISIBLE : View.GONE);
        }
        content.findViewById(R.id.skipJinglesRow).setOnClickListener(v -> {
            boolean on = !toggle.isChecked();
            toggle.setChecked(on);
            BookSkip.set(url, on ? seconds[0] : 0, on ? seconds[1] : 0, false);
            for (View row : rows) {
                row.setVisibility(on ? View.VISIBLE : View.GONE);
            }
            getViewState().showSpeed(speed());
        });
    }

    private interface Step {
        void to(int step);
    }

    /**
     * One setting of the speed dialog. {@code texts}: its name and what minus and plus do; {@code slide} takes the
     * slider's position, {@code press} -1 or 1, and so does {@code hold}, again and again while minus or plus is held
     * down (null: holding does nothing). Returns what shows the value as it is now.
     */
    private static Runnable bindSound(View row, boolean tv, int[] texts, int max,
            java.util.function.IntSupplier position, java.util.function.Supplier<String> text, Step slide, Step press,
            @Nullable Step hold) {
        ((TextView) row.findViewById(R.id.soundName)).setText(texts[0]);
        final TextView value = row.findViewById(tv ? R.id.soundValueTv : R.id.soundValue);
        final SeekBar seek = row.findViewById(R.id.soundSeek);
        row.findViewById(tv ? R.id.soundValue : R.id.soundValueTv).setVisibility(View.GONE);
        seek.setVisibility(tv ? View.GONE : View.VISIBLE);
        seek.setContentDescription(row.getContext().getString(texts[0]));
        link.intertop.audiobooks.PaletteBinder.tintControls(seek,
                link.intertop.audiobooks.PaletteBinder.accent(row.getContext()));
        //no SeekBar.setMin below API 26: position 0 is the least value
        seek.setMax(max);
        seek.setKeyProgressIncrement(1);
        final Runnable show = () -> {
            value.setText(text.get());
            seek.setProgress(position.getAsInt());
        };
        show.run();
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) { // a value from a media controller may be between two positions: showing it keeps it
                    slide.to(progress);
                    value.setText(text.get());
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        // never disabled at an end: a focused button that turns disabled sends a TV remote's focus elsewhere
        View down = row.findViewById(R.id.soundDown);
        if (!tv) { // on a TV the filled button shows where the remote is
            android.util.TypedValue flat = new android.util.TypedValue();
            row.getContext().getTheme().resolveAttribute(
                    androidx.appcompat.R.attr.selectableItemBackgroundBorderless, flat, true);
            down.setBackgroundResource(flat.resourceId);
            row.findViewById(R.id.soundUp).setBackgroundResource(flat.resourceId);
        }
        down.setContentDescription(row.getContext().getString(texts[1]));
        down.setOnClickListener(button -> {
            press.to(-1);
            show.run();
        });
        View up = row.findViewById(R.id.soundUp);
        up.setContentDescription(row.getContext().getString(texts[2]));
        up.setOnClickListener(button -> {
            press.to(1);
            show.run();
        });
        if (hold != null) {
            stepWhileHeld(down, hold, -1, show);
            stepWhileHeld(up, hold, 1, show);
        }
        return show;
    }

    /** By a finger and by a remote's OK alike; ends when the button is let go of, loses the focus or is gone. */
    private static void stepWhileHeld(View button, Step hold, int direction, Runnable show) {
        button.setOnLongClickListener(held -> {
            new Runnable() {
                @Override
                public void run() {
                    if (held.isPressed() && held.isAttachedToWindow()) {
                        hold.to(direction);
                        show.run();
                        held.postDelayed(this, HELD_STEP_MS);
                    }
                }
            }.run();
            return true;
        });
    }

    /** The screen is going. */
    public void dismissSpeedDialog() {
        if (mSpeedDialog != null) {
            mSpeedDialog.dismiss();
        }
    }


    @Override
    public void buttomPreviousClick(View view) {
        if (mAudioPOJO != null && !mAudioPOJO.isEmpty()) {
            offerSeekUndo(Math.max(0, mPlaceChapter - 1), 0);
            Intent broadcastIntent = new Intent(Broadcast_PLAY_PREVIOUS);
            getViewState().broadcastSend(broadcastIntent);
        }
    }

    @Override
    public void buttomPlayClick(View view) {
        if (MediaPlayerService.currentBookUrl() == null) {
            //no book in the player: start this one playing, from where it was left
            if (mAudioPOJO != null && !mAudioPOJO.isEmpty()) {
                Checkpoint checkpoint = resumePoint();
                playAudio(checkpoint.chapterIndex, checkpoint.positionMs, true);
            }
            return;
        }
        Intent broadcastIntent = new Intent(Broadcast_PLAY);
        getViewState().broadcastSend(broadcastIntent);
    }

    /** Whether the player holds another book than this loaded one, so holding play may switch to this one. */
    @Override
    public boolean canSwitchToThisBook() {
        String playing = MediaPlayerService.currentBookUrl();
        return playing != null && !playing.equals(mBookPOJO.getUrl()) && mAudioPOJO != null && !mAudioPOJO.isEmpty();
    }

    /** Replaces the other book in the player with this one, started where it was left, as a normal start does. */
    @Override
    public void switchToThisBook() {
        if (!canSwitchToThisBook()) {
            return;
        }
        startThisBookFromCheckpoint();
    }

    /** The description's listen action: controls this book, switching the player to it when another book is loaded. */
    @Override
    public void playThisBook() {
        if (playsThisBook()) {
            getViewState().broadcastSend(new Intent(Broadcast_PLAY));
        } else {
            startThisBookFromCheckpoint();
        }
    }

    private void startThisBookFromCheckpoint() {
        if (mAudioPOJO == null || mAudioPOJO.isEmpty()) {
            if (error) { // the chapters did not load: asked for again, and what is wrong is told again
                getAudio();
            }
            return;
        }
        Checkpoint checkpoint = resumePoint();
        AudioPOJO pojo = mAudioPOJO.get(checkpoint.chapterIndex);
        getViewState().showTitle(pojo.getName());
        getViewState().setSelected(checkpoint.chapterIndex, pojo.getName());
        playAudio(checkpoint.chapterIndex, checkpoint.positionMs, true);
    }

    @Override
    public void buttomRewindClick(View view) {
        Intent broadcastIntent = new Intent(Broadcast_SEEK_PREVIOUS_10);
        getViewState().broadcastSend(broadcastIntent);
    }

    @Override
    public void buttomForwardClick(View view) {
        Intent broadcastIntent = new Intent(Broadcast_SEEK_NEXT_30);
        getViewState().broadcastSend(broadcastIntent);
    }

    @Override
    public void seekBy(long ms) {
        Intent broadcastIntent = new Intent(ms < 0 ? Broadcast_SEEK_PREVIOUS_10 : Broadcast_SEEK_NEXT_30);
        broadcastIntent.putExtra("ms", Math.abs(ms));
        getViewState().broadcastSend(broadcastIntent);
    }

    @Override
    public void seekChange(int progress) {
        if (!playsThisBook()) {
            showOwnPlace(); // the player holds another book: the move must not seek in it
            return;
        }
        offerSeekUndo(mPlaceChapter, progress);
        Intent broadcastIntent = new Intent(Broadcast_SEEK_TO);
        broadcastIntent.putExtra("postion", progress);
        getViewState().broadcastSend(broadcastIntent);
    }

    @Override
    public void buttomNextClick(View view) {
        if (mAudioPOJO != null && !mAudioPOJO.isEmpty()) {
            offerSeekUndo(Math.min(mAudioPOJO.size() - 1, mPlaceChapter + 1), 0);
            Intent broadcastIntent = new Intent(Broadcast_PLAY_NEXT);
            getViewState().broadcastSend(broadcastIntent);
        }

    }

    @Override
    public void setImageDrawable(int id) {
        getViewState().setImageDrawable(id);
    }

    /**
     * The player's progress; while it plays this book, also the description's time line (BookProgress). Another
     * book's progress is not this one's: the time line shows this book's own place instead.
     */
    @Override
    public void updateTime(int timeCurrent, int timeEnd, int buffered) {
        if (!playsThisBook()) {
            showOwnPlace();
            return;
        }
        getViewState().updateTime(timeCurrent, timeEnd, buffered);
        mPlaceMs = timeCurrent;
        mPlaceTimed = true;
        if (mPlayingChapter >= 0 && playsThisBook()) {
            BookProgress.position(mBookPOJO.getUrl(), mPlayingChapter, timeCurrent);
        }
    }

    /** The player's chapter: when it is this book's, the progress that follows is in it. */
    @Override
    public void setSelected(int pos, @NonNull String name) {
        if (playsThisBook()) { // another book's chapter of the same number and name is not this one's
            getViewState().setSelected(pos, name);
            if (pos != mPlaceChapter) {
                mPlaceTimed = false; // the time known is the previous chapter's
            }
            mPlaceChapter = pos;
        } else {
            mPlaceChapter = -1;
        }
        mPlayingChapter = playsThisBook() && mAudioPOJO != null && pos >= 0 && pos < mAudioPOJO.size()
                && name.equals(mAudioPOJO.get(pos).getName()) ? ordinal(mOrdinals, pos) : -1;
    }

    /**
     * A chapter of this book on the player's top row; not while the player holds another book, whose chapter the row
     * shows after that book's name (the player sends it).
     */
    private void showOwnTitle(@NonNull String chapter) {
        String held = MediaPlayerService.currentBookUrl();
        if (held == null || held.equals(mBookPOJO.getUrl())) {
            getViewState().showTitle(chapter);
        } else {
            getViewState().broadcastSend(new Intent(Broadcast_SHOW_TITLE));
        }
    }

    private boolean playsThisBook() {
        return mBookPOJO.getUrl() != null && mBookPOJO.getUrl().equals(MediaPlayerService.currentBookUrl());
    }

    /** The index in the book's full list of chapter {@code index} of a list that is the subset {@code ordinals}, or all. */
    static int ordinal(@Nullable int[] ordinals, int index) {
        return ordinals != null && index < ordinals.length ? ordinals[index] : index;
    }

    /** The chapters' lengths in seconds (0 = unknown), in their order. */
    public static int[] secondsOf(@NonNull List<AudioPOJO> chapters) {
        int[] seconds = new int[chapters.size()];
        for (int i = 0; i < seconds.length; i++) {
            seconds[i] = chapters.get(i).getTime();
        }
        return seconds;
    }

    /**
     * The time line counts every length it can know (ChapterLengths): those the player learned and those of the
     * chapters held on the device fill the site's gaps, in the background; then it is fed again, for load
     * {@code load} if still the current one.
     */
    private void completeLengths(int load) {
        final String url = mBookPOJO.getUrl();
        if (url == null || mAudioPOJO == null || mAudioPOJO.isEmpty()) {
            return;
        }
        final List<AudioPOJO> playlist = new ArrayList<>(mAudioPOJO);
        final int[] ordinals = mOrdinals;
        mDisposables.add(Single.fromCallable(() -> ChapterLengths.complete(mContext, url, playlist, ordinals))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(seconds -> {
                    if (load == mAudioLoadId) {
                        feedChapters(seconds);
                    }
                }, e -> Log.w(TAG, "completeLengths", e)));
    }

    /** The book's chapter lengths, in its full list's order, for the description's time line. */
    private void feedChapters(@NonNull int[] seconds) {
        if (seconds.length > 0 && mBookPOJO.getUrl() != null) {
            BookProgress.chapters(mBookPOJO.getUrl(), seconds);
        }
    }

    @Override
    public void showTitle(@NonNull String title) {
        getViewState().showTitle(title);
    }

    @Override
    public void stateCollapsed() {
        state = BottomSheetBehavior.STATE_COLLAPSED;
        getViewState().stateCollapsed();
    }

    @Override
    public void stateExpanded() {
        state = BottomSheetBehavior.STATE_EXPANDED;
        getViewState().stateExpanded();
    }

    @Override
    public void stateElse() {
        getViewState().stateElse();
    }

    @UnstableApi
    @Override
    public void dowland(HashSet<String> data) {
        if (mAudioPOJO == null) return;
        DownloadUtil.addDownloads(mContext, mBookPOJO, mAudioPOJO, data);
    }
    @UnstableApi
    @Override
    public void delete(HashSet<String> data) {
        if (data == null || data.isEmpty() || mBookPOJO == null || mBookPOJO.getUrl() == null) return;

        final boolean isImported = link.intertop.audiobooks.util.DeletionPlanner.isImportedBook(mBookPOJO.getUrl());
        link.intertop.audiobooks.util.DownloadStorageHelper.deleteChapters(mContext, mBookPOJO.getUrl(), new HashSet<>(data),
                (deleted, total) -> {
                    getViewState().showToast(mContext.getString(R.string.delete_result, deleted, total));
                    if (isImported) {
                        getAudio();
                    } else {
                        getViewState().updateAdapter();
                    }
                });
    }

    @Override
    public void getAudio() {
        error = false;
        mIsOfflineFallback = false;
        mLastError = null;
        final int load = ++mAudioLoadId;
        getViewState().showProgres(true);

        // For imported/local books — skip network, load from DB directly
        if (mBookPOJO.getUrl() != null && mBookPOJO.getUrl().contains("/imported/")) {
            try {
                synchronized (OwnBookTags.DIVIDING) {
                    ArrayList<AudioPOJO> stored = storedChapters();
                    if (stored.isEmpty() && SmbUri.isBook(mBookPOJO.getUrl())) {
                        restoreNetworkBook(load);
                        return;
                    }
                    mAudioPOJO = stored;
                    mOrdinals = null;
                    feedChapters(secondsOf(mAudioPOJO));
                    completeLengths(load);
                    getViewState().showData(mAudioPOJO, mBookPOJO.getUrl(), mAudioPOJO.size());
                    getViewState().showProgres(false);
                    error = false;
                    onCompleteAudio();
                }
                OwnBookTags.divideOpened(mContext, mBookPOJO.getUrl());
            } catch (Exception e) {
                Log.e(TAG, "getAudio: imported book error", e);
                getViewState().showProgres(false);
                getViewState().showToast("Ошибка загрузки импортированной книги: " + e.getMessage());
            }
            return;
        }
        // its site's covers are never requested: the one in its audio, at once from the chapters kept for it (online,
        // offline or after a failed page alike); its page's first chapter follows in onNext
        EmbeddedCover.fetch(mContext, mBookPOJO.getUrl(), null);
        if (!Consts.isNetworkAvailable(mContext)) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    loadOfflineLocalAudioSync(load);
                }
            }, "offline-fallback-thread").start();
            return;
        }

        mAudioModel.getAudio(mBookPOJO.getUrl())
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(new Observer<ArrayList<AudioPOJO>>() {
                    @Override
                    public void onComplete() {
                        onCompleteAudio();
                    }
                    @UnstableApi
                    @Override
                    public void onError(@NotNull Throwable e) {
                        Log.e(TAG, "getAudio network error: ", e);
                        mLastError = e;
                        BookAvailability.learn(mContext, mBookPOJO.getUrl(), BookAvailability.failed(e));
                        new Thread(new Runnable() {
                            @Override
                            public void run() {
                                loadOfflineLocalAudioSync(load);
                            }
                        }, "offline-fallback-thread").start();
                    }

                    @Override
                    public void onNext(@NotNull ArrayList<AudioPOJO> bookPOJOS) {
                        mAudioPOJO = bookPOJOS;
                        mOrdinals = null;
                        BookAvailability.learn(mContext, mBookPOJO.getUrl(),
                                BookAvailability.loaded(bookPOJOS.size()));
                        if (DefaultCover.replaces(mBookPOJO.getUrl()) && !bookPOJOS.isEmpty()) {
                            // its site's covers are never requested: the one in its audio, in the background
                            EmbeddedCover.fetch(mContext, mBookPOJO.getUrl(), bookPOJOS.get(0).getUrl());
                        }
                        feedChapters(secondsOf(mAudioPOJO));
                        completeLengths(load);
                        getViewState().showData(mAudioPOJO, mBookPOJO.getUrl(), mAudioPOJO.size());
                        error = false;
                    }

                    @Override
                    public void onSubscribe(@NotNull Disposable d) {
                        mAudioLoad = replace(mAudioLoad, d);
                    }
                });

        mOtherSourceModel.getOtherArtist(mBookPOJO)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(new Observer<ArrayList<OtherArtistPOJO>>() {
                    @Override
                    public void onComplete() {
                    }

                    @Override
                    public void onError(@NotNull Throwable e) {
                        Log.d(TAG, String.valueOf(e.getMessage()));
                    }

                    @Override
                    public void onNext(@NotNull ArrayList<OtherArtistPOJO> bookPOJOS) {
                        // added to what a load before this one (a retry) found: a shown site is not taken away
                        boolean added = false;
                        for (OtherArtistPOJO found : bookPOJOS) {
                            boolean known = false;
                            for (OtherArtistPOJO shown : mOtherArtistPOJOS) {
                                known |= shown.getUrl().equals(found.getUrl());
                            }
                            if (!known) {
                                mOtherArtistPOJOS.add(found);
                                added = true;
                            }
                        }
                        if (added) {
                            getViewState().showOtherSource();
                        }
                    }

                    @Override
                    public void onSubscribe(@NotNull Disposable d) {
                        mOtherArtistLoad = replace(mOtherArtistLoad, d);
                    }
                });
    }

    /** The chapters of a book made of files: its rows. */
    @NonNull
    private ArrayList<AudioPOJO> storedChapters() {
        ArrayList<AudioPOJO> chapters = new ArrayList<>();
        for (AudioListPOJO pojo : mAudioListDBModel.get(mBookPOJO.getUrl())) {
            AudioPOJO audioPOJO = new AudioPOJO();
            audioPOJO.setName(pojo.getAudioName());
            audioPOJO.setBookName(pojo.getBookName() != null ? pojo.getBookName() : "");
            audioPOJO.setUrl(pojo.getAudioUrl() != null ? pojo.getAudioUrl() : "");
            audioPOJO.setTime(pojo.getTime());
            audioPOJO.setTimeStart(pojo.getTimeStart());
            audioPOJO.setTimeFinish(pojo.getTimeEnd());
            chapters.add(audioPOJO);
        }
        return chapters;
    }

    /** The book's files may have been divided into the chapters inside them (OwnBookTags) since its list was read. */
    public void takeDividedChapters() {
        if (mAudioPOJO == null || mBookPOJO == null || !DeletionPlanner.hasNoPage(mBookPOJO.getUrl())) {
            return;
        }
        ArrayList<AudioPOJO> stored = storedChapters();
        if (!stored.isEmpty() && !OwnChapters.sameList(mAudioPOJO, stored)) {
            getAudio();
        }
    }

    /** A book of a network folder whose chapters this device does not have: they are listed from the folder. */
    private void restoreNetworkBook(int load) {
        final String url = mBookPOJO.getUrl();
        mDisposables.add(Completable.fromAction(() -> NetworkBooks.restore(mContext, url))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(() -> {
                    if (load == mAudioLoadId) {
                        getAudio();
                    }
                }, e -> {
                    if (load == mAudioLoadId) {
                        Log.w(TAG, "restoreNetworkBook", e);
                        error = true;
                        getViewState().showProgres(false);
                        getViewState().showToast(mContext.getString(NetworkShareDialogFragment.message(e)));
                    }
                }));
    }

    /** {@code next} tracked in place of {@code previous}, which is cancelled when still running. */
    private Disposable replace(Disposable previous, Disposable next) {
        if (previous != null) {
            mDisposables.remove(previous); // removes and disposes it
        }
        mDisposables.add(next);
        return next;
    }

    @OptIn(markerClass = UnstableApi.class)
    private void loadOfflineLocalAudioSync(int load) {
        ArrayList<AudioPOJO> localAudio = new ArrayList<>();
        ArrayList<Integer> localOrdinals = new ArrayList<>();

        boolean foundSaved = false;
        int rowsTotal = 0;
        int[] rowSeconds = new int[0];
        if (mBookPOJO != null && mBookPOJO.getUrl() != null) {
            try {
                java.util.List<link.intertop.audiobooks.room.BooksAudioEntity> savedList = mAudioListDBModel.getRows(mBookPOJO.getUrl());
                rowsTotal = savedList.size();
                //every saved chapter's length, held or not: the time line counts the whole book
                rowSeconds = new int[rowsTotal];
                for (int j = 0; j < rowsTotal; j++) {
                    rowSeconds[j] = savedList.get(j).time;
                }
                if (!savedList.isEmpty()) {
                    DownloadIndex downloadIndex = null;
                    try {
                        downloadIndex = getDownloadManager().getDownloadIndex();
                    } catch (Exception ignored) {}

                    java.util.List<link.intertop.audiobooks.download.DownloadIds.Entry> entries =
                            DownloadUtil.entriesOf(mBookPOJO.getUrl(), savedList);
                    for (int j = 0; j < savedList.size(); j++) {
                        link.intertop.audiobooks.room.BooksAudioEntity row = savedList.get(j);
                        // Only the chapter's own row identifies its copy: the recorded export, its own local
                        // file, or the completed Media3 download of its remote URL.
                        String resolvedUrl = link.intertop.audiobooks.util.DownloadStorageHelper.localCopyOf(mContext, row);
                        if (resolvedUrl == null && downloadIndex != null
                                && link.intertop.audiobooks.util.DeletionPlanner.isRemote(row.urlAudio)) {
                            Download download = DownloadUtil.find(downloadIndex, entries.get(j), row.urlAudio);
                            if (download != null && download.state == Download.STATE_COMPLETED) resolvedUrl = row.urlAudio;
                        }

                        if (resolvedUrl != null) {
                            // an exported copy is exactly its chapter: the stream's clipping no longer applies
                            boolean ownCopy = resolvedUrl.equals(row.localUri);
                            AudioPOJO audioPOJO = new AudioPOJO();
                            audioPOJO.setName(row.nameAudio);
                            audioPOJO.setBookName(row.booksName);
                            audioPOJO.setUrl(resolvedUrl);
                            audioPOJO.setTime(row.time);
                            audioPOJO.setTimeStart(ownCopy ? -1 : row.timeStart);
                            audioPOJO.setTimeFinish(ownCopy ? -1 : row.timeEnd);
                            localAudio.add(audioPOJO);
                            //rows come in book order: j is the chapter's index in the full list
                            localOrdinals.add(j);
                        }
                    }

                    if (!localAudio.isEmpty()) {
                        foundSaved = true;
                    }
                }
            } catch (Exception ex) {
                Log.w(TAG, "getAudio: offline fallback failed", ex);
            }
        }
        final boolean finalFoundSaved = foundSaved;
        final int finalRowsTotal = rowsTotal;
        final int[] finalRowSeconds = rowSeconds;
        final ArrayList<AudioPOJO> finalLocalAudio = localAudio;
        final int[] finalOrdinals = new int[localOrdinals.size()];
        for (int i = 0; i < finalOrdinals.length; i++) {
            finalOrdinals[i] = localOrdinals.get(i);
        }

        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                if (load != mAudioLoadId) {
                    return; // the screen is gone, or a newer load replaced this one
                }
                mIsOfflineFallback = true;
                mAudioPOJO = finalLocalAudio;
                mOrdinals = finalOrdinals;
                feedChapters(finalRowSeconds);
                completeLengths(load);
                // only the held chapters are listed: the book's status counts them against all its saved rows
                getViewState().showData(mAudioPOJO, mBookPOJO.getUrl(), finalRowsTotal);
                getViewState().showProgres(false);
                if (!finalLocalAudio.isEmpty()) {
                    if (mLastError instanceof BookRemovedException) {
                        getViewState().showLongToast(mLastError instanceof link.intertop.audiobooks.BookFragmentException
                                ? R.string.book_fragment_only_partial
                                : mLastError instanceof link.intertop.audiobooks.BookRestrictedException
                                ? R.string.book_restricted_partial : R.string.book_taken_down_partial);
                    }
                    error = false;
                    onCompleteAudio();
                } else if (mLastError instanceof BookRemovedException) {
                    getViewState().showLongToast(BookDescriptionPresenter.errorMessage(mLastError));
                    error = true;
                } else if (mLastError instanceof CookesExeption
                        && ActivityCookies.passes(Provider.ofUrl(mBookPOJO.getUrl()))) {
                    // the site's browser check, not a broken book: «Пройти», as the description offers
                    getViewState().showSiteCheckOffer(Provider.ofUrl(mBookPOJO.getUrl()));
                    error = true;
                } else {
                    // what failed, told as on the description screen (no answer, site changed, no network ...);
                    // a rate limit (429) is a wait, not an error of the book: how long, when the site said
                    String head = mLastError instanceof RateLimitedException
                            && ((RateLimitedException) mLastError).retryAfterSeconds > 0
                            ? mContext.getString(R.string.site_rate_limited_after, Url.hostOf(mBookPOJO.getUrl()),
                                    ((RateLimitedException) mLastError).retryAfterSeconds)
                            : mContext.getString(BookDescriptionPresenter.errorMessage(mLastError));
                    getViewState().showLoadError(head,
                            ErrorReport.of(mContext, mLastError, mBookPOJO.getUrl()),
                            link.intertop.audiobooks.util.ReportDraft.of(
                                    link.intertop.audiobooks.util.ReportDraft.BOOK, mLastError, mBookPOJO.getUrl()));
                    error = true;
                }
            }
        });
    }

    /** Binds through the application context; {@link #unbindPlayerService()} releases it through the same one. */
    private void bindPlayerService(Intent playerIntent) {
        if (bindContext != null) {
            return; //already bound: a single binding, released exactly once
        }
        Context app = mContext.getApplicationContext();
        app.bindService(playerIntent, serviceConnection, Context.BIND_AUTO_CREATE);
        bindContext = app;
    }

    /** Releases the binding made by {@link #playAudio}; safe to call any number of times. */
    private void unbindPlayerService() {
        Context app = bindContext;
        if (app == null) {
            return;
        }
        bindContext = null;
        try {
            app.unbindService(serviceConnection);
        } catch (IllegalArgumentException e) {
            Log.w(TAG, "service was not bound", e);
        }
    }

    /**
     * A move of the place made by the listener (the scrub bar, a chapter chosen or stepped to, a bookmark): when it is a jump, the screen offers
     * the way back for a few seconds. Only while this book plays, since the place is its own.
     */
    private void offerSeekUndo(int toChapter, long toMs) {
        if (!playsThisBook() || mPlaceChapter < 0 || mAudioPOJO == null) {
            return;
        }
        long fromMs = mPlaceMs;
        if (!mPlaceTimed) {
            Checkpoint saved = resumePoint();
            fromMs = saved.chapterIndex == mPlaceChapter ? saved.positionMs : 0;
        }
        link.intertop.audiobooks.util.SeekUndo.Place back = mSeekUndo.move(android.os.SystemClock.uptimeMillis(),
                mPlaceChapter, fromMs, toChapter, toMs);
        if (back != null && back.chapter >= 0 && back.chapter < mAudioPOJO.size()) {
            getViewState().showSeekUndo(back.chapter, back.positionMs, mAudioPOJO.get(back.chapter).getName());
        }
    }

    /**
     * Shows the offer of the next book while this one is finished and the offer not answered, else takes it away. The
     * series is read from the site once; a failed read (offline) says nothing and is tried at the next call.
     */
    public void refreshNextBook() {
        final String url = mBookPOJO.getUrl();
        if (!NextBook.isOfferedAfter(mContext, url)) {
            if (mNextBookLoad != null) {
                mNextBookLoad.dispose();
                mNextBookLoad = null;
            }
            mNextBookLoaded = false;
            mNextBook = null;
            getViewState().showNextBook(null);
            return;
        }
        if (mNextBookLoaded) {
            getViewState().showNextBook(mNextBook);
            return;
        }
        if (mNextBookLoad != null && !mNextBookLoad.isDisposed()) {
            return;
        }
        final Context app = mContext.getApplicationContext();
        mNextBookLoad = Single.fromCallable(() -> Collections.singletonList(NextBook.load(app, url)))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(next -> {
                    mNextBookLoaded = true;
                    mNextBook = next.get(0); // null: nothing follows
                    getViewState().showNextBook(mNextBook);
                }, e -> Log.w(TAG, "the next book of the series is not known", e));
        mDisposables.add(mNextBookLoad);
    }

    /** The offer is answered: it does not come back for this book until it is finished again. */
    public void answerNextBook() {
        NextBook.withdraw(mContext, mBookPOJO.getUrl());
        refreshNextBook();
    }

    /** Takes the jump back: the same chapter is a seek, another one is loaded at the place. */
    public void undoSeek(int chapter, long positionMs) {
        mSeekUndo.clear();
        if (chapter == mPlaceChapter) {
            Intent broadcastIntent = new Intent(Broadcast_SEEK_TO);
            broadcastIntent.putExtra("postion", (int) positionMs);
            getViewState().broadcastSend(broadcastIntent);
        } else {
            playAudio(chapter, positionMs, MediaPlayerService.isPlay(), true); // goes on as it was: no new start
        }
    }

    /**
     * Goes to a mark: the chapter is found again by its name in the list as it is now, so a reordered book still
     * leads to the right place; a chapter that is gone says so instead of guessing.
     */
    public void playBookmark(@NonNull BookmarkEntity mark) {
        if (mAudioPOJO == null || mAudioPOJO.isEmpty()) {
            getViewState().showToast(R.string.bookmark_not_loaded);
            return;
        }
        List<String> names = new ArrayList<>(mAudioPOJO.size());
        for (AudioPOJO chapter : mAudioPOJO) {
            names.add(chapter.getName());
        }
        int index = Bookmarks.resolve(names, mark);
        if (index < 0) {
            getViewState().showToast(R.string.bookmark_chapter_gone);
            return;
        }
        last = names.get(index);
        getViewState().showTitle(last);
        offerSeekUndo(index, mark.positionMs);
        playAudio(index, mark.positionMs, true);
    }

    /** Hands the book to the player in one command: this chapter, this position, this intent. */
    private void playAudio(int audioIndex, long positionMs, boolean play) {
        playAudio(audioIndex, positionMs, play, false);
    }

    /** @param auto the app plays on its own, not the user's Play ({@link MediaPlayerService.Request#auto}) */
    private void playAudio(int audioIndex, long positionMs, boolean play, boolean auto) {
        if (mAudioPOJO == null || audioIndex < 0 || audioIndex >= mAudioPOJO.size()) {
            return;
        }
        String url = mAudioPOJO.get(audioIndex).getUrl();
        if (url == null || url.isEmpty()) {
            getViewState().showToast(mAudioPOJO.get(audioIndex).getName());
            return;
        }
        try {
            MediaPlayerService.start(mContext, new MediaPlayerService.Request(mBookPOJO, mBookPOJO.getUrl(),
                    mAudioPOJO, mOrdinals, audioIndex, positionMs, play, auto));
        } catch (RuntimeException e) {
            Log.e(TAG, "Failed to start the player", e);
            return;
        }
        bindPlayerService(new Intent(mContext, MediaPlayerService.class));
    }
}
