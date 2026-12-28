package link.intertop.audiobooks.dialogs;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.util.ShareLink;
import link.intertop.audiobooks.util.Tv;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.util.EnumMap;
import java.util.Map;

/** A link shown as a QR code, for a phone nearby to read: black on white in every theme, or cameras may refuse it. */
public final class QrDialog {

    /** The white border, in squares: the standard asks for four. */
    private static final int QUIET = 4;
    private static final int MAX_DP = 300;

    private QrDialog() {
    }

    /** The app's own page; a phone can also send its link. */
    public static void showApp(@NonNull Activity a) {
        AlertDialog.Builder dialog = dialog(a, a.getString(R.string.menu_share_app), R.string.app_qr_text,
                ShareLink.APP_QR);
        if (dialog == null) {
            return;
        }
        if (!Tv.is(a)) { // a TV has nothing to send with
            dialog.setNeutralButton(R.string.app_share_send, (d, which) -> a.startActivity(Intent.createChooser(
                    new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                            a.getString(R.string.app_share_message, ShareLink.APP)), a.getString(R.string.menu_share_app))));
        }
        dialog.show();
    }

    public static void show(@NonNull Activity a, @Nullable String title, @StringRes int text, @NonNull String link) {
        AlertDialog.Builder dialog = dialog(a, title, text, link);
        if (dialog != null) {
            dialog.show();
        }
    }

    @Nullable
    private static AlertDialog.Builder dialog(Activity a, @Nullable String title, @StringRes int text, String link) {
        BitMatrix code = encode(link);
        if (code == null) {
            return null;
        }
        DisplayMetrics screen = a.getResources().getDisplayMetrics();
        // the title, the text and the button stay on a low screen (a TV, a phone on its side)
        int size = (int) Math.min(MAX_DP * screen.density,
                Math.min(screen.heightPixels * 0.5f, screen.widthPixels * 0.7f));
        ImageView image = new ImageView(a);
        BitmapDrawable picture = new BitmapDrawable(a.getResources(), bitmap(code));
        picture.setFilterBitmap(false); // enlarged with sharp edges
        picture.setAntiAlias(false);
        image.setImageDrawable(picture);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription(a.getString(R.string.qr_image));
        FrameLayout box = new FrameLayout(a);
        box.setPadding(0, (int) (16 * screen.density), 0, 0);
        box.addView(image, new FrameLayout.LayoutParams(size, size, Gravity.CENTER_HORIZONTAL));
        return new PaletteDialogBuilder(a)
                .setTitle(title)
                .setMessage(text)
                .setView(box)
                .setPositiveButton(R.string.close, null);
    }

    /** The code of {@code link}, one cell a square, with its white border; null when it does not fit into one. */
    @Nullable
    static BitMatrix encode(@NonNull String link) {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.L); // a screen is not scratched: bigger squares
        hints.put(EncodeHintType.MARGIN, QUIET);
        try {
            return new QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 0, 0, hints);
        } catch (WriterException | IllegalArgumentException e) {
            return null;
        }
    }

    private static Bitmap bitmap(BitMatrix code) {
        int size = code.getWidth();
        int[] pixels = new int[size * size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                pixels[y * size + x] = code.get(x, y) ? Color.BLACK : Color.WHITE;
            }
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
    }
}
