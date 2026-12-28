package link.intertop.audiobooks.fragment;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.preference.PreferenceManager;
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
final class AskAiList extends FoldList {

    private final DescriptionBookFragment page;
    private final ColorStateList outline;
    private final SharedPreferences.OnSharedPreferenceChangeListener changes = (prefs, key) -> later();

    AskAiList(@NonNull DescriptionBookFragment page, @NonNull View view, boolean open) {
        super(page, view, view.findViewById(R.id.askAi), view.findViewById(R.id.askAiCard),
                view.findViewById(R.id.askAiList), open);
        this.page = page;
        outline = button.getStrokeColor();
        button.setOnClickListener(v -> toggle());
        tell();
    }

    void start() {
        AiQuestions.follow(changes);
        render();
    }

    @Override
    void stop() {
        AiQuestions.unfollow(changes);
        super.stop();
    }

    /** Which of the row's buttons the open list belongs to: its outline is in the accent colour. */
    @Override
    void tell() {
        super.tell();
        button.setStrokeColor(isOpen() ? ColorStateList.valueOf(PaletteBinder.accent(button.getContext())) : outline);
    }

    @Override
    void fill() {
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
}
