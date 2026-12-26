package link.intertop.audiobooks;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.google.android.material.snackbar.Snackbar;

/**
 * The bars that pop up at the bottom of a screen («Закладка: …», «Отменить»): cards of the chosen palette with round
 * corners, as the app's windows are. The app's theme is not Material's, so a plain {@link Snackbar} is a flat grey
 * strip from edge to edge. Made here, a bar is used as any other.
 */
public final class Bars {

    private static final int CORNER_DP = 16, MARGIN_DP = 12;

    private Bars() {
    }

    @NonNull
    public static Snackbar make(@NonNull View view, @StringRes int text, int duration) {
        return make(view, view.getResources().getText(text), duration);
    }

    @NonNull
    public static Snackbar make(@NonNull View view, @NonNull CharSequence text, int duration) {
        Snackbar bar = Snackbar.make(view, text, duration);
        Context context = view.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        View card = bar.getView();
        card.setBackground(PaletteBinder.card(context, CORNER_DP));
        ViewGroup.LayoutParams params = card.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams) {
            int margin = Math.round(MARGIN_DP * density);
            ((ViewGroup.MarginLayoutParams) params).setMargins(margin, margin, margin, margin);
            card.setLayoutParams(params); // the bar remembers them: it adds the anchor's and the system bars' own
        }
        View strip = view.getRootView().findViewById(R.id.playerStrip);
        if (strip != null && strip.isShown()) {
            bar.setAnchorView(strip); // over the player's strip, not on it
        }
        TypedValue color = new TypedValue();
        if (context.getTheme().resolveAttribute(R.attr.colorPrimaryText, color, true)) {
            bar.setTextColor(androidx.core.content.ContextCompat.getColorStateList(context, color.resourceId));
        }
        bar.setActionTextColor(PaletteBinder.accent(context));
        TextView action = card.findViewById(com.google.android.material.R.id.snackbar_action);
        if (action != null) {
            action.setAllCaps(false);
            action.setLetterSpacing(0);
            action.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        }
        return bar;
    }
}
