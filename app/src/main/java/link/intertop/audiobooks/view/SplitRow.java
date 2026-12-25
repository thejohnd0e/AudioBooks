package link.intertop.audiobooks.view;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Two views on one line, the first at the start and the second at the end; when they do not fit side by side, both
 * are centred, the second under the first. The book page's "прослушано … · осталось …" under its progress line.
 */
public class SplitRow extends ViewGroup {

    /** The least space kept between the two on one line. */
    private final int mGap;

    private boolean mStacked;

    public SplitRow(@NonNull Context context) {
        this(context, null);
    }

    public SplitRow(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mGap = Math.round(12 * context.getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int available = Math.max(0, width - getPaddingLeft() - getPaddingRight());
        int childSpec = MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST);
        int unbounded = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        View first = child(0);
        View second = child(1);
        int w1 = 0;
        int h1 = 0;
        int w2 = 0;
        int h2 = 0;
        if (first != null) {
            first.measure(childSpec, unbounded);
            w1 = first.getMeasuredWidth();
            h1 = first.getMeasuredHeight();
        }
        if (second != null) {
            second.measure(childSpec, unbounded);
            w2 = second.getMeasuredWidth();
            h2 = second.getMeasuredHeight();
        }
        mStacked = first != null && second != null && w1 + mGap + w2 > available;
        int height = (mStacked ? h1 + h2 : Math.max(h1, h2)) + getPaddingTop() + getPaddingBottom();
        int measuredWidth = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                ? w1 + mGap + w2 + getPaddingLeft() + getPaddingRight() : width;
        setMeasuredDimension(measuredWidth, resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int top = getPaddingTop();
        View first = child(0);
        View second = child(1);
        if (first != null) {
            place(first, rtl, true, width, top, mStacked);
            if (mStacked) {
                top += first.getMeasuredHeight();
            }
        }
        if (second != null) {
            place(second, rtl, false, width, top, mStacked);
        }
    }

    private void place(View view, boolean rtl, boolean atStart, int width, int top, boolean centred) {
        int w = view.getMeasuredWidth();
        boolean left = atStart != rtl;
        int inner = width - getPaddingLeft() - getPaddingRight();
        int x = centred ? getPaddingLeft() + (inner - w) / 2
                : left ? getPaddingLeft() : width - getPaddingRight() - w;
        view.layout(x, top, x + w, top + view.getMeasuredHeight());
    }

    /** The index-th child, null when it is missing or gone. */
    @Nullable
    private View child(int index) {
        View view = index < getChildCount() ? getChildAt(index) : null;
        return view != null && view.getVisibility() != GONE ? view : null;
    }
}
