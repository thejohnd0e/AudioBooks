package link.intertop.audiobooks.view;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.widget.TextView;

import androidx.annotation.NonNull;

/**
 * A button's words as thick as Roboto's medium face, whatever the device's own font is. The vendors' fonts have no such
 * face: ZUI's (Lenovo) draws medium as the regular one, MiSans (Xiaomi) only a little thicker, and even their bold faces
 * are thinner than Roboto's medium. So the letters are measured, and thin ones are taken bold and then outlined up to the
 * thickness wanted.
 */
public final class MediumText {

    /** {@link #stem} of Roboto: 0.13 for its regular face, 0.17 for medium, 0.21 for bold. */
    private static final float THICK = 0.165f;
    private static final float WANTED = 0.17f;
    /** Dark letters on a light field look thinner than light ones on a dark page. */
    private static final float WANTED_DARK = 0.18f;
    private static final String CAPITAL = "П";

    private MediumText() {
    }

    /** May be called again for the same view, after its text appearance was set anew. */
    public static void apply(@NonNull TextView view, boolean darkOnLight) {
        Paint paint = view.getPaint();
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeWidth(0);
        view.setLetterSpacing(0);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        if (stem(paint) >= THICK) {
            return;
        }
        view.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        float missing = (darkOnLight ? WANTED_DARK : WANTED) - stem(paint);
        if (missing > 0) {
            Rect capital = new Rect();
            paint.getTextBounds(CAPITAL, 0, 1, capital);
            float width = missing * capital.height(); // half of it on either side of a stroke
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeWidth(width);
            view.setLetterSpacing(width / paint.getTextSize()); // the outline takes that much from between the letters
        }
    }

    /** How thick a letter's upright stroke is, as a share of the capital's height. */
    private static float stem(Paint face) {
        Paint paint = new Paint(face);
        paint.setTextSize(200);
        paint.setColor(Color.BLACK);
        Rect capital = new Rect();
        paint.getTextBounds(CAPITAL, 0, 1, capital);
        if (capital.isEmpty()) {
            return WANTED_DARK;
        }
        // one row of points across the middle of the letter: its left stroke comes first
        Bitmap row = Bitmap.createBitmap(capital.width() + 4, 1, Bitmap.Config.ARGB_8888);
        new Canvas(row).drawText(CAPITAL, 2 - capital.left, -capital.exactCenterY(), paint);
        float thick = 0;
        for (int x = 0; x < row.getWidth(); x++) {
            int alpha = Color.alpha(row.getPixel(x, 0));
            if (alpha == 0 && thick > 0) {
                break;
            }
            thick += alpha / 255f;
        }
        row.recycle();
        return thick / capital.height();
    }
}
