package link.intertop.audiobooks;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.drawable.DrawableCompat;

import java.util.Objects;

/**
 * The play button over the middle of the player's cover, which is all one button: a white sign in a thin white ring, both
 * letting the cover through, on a light shade, so it suits a cover of any colour and hides none. It is there while the
 * book is paused and fades away as it plays, so the cover is clean then. A cover too low for it leaves the play button
 * to the row under the cover: the player shows one at a time.
 */
public class CoverPlayMark extends Drawable {

    /** A cover squeezed lower than this by the rows under it is not shown (BookActivity), and has no button. */
    public static final int LEAST_COVER_DP = 64;
    /** A cover lower than this has no room for the button over it. */
    private static final int LEAST_ROOM_DP = 120;
    private static final int LEAST_RADIUS_DP = 22, MOST_RADIUS_DP = 112;
    private static final float SHARE = 0.19f;
    private static final int SHADE = 0x5C000000, RING = 0x99FFFFFF, SIGN = 0xF0FFFFFF;
    private static final float RING_DP = 2.5f;
    private static final long FADE_MS = 180, PRESS_MS = 260;
    private static final float PRESSED = 0.86f;

    private final Paint mShade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable mSign;
    private final float mDensity;
    private final boolean mMoves;
    private final ValueAnimator mFade = new ValueAnimator();
    private final ValueAnimator mPress = ValueAnimator.ofFloat(1, PRESSED, 1);
    private boolean mPaused = true, mCovered;
    private float mShown = 1, mScale = 1;

    public CoverPlayMark(@NonNull Context context) {
        mDensity = context.getResources().getDisplayMetrics().density;
        mMoves = Motion.on(context);
        mShade.setColor(SHADE);
        mRing.setColor(RING);
        mRing.setStyle(Paint.Style.STROKE);
        mRing.setStrokeWidth(RING_DP * mDensity);
        mSign = DrawableCompat.wrap(Objects.requireNonNull(AppCompatResources.getDrawable(context,
                R.drawable.ic_play))).mutate();
        DrawableCompat.setTint(mSign, SIGN | 0xFF000000);
        mFade.setDuration(mMoves ? FADE_MS : 0);
        mFade.addUpdateListener(fade -> {
            mShown = (float) fade.getAnimatedValue();
            invalidateSelf();
        });
        mPress.setDuration(PRESS_MS);
        mPress.addUpdateListener(press -> {
            mScale = (float) press.getAnimatedValue();
            invalidateSelf();
        });
    }

    /** The cover was tapped: the button gives under the finger at once, the sound may take a while to load. */
    public void press() {
        if (mMoves) {
            mPress.start();
        }
    }

    /** The book is paused, or plays. */
    public void setPaused(boolean paused) {
        if (mPaused == paused) {
            return;
        }
        mPaused = paused;
        fade();
    }

    /** The list of chapters lies over the cover: the play button is in the row under it meanwhile. */
    public void setCovered(boolean covered) {
        if (mCovered == covered) {
            return;
        }
        mCovered = covered;
        fade();
    }

    private void fade() {
        mFade.cancel();
        mFade.setFloatValues(mShown, mPaused && !mCovered ? 1 : 0);
        mFade.start();
    }

    /** Whether a cover this high, in pixels, has room for the button; else it is in the row under the cover. */
    public static boolean fits(int height, float density) {
        return height >= LEAST_ROOM_DP * density;
    }

    /** The ring's radius on a cover's room of this size, in pixels; 0 where there is no room for the button. */
    @VisibleForTesting
    static float radius(int width, int height, float density) {
        if (!fits(height, density)) {
            return 0;
        }
        float radius = Math.min(width, height) * SHARE;
        return Math.max(LEAST_RADIUS_DP * density, Math.min(MOST_RADIUS_DP * density, radius));
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect room = getBounds();
        float radius = radius(room.width(), room.height(), mDensity);
        if (radius <= 0 || mShown <= 0) {
            return;
        }
        radius *= mScale;
        mShade.setAlpha(Math.round((SHADE >>> 24) * mShown));
        mRing.setAlpha(Math.round((RING >>> 24) * mShown));
        canvas.drawCircle(room.exactCenterX(), room.exactCenterY(), radius, mShade);
        canvas.drawCircle(room.exactCenterX(), room.exactCenterY(), radius, mRing);
        int half = Math.round(radius * 0.62f), x = room.centerX(), y = room.centerY();
        mSign.setBounds(x - half, y - half, x + half, y + half);
        mSign.setAlpha(Math.round((SIGN >>> 24) * mShown));
        mSign.draw(canvas);
    }

    @Override
    public void setAlpha(int alpha) {
        // the mark fades by itself
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
        // its colors suit any cover
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
