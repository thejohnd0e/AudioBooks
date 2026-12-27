package link.intertop.audiobooks.dialogs;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.model.AiQuestions;
import link.intertop.audiobooks.model.AiQuestions.Question;
import link.intertop.audiobooks.util.AskAi;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes one question to an AI ({@link AiQuestions}): the name of its button, its text, into which the book's details go
 * by a tap, and its AI app. A fragment, so a text being written survives the screen turned. Also the ways here:
 * «Свой вопрос» with the ready examples ({@link #add}) and a long press on a question ({@link #manage}).
 */
public class AiQuestionDialogFragment extends DialogFragment {

    private static final String TAG = "AiQuestionDialog";
    private static final String ARG_ID = "id", ARG_NAME = "name", ARG_TEXT = "text", ARG_APP = "app";

    /** The id of the AI app chosen; blank: the one picked for them all. */
    private String app = "";
    private EditText name;
    private EditText text;
    private View noTitle;
    private TextView appName;
    private TextView appNote;

    // ---------------------------------------------------------------- the ways here

    /** «Свой вопрос»: an empty one or one of the examples. */
    public static void add(@NonNull FragmentActivity activity) {
        if (!AiQuestions.canAdd(activity)) {
            Toast.makeText(activity, activity.getString(R.string.ai_question_full, AiQuestions.MAX_OWN),
                    Toast.LENGTH_LONG).show();
            return;
        }
        int[][] examples = {{R.string.ai_question_blank, 0},
                {R.string.ai_question_order_name, R.string.ai_question_order_text},
                {R.string.ai_question_people_name, R.string.ai_question_people_text},
                {R.string.ai_question_author_name, R.string.ai_question_author_text}};
        CharSequence[] names = new CharSequence[examples.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = activity.getString(examples[i][0]);
        }
        new PaletteDialogBuilder(activity)
                .setTitle(R.string.ai_question_add)
                .setItems(names, (d, which) -> {
                    int words = examples[which][1];
                    edit(activity, null, words == 0 ? "" : names[which].toString(),
                            words == 0 ? "" : activity.getString(words), "");
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** A long press on a question: change it, move it, delete it or, the app's own, set it back. */
    public static void manage(@NonNull FragmentActivity activity, @NonNull Question question) {
        List<Question> all = AiQuestions.all(activity);
        int at = -1;
        for (int i = 0; i < all.size(); i++) {
            at = all.get(i).id.equals(question.id) ? i : at;
        }
        if (at < 0) {
            return; // deleted meanwhile on another device
        }
        Question now = all.get(at);
        List<CharSequence> names = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        names.add(activity.getString(R.string.ai_question_edit));
        actions.add(() -> edit(activity, now.id, now.name, now.text, now.app));
        if (at > 0) {
            names.add(activity.getString(R.string.ai_question_up));
            actions.add(() -> AiQuestions.move(activity, now.id, -1));
        }
        if (at < all.size() - 1) {
            names.add(activity.getString(R.string.ai_question_down));
            actions.add(() -> AiQuestions.move(activity, now.id, 1));
        }
        if (!now.builtIn) {
            names.add(activity.getString(R.string.delete));
            actions.add(() -> confirmDelete(activity, now));
        } else if (now.changed) {
            names.add(activity.getString(R.string.ai_question_reset));
            actions.add(() -> AiQuestions.reset(activity, now.id));
        }
        new PaletteDialogBuilder(activity)
                .setTitle(now.name)
                .setItems(names.toArray(new CharSequence[0]), (d, which) -> actions.get(which).run())
                .show();
    }

    private static void confirmDelete(FragmentActivity activity, Question question) {
        new PaletteDialogBuilder(activity)
                .setTitle(activity.getString(R.string.ai_question_delete_title, question.name))
                .setPositiveButton(R.string.delete, (d, w) -> AiQuestions.delete(question.id))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static void edit(FragmentActivity activity, @Nullable String id, String name, String text, String app) {
        androidx.fragment.app.FragmentManager fm = activity.getSupportFragmentManager();
        if (fm.isStateSaved() || fm.findFragmentByTag(TAG) != null) {
            return;
        }
        Bundle args = new Bundle();
        args.putString(ARG_ID, id);
        args.putString(ARG_NAME, name);
        args.putString(ARG_TEXT, text);
        args.putString(ARG_APP, app);
        AiQuestionDialogFragment dialog = new AiQuestionDialogFragment();
        dialog.setArguments(args);
        dialog.show(fm, TAG);
    }

    // ---------------------------------------------------------------- the window

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Bundle args = requireArguments();
        String id = args.getString(ARG_ID);
        app = (savedInstanceState != null ? savedInstanceState : args).getString(ARG_APP, "");

        PaletteDialogBuilder builder = new PaletteDialogBuilder(requireContext());
        Context context = builder.getContext();
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_ai_question, null, false);
        name = view.findViewById(R.id.aiQuestionName);
        text = view.findViewById(R.id.aiQuestionText);
        noTitle = view.findViewById(R.id.aiQuestionNoTitle);
        appName = view.findViewById(R.id.aiQuestionAppName);
        appNote = view.findViewById(R.id.aiQuestionAppNote);
        name.setFilters(new InputFilter[] {new InputFilter.LengthFilter(AiQuestions.MAX_NAME)});
        text.setFilters(new InputFilter[] {new InputFilter.LengthFilter(AiQuestions.MAX_TEXT)});
        name.setText(args.getString(ARG_NAME)); // turned, the fields then get back what was typed by themselves
        text.setText(args.getString(ARG_TEXT));
        name.setSelection(name.length());
        text.setSelection(text.length());

        ChipGroup details = view.findViewById(R.id.aiQuestionDetails);
        addDetail(details, R.string.ai_question_title, AiQuestions.TITLE);
        addDetail(details, R.string.ai_question_author, AiQuestions.AUTHOR);
        addDetail(details, R.string.ai_question_reader, AiQuestions.READER);
        addDetail(details, R.string.ai_question_series, AiQuestions.SERIES);
        view.findViewById(R.id.aiQuestionApp).setOnClickListener(v -> pickApp());
        showApp();

        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                check();
            }
        };
        name.addTextChangedListener(watcher);
        text.addTextChangedListener(watcher);

        AlertDialog dialog = builder
                .setTitle(id == null ? R.string.ai_question_add : R.string.ai_question_edit)
                .setView(view)
                .setPositiveButton(R.string.bookmark_save, (d, w) -> save(id))
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setCanceledOnTouchOutside(false); // a text just written is not lost by a stray tap
        return dialog;
    }

    @Override
    public void onStart() {
        super.onStart();
        check(); // the buttons exist once the dialog is shown
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(ARG_APP, app);
    }

    private void save(@Nullable String id) {
        Context context = requireContext();
        AiQuestions.save(context, id, name.getText().toString(), text.getText().toString(), app);
        if (id == null) {
            Toast.makeText(context, R.string.ai_question_added, Toast.LENGTH_LONG).show();
        }
    }

    private void check() {
        String written = text.getText().toString();
        noTitle.setVisibility(written.trim().isEmpty() || AiQuestions.namesBook(written) ? View.GONE : View.VISIBLE);
        Button ok = getDialog() instanceof AlertDialog
                ? ((AlertDialog) getDialog()).getButton(AlertDialog.BUTTON_POSITIVE) : null;
        if (ok != null) {
            ok.setEnabled(!AiQuestions.cleanName(name.getText().toString()).isEmpty() && !written.trim().isEmpty());
            ok.setAlpha(ok.isEnabled() ? 1f : 0.4f); // the palette's one colour does not show it
        }
    }

    private void addDetail(ChipGroup group, int label, String detail) {
        Chip chip = new Chip(group.getContext());
        chip.setText(label);
        chip.setOnClickListener(v -> {
            Editable written = text.getText();
            int a = Math.max(0, text.getSelectionStart()), b = Math.max(0, text.getSelectionEnd());
            int from = Math.min(a, b), to = Math.max(a, b);
            if (written.length() - (to - from) + detail.length() <= AiQuestions.MAX_TEXT) { // whole or not at all
                written.replace(from, to, detail);
                text.requestFocus();
            }
        });
        group.addView(chip);
    }

    private void pickApp() {
        AskAi.App[] apps = AskAi.App.values();
        CharSequence[] names = new CharSequence[apps.length + 1];
        names[0] = getString(R.string.ai_question_app_any);
        int chosen = 0;
        for (int i = 0; i < apps.length; i++) {
            names[i + 1] = apps[i].label + " · " + getString(apps[i].withoutVpn ? R.string.ai_choose_without_vpn
                    : R.string.ai_choose_vpn);
            chosen = apps[i].id.equals(app) ? i + 1 : chosen;
        }
        new PaletteDialogBuilder(requireContext())
                .setTitle(R.string.ai_question_app)
                .setSingleChoiceItems(names, chosen, (d, which) -> {
                    app = which == 0 ? "" : apps[which - 1].id;
                    showApp();
                    d.dismiss();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showApp() {
        AskAi.App chosen = AskAi.App.of(app);
        appName.setText(chosen == null ? getString(R.string.ai_question_app_any) : chosen.label);
        appNote.setText(chosen == null ? "" : getString(R.string.ai_question_app_pinned, chosen.label));
        appNote.setVisibility(chosen == null ? View.GONE : View.VISIBLE);
    }
}
