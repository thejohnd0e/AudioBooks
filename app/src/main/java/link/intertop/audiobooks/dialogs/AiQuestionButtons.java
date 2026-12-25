package link.intertop.audiobooks.dialogs;

import android.content.Context;
import android.content.res.Configuration;
import android.view.LayoutInflater;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.model.AiQuestions;
import link.intertop.audiobooks.model.AiQuestions.Question;
import com.google.android.material.button.MaterialButton;
import java.util.List;
import java.util.function.Consumer;

/**
 * The AI buttons of a book's page: one for each question ({@link AiQuestions}) and «Свой вопрос» after them; one in a
 * row on a phone held upright, two on its side and on a tablet. A tap asks, a long press changes the question.
 */
public final class AiQuestionButtons {

    private AiQuestionButtons() {
    }

    /** Fills {@code column} anew. */
    public static void show(@NonNull LinearLayout column, @NonNull FragmentActivity activity,
            @NonNull Consumer<Question> ask) {
        column.removeAllViews();
        Context context = column.getContext();
        Configuration screen = context.getResources().getConfiguration();
        int inRow = screen.screenWidthDp >= 600 || screen.orientation == Configuration.ORIENTATION_LANDSCAPE ? 2 : 1;
        LayoutInflater inflater = LayoutInflater.from(context);
        List<Question> questions = AiQuestions.all(context);
        LinearLayout row = null;
        for (int i = 0; i <= questions.size(); i++) {
            if (i % inRow == 0) {
                row = new LinearLayout(context);
                LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                place.topMargin = i == 0 ? 0 : dp(context, inRow == 1 ? 8 : 4);
                column.addView(row, place);
            }
            MaterialButton button = (MaterialButton) inflater.inflate(R.layout.item_ask_ai_button, row, false);
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, button.getLayoutParams().height, 1f);
            cell.setMarginStart(i % inRow == 0 ? 0 : dp(context, 8));
            if (i < questions.size()) {
                Question question = questions.get(i);
                button.setText(question.name);
                button.setOnClickListener(v -> ask.accept(question));
                button.setOnLongClickListener(v -> {
                    AiQuestionDialogFragment.manage(activity, question);
                    return true;
                });
            } else {
                button.setText(R.string.ai_question_add);
                button.setIconResource(R.drawable.ic_plus_circle_outline);
                button.setStrokeWidth(0); // no question itself
                button.setOnClickListener(v -> AiQuestionDialogFragment.add(activity));
            }
            row.addView(button, cell);
        }
        PaletteBinder.bindView(column, activity);
    }

    private static int dp(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}
