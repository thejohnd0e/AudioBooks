package link.intertop.audiobooks;

import android.content.Context;
import android.util.AttributeSet;
import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

/**
 * The player's rows under its top one: the cover, the chapters, the bar and the buttons. A screen too short
 * for all of them gives up, one after another, what the player can do without, until the buttons and a couple of
 * chapters fit; then the rows close up, and one chapter is enough. One too short even so scrolls ({@link PlayerScroll}).
 */
public class PlayerColumn extends LinearLayout {

    /** What a short screen does without, the least needed first; of the cover only its margins, it has no own height. */
    private static final int[] SPARE = {R.id.playerCover, R.id.bookProgress, R.id.chapterSearch};
    /** The chapters a short screen makes room for, a part of the next one with them: there is more below. */
    private static final float ROWS = 2.3f, LEAST_ROWS = 1;
    /** A cover lower than this, the top row's place included, leaves the row its book's name: it is too small to read. */
    private static final int LEAST_RAISED_DP = 200;
    private static final int MOST_GAP_DP = 40;

    /** The rows' heights and margins as the layout has them: height, top, bottom. */
    private final SparseArray<int[]> mFull = new SparseArray<>();
    /** How many chapters {@link #neededHeight} counts with. */
    private float mRows = ROWS;
    /** The place of the player's top row, which the cover may take; 0 when that row is needed. */
    private int mRise;
    private boolean mRaised;
    /** While the rows are fitted: what changes in them is measured right away, no other layout is asked for. */
    private boolean mFitting;

    public PlayerColumn(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        for (int id : SPARE) {
            remember(id);
        }
        remember(R.id.chaptersToggle);
    }

    private void remember(int id) {
        View row = findViewById(id);
        if (row != null) {
            LayoutParams params = (LayoutParams) row.getLayoutParams();
            mFull.put(id, new int[] {params.height, params.topMargin, params.bottomMargin});
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        mFitting = true;
        if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) {
            fit(widthSpec, MeasureSpec.getSize(heightSpec));
        }
        View list = findViewById(R.id.list);
        if (list != null) {
            list.forceLayout(); // its height follows the rows under it, which its measure spec does not tell
        }
        super.onMeasure(widthSpec, heightSpec);
        View cover = findViewById(R.id.playerCover);
        if (cover instanceof PlayerCover) {
            raise((PlayerCover) cover, cover.getVisibility() != GONE
                    && rises(cover.getMeasuredHeight(), mRise, getResources().getDisplayMetrics().density));
        }
        mFitting = false;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        View cover = findViewById(R.id.playerCover);
        int gap = cover instanceof PlayerCover && cover.getVisibility() != GONE
                ? gap(((PlayerCover) cover).roomUnder(), getResources().getDisplayMetrics().density) : 0;
        if (gap == 0) {
            return;
        }
        for (int i = indexOfChild(cover) + 1; i < getChildCount(); i++) {
            View row = getChildAt(i);
            boolean bar = row.getId() == R.id.bookProgress || row.findViewById(R.id.seekBar) != null;
            row.offsetTopAndBottom(-gap * (row.getId() == R.id.playerButtons ? 1 : bar ? 2 : 3));
        }
    }

    /**
     * What a raised cover leaves {@code under} it goes in equal parts above and under the three groups of rows there:
     * the chapters, the bar with its times, the buttons. Not all of a lot: rows too far apart are no player any more.
     */
    static int gap(int under, float density) {
        return Math.min(under / 4, Math.round(MOST_GAP_DP * density));
    }

    /** Whether a cover this high, in pixels, takes {@code rise} more above it: it must get large enough to be read. */
    static boolean rises(int height, int rise, float density) {
        return height > 0 && rise > 0 && height + rise >= LEAST_RAISED_DP * density;
    }

    /** Lets the cover take the player's top row, {@code rise} pixels high, if it gets large by it; 0: not now. */
    public void setRise(int rise) {
        if (mRise != rise) {
            mRise = rise;
            requestLayout();
        }
    }

    /** Whether the cover is over the top row now: what the row told is on the cover. */
    public boolean isRaised() {
        return mRaised;
    }

    private void raise(PlayerCover cover, boolean raised) {
        cover.setRise(raised ? mRise : 0);
        if (mRaised == raised) {
            return;
        }
        mRaised = raised;
        // the cover is drawn outside this column and what scrolls it; a scrolled column must not be
        for (ViewParent parent = getParent(); parent instanceof ViewGroup; parent = parent.getParent()) {
            ((ViewGroup) parent).setClipChildren(!raised);
            if (((View) parent).getId() == R.id.player) {
                break;
            }
        }
    }

    @Override
    public void requestLayout() {
        if (!mFitting) {
            super.requestLayout();
        }
    }

    /** The least height the rows can do with at this width: everything spare given up. */
    int leastHeight(int widthSpec) {
        mFitting = true;
        int least = fit(widthSpec, 0);
        mFitting = false;
        forceLayout(); // the rows are at their least now: they must be fitted to the real room next
        return least;
    }

    /** Gives up the spare rows until the others fit {@code room}, or none is left; returns the height they need. */
    private int fit(int widthSpec, int room) {
        for (int id : SPARE) {
            keep(id, true);
        }
        closeUp(false);
        mRows = ROWS;
        int need = neededHeight(widthSpec);
        for (int i = 0; i < SPARE.length && need > room; i++) {
            View row = findViewById(SPARE[i]);
            if (row == null || row.getVisibility() == GONE || row.hasFocus()) { // a chapter is being typed in it
                continue;
            }
            keep(SPARE[i], false);
            need = neededHeight(widthSpec);
        }
        if (need > room) {
            closeUp(true);
            need = neededHeight(widthSpec);
        }
        if (need > room) {
            mRows = LEAST_ROWS;
            need = neededHeight(widthSpec);
        }
        return need;
    }

    /** Takes away the empty room around the row that opens the chapters and the buttons, or gives it back. */
    private void closeUp(boolean close) {
        View toggle = findViewById(R.id.chaptersToggle);
        int[] full = mFull.get(R.id.chaptersToggle);
        if (toggle != null && full != null) {
            LayoutParams params = (LayoutParams) toggle.getLayoutParams();
            params.topMargin = close ? 0 : full[1];
            params.bottomMargin = close ? 0 : full[2];
        }
        PlayerButtons buttons = findViewById(R.id.playerButtons);
        if (buttons != null) {
            buttons.closeUp(close);
        }
    }

    /** Shows the row at its full height, or at none. The parameters alone: this runs while the rows are measured. */
    private void keep(int id, boolean shown) {
        View row = findViewById(id);
        int[] full = mFull.get(id);
        if (row == null || full == null) {
            return;
        }
        LayoutParams params = (LayoutParams) row.getLayoutParams();
        params.height = shown || params.weight > 0 ? full[0] : 0;
        params.topMargin = shown ? full[1] : 0;
        params.bottomMargin = shown ? full[2] : 0;
    }

    private int neededHeight(int widthSpec) {
        int height = getPaddingTop() + getPaddingBottom();
        for (int i = 0; i < getChildCount(); i++) {
            View row = getChildAt(i);
            if (row.getVisibility() == GONE) {
                continue;
            }
            LayoutParams params = (LayoutParams) row.getLayoutParams();
            height += params.topMargin + params.bottomMargin;
            if (row instanceof ChapterListView) {
                height += ((ChapterListView) row).leastHeight(MeasureSpec.getSize(widthSpec) - params.leftMargin
                        - params.rightMargin, mRows);
            } else if (params.weight == 0) {
                row.measure(getChildMeasureSpec(widthSpec, params.leftMargin + params.rightMargin, params.width),
                        getChildMeasureSpec(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), 0,
                                params.height));
                height += row.getMeasuredHeight();
            }
        }
        return height;
    }
}
