package link.intertop.audiobooks.view;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** The favourite's star after the last word of a text, never alone on a line, as high as the text's capitals and a bit more. */
public final class StarSpan extends ReplacementSpan {
    private static final float SIZE = 1.3f;
    /** The same of a star that is a button of its own, beside the name of an author or a reader. */
    public static final float BESIDE_NAME = 1.1f;
    private static final float GAP = 0.15f;
    /** Half of a capital's height, in the text's size: the star's middle above the baseline. */
    private static final float MIDDLE = 0.36f;

    private final Drawable mStar;

    private StarSpan(Drawable star) {
        mStar = star;
    }

    @NonNull
    public static Spannable after(@NonNull String text, @NonNull Drawable star) {
        SpannableString result = new SpannableString(text + "\u00A0\u2605");
        result.setSpan(new StarSpan(star.mutate()), result.length() - 1, result.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return result;
    }

    @Override
    public int getSize(@NonNull Paint paint, CharSequence text, int start, int end, @Nullable Paint.FontMetricsInt fm) {
        return Math.round((SIZE + GAP) * paint.getTextSize());
    }

    @Override
    public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom,
            @NonNull Paint paint) {
        int size = Math.round(SIZE * paint.getTextSize());
        int left = Math.round(x + GAP * paint.getTextSize());
        int up = Math.round(y - MIDDLE * paint.getTextSize() - size / 2f);
        mStar.setBounds(left, up, left + size, up + size);
        mStar.draw(canvas);
    }
}
