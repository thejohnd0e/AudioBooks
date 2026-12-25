package link.intertop.audiobooks;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

/**
 * Holds the {@link PlayerColumn}: as tall as the room, and scrolled only where the rows need more than there is. While
 * they fit, it is not there for a finger: the drags are the chapter list's and the bottom sheet's, as without it.
 */
public class PlayerScroll extends NestedScrollView {

    private boolean mScrolls;

    public PlayerScroll(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setNestedScrollingEnabled(false);
        setFocusable(false);
    }

    @Override
    protected void measureChildWithMargins(View child, int parentWidthSpec, int widthUsed, int parentHeightSpec,
            int heightUsed) {
        if (!(child instanceof PlayerColumn)) {
            super.measureChildWithMargins(child, parentWidthSpec, widthUsed, parentHeightSpec, heightUsed);
            return;
        }
        int width = MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(parentWidthSpec), MeasureSpec.EXACTLY);
        int room = MeasureSpec.getSize(parentHeightSpec);
        int least = ((PlayerColumn) child).leastHeight(width);
        boolean scrolls = least > room;
        if (scrolls != mScrolls) {
            mScrolls = scrolls;
            setNestedScrollingEnabled(scrolls); // the bottom sheet looks for the view that scrolls in it
        }
        child.measure(width, MeasureSpec.makeMeasureSpec(Math.max(room, least), MeasureSpec.EXACTLY));
    }

    @Override
    public boolean onInterceptTouchEvent(@NonNull MotionEvent event) {
        return mScrolls && super.onInterceptTouchEvent(event);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        return mScrolls && super.onTouchEvent(event);
    }
}
