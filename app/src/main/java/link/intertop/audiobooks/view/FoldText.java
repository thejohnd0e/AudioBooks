package link.intertop.audiobooks.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.AppCompatTextView;

import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;

/**
 * A text that unfolds by a tap. While some of it is cut off by maxLines, its last line fades out under a small arrow
 * in the corner; a text that is all here has none, unless it opens something longer ({@link #setMore}).
 */
public class FoldText extends AppCompatTextView {
    /** The arrow's room, in the text's size. */
    private static final float ARROW = 1.6f;
    /** Where the last line begins to fade, of its width: early enough to be seen at a glance. */
    private static final float FADE_FROM = 0.45f;
    /** The arrow's middle above the baseline, in the text's size: half of a capital's height. */
    private static final float MIDDLE = 0.36f;

    private final Paint mFade = new Paint();
    private float mFadeFrom = Float.NaN, mFadeSize;
    private boolean mMore;

    public FoldText(@NonNull Context context) {
        this(context, null);
    }

    public FoldText(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mFade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
    }

    /** There is more behind the text even when all of it fits: the arrow stands under a short one too. */
    public void setMore(boolean more) {
        if (mMore != more) {
            mMore = more;
            invalidate();
        }
    }

    /** Whether the arrow is drawn; known once the text is laid out. */
    public boolean hasArrow() {
        return mMore && getLayout() != null || isCut();
    }

    /** Whether there is more of the text than is shown; known once it is laid out. */
    public boolean isCut() {
        Layout layout = getLayout();
        return layout != null && isCut(layout, getMaxLines());
    }

    /** As above of any text: a longer one is either laid out whole or ends with an ellipsis. */
    public static boolean isCut(@NonNull Layout layout, int maxLines) {
        return layout.getLineCount() > maxLines
                || layout.getLineCount() == maxLines && layout.getEllipsisCount(maxLines - 1) > 0;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (!hasArrow()) {
            super.onDraw(canvas);
            return;
        }
        int layer = canvas.saveLayer(0, 0, getWidth(), getHeight(), null);
        super.onDraw(canvas);
        Layout layout = getLayout();
        int last = Math.min(getMaxLines(), layout.getLineCount()) - 1;
        float size = getTextSize(), end = getWidth() - getTotalPaddingRight();
        float solid = end - ARROW * size, from = getTotalPaddingLeft() + FADE_FROM * (solid - getTotalPaddingLeft());
        if (from != mFadeFrom || size != mFadeSize) {
            mFadeFrom = from;
            mFadeSize = size;
            mFade.setShader(new LinearGradient(from, 0, solid, 0, 0, 0xFF000000, Shader.TileMode.CLAMP));
        }
        int top = getTotalPaddingTop();
        canvas.drawRect(from, top + layout.getLineTop(last), getWidth(), getHeight(), mFade);
        canvas.restoreToCount(layer);
        Drawable arrow = AppCompatResources.getDrawable(getContext(), R.drawable.ic_chevron_down);
        if (arrow != null) {
            int side = Math.round(24 * getResources().getDisplayMetrics().density);
            // the sign itself takes the middle half of the picture: its edge is at the text's edge
            int left = Math.round(end - side * 0.75f);
            int up = Math.round(top + layout.getLineBaseline(last) - MIDDLE * size - side / 2f);
            arrow = arrow.mutate();
            arrow.setTint(PaletteBinder.accent(getContext()));
            arrow.setBounds(left, up, left + side, up + side);
            arrow.draw(canvas);
        }
    }
}
