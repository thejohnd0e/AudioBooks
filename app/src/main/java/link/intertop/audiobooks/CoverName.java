package link.intertop.audiobooks;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

/**
 * The book's name over the lower edge of the player's cover, for the covers that do not tell it (the setting
 * BookActivity.PREF_BOOK_NAME): white on a shade that grows downwards, so it reads on any picture and over what is
 * printed there. It takes no room of the player's.
 */
final class CoverName {

    private static final float[] SIZES = {1, 0.88f, 0.76f};
    private static final int SIDE_DP = 12, UNDER_DP = 14, SOFT_DP = 44;
    /** A picture lower than this has room for one line under the play button in its middle. */
    private static final int TWO_LINES_DP = 280;
    /** The shade behind the letters and at the lower edge. */
    private static final int SHADE = 0xC7000000, SHADE_END = 0xF0000000;

    private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mShade = new Paint();
    private final float mDensity;
    private final float mTextSize;
    private String mName = "";
    private StaticLayout mLines;
    private final RectF mPlace = new RectF();
    private float mSoft;

    CoverName(float density, float textSize) {
        mDensity = density;
        mTextSize = textSize;
        mText.setColor(0xFFFFFFFF);
        mText.setTypeface(Typeface.DEFAULT_BOLD);
    }

    /** @return whether it is another one, to be drawn */
    boolean set(@NonNull String name) {
        if (mName.equals(name)) {
            return false;
        }
        mName = name;
        mLines = null;
        return true;
    }

    @VisibleForTesting
    static int lines(float pictureHeight, float density) {
        return pictureHeight < TWO_LINES_DP * density ? 1 : 2;
    }

    /** @param picture where the cover's picture is on {@code canvas} */
    @SuppressLint("WrongConstant") // Layout's strategies are LineBreaker's, which is there from Android 10 only
    void draw(@NonNull Canvas canvas, @NonNull RectF picture) {
        int width = Math.round(picture.width() - 2 * SIDE_DP * mDensity);
        if (mName.isEmpty() || width <= 0) {
            return;
        }
        if (mLines == null || !mPlace.equals(picture)) {
            mPlace.set(picture);
            int lines = lines(picture.height(), mDensity);
            for (float size : SIZES) { // a long name on a narrow cover: smaller letters before a cut
                mText.setTextSize(mTextSize * size);
                mLines = StaticLayout.Builder.obtain(mName, 0, mName.length(), mText, width)
                        .setAlignment(Layout.Alignment.ALIGN_CENTER)
                        .setMaxLines(lines)
                        .setEllipsize(TextUtils.TruncateAt.END)
                        .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
                        .setIncludePad(false)
                        .build();
                if (mLines.getEllipsisCount(mLines.getLineCount() - 1) == 0) {
                    break;
                }
            }
            float shade = mLines.getHeight() + (UNDER_DP + SOFT_DP) * mDensity;
            mSoft = Math.max(picture.top, picture.bottom - shade);
            mShade.setShader(new LinearGradient(0, mSoft, 0, picture.bottom, new int[] {0, SHADE, SHADE_END},
                    new float[] {0, SOFT_DP * mDensity / shade, 1}, Shader.TileMode.CLAMP));
        }
        canvas.drawRect(picture.left, mSoft, picture.right, picture.bottom, mShade);
        canvas.save();
        canvas.translate(picture.left + SIDE_DP * mDensity,
                picture.bottom - UNDER_DP * mDensity - mLines.getHeight());
        mLines.draw(canvas);
        canvas.restore();
    }
}
