package link.intertop.audiobooks.util;

import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.DimenRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.model.Bookmarks;

/**
 * Where a seek bar is moved to, in large figures over its middle: the player goes there only once the finger or the
 * remote's key is let go. Drawn in the window's overlay, over everything, so no layout keeps room for it.
 */
public final class SeekTimePlate {

    private static final int GAP_DP = 4;
    private static final int EDGE_DP = 8;
    /** The room around the figures, in shares of their size. */
    private static final float SIDE = 0.5f;
    private static final float ABOVE = 0.2f;

    private final View mBar;
    private final TextView mText;
    private final float mTextPx;
    private final Runnable mHide = this::hide;
    /** The window's root while the plate is over it. */
    @Nullable
    private ViewGroup mRoot;

    public SeekTimePlate(@NonNull View bar, @DimenRes int textSize) {
        mBar = bar;
        mTextPx = bar.getResources().getDimension(textSize);
        mText = new TextView(bar.getContext());
        mText.setBackgroundResource(R.drawable.seek_time_plate);
        mText.setTextColor(Color.WHITE);
        mText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mText.setFontFeatureSettings("tnum");
        mText.setGravity(Gravity.CENTER);
        mText.setIncludeFontPadding(false);
        mText.setMaxLines(1);
    }

    /** Shows {@code positionMs}; the plate is as wide as the chapter's own length needs, so it holds still. */
    public void show(long positionMs, long lengthMs) {
        mBar.removeCallbacks(mHide);
        View root = mBar.getRootView();
        if (!mBar.isAttachedToWindow() || !(root instanceof ViewGroup)) {
            return;
        }
        if (mRoot == null) {
            mRoot = (ViewGroup) root;
            mRoot.getOverlay().add(mText);
        }
        float density = mBar.getResources().getDisplayMetrics().density;
        float edge = EDGE_DP * density;
        int[] at = new int[2];
        mBar.getLocationInWindow(at);
        float bottom = at[1] - GAP_DP * density;

        mText.setText(Bookmarks.time(positionMs));
        mText.setTextSize(TypedValue.COMPLEX_UNIT_PX, mTextPx);
        Paint paint = mText.getPaint();
        float width = paint.measureText(Bookmarks.time(Math.max(positionMs, lengthMs))) + 2 * SIDE * mTextPx;
        float height = paint.descent() - paint.ascent() + 2 * ABOVE * mTextPx;
        float scale = scale(width, height, mRoot.getWidth() - 2 * edge, bottom - edge);
        mText.setTextSize(TypedValue.COMPLEX_UNIT_PX, mTextPx * scale);

        int w = (int) Math.ceil(width * scale);
        int h = (int) Math.ceil(height * scale);
        int left = Math.round(Math.max(edge, Math.min(mRoot.getWidth() - edge - w,
                at[0] + (mBar.getWidth() - w) / 2f)));
        int top = Math.round(bottom) - h;
        mText.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        mText.layout(left, top, left + w, top + h);
    }

    /** How much smaller the plate must be to fit the room; 1 where it fits as it is. */
    static float scale(float width, float height, float roomWidth, float roomHeight) {
        return Math.max(0.1f, Math.min(1f, Math.min(roomWidth / width, roomHeight / height)));
    }

    public void hide() {
        mBar.removeCallbacks(mHide);
        if (mRoot != null) {
            mRoot.getOverlay().remove(mText);
            mRoot = null;
        }
    }

    /** After a short press of a remote's key: long enough to be read. */
    public void hideIn(long ms) {
        mBar.removeCallbacks(mHide);
        mBar.postDelayed(mHide, ms);
    }
}
