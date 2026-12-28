package link.intertop.audiobooks.adapter;

import android.graphics.Rect;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;
import androidx.core.widget.TextViewCompat;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.view.FoldText;

/**
 * A collapsible text with a "read more / show less" toggle. The toggle is shown only when the text really
 * overflows, measured after layout (not right after {@code setText}, where the line count is stale), and the
 * label always matches the state the caller keeps per item (UI-09).
 */
public final class ExpandableText {

    private ExpandableText() {
    }

    /**
     * Binds {@code content} into {@code text} collapsed to {@code maxLines} or expanded, and sizes the toggle once
     * the text is laid out. The caller flips its state on the toggle's click and binds again.
     */
    public static void bind(@NonNull TextView text, @NonNull TextView toggle, @Nullable CharSequence content,
                            int maxLines, boolean expanded) {
        bind(text, toggle, content, maxLines, expanded, true);
    }

    /** As above; with {@code canCollapse} false an unfolded text stays unfolded (a TV: no "show less"). */
    public static void bind(@NonNull TextView text, @NonNull TextView toggle, @Nullable CharSequence content,
                            int maxLines, boolean expanded, boolean canCollapse) {
        text.setMaxLines(expanded ? Integer.MAX_VALUE : maxLines);
        text.setText(content == null ? "" : content);
        boolean arrow = text instanceof FoldText; // tells by itself that there is more: the toggle only folds it
        if (arrow) {
            foldSign(toggle);
            onClickLabel(text, expanded);
        } else {
            toggle.setText(expanded ? R.string.show_less : R.string.show_more);
        }
        toggle.setVisibility(expanded && canCollapse ? View.VISIBLE : View.GONE);
        text.setOnClickListener(v -> { // a tap on the text toggles it too, as the toggle does
            if (arrow && ((FoldText) text).isCut()) {
                toggle.performClick();
            } else {
                tapToggle(toggle);
            }
        });
        int boundMaxLines = text.getMaxLines();
        text.post(() -> {
            if (text.getMaxLines() != boundMaxLines) {
                return; // re-bound meanwhile
            }
            // expanded without the toggle ever shown (unfolded by the caller): no "show less" for a short text
            Layout layout = text.getLayout();
            boolean overflows = layout != null && FoldText.isCut(layout, maxLines);
            toggle.setVisibility(overflows && (expanded ? canCollapse : !arrow) ? View.VISIBLE : View.GONE);
        });
    }

    /** Clicks {@code toggle} when it is shown: a short text, with no toggle, has nothing to toggle. */
    public static void tapToggle(@NonNull View toggle) {
        if (toggle.getVisibility() == View.VISIBLE) {
            toggle.performClick();
        }
    }

    /** The toggle under an unfolded text of the book's page: an arrow without a word, which a screen reader tells. */
    public static void foldSign(@NonNull TextView toggle) {
        toggle.setText("");
        toggle.setContentDescription(toggle.getContext().getString(R.string.show_less));
        arrow(toggle, true);
    }

    /** What a tap on {@code text} does, for a screen reader: the arrow is only drawn. */
    public static void onClickLabel(@NonNull View text, boolean expanded) {
        ViewCompat.replaceAccessibilityAction(text, AccessibilityActionCompat.ACTION_CLICK,
                text.getContext().getString(expanded ? R.string.show_less : R.string.show_more), null);
    }

    /** The arrow after the toggle's word: where the text goes. */
    public static void arrow(@NonNull TextView toggle, boolean expanded) {
        toggle.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, AppCompatResources.getDrawable(
                toggle.getContext(), expanded ? R.drawable.ic_chevron_up : R.drawable.ic_chevron_down), null);
        TextViewCompat.setCompoundDrawableTintList(toggle, toggle.getTextColors());
    }

    /**
     * After {@code block} of a page is folded: its beginning comes back to the screen if it is above it, before the
     * page is drawn anew.
     */
    public static void backTo(@NonNull ViewGroup page, @NonNull View block) {
        OneShotPreDrawListener.add(page, () -> {
            if (!block.isAttachedToWindow()) {
                return;
            }
            Rect place = new Rect();
            page.offsetDescendantRectToMyCoords(block, place);
            int top = place.top - Math.round(12 * page.getResources().getDisplayMetrics().density);
            if (page.getScrollY() > top) {
                page.scrollTo(0, Math.max(0, top));
            }
        });
    }
}
