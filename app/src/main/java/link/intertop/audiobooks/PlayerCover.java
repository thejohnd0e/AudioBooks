package link.intertop.audiobooks;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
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

    private int mRise;
    /** The room, in pixels, that the raised cover leaves under it. */
    private int mUnder;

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

    int roomUnder() {
        return mUnder;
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
