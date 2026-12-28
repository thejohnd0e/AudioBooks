package link.intertop.audiobooks.view;

import android.content.Context;
import android.graphics.Canvas;
import android.text.Layout;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

/**
 * A text that unfolds by a tap. While some of it is cut off by maxLines, its last lines go out downwards and a small
 * arrow stands in the corner ({@link FoldEnd}); a text that is all here has none, unless it opens something longer
 * ({@link #setMore}).
 */
public class FoldText extends AppCompatTextView {
    @Nullable
    private FoldEnd mEnd;
    private boolean mMore;

    public FoldText(@NonNull Context context) {
        this(context, null);
    }

    public FoldText(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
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

    /** The last line that is shown. */
    int lastLine() {
        return Math.min(getMaxLines(), getLayout().getLineCount()) - 1;
    }

    /** Where the last line that is shown ends. */
    int textEnd() {
        return getTotalPaddingTop() + getLayout().getLineBottom(lastLine());
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (!hasArrow()) {
            super.onDraw(canvas);
            return;
        }
        if (mEnd == null || !mEnd.fits(this)) {
            mEnd = FoldEnd.in(this);
        }
        int layer = canvas.saveLayer(0, 0, getWidth(), getHeight(), null);
        super.onDraw(canvas);
        mEnd.fade(canvas, textEnd());
        canvas.restoreToCount(layer);
        mEnd.arrow(canvas, textEnd());
    }
}
