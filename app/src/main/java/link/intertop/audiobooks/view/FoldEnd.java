package link.intertop.audiobooks.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.Layout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;

import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;

/**
 * The end of a folded text: one line and a half go out downwards, an arrow stands in the corner. As a drawable it lies
 * over a part of a page that opens or folds and moves with its end ({@link PageSlide}).
 */
final class FoldEnd extends Drawable {
    /** The arrow's room, in the text's size. */
    private static final float ARROW = 1.6f;
    /** How much of the text goes out, in lines. */
    private static final float LINES = 1.5f;
    /** The arrow's middle above the baseline, in the text's size: half of a capital's height. */
    private static final float MIDDLE = 0.36f;

    private final Context context;
    private final float left, right, line, baseline, size;
    /** What is left under the text in the part this lies over. */
    private final float under;
    private final Paint down = new Paint(), aside = new Paint(), plain = new Paint();
    private int alpha = 255;

    /** {@code left}, {@code right}: the text's edges; {@code color}: what the text goes out to, 0: to nothing. */
    private FoldEnd(FoldText text, float left, float under, int color) {
        context = text.getContext();
        Layout layout = text.getLayout();
        int last = text.lastLine();
        this.left = left;
        right = left + layout.getWidth();
        line = layout.getLineBottom(last) - layout.getLineTop(last);
        baseline = layout.getLineBottom(last) - layout.getLineBaseline(last);
        size = text.getTextSize();
        this.under = under;
        int solid = color == 0 ? 0xFF000000 : color, clear = solid & 0x00FFFFFF;
        float arrow = right - ARROW * size;
        down.setShader(new LinearGradient(0, -LINES * line, 0, 0, clear, solid, Shader.TileMode.CLAMP));
        aside.setShader(new LinearGradient(arrow - ARROW * size, 0, arrow, 0, clear, solid, Shader.TileMode.CLAMP));
        plain.setColor(solid);
        if (color == 0) {
            down.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
            aside.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        }
    }

    /** For {@code text} itself: its letters go out, whatever is behind them. */
    @NonNull
    static FoldEnd in(@NonNull FoldText text) {
        return new FoldEnd(text, text.getTotalPaddingLeft(), 0, 0);
    }

    /** For a part of a page {@code text} is in, {@code dx} from its left edge and {@code under} above its end. */
    @NonNull
    static FoldEnd over(@NonNull FoldText text, int dx, int under) {
        return new FoldEnd(text, dx + text.getTotalPaddingLeft(), under, PaletteBinder.surface(text.getContext()));
    }

    /** Whether this still fits the text it was made for. */
    boolean fits(@NonNull FoldText text) {
        Layout layout = text.getLayout();
        int last = text.lastLine();
        return size == text.getTextSize() && right - left == layout.getWidth() && left == text.getTotalPaddingLeft()
                && line == layout.getLineBottom(last) - layout.getLineTop(last);
    }

    /** The letters above {@code end} go out. */
    void fade(@NonNull Canvas canvas, float end) {
        int state = canvas.save();
        canvas.translate(0, end);
        canvas.drawRect(left, -LINES * line, right, 0, down);
        canvas.drawRect(right - 2 * ARROW * size, -line, right, 0, aside);
        canvas.restoreToCount(state);
    }

    void arrow(@NonNull Canvas canvas, float end) {
        Drawable arrow = AppCompatResources.getDrawable(context, R.drawable.ic_chevron_down);
        if (arrow == null) {
            return;
        }
        int side = Math.round(24 * context.getResources().getDisplayMetrics().density);
        // the sign itself takes the middle half of the picture: its edge is at the text's edge
        int x = Math.round(right - side * 0.75f);
        int y = Math.round(end - baseline - MIDDLE * size - side / 2f);
        arrow = arrow.mutate();
        arrow.setTint(PaletteBinder.accent(context));
        arrow.setAlpha(alpha);
        arrow.setBounds(x, y, x + side, y + side);
        arrow.draw(canvas);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        float end = getBounds().bottom - under;
        fade(canvas, end);
        canvas.drawRect(left, end, right, getBounds().bottom, plain);
        arrow(canvas, end);
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
        down.setAlpha(alpha);
        aside.setAlpha(alpha);
        plain.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
