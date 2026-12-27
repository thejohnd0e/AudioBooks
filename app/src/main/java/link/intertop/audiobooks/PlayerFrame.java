package link.intertop.audiobooks;

import android.content.Context;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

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
    /** When the list came up over the row that opens it; 0 when it is not there. */
    private long mCoveredAt;
    private boolean mSkipTouch;

    public PlayerFrame(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        findViewById(R.id.chaptersPanel).setClipToOutline(true); // the list scrolls under its round corners
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        View panel = findViewById(R.id.chaptersPanel), shade = findViewById(R.id.chaptersShade);
        View row = findViewById(R.id.chaptersToggle);
        if (panel.getVisibility() == GONE || row.getVisibility() == GONE) {
            mCoveredAt = 0;
            return;
        }
        mRow.set(0, 0, row.getWidth(), row.getHeight());
        offsetDescendantRectToMyCoords(row, mRow); // known only now: the rows are where they were just laid out
        float density = getResources().getDisplayMetrics().density;
        int gap = Math.round(GAP_DP * density), width = panel.getMeasuredWidth();
        int above = mRow.top - 2 * gap, below = getHeight() - mRow.bottom - 2 * gap, whole = getHeight() - 2 * gap;
        measure(panel, width, whole, MeasureSpec.AT_MOST);
        int side = side(above, below, Math.min(panel.getMeasuredHeight(), Math.round(ENOUGH_DP * density)));
        findViewById(R.id.chaptersClose).setVisibility(side == WHOLE ? VISIBLE : GONE);
        measure(panel, width, side == WHOLE ? whole : side == UP ? above : below,
                side == WHOLE ? MeasureSpec.EXACTLY : MeasureSpec.AT_MOST);
        int height = panel.getMeasuredHeight();
        int y = side == WHOLE ? gap : side == UP ? mRow.top - gap - height : mRow.bottom + gap;
        panel.layout(panel.getLeft(), y, panel.getLeft() + width, y + height);
        shade.layout(0, side == DOWN ? mRow.bottom + gap / 2 : 0, getWidth(),
                side == UP ? mRow.top - gap / 2 : getHeight());
        if (side != WHOLE) {
            mCoveredAt = 0;
        } else if (mCoveredAt == 0) {
            mCoveredAt = SystemClock.uptimeMillis();
        }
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
            mSkipTouch = mCoveredAt != 0 && event.getEventTime() - mCoveredAt < SECOND_TOUCH_MS;
        }
        return mSkipTouch || super.dispatchTouchEvent(event);
    }
}
