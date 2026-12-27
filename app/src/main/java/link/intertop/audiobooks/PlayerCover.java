package link.intertop.audiobooks;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

/** The cover in the player: tells of every picture put into it, whichever loader brought it ({@link CoverGlow}). */
public final class PlayerCover extends AppCompatImageView {

    /** Told of the new picture, null when there is none. */
    public interface OnPicture {
        void changed(@Nullable Drawable picture);
    }

    @Nullable
    private OnPicture mOnPicture; // null in the parent's constructor, which may already set a picture

    private static final int LEAST_EDGE_DP = 36, MOST_EDGE_DP = 72;

    private final int[] mAt = new int[2];
    private int mRise;
    /** The room, in pixels, that the raised cover leaves under it. */
    private int mUnder;
    @Nullable
    private CoverName mName;
    private final RectF mPicture = new RectF();

    public PlayerCover(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    /**
     * How far, in pixels, the cover reaches up over the place its parent gives it ({@link PlayerColumn#setRise}): over
     * the top row of the expanded player, whose place it takes. It stands at the very top then, as high as its picture:
     * the room left over is under it. To be set before the parent lays its rows out.
     */
    void setRise(int rise) {
        mRise = rise;
    }

    @Override
    public void layout(int left, int top, int right, int bottom) {
        Drawable picture = getDrawable();
        if (mRise > 0 && picture != null) {
            int from = top - mRise - ((ViewGroup.MarginLayoutParams) getLayoutParams()).topMargin;
            int height = height(right - left, bottom - from, picture.getIntrinsicWidth(), picture.getIntrinsicHeight());
            mUnder = bottom - from - height;
            super.layout(left, from, right, from + height);
            return;
        }
        mUnder = 0;
        super.layout(left, top - mRise, right, bottom);
    }

    /**
     * The cover is one play button from edge to edge, and the hand that holds the phone lies on the edges: a touch that
     * begins there is not the cover's. A swipe from there still folds the player.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            getLocationInWindow(mAt);
            if (byTheEdge(mAt[0] + event.getX(), getRootView().getWidth(), getResources().getDisplayMetrics().density)) {
                return false;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    /** Whether {@code x} in a window {@code width} wide is where a hand holds the device: a tenth of it on each side. */
    static boolean byTheEdge(float x, int width, float density) {
        float edge = Math.max(LEAST_EDGE_DP * density, Math.min(MOST_EDGE_DP * density, width / 10f));
        return x < edge || x > width - edge;
    }

    int roomUnder() {
        return mUnder;
    }

    /** The name to stand over the raised cover; empty: none. Under a cover not raised the player's top row tells it. */
    public void setName(@NonNull String name) {
        if (mName == null) {
            if (name.isEmpty()) {
                return;
            }
            mName = new CoverName(getResources().getDisplayMetrics().density,
                    getResources().getDimension(R.dimen.player_cover_name));
        }
        if (mName.set(name)) {
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        Drawable picture = getDrawable();
        if (mName == null || mRise <= 0 || picture == null || getImageAlpha() == 0) {
            return;
        }
        mPicture.set(0, 0, getWidth(), getHeight());
        if (picture.getIntrinsicWidth() > 0 && picture.getIntrinsicHeight() > 0) {
            mPicture.set(0, 0, picture.getIntrinsicWidth(), picture.getIntrinsicHeight());
            getImageMatrix().mapRect(mPicture);
            mPicture.offset(getPaddingLeft(), getPaddingTop());
        }
        mName.draw(canvas, mPicture);
    }

    /**
     * How much of {@code room} a cover {@code width} wide takes at the top of it. All of it for a picture so low that
     * more would be left under it than it takes itself: that one stays in the middle.
     */
    static int height(int width, int room, int pictureWidth, int pictureHeight) {
        if (pictureWidth <= 0 || pictureHeight <= 0) {
            return room;
        }
        int height = Math.round((float) width * pictureHeight / pictureWidth);
        return height < room && room - height <= height ? height : room;
    }

    public void setOnPicture(@NonNull OnPicture listener) {
        mOnPicture = listener;
        listener.changed(getDrawable());
    }

    @Override
    public void setImageDrawable(@Nullable Drawable drawable) {
        super.setImageDrawable(drawable);
        if (mOnPicture != null) {
            mOnPicture.changed(drawable);
        }
    }
}
