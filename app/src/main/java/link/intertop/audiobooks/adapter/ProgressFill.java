package link.intertop.audiobooks.adapter;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.MaterialColors;

import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;

/**
 * How far a book is listened to, behind the text of its card: a pale fill, seen at a glance, that fades out before its
 * end so that no edge cuts through the words, and a line under it that ends exactly there. The fill is pale enough for
 * the card's grey text on it.
 */
final class ProgressFill extends Drawable {

    private static final int FILL_ALPHA = 0x2B;
    private static final int TRACK_ALPHA = 0x47;
    private static final int FADE_DP = 44;
    private static final int LINE_DP = 5;

    private final Paint mFill = new Paint();
    private final Paint mLine = new Paint();
    private final Paint mTrack = new Paint();
    private final int mAccent;
    private final float mFade;
    private final int mLineHeight;
    private int mPercent;

    ProgressFill(@NonNull Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        mAccent = PaletteBinder.accent(context);
        mFade = FADE_DP * density;
        mLineHeight = Math.round(LINE_DP * density);
        mLine.setColor(mAccent);
        mTrack.setColor(ColorUtils.setAlphaComponent(
                MaterialColors.getColor(context, R.attr.subTextColor, 0xFF8E9290), TRACK_ALPHA));
    }

    void setPercent(int percent) {
        if (percent != mPercent) {
            mPercent = percent;
            shade(getBounds());
            invalidateSelf();
        }
    }

    private float end(Rect bounds) {
        return bounds.left + bounds.width() * mPercent / 100f;
    }

    private void shade(Rect bounds) {
        float end = end(bounds);
        mFill.setShader(new LinearGradient(end - mFade, 0, end, 0, ColorUtils.setAlphaComponent(mAccent, FILL_ALPHA),
                ColorUtils.setAlphaComponent(mAccent, 0), Shader.TileMode.CLAMP));
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        shade(bounds);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect bounds = getBounds();
        float end = end(bounds);
        float line = bounds.bottom - mLineHeight;
        canvas.drawRect(bounds.left, bounds.top, end, bounds.bottom, mFill);
        canvas.drawRect(end, line, bounds.right, bounds.bottom, mTrack);
        canvas.drawRect(bounds.left, line, end, bounds.bottom, mLine);
    }

    @Override
    public void setAlpha(int alpha) {
        // the card's own alpha dims it
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
        // drawn in the palette's colours only
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
