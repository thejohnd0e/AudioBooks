package link.intertop.audiobooks.dialogs;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.util.DownloadStorageHelper;
import link.intertop.audiobooks.util.FolderTemplate;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

/**
 * «Свой шаблон папок»: writes the user's own {@link FolderTemplate}, a book's details going in by a tap, and shows at
 * once the folder it makes. Saved, it is also the chosen layout (the settings screen follows the two settings); closed
 * otherwise, the choice stays as it was. A fragment, so what is being written survives the screen turned.
 */
public class FolderTemplateDialogFragment extends DialogFragment {

    private static final String TAG = "FolderTemplateDialog";

    private EditText text;
    private TextView warning;
    private TextView example;
    private TextView exampleLess;

    public static void show(@NonNull FragmentManager fm) {
        if (!fm.isStateSaved() && fm.findFragmentByTag(TAG) == null) {
            new FolderTemplateDialogFragment().show(fm, TAG);
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        PaletteDialogBuilder builder = new PaletteDialogBuilder(requireContext());
        View view = LayoutInflater.from(builder.getContext()).inflate(R.layout.dialog_folder_template, null, false);
        text = view.findViewById(R.id.folderTemplate);
        warning = view.findViewById(R.id.folderTemplateWarning);
        example = view.findViewById(R.id.folderTemplateExample);
        exampleLess = view.findViewById(R.id.folderTemplateExampleLess);
        text.setFilters(new InputFilter[] {new InputFilter.LengthFilter(FolderTemplate.MAX_LENGTH)});
        text.setText(prefs().getString(DownloadStorageHelper.PREF_FOLDER_TEMPLATE, FolderTemplate.AUTHOR_READER_TITLE));
        text.setSelection(text.length());

        ChipGroup details = view.findViewById(R.id.folderTemplateDetails);
        addDetail(details, R.string.ai_question_author, FolderTemplate.AUTHOR);
        addDetail(details, R.string.ai_question_reader, FolderTemplate.READER);
        addDetail(details, R.string.ai_question_title, FolderTemplate.TITLE);
        addDetail(details, R.string.ai_question_series, FolderTemplate.SERIES);
        addDetail(details, R.string.folder_template_slash, "/");
        text.addTextChangedListener(new TextWatcher() {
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
        });

        AlertDialog dialog = builder
                .setTitle(R.string.folder_template)
                .setView(view)
                .setPositiveButton(R.string.bookmark_save, (d, w) -> save())
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setCanceledOnTouchOutside(false); // what was just written is not lost by a stray tap
        return dialog;
    }

    @Override
    public void onStart() {
        super.onStart();
        check(); // the buttons exist once the dialog is shown
    }

    private SharedPreferences prefs() {
        return PreferenceManager.getDefaultSharedPreferences(requireContext());
    }

    private void save() {
        String template = FolderTemplate.clean(text.getText().toString());
        if (FolderTemplate.fault(template) != null) {
            return;
        }
        prefs().edit().putString(DownloadStorageHelper.PREF_FOLDER_TEMPLATE, template)
                .putString(DownloadStorageHelper.PREF_FOLDER_LAYOUT, DownloadStorageHelper.LAYOUT_CUSTOM).apply();
    }

    private void check() {
        Context context = requireContext();
        String template = text.getText().toString();
        FolderTemplate.Fault fault = FolderTemplate.fault(template);
        String problem = fault == FolderTemplate.Fault.NO_TITLE ? getString(R.string.folder_template_no_title)
                : fault == FolderTemplate.Fault.TOO_DEEP
                        ? getString(R.string.folder_template_too_deep, FolderTemplate.MAX_LEVELS)
                : !FolderTemplate.has(template, FolderTemplate.READER) ? getString(R.string.folder_template_no_reader)
                : null;
        warning.setText(problem);
        warning.setVisibility(problem == null ? View.GONE : View.VISIBLE);

        String title = context.getString(R.string.folder_template_book_title);
        String author = context.getString(R.string.folder_template_book_author);
        String full = FolderTemplate.folder(template, title, author,
                context.getString(R.string.folder_template_book_reader),
                context.getString(R.string.folder_template_book_series));
        String less = FolderTemplate.folder(template, title, author, null, null);
        example.setText(getString(R.string.folder_template_example, full));
        example.setVisibility(fault == null ? View.VISIBLE : View.GONE);
        exampleLess.setText(getString(R.string.folder_template_example_less, less));
        exampleLess.setVisibility(fault == null && !less.equals(full) ? View.VISIBLE : View.GONE);

        Button ok = getDialog() instanceof AlertDialog
                ? ((AlertDialog) getDialog()).getButton(AlertDialog.BUTTON_POSITIVE) : null;
        if (ok != null) {
            ok.setEnabled(fault == null);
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
            if (written.length() - (to - from) + detail.length() <= FolderTemplate.MAX_LENGTH) { // whole or not at all
                written.replace(from, to, detail);
                text.requestFocus();
            }
        });
        group.addView(chip);
    }
}
