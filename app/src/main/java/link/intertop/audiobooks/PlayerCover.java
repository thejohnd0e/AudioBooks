package link.intertop.audiobooks;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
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

    public PlayerCover(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    /**
     * How far, in pixels, the cover reaches up over the place its parent gives it ({@link PlayerColumn#setRise}): over
     * the top row of the expanded player, whose place it takes. To be set before the parent lays its rows out.
     */
    void setRise(int rise) {
        mRise = rise;
    }

    @Override
    public void layout(int left, int top, int right, int bottom) {
        super.layout(left, top - mRise, right, bottom);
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
