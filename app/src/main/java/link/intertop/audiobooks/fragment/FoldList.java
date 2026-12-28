package link.intertop.audiobooks.fragment;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.Fragment;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;
import com.google.android.material.button.MaterialButton;
import link.intertop.audiobooks.Motion;
import link.intertop.audiobooks.R;

/**
 * A list of the book's page that opens downwards from its button, as wide as the button's row; the next tap folds it.
 * One is open at a time.
 */
abstract class FoldList {

    /** Between the row and the card, dp. */
    private static final int GAP = 8;

    final Fragment page;
    final MaterialButton button;
    final LinearLayout list;
    private final ScrollView scroll;
    private final View card;
    private final Runnable render = this::render;
    private boolean open;
    @Nullable
    private FoldList other;
    @Nullable
    private ValueAnimator moving;

    FoldList(@NonNull Fragment page, @NonNull View view, @NonNull MaterialButton button, @NonNull View card,
            @NonNull LinearLayout list, boolean open) {
        this.page = page;
        this.button = button;
        this.card = card;
        this.list = list;
        this.open = open;
        scroll = view.findViewById(R.id.scrollView);
        card.setClipToOutline(true); // the touched row keeps to the round corners
        // the rows stand in the middle of the card, whatever its width becomes
        list.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) {
                later();
            }
        });
        card.setVisibility(open ? View.VISIBLE : View.GONE);
        gap(open ? dp(GAP) : 0);
    }

    /** Puts the rows into the empty {@link #list}. */
    abstract void fill();

    /** {@code first} and {@code second} are never open together. */
    static void oneAtATime(@NonNull FoldList first, @NonNull FoldList second) {
        first.other = second;
        second.other = first;
    }

    final boolean isOpen() {
        return open;
    }

    void stop() {
        list.removeCallbacks(render);
        if (moving != null) {
            moving.end();
        }
    }

    final void later() {
        list.removeCallbacks(render); // a move changes two entries
        list.post(render);
    }

    final void toggle() {
        int shown = card.getVisibility() == View.VISIBLE ? card.getHeight() : 0;
        if (moving != null) {
            moving.cancel(); // turned back half way: from where it stands
        }
        open = !open;
        if (open && other != null && other.open) {
            other.toggle();
        }
        tell();
        render();
        card.setVisibility(View.VISIBLE);
        list.measure(View.MeasureSpec.makeMeasureSpec(width(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int whole = list.getMeasuredHeight();
        ValueAnimator move = ValueAnimator.ofInt(shown, open ? whole : 0);
        move.setDuration(open ? Motion.out(list.getContext()) : Motion.back(list.getContext()));
        moving = move;
        move.setInterpolator(new FastOutSlowInInterpolator());
        move.addUpdateListener(a -> {
            int height = (int) a.getAnimatedValue();
            gap(Math.min(height, dp(GAP)));
            uncover(height - whole);
        });
        move.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(@NonNull Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(@NonNull Animator animation) {
                if (cancelled) {
                    return;
                }
                moving = null;
                if (!open) {
                    card.setVisibility(View.GONE);
                }
                uncover(0);
            }
        });
        uncover(shown - whole);
        move.start();
    }

    /** The card ends {@code below} (0 or less) of the rows' end; they go with it, out from under the button. */
    private void uncover(int below) {
        list.setTranslationY(below);
        ViewGroup.MarginLayoutParams place = (ViewGroup.MarginLayoutParams) list.getLayoutParams();
        if (place.bottomMargin != below) {
            place.bottomMargin = below;
            list.setLayoutParams(place);
        }
        if (open) {
            OneShotPreDrawListener.add(scroll, this::reveal); // laid out, not drawn yet: the page moves in step
        }
    }

    /** The space over the card grows with it: the page under the row never jumps. */
    private void gap(int px) {
        ViewGroup.MarginLayoutParams place = (ViewGroup.MarginLayoutParams) card.getLayoutParams();
        if (place.topMargin != px) {
            place.topMargin = px;
            card.setLayoutParams(place);
        }
    }

    /** The row's, which the card takes when it opens. */
    private int width() {
        return ((View) button.getParent()).getWidth();
    }

    /** Says of the button whether its list is open. */
    void tell() {
        ViewCompat.setStateDescription(button, button.getContext().getString(open ? R.string.ask_ai_opened
                : R.string.ask_ai_folded));
    }

    /** Moves the page up by what of the open list its end hides, and no further than the button itself. */
    private void reveal() {
        if (!open || !page.isAdded()) {
            return;
        }
        int margin = dp(12);
        int top = top(button);
        int hidden = top(card) + card.getHeight() + margin - (scroll.getScrollY() + scroll.getHeight());
        int room = top - margin - scroll.getScrollY();
        if (hidden > 0 && room > 0) {
            scroll.scrollBy(0, Math.min(hidden, room));
        }
    }

    private int top(@NonNull View view) {
        int top = 0;
        for (View v = view; v != scroll && v.getParent() instanceof View; v = (View) v.getParent()) {
            top += v.getTop();
        }
        return top;
    }

    final void render() {
        if (open && page.isAdded()) {
            list.removeAllViews();
            fill();
        }
    }

    /** The rows so far begin at one line, and the widest of them stands in the middle of the card. */
    final void middle() {
        int widest = 0;
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            row.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            widest = Math.max(widest, row.getMeasuredWidth() - row.getPaddingStart() - row.getPaddingEnd());
        }
        int width = list.getWidth() > 0 ? list.getWidth() : width();
        int start = Math.max(dp(20), (width - widest) / 2);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            row.setPaddingRelative(start, row.getPaddingTop(), row.getPaddingEnd(), row.getPaddingBottom());
        }
    }

    @NonNull
    final TextView row(CharSequence text, int color, @DrawableRes int icon, int accent, View.OnClickListener tapped) {
        Context context = list.getContext();
        TextView row = new TextView(context);
        row.setText(text);
        row.setTextColor(color);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, icon == 0 ? 15 : 17);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinHeight(dp(52));
        row.setPadding(dp(20), dp(6), dp(20), dp(6));
        Drawable picture = icon == 0 ? null : ContextCompat.getDrawable(context, icon);
        if (picture != null) {
            picture = picture.mutate();
            picture.setTint(accent);
            picture.setBounds(0, 0, dp(22), dp(22));
            row.setCompoundDrawablesRelative(picture, null, null, null);
            row.setCompoundDrawablePadding(dp(16));
        }
        TypedValue ripple = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        row.setBackgroundResource(ripple.resourceId);
        row.setOnClickListener(tapped);
        list.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    final int dp(int dp) {
        return Math.round(dp * list.getResources().getDisplayMetrics().density);
    }
}
