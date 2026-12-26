package link.intertop.audiobooks;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.util.CoverBackdrop;

/**
 * The background of the expanded player: around the cover, in place of black fields, the cover itself blurred and
 * darkened ({@link CoverBackdrop}). It begins at the top of the screen, under the status bar ({@link #statusBar()}),
 * and goes out into the palette's background above the chapters. The folded player keeps the plain background.
 */
public final class CoverGlow extends Drawable {

    /** The part of the cover's height beside which the glow is at its full strength. */
    private static final float FULL_BESIDE = 0.6f;
    /** Blurring averages the colours to grey: a little of them is given back. */
    private static final float SATURATION = 1.25f;

    private final int mBase;
    private final Paint mPicture = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint mFade = new Paint();
    private final Rect mPlace = new Rect();
    private final StatusBar mStatusBar = new StatusBar();
    @Nullable
    private Bitmap mBlurred;
    /** The status bar's height over the player; where the glow begins to go out and where it is gone. */
    private int mAbove;
    private int mFadeFrom;
    private int mEnd;
    private float mShown;

    /** @param base the palette's background, opaque */
    public CoverGlow(int base) {
        mBase = base;
        ColorMatrix colours = new ColorMatrix();
        colours.setSaturation(SATURATION);
        mPicture.setColorFilter(new ColorMatrixColorFilter(colours));
    }

    /** How much of the glow a player pulled out by {@code slide} (0 folded, 1 expanded) shows. */
    static float shownAt(float slide) {
        return Math.max(0, Math.min(1, slide * 2 - 1)); // by the middle the folded player's row is gone
    }

    /** The height at which the glow beside a cover from {@code top} to {@code bottom} begins to go out. */
    static int fadeFrom(int top, int bottom) {
        return Math.round(top + (bottom - top) * FULL_BESIDE);
    }

    public void setPicture(@Nullable Drawable cover) {
        mBlurred = cover == null ? null : CoverBackdrop.of(cover);
        redraw();
    }

    public void setSlide(float slide) {
        float shown = shownAt(slide);
        if (shown != mShown) {
            mShown = shown;
            redraw();
        }
    }

    /**
     * @param above       the height of the status bar over the player
     * @param coverTop    the cover's place in the player
     * @param coverBottom not below {@code coverTop} when no cover is shown: then there is no glow either
     * @param end         where nothing of the glow is left
     */
    public void setPlace(int above, int coverTop, int coverBottom, int end) {
        int until = coverBottom > coverTop ? Math.max(coverBottom, end) : 0;
        int from = until == 0 ? 0 : fadeFrom(coverTop, coverBottom);
        if (above == mAbove && until == mEnd && from == mFadeFrom) {
            return;
        }
        mAbove = above;
        mEnd = until;
        mFadeFrom = from;
        mFade.setShader(until == 0 ? null
                : new LinearGradient(0, from, 0, until, mBase & 0x00FFFFFF, mBase | 0xFF000000, Shader.TileMode.CLAMP));
        redraw();
    }

    /** The same glow behind the status bar, for the screen's root to draw there. */
    @NonNull
    public Drawable statusBar() {
        return mStatusBar;
    }

    private void redraw() {
        invalidateSelf();
        mStatusBar.invalidateSelf();
    }

    private boolean glows() {
        return mBlurred != null && mShown > 0 && mEnd > 0;
    }

    private void drawPicture(@NonNull Canvas canvas, int top, int width) {
        mPlace.set(0, top, width, top + mAbove + mEnd);
        mPicture.setAlpha(Math.round(255 * mShown));
        canvas.drawBitmap(mBlurred, null, mPlace, mPicture);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect bounds = getBounds();
        int saved = canvas.save();
        canvas.clipRect(bounds);
        canvas.drawColor(mBase);
        if (glows()) {
            canvas.translate(bounds.left, bounds.top);
            drawPicture(canvas, -mAbove, bounds.width());
            canvas.drawRect(0, mFadeFrom, bounds.width(), mEnd, mFade);
        }
        canvas.restoreToCount(saved);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }

    private final class StatusBar extends Drawable {

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            int saved = canvas.save();
            canvas.clipRect(bounds);
            canvas.drawColor(mBase);
            if (glows()) {
                drawPicture(canvas, 0, bounds.width());
            }
            canvas.restoreToCount(saved);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }
}
