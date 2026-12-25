package link.intertop.audiobooks.dialogs;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.model.AiQuestions;
import link.intertop.audiobooks.model.AiQuestions.Question;
import link.intertop.audiobooks.util.AskAi;
import com.google.android.material.color.MaterialColors;

/**
 * «Настройки → Общие → Вопросы к AI»: the questions of a book's page ({@link AiQuestions}) in their order, each with the
 * AI it asks. A tap offers what a long press on its button does ({@link AiQuestionDialogFragment#manage}).
 */
public class AiQuestionsDialogFragment extends DialogFragment {

    private static final String TAG = "AiQuestionsDialog";

    private LinearLayout list;
    private final Runnable render = this::render;
    private final SharedPreferences.OnSharedPreferenceChangeListener changes = (prefs, key) -> {
        list.removeCallbacks(render); // a move changes two entries
        list.post(render);
    };

    public static void show(@NonNull FragmentActivity activity) {
        androidx.fragment.app.FragmentManager fm = activity.getSupportFragmentManager();
        if (!fm.isStateSaved() && fm.findFragmentByTag(TAG) == null) {
            new AiQuestionsDialogFragment().show(fm, TAG);
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        PaletteDialogBuilder builder = new PaletteDialogBuilder(requireContext());
        list = new LinearLayout(builder.getContext());
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(8), 0, 0);
        ScrollView scroll = new ScrollView(builder.getContext());
        scroll.addView(list);
        return builder.setTitle(R.string.ai_questions)
                .setView(scroll)
                .setPositiveButton(R.string.close, null)
                .create();
    }

    @Override
    public void onStart() {
        super.onStart();
        AiQuestions.follow(changes);
        render();
    }

    @Override
    public void onStop() {
        AiQuestions.unfollow(changes);
        list.removeCallbacks(render);
        super.onStop();
    }

    private void render() {
        if (!isAdded()) {
            return;
        }
        list.removeAllViews();
        for (Question question : AiQuestions.all(requireContext())) {
            AskAi.App app = AskAi.App.of(question.app);
            addRow(question.name, app == null ? getString(R.string.ai_question_app_any) : app.label,
                    () -> AiQuestionDialogFragment.manage(requireActivity(), question));
        }
        addRow("+ " + getString(R.string.ai_question_add), null,
                () -> AiQuestionDialogFragment.add(requireActivity()));
    }

    private void addRow(String name, @Nullable String note, Runnable tapped) {
        Context context = list.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(24), dp(10), dp(24), dp(10));
        row.setMinimumHeight(dp(48));
        TypedValue ripple = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        row.setBackgroundResource(ripple.resourceId);
        TextView title = new TextView(context);
        title.setText(name);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTextColor(note == null ? PaletteBinder.accent(context)
                : MaterialColors.getColor(context, R.attr.colorPrimaryText, 0xFFECEDE8));
        row.addView(title);
        if (note != null) {
            TextView under = new TextView(context);
            under.setText(note);
            under.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            under.setTextColor(MaterialColors.getColor(context, R.attr.subTextColor, 0xFFA0A0A0));
            row.addView(under);
        }
        row.setOnClickListener(v -> tapped.run());
        list.addView(row);
    }

    private int dp(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
