package link.intertop.audiobooks.fragment;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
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
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;
import androidx.preference.PreferenceManager;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.dialogs.AiChooser;
import link.intertop.audiobooks.dialogs.AiQuestionDialogFragment;
import link.intertop.audiobooks.model.AiQuestions;
import link.intertop.audiobooks.model.AiQuestions.Question;
import link.intertop.audiobooks.util.AskAi;

/**
 * «Спросить AI» of a book's page: the questions open downwards from its row ({@link AiQuestions}), one to add and
 * which AI answers; the next tap folds it. A tap on a question asks at once, a long press changes it
 * ({@link AiQuestionDialogFragment#manage}). The AI is picked once, by the first question or by «Сменить», and named
 * beside a question that has one of its own.
 */
final class AskAiList {

    private static final int OPEN_MS = 200;
    /** Between the row and the card, dp. */
    private static final int GAP = 8;

    private final DescriptionBookFragment page;
    private final ScrollView scroll;
    private final View card;
    private final MaterialButton button;
    private final ColorStateList outline;
    private final LinearLayout list;
    private final Runnable render = this::render;
    private final SharedPreferences.OnSharedPreferenceChangeListener changes = (prefs, key) -> later();
    private boolean open;
    @Nullable
    private ValueAnimator moving;

    AskAiList(@NonNull DescriptionBookFragment page, @NonNull View view, boolean open) {
        this.page = page;
        scroll = view.findViewById(R.id.scrollView);
        card = view.findViewById(R.id.askAiCard);
        button = view.findViewById(R.id.askAi);
        outline = button.getStrokeColor();
        list = view.findViewById(R.id.askAiList);
        card.setClipToOutline(true); // the touched row keeps to the round corners
        button.setOnClickListener(v -> toggle());
        // the rows stand in the middle of the card, whatever its width becomes
        list.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) {
                later();
            }
        });
        this.open = open;
        card.setVisibility(open ? View.VISIBLE : View.GONE);
        gap(open ? dp(GAP) : 0);
        tell();
    }

    boolean isOpen() {
        return open;
    }

    void start() {
        AiQuestions.follow(changes);
        render();
    }

    void stop() {
        AiQuestions.unfollow(changes);
        list.removeCallbacks(render);
        if (moving != null) {
            moving.end();
        }
    }

    private void later() {
        list.removeCallbacks(render); // a move changes two entries
        list.post(render);
    }

    private void toggle() {
        int shown = card.getVisibility() == View.VISIBLE ? card.getHeight() : 0;
        if (moving != null) {
            moving.cancel(); // turned back half way: from where it stands
        }
        open = !open;
        tell();
        render();
        card.setVisibility(View.VISIBLE);
        list.measure(View.MeasureSpec.makeMeasureSpec(width(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int whole = list.getMeasuredHeight();
        ValueAnimator move = ValueAnimator.ofInt(shown, open ? whole : 0).setDuration(OPEN_MS);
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

    /** The rows keep their height and the card ends {@code below} (0 or less) of their end: it opens like a blind. */
    private void uncover(int below) {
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

    /** Which of the row's buttons the open list belongs to: its outline is in the accent colour. */
    private void tell() {
        button.setStrokeColor(open ? ColorStateList.valueOf(PaletteBinder.accent(button.getContext())) : outline);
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

    private void render() {
        if (!open || !page.isAdded()) {
            return;
        }
        list.removeAllViews();
        Context context = list.getContext();
        int primary = MaterialColors.getColor(context, R.attr.colorPrimaryText, 0xFFECEDE8);
        int muted = MaterialColors.getColor(context, R.attr.subTextColor, 0xFFA0A0A0);
        int accent = PaletteBinder.accent(context);

        for (Question question : AiQuestions.all(context)) {
            AskAi.App own = AskAi.App.of(question.app);
            SpannableStringBuilder name = new SpannableStringBuilder(question.name);
            if (own != null) {
                int from = name.length();
                name.append(" · ").append(own.label);
                name.setSpan(new ForegroundColorSpan(muted), from, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            row(name, primary, R.drawable.ic_ask_ai, accent, v -> page.ask(question)).setOnLongClickListener(v -> {
                AiQuestionDialogFragment.manage(page.requireActivity(), question);
                return true;
            });
        }
        row(context.getString(R.string.ai_question_add), accent, R.drawable.ic_plus_circle_outline, accent,
                v -> AiQuestionDialogFragment.add(page.requireActivity()));
        middle();

        View line = new View(context);
        line.setBackgroundColor(0x26FFFFFF);
        LinearLayout.LayoutParams thin = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, dp(1)));
        thin.setMargins(dp(20), dp(6), dp(20), 0);
        list.addView(line, thin);

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        AskAi.App chosen = AskAi.remembered(prefs);
        SpannableStringBuilder answers = new SpannableStringBuilder(chosen == null
                ? context.getString(R.string.ask_ai_nobody) : context.getString(R.string.ask_ai_answers, chosen.label));
        answers.append(" · ");
        int from = answers.length();
        answers.append(context.getString(chosen == null ? R.string.ask_ai_pick : R.string.ask_ai_change));
        answers.setSpan(new ForegroundColorSpan(accent), from, answers.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        row(answers, muted, 0, accent, v -> AiChooser.show(page.requireActivity(), prefs, app -> render()))
                .setGravity(Gravity.CENTER);
    }

    /** The rows so far begin at one line, and the widest of them stands in the middle of the card. */
    private void middle() {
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
    private TextView row(CharSequence text, int color, @DrawableRes int icon, int accent, View.OnClickListener tapped) {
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

    private int dp(int dp) {
        return Math.round(dp * list.getResources().getDisplayMetrics().density);
    }
}
