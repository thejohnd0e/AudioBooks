package link.intertop.audiobooks.util;

import android.text.Layout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import java.util.Locale;

/**
 * A word wider than its line is hyphenated; Android tears it at any letter otherwise. Words that fit stay whole, which
 * hyphenation set in the layout would not leave them.
 */
public final class LongWords {

    private LongWords() {
    }

    /** For names and titles in Russian, in whatever language the device is. */
    public static void hyphenate(@NonNull TextView view) {
        view.setTextLocale(new Locale("ru"));
        view.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        view.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (view.getHyphenationFrequency() == Layout.HYPHENATION_FREQUENCY_NONE && torn(view.getLayout())) {
                view.post(() -> view.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_FULL));
            }
        });
    }

    private static boolean torn(Layout layout) {
        for (int line = 0; layout != null && line < layout.getLineCount() - 1; line++) {
            if (inWord(layout.getText(), layout.getLineEnd(line))) {
                return true;
            }
        }
        return false;
    }

    /** Whether a break at {@code at} falls between two letters. */
    static boolean inWord(@NonNull CharSequence text, int at) {
        return at > 0 && at < text.length() && Character.isLetter(text.charAt(at - 1))
                && Character.isLetter(text.charAt(at));
    }
}
