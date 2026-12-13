package com.fanok.audiobooks.activity;

import static com.fanok.audiobooks.activity.BookActivity.Broadcast_SET_IMAGE;
import static com.fanok.audiobooks.activity.BookActivity.Broadcast_SET_PROGRESS;
import static com.fanok.audiobooks.activity.BookActivity.Broadcast_SET_SELECTION;
import static com.fanok.audiobooks.presenter.BookPresenter.Broadcast_PLAY;
import static com.fanok.audiobooks.presenter.BookPresenter.Broadcast_SEEK_NEXT_30;
import static com.fanok.audiobooks.presenter.BookPresenter.Broadcast_SEEK_PREVIOUS_10;
import static com.fanok.audiobooks.presenter.BookPresenter.Broadcast_SHOW_TITLE;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.fanok.audiobooks.AppThemes;
import com.fanok.audiobooks.R;
import com.fanok.audiobooks.policy.CustomCover;
import com.fanok.audiobooks.policy.DefaultCover;
import com.fanok.audiobooks.policy.EmbeddedCover;
import com.fanok.audiobooks.pojo.BookPOJO;
import com.fanok.audiobooks.service.MediaPlayerService;
import com.fanok.audiobooks.presenter.BookPresenter;
import com.fanok.audiobooks.util.BookProgress;
import com.fanok.audiobooks.util.CoverBackdrop;
import com.fanok.audiobooks.util.RemainingTime;
import com.squareup.picasso.Callback;
import com.squareup.picasso.Picasso;
import com.squareup.picasso.RequestCreator;
import java.io.File;
import java.util.Objects;

/**
 * «Режим авто»: the player for the road. The cover of the book in the player over itself blurred, how much of the
 * whole book is left and three big targets: back 15 s, play/pause (the cover too), forward 30 s. It sends the player's own commands and shows what the player
 * broadcasts, so it keeps no state; the screen stays on while it is shown.
 */
public class CarModeActivity extends AppCompatActivity {

    /** Its own steps, as in the owner's sketch, not the seek step setting of the other players: back a little to
     * catch a missed phrase, forward more. */
    private static final int BACK_S = 15;
    private static final int FORWARD_S = 30;

    private ImageView mCover;
    private ImageView mBackdrop;
    private ImageButton mPlay;
    private TextView mRemaining;
    private ProgressBar mProgress;
    /** The playing chapter's index in the book's full list and the place in it, as broadcast; -1 until then. */
    private int mAtChapter = -1;
    private int mAtMs;
    /** The chapter lengths {@link #mBookTime} was made of. */
    @Nullable
    private int[] mLengths;
    @Nullable
    private RemainingTime mBookTime;
    /** The book whose cover is shown. */
    private String mCoverOf;

    /** The cover read from the audio of the book shown, when its site's own is never requested. */
    private final EmbeddedCover.Listener mEmbeddedCover = (key, cover) -> {
        BookPOJO book = MediaPlayerService.currentBook();
        if (book != null && EmbeddedCover.isOf(key, mCoverOf)) {
            mCoverOf = null;
            showCover(book);
        }
    };

    private final CustomCover.Listener mCustomCover = key -> {
        BookPOJO book = MediaPlayerService.currentBook();
        if (book != null && CustomCover.isOf(key, mCoverOf)) {
            mCoverOf = null;
            showCover(book);
        }
    };

    private final BroadcastReceiver mPlayer = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Broadcast_SET_IMAGE.equals(intent.getAction())) {
                boolean playing = intent.getIntExtra("id", R.drawable.ic_play) == R.drawable.ic_pause;
                mPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
                mPlay.setContentDescription(getString(playing ? R.string.pause : R.string.play));
            } else if (Broadcast_SET_SELECTION.equals(intent.getAction())) {
                // a chapter, maybe of another book (one whose screen was still loading took the player)
                BookPOJO book = MediaPlayerService.currentBook();
                if (book != null) {
                    showCover(book);
                    int chapter = intent.getIntExtra("ordinal", -1);
                    if (chapter != mAtChapter) {
                        mAtChapter = chapter;
                        mAtMs = 0; // its own place comes with the next progress
                    }
                }
            } else {
                mAtMs = intent.getIntExtra("timeCurrent", 0);
                showLeft();
            }
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        AppThemes.apply(this, R.style.AppTheme_CarMode, R.style.LightAppTheme_CarMode, R.style.AppThemeBlack_CarMode);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_car_mode);
        com.fanok.audiobooks.PaletteBinder.bind(this);
        drawUnderBars();
        mBackdrop = findViewById(R.id.backdrop);
        mCover = findViewById(R.id.cover); // gone on a phone lying: loaded for the backdrop alone
        mPlay = findViewById(R.id.play);
        mRemaining = findViewById(R.id.remaining);
        mProgress = findViewById(R.id.progress);
        // the screen is dark in every theme: a light theme's deep accent is lightened to be seen on it
        int accent = com.fanok.audiobooks.PaletteBinder.accent(this);
        while (ColorUtils.calculateContrast(accent | 0xFF000000, 0xFF000000) < 6) {
            accent = ColorUtils.blendARGB(accent, 0xFFFFFFFF, 0.1f);
        }
        ColorStateList tint = ColorStateList.valueOf(accent);
        ViewCompat.setBackgroundTintList(mPlay, tint);
        androidx.core.widget.ImageViewCompat.setImageTintList(mPlay, ColorStateList.valueOf(0xFF000000));
        // posted: PaletteBinder paints the screen once more after its first layout, the bar in the plain accent
        mProgress.setProgressTintList(tint);
        getWindow().getDecorView().post(() -> mProgress.setProgressTintList(tint));

        findViewById(R.id.close).setOnClickListener(v -> finish());
        mPlay.setOnClickListener(v -> send(Broadcast_PLAY, 0, v));
        mCover.setOnClickListener(v -> send(Broadcast_PLAY, 0, v));
        View playZone = findViewById(R.id.playZone);
        if (playZone != null) {
            playZone.setOnClickListener(v -> send(Broadcast_PLAY, 0, v));
            playZone.setFocusable(false); // the button in it takes a keyboard's focus
        }
        View rewind = findViewById(R.id.rewind);
        rewind.setOnClickListener(v -> send(Broadcast_SEEK_PREVIOUS_10, BACK_S, v));
        rewind.setContentDescription(getString(R.string.seek_back_n, BACK_S));
        ((TextView) findViewById(R.id.rewindNumber)).setText(String.valueOf(BACK_S));
        View forward = findViewById(R.id.forward);
        forward.setOnClickListener(v -> send(Broadcast_SEEK_NEXT_30, FORWARD_S, v));
        forward.setContentDescription(getString(R.string.seek_forward_n, FORWARD_S));
        ((TextView) findViewById(R.id.forwardNumber)).setText(String.valueOf(FORWARD_S));
        mProgress.setMax(1000);
    }

    /** The backdrop fills the whole screen, the system bars over it; the rest keeps clear of them and of a cutout. */
    private void drawUnderBars() {
        android.view.Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.getAttributes().layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setNavigationBarContrastEnforced(false);
        }
        WindowCompat.setDecorFitsSystemWindows(window, false);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(window, window.getDecorView());
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(false);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.content), (view, insets) -> {
            Insets room = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(room.left, room.top, room.right, room.bottom);
            return insets;
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(Broadcast_SET_PROGRESS);
        filter.addAction(Broadcast_SET_IMAGE);
        filter.addAction(Broadcast_SET_SELECTION);
        ContextCompat.registerReceiver(this, mPlayer, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        EmbeddedCover.listen(mEmbeddedCover);
        CustomCover.listen(mCustomCover);
        BookPOJO book = MediaPlayerService.currentBook();
        if (book == null) {
            finish(); // the player was stopped meanwhile
            return;
        }
        mCoverOf = null; // its cover may have been read from its audio while this screen was away
        showCover(book);
        send(Broadcast_SHOW_TITLE, 0, null); // the player answers with its play icon and progress
    }

    @Override
    protected void onStop() {
        unregisterReceiver(mPlayer);
        EmbeddedCover.unlisten(mEmbeddedCover);
        CustomCover.unlisten(mCustomCover);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (mCover != null) {
            Picasso.get().cancelRequest(mCover); // its callback must not outlive the screen
        }
        super.onDestroy();
    }

    /**
     * One of the player's commands, a seek by {@code seconds} (0: none); a tap is confirmed by a short vibration, so
     * the eyes can stay on the road.
     */
    private void send(@NonNull String action, int seconds, @Nullable View tapped) {
        if (MediaPlayerService.currentBook() == null) {
            finish(); // the player was stopped (a sleep timer): nothing listens; the book's screen starts it again
            return;
        }
        if (tapped != null) {
            tapped.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        }
        Intent command = new Intent(action).setPackage(getPackageName());
        if (seconds > 0) {
            command.putExtra("ms", seconds * 1000L); // MediaPlayerService takes it over the seek step
        }
        sendBroadcast(command);
    }

    /**
     * How much of the whole book is behind and left, at the speed: it changes once a minute, so nothing on the screen
     * calls for the eyes. Hidden when a chapter's length is unknown, rather than a guess.
     */
    private void showLeft() {
        String url = MediaPlayerService.currentBookUrl();
        int[] lengths = url == null ? null : BookProgress.seconds(url);
        if (lengths != mLengths) {
            mLengths = lengths;
            mBookTime = lengths == null ? null : new RemainingTime(lengths);
        }
        float speed = BookPresenter.getSpeed();
        RemainingTime.Line line = mBookTime == null || mBookTime.total() == 0 || mAtChapter < 0 ? null
                : mBookTime.at(mAtChapter, mAtMs, speed);
        int visible = line == null ? View.GONE : View.VISIBLE;
        mProgress.setVisibility(visible);
        mRemaining.setVisibility(visible);
        if (line == null) {
            return;
        }
        long left = line.state == RemainingTime.TOTAL ? (long) (mBookTime.total() / (speed > 0 ? speed : 1)) : line.left;
        String text = line.state == RemainingTime.DONE ? getString(R.string.player_book_done)
                : getString(R.string.car_mode_left, RemainingTime.format(left));
        mProgress.setProgress(line.permille);
        if (!text.contentEquals(mRemaining.getText())) {
            mRemaining.setText(text);
        }
    }

    /** Its cover, else the default one (the same as in its lists), also while it loads and when it cannot. */
    private void showCover(@NonNull BookPOJO book) {
        if (Objects.equals(book.getUrl(), mCoverOf)) {
            return;
        }
        mCoverOf = book.getUrl();
        Drawable fallback = DefaultCover.drawable(this, book.getUrl());
        String photo = CustomCover.of(book);
        if (photo == null || photo.trim().isEmpty() || DefaultCover.replaces(photo)) {
            mCover.setImageDrawable(fallback); // a site whose covers are never requested: the one from its audio
            coverShown();
            return;
        }
        RequestCreator request = photo.startsWith("/") ? Picasso.get().load(new File(photo)) : Picasso.get().load(photo);
        request.placeholder(fallback).error(fallback).into(mCover, new Callback.EmptyCallback() {
            @Override
            public void onSuccess() {
                coverShown();
            }

            @Override
            public void onError(Exception e) {
                coverShown(); // the default one
            }
        });
    }

    private void coverShown() {
        Drawable cover = mCover.getDrawable();
        if (cover != null) {
            mBackdrop.setImageBitmap(CoverBackdrop.of(cover));
        }
        fitCover();
    }

    /** The cover's frame takes the loaded cover's shape, from a book's 2:3 to a square, so nothing is cut off. */
    private void fitCover() {
        Drawable cover = mCover.getDrawable();
        if (cover == null || cover.getIntrinsicWidth() <= 0 || cover.getIntrinsicHeight() <= 0) {
            return;
        }
        float ratio = (float) cover.getIntrinsicWidth() / cover.getIntrinsicHeight();
        ConstraintLayout.LayoutParams params = (ConstraintLayout.LayoutParams) mCover.getLayoutParams();
        params.dimensionRatio = String.valueOf(Math.max(2f / 3, Math.min(1f, ratio)));
        mCover.setLayoutParams(params);
    }
}
