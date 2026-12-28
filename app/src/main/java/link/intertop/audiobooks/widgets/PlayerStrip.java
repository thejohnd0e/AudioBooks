package link.intertop.audiobooks.widgets;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.TouchDelegate;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.BookActivity;
import link.intertop.audiobooks.adapter.CoverBinder;
import link.intertop.audiobooks.policy.CustomCover;
import link.intertop.audiobooks.policy.EmbeddedCover;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.presenter.BookPresenter;
import link.intertop.audiobooks.service.ContinuePlaybackState;
import link.intertop.audiobooks.service.MediaPlayerService;
import link.intertop.audiobooks.util.ChapterLine;
import link.intertop.audiobooks.util.Tv;

/**
 * The book being listened to, at the bottom of every screen but the book's own (which has its folded player there): one
 * tap opens the player, and the button pauses the book without leaving the list. A book whose page was only looked at
 * does not take its place. Gone after the player is closed, while the keyboard is up, and on a TV, whose menu has
 * «Сейчас играет» always in sight.
 */
public final class PlayerStrip extends LinearLayout {

    /** The line of the book's progress moves on while it plays. */
    private static final long TICK_MS = 15_000;

    private final ImageView cover;
    private final TextView title, chapter;
    private final ProgressBar progress;
    private final ImageButton play;

    private final ContinuePlaybackState.Listener playback = state -> refresh();
    private final Runnable session = this::refresh;
    private final EmbeddedCover.Listener covers = (key, picture) -> rebindCover();
    private final CustomCover.Listener customCovers = key -> rebindCover();
    private final Runnable tick = this::refresh;
    private final ViewTreeObserver.OnGlobalLayoutListener keyboard = () -> {
        if (keyboardUp() != this.hiddenByKeyboard) {
            refresh();
        }
    };
    private boolean listening, hiddenByKeyboard;
    /** The book and its picture the cover was set for. */
    @Nullable
    private String covered;

    public PlayerStrip(@NonNull Context context) {
        this(context, null);
    }

    public PlayerStrip(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        LayoutInflater.from(context).inflate(R.layout.view_player_strip, this, true);
        setId(R.id.playerStrip);
        setOrientation(VERTICAL);
        setBackgroundColor(background(context));
        cover = findViewById(R.id.stripCover);
        title = findViewById(R.id.stripTitle);
        chapter = findViewById(R.id.stripChapter);
        progress = findViewById(R.id.stripProgress);
        play = findViewById(R.id.stripPlay);
        cover.setClipToOutline(true);
        ColorStateList accent = ColorStateList.valueOf(PaletteBinder.accent(context));
        progress.setProgressTintList(accent);
        play.setBackgroundTintList(accent);
        play.setOnClickListener(v -> playOrPause());
        setOnClickListener(v -> open());
        widen(this, play);
        setVisibility(GONE);
    }

    /** The whole right end of the {@code row} presses its {@code button}: a thumb need not aim at the circle. */
    public static void widen(@NonNull ViewGroup row, @NonNull View button) {
        int margin = Math.round(8 * row.getResources().getDisplayMetrics().density);
        row.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (!button.isShown()) {
                return;
            }
            Rect place = new Rect();
            button.getDrawingRect(place);
            row.offsetDescendantRectToMyCoords(button, place);
            row.setTouchDelegate(new TouchDelegate(
                    new Rect(place.left - margin, 0, row.getWidth(), row.getHeight()), button) {
                @Override
                public boolean onTouchEvent(@NonNull MotionEvent event) {
                    return button.isShown() && super.onTouchEvent(event);
                }
            });
        });
    }

    /** Between the screen and its cards: the bar is told from the list that runs under it. */
    public static int background(@NonNull Context context) {
        return ColorUtils.blendARGB(PaletteBinder.background(context), PaletteBinder.surface(context), 0.6f);
    }

    /** Puts the strip under the whole of {@code screen}, after its setContentView. */
    public static void under(@NonNull Activity screen) {
        ViewGroup content = screen.findViewById(android.R.id.content);
        View body = content == null ? null : content.getChildAt(0);
        if (body == null || Tv.is(screen)) {
            return;
        }
        content.removeView(body);
        LinearLayout column = new LinearLayout(screen);
        column.setOrientation(VERTICAL);
        column.addView(body, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        column.addView(new PlayerStrip(screen), new LayoutParams(LayoutParams.MATCH_PARENT,
                screen.getResources().getDimensionPixelSize(R.dimen.player_strip_height)));
        content.addView(column, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Follows the player only while its screen is in sight. */
    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        listen(visibility == VISIBLE);
    }

    @Override
    protected void onDetachedFromWindow() {
        listen(false);
        super.onDetachedFromWindow();
    }

    private void listen(boolean on) {
        if (listening == on || on && Tv.is(getContext())) {
            return;
        }
        listening = on;
        if (on) {
            SessionMirror.watch(session);
            EmbeddedCover.listen(covers);
            CustomCover.listen(customCovers);
            getViewTreeObserver().addOnGlobalLayoutListener(keyboard);
            ContinuePlaybackState.addListener(playback); // tells at once
        } else {
            ContinuePlaybackState.removeListener(playback);
            SessionMirror.unwatch(session);
            EmbeddedCover.unlisten(covers);
            CustomCover.unlisten(customCovers);
            getViewTreeObserver().removeOnGlobalLayoutListener(keyboard);
            removeCallbacks(tick);
        }
    }

    private void refresh() {
        removeCallbacks(tick);
        if (!listening) {
            return;
        }
        BookPOJO book = SessionMirror.listened();
        hiddenByKeyboard = keyboardUp();
        if (book == null || book.getName() == null || hiddenByKeyboard) {
            setVisibility(GONE);
            return;
        }
        String name = link.intertop.audiobooks.util.BookHeader.title(book.getAutor(), book.getName().trim());
        NowPlaying now = SessionMirror.listenedAt();
        String line = line(now, book);
        title.setText(name);
        chapter.setText(line);
        chapter.setVisibility(line.isEmpty() ? GONE : VISIBLE);
        progress.setProgress(now == null ? 0 : Math.max(0, now.bookPercent(SystemClock.elapsedRealtime())));
        boolean pause = ContinuePlaybackState.current().showsPauseFor(book.getUrl());
        play.setImageResource(pause ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(getContext().getString(pause ? R.string.pause : R.string.play));
        setContentDescription(getContext().getString(R.string.player_strip_open, line.isEmpty() ? name : name + ". " + line));
        bindCover(book);
        setVisibility(VISIBLE);
        if (pause) {
            postDelayed(tick, TICK_MS);
        }
    }

    @NonNull
    private String line(@Nullable NowPlaying now, @NonNull BookPOJO book) {
        return line(getContext(), book, now == null ? null : now.chapter, now == null ? -1 : now.chapterIndex,
                now == null ? 0 : now.chapterCount);
    }

    /** The line of {@code book} while it is the one listened to: the folded player says it on another book's page. */
    @NonNull
    public static String line(@NonNull Context context, @NonNull BookPOJO book) {
        NowPlaying now = at(book);
        return line(context, book, now == null ? null : now.chapter, now == null ? -1 : now.chapterIndex,
                now == null ? 0 : now.chapterCount);
    }

    /** How much of {@code book} is behind, 0..100; -1 when it is not the one listened to. */
    public static int percent(@NonNull BookPOJO book) {
        NowPlaying now = at(book);
        return now == null ? -1 : now.bookPercent(SystemClock.elapsedRealtime());
    }

    @Nullable
    private static NowPlaying at(@NonNull BookPOJO book) {
        BookPOJO listened = SessionMirror.listened();
        return listened == null || book.getUrl() == null || !book.getUrl().equals(listened.getUrl()) ? null
                : SessionMirror.listenedAt();
    }

    /** «Выбор оружия · 4 из 16»; of a book of one file, which has no chapters to tell of, its author. */
    @NonNull
    public static String line(@NonNull Context context, @NonNull BookPOJO book, @Nullable String chapter, int index,
            int count) {
        String author = book.getAutor() == null ? "" : book.getAutor().trim();
        if (count < 2 || index < 0) {
            return link.intertop.audiobooks.policy.PersonNames.show(author);
        }
        String place = context.getString(R.string.selection_count, index + 1, count);
        String own = ChapterLine.of(chapter, book.getName(), author);
        if (own.isEmpty() || own.matches("\\d+")) {
            own = context.getString(R.string.player_chapter_number, own.isEmpty() ? String.valueOf(index + 1) : own);
        }
        return own + " · " + place;
    }

    private void bindCover(@NonNull BookPOJO book) {
        String wanted = book.getUrl() + "\n" + CustomCover.of(book);
        if (!wanted.equals(covered)) {
            covered = wanted;
            CoverBinder.bind(cover, book);
        }
    }

    private void rebindCover() {
        covered = null;
        refresh();
    }

    private boolean keyboardUp() {
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(this);
        return insets != null && insets.isVisible(WindowInsetsCompat.Type.ime());
    }

    private void playOrPause() {
        BookPOJO book = SessionMirror.listened();
        if (book == null) {
            return;
        }
        Context context = getContext();
        if (book.getUrl() == null || book.getUrl().equals(MediaPlayerService.currentBookUrl())) {
            // the player's own button
            context.sendBroadcast(new Intent(BookPresenter.Broadcast_PLAY).setPackage(context.getPackageName()));
            return;
        }
        try { // the player holds another book since, one only looked at: as «Продолжить слушать» starts its rows
            MediaPlayerService.ensureEnabled(context);
            ContextCompat.startForegroundService(context, new Intent(context, MediaPlayerService.class)
                    .setAction(MediaPlayerService.ACTION_PLAY)
                    .putExtra(MediaPlayerService.EXTRA_BOOK_URL, book.getUrl()));
        } catch (RuntimeException e) { // ForegroundServiceStartNotAllowedException is an IllegalStateException
            Log.w("PlayerStrip", "the player cannot start", e);
            open();
        }
    }

    private void open() {
        BookPOJO book = SessionMirror.listened();
        if (book != null) {
            BookActivity.startOnPlayer(getContext(), book);
        }
    }
}
