package link.intertop.audiobooks;

import android.content.Context;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.view.OneShotPreDrawListener;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

/**
 * The player: its rows, and over them the open list of chapters. The list stands at the row that opens it and never
 * moves it: a second touch at the same place closes the list and cannot land on a chapter. It opens up, over the cover,
 * or down where there is no room above (a small screen). A phone on its side has room for neither: the list covers the
 * whole player there, and the second touch of a pair is not for it.
 */
public class PlayerFrame extends FrameLayout {

    private static final int GAP_DP = 8;
    /** The list's head and three chapters: with less than this on both sides of its row a longer list covers all. */
    private static final int ENOUGH_DP = 200;
    private static final long SECOND_TOUCH_MS = 500;

    @VisibleForTesting
    static final int UP = 0, DOWN = 1, WHOLE = 2;


    private final Rect mRow = new Rect();
    private int mSide = UP;
    private boolean mListOpen;
    /** How much of the list the player's own movement leaves to be seen, 1 while the player is open. */
    private float mSlide = 1;
    /** When the list came up over the row that opens it; 0 when it is not there. */
    private long mCoveredAt;
    private boolean mSkipTouch;
    /** The list's own height as far as it matters, up to {@link #ENOUGH_DP}. */
    private int mNeeded;

    public PlayerFrame(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        findViewById(R.id.chaptersSheet).setClipToOutline(true); // the list scrolls under its round corners
        View panel = findViewById(R.id.chaptersPanel);
        panel.setOutlineProvider(ViewOutlineProvider.BOUNDS); // the player lets its children draw over their edges
        panel.setClipToOutline(true);
    }

    /**
     * The list of chapters is measured in {@link #onLayout}, where its height is known. Measured here for the whole
     * player too, it scrolled to fill that height, and its last chapters went out of sight at every tick of the time.
     */
    @Override
    protected void measureChildWithMargins(View child, int widthSpec, int widthUsed, int heightSpec, int heightUsed) {
        if (child.getId() != R.id.chaptersPanel) {
            super.measureChildWithMargins(child, widthSpec, widthUsed, heightSpec, heightUsed);
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        View panel = findViewById(R.id.chaptersPanel), shade = findViewById(R.id.chaptersShade);
        for (int i = 0; i < getChildCount(); i++) { // not the panel: laid out twice, it forgets what it was asked for
            View child = getChildAt(i);
            if (child != panel && child.getVisibility() != GONE) {
                child.layout(getPaddingLeft(), getPaddingTop(), getPaddingLeft() + child.getMeasuredWidth(),
                        getPaddingTop() + child.getMeasuredHeight());
            }
        }
        View row = findViewById(R.id.chaptersToggle);
        if (panel.getVisibility() == GONE || row.getVisibility() == GONE) {
            mCoveredAt = 0;
            return;
        }
        mRow.set(0, 0, row.getWidth(), row.getHeight());
        offsetDescendantRectToMyCoords(row, mRow); // known only now: the rows are where they were just laid out
        float density = getResources().getDisplayMetrics().density;
        MarginLayoutParams margins = (MarginLayoutParams) panel.getLayoutParams();
        int start = getPaddingLeft() + margins.leftMargin;
        int gap = Math.round(GAP_DP * density), width = getWidth() - getPaddingRight() - margins.rightMargin - start;
        int above = mRow.top - 2 * gap, below = getHeight() - mRow.bottom - 2 * gap, whole = getHeight() - 2 * gap;
        int enough = Math.round(ENOUGH_DP * density);
        if (above < enough && panel.isLayoutRequested()) { // a shorter list may do with less
            measure(panel, width, enough, MeasureSpec.AT_MOST);
            mNeeded = panel.getMeasuredHeight();
        }
        int side = side(above, below, above < enough ? mNeeded : enough);
        mSide = side;
        findViewById(R.id.chaptersClose).setVisibility(side == WHOLE ? VISIBLE : GONE);
        measure(panel, width, side == WHOLE ? whole : side == UP ? above : below,
                side == WHOLE ? MeasureSpec.EXACTLY : MeasureSpec.AT_MOST);
        int height = panel.getMeasuredHeight();
        int y = side == WHOLE ? gap : side == UP ? mRow.top - gap - height : mRow.bottom + gap;
        panel.layout(start, y, start + width, y + height);
        shade.layout(0, side == DOWN ? mRow.bottom + gap / 2 : 0, getWidth(),
                side == UP ? mRow.top - gap / 2 : getHeight());
        if (side != WHOLE) {
            mCoveredAt = 0;
        } else if (mCoveredAt == 0) {
            mCoveredAt = SystemClock.uptimeMillis();
        }
    }

    /**
     * Shows the list of chapters or takes it away; {@code smoothly}: it slides out from behind the row that opens it
     * and back behind it. Only the sheet moves: the panel stays at the list's place, cuts off what has not come out yet
     * and leaves the row to the touches. Told the same again, it does nothing: the player is bound over and over.
     */
    public void showChapters(boolean open, boolean smoothly) {
        if (mListOpen == open) {
            return;
        }
        mListOpen = open;
        View panel = findViewById(R.id.chaptersPanel), shade = findViewById(R.id.chaptersShade);
        if (!smoothly || !isLaidOut()) {
            panel.setVisibility(open ? VISIBLE : GONE);
            shade.setVisibility(open ? VISIBLE : GONE);
            settle();
            return;
        }
        View sheet = findViewById(R.id.chaptersSheet);
        if (!open) {
            shade.animate().alpha(0).setDuration(Motion.back(getContext()));
            sheet.animate().translationY(away(panel)).setDuration(Motion.back(getContext()))
                    .setInterpolator(new FastOutSlowInInterpolator()).withEndAction(this::settle);
            return;
        }
        boolean fresh = panel.getVisibility() != VISIBLE; // else it was going away: it comes back from where it is
        if (fresh) {
            panel.setVisibility(VISIBLE);
            shade.setVisibility(VISIBLE);
            shade.setAlpha(0);
        }
        OneShotPreDrawListener.add(panel, () -> { // its place and height are known now
            if (mListOpen) {
                if (fresh) {
                    sheet.setTranslationY(away(panel));
                }
                shade.animate().alpha(mSlide).setDuration(Motion.out(getContext()));
                sheet.animate().translationY(0).setDuration(Motion.out(getContext()))
                        .setInterpolator(new FastOutSlowInInterpolator()).withEndAction(null);
            }
        });
        panel.invalidate();
    }

    /**
     * The player itself moves: the list comes and goes with it. Told after every layout too, so the same place again is
     * no movement and leaves the list's own alone.
     */
    public void slideChapters(float shown) {
        if (mSlide != shown) {
            mSlide = shown;
            settle();
        }
    }

    /** Ends the list's movement at once, where it was going. */
    private void settle() {
        View panel = findViewById(R.id.chaptersPanel), shade = findViewById(R.id.chaptersShade);
        View sheet = findViewById(R.id.chaptersSheet);
        sheet.animate().withEndAction(null).cancel();
        shade.animate().cancel();
        sheet.setTranslationY(0);
        panel.setAlpha(mSlide);
        shade.setAlpha(mSlide);
        if (!mListOpen) {
            panel.setVisibility(GONE);
            shade.setVisibility(GONE);
        }
    }

    /** How far the sheet goes to be all behind its row: down, or up where the list opens down. */
    private float away(View panel) {
        return mSide == DOWN ? -panel.getHeight() : panel.getHeight();
    }

    private static void measure(View view, int width, int height, int mode) {
        view.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.max(0, height), mode));
    }

    /** Where the list goes, with so much room over and under its row and {@code enough} for what it has to show. */
    @VisibleForTesting
    static int side(int above, int below, int enough) {
        return above >= enough ? UP : below >= enough ? DOWN : WHOLE;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            mSkipTouch = mCoveredAt != 0 && event.getEventTime() - mCoveredAt < SECOND_TOUCH_MS
                    || !mListOpen && isOverList(event); // the list is going away: no chapter is chosen by that touch
        }
        return mSkipTouch || super.dispatchTouchEvent(event);
    }

    private boolean isOverList(MotionEvent event) {
        View panel = findViewById(R.id.chaptersPanel);
        return panel.getVisibility() == VISIBLE && event.getY() >= panel.getTop() && event.getY() < panel.getBottom()
                && event.getX() >= panel.getLeft() && event.getX() < panel.getRight();
    }
}
