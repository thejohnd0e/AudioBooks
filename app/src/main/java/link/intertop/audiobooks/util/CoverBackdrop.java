package link.intertop.audiobooks.util;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import androidx.annotation.NonNull;

/**
 * A screen's backdrop made of a book's cover: tiny, blurred and darkened, to be stretched over the screen. However
 * light the cover, white text reads on it.
 */
public final class CoverBackdrop {

    private static final int WIDTH = 60;
    private static final int HEIGHT = 90;
    private static final int RADIUS = 5;
    /** The brightness (0..255) a light cover is brought down to, and the most any cover keeps of its own. */
    private static final float MEAN = 62f;
    private static final float MOST = 0.6f;

    private CoverBackdrop() {
    }

    @NonNull
    public static Bitmap of(@NonNull Drawable cover) {
        Bitmap small = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(small);
        Bitmap own = cover instanceof BitmapDrawable ? ((BitmapDrawable) cover).getBitmap() : null;
        if (own != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                && own.getConfig() == Bitmap.Config.HARDWARE) { // Glide's: cannot be drawn into a picture in memory
            own = own.copy(Bitmap.Config.ARGB_8888, false);
        }
        if (own != null) { // not the drawable itself: Picasso's is still fading in
            canvas.drawBitmap(own, null, new Rect(0, 0, WIDTH, HEIGHT), new android.graphics.Paint(
                    android.graphics.Paint.FILTER_BITMAP_FLAG));
        } else {
            Rect bounds = cover.copyBounds();
            cover.setBounds(0, 0, WIDTH, HEIGHT);
            cover.draw(canvas);
            cover.setBounds(bounds);
        }
        int[] pixels = new int[WIDTH * HEIGHT];
        small.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
        soften(pixels, WIDTH, HEIGHT);
        small.setPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
        return small;
    }

    /** Blurs (three box blurs are close to a Gaussian one) and darkens {@code pixels} in place; they become opaque. */
    static void soften(@NonNull int[] pixels, int width, int height) {
        int[] other = new int[pixels.length];
        for (int pass = 0; pass < 3; pass++) {
            blur(pixels, other, width, height, 1, width);
            blur(other, pixels, height, width, width, 1);
        }
        double sum = 0;
        for (int p : pixels) {
            sum += 0.299 * (p >> 16 & 255) + 0.587 * (p >> 8 & 255) + 0.114 * (p & 255);
        }
        double mean = sum / pixels.length;
        double keep = mean <= 0 ? MOST : Math.min(MOST, MEAN / mean);
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            pixels[i] = 0xFF000000 | (int) ((p >> 16 & 255) * keep) << 16 | (int) ((p >> 8 & 255) * keep) << 8
                    | (int) ((p & 255) * keep);
        }
    }

    /** One box blur along lines of {@code length} pixels {@code step} apart, the lines {@code next} apart. */
    private static void blur(int[] from, int[] to, int length, int lines, int step, int next) {
        int box = 2 * RADIUS + 1;
        for (int line = 0; line < lines; line++) {
            int start = line * next;
            for (int i = 0; i < length; i++) {
                int r = 0;
                int g = 0;
                int b = 0;
                for (int d = -RADIUS; d <= RADIUS; d++) {
                    int p = from[start + Math.max(0, Math.min(length - 1, i + d)) * step];
                    r += p >> 16 & 255;
                    g += p >> 8 & 255;
                    b += p & 255;
                }
                to[start + i * step] = 0xFF000000 | r / box << 16 | g / box << 8 | b / box;
            }
        }
    }
}
