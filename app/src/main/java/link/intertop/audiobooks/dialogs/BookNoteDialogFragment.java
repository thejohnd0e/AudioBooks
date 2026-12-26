package link.intertop.audiobooks.dialogs;

import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.model.BookNotes;
import link.intertop.audiobooks.util.Tv;

/** Writes the listener's note on a book ({@link BookNotes}). What is typed outlives a turn of the screen. */
public class BookNoteDialogFragment extends DialogFragment {

    private static final String TAG = "BookNoteDialog";
    private static final String ARG_URL = "url";

    public static void open(@NonNull FragmentManager fm, @Nullable String bookUrl) {
        if (bookUrl == null || bookUrl.isEmpty() || fm.isStateSaved() || fm.findFragmentByTag(TAG) != null) {
            return;
        }
        BookNoteDialogFragment dialog = new BookNoteDialogFragment();
        Bundle args = new Bundle();
        args.putString(ARG_URL, bookUrl);
        dialog.setArguments(args);
        dialog.show(fm, TAG);
    }

    /** «Добавить заметку…» or, for a book with one, «Изменить заметку…». */
    @StringRes
    public static int title(@Nullable String bookUrl) {
        return BookNotes.of(bookUrl) == null ? R.string.book_note_add : R.string.book_note_edit;
    }

    /** The note's row of the books' long-press sheet (bootom_sheet_books_menu). */
    public static void bindRow(@NonNull View sheet, @Nullable String bookUrl, @NonNull Dialog dialog) {
        TextView row = sheet.findViewById(R.id.bookNoteRow);
        FragmentActivity activity = activityOf(sheet.getContext());
        if (activity == null || bookUrl == null || bookUrl.isEmpty()) {
            row.setVisibility(View.GONE);
            return;
        }
        row.setText(title(bookUrl));
        row.setVisibility(View.VISIBLE);
        row.setOnClickListener(v -> {
            dialog.dismiss();
            open(activity.getSupportFragmentManager(), bookUrl);
        });
    }

    @Nullable
    private static FragmentActivity activityOf(@Nullable Context context) {
        while (context instanceof ContextWrapper && !(context instanceof FragmentActivity)) {
            context = ((ContextWrapper) context).getBaseContext();
        }
        return context instanceof FragmentActivity ? (FragmentActivity) context : null;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Context context = requireContext();
        String url = requireArguments().getString(ARG_URL, "");
        String note = BookNotes.of(url);
        EditText field = new EditText(context);
        field.setId(R.id.book_note_field); // by it a turn of the screen brings back what was typed
        field.setTag(R.id.dialog_first_focus, Boolean.TRUE); // a remote starts on it, not on «Сохранить»
        field.setHint(R.string.book_note_hint);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(BookNotes.MAX_LENGTH)});
        field.setMinLines(2);
        field.setMaxLines(8);
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setText(note);
        field.setSelection(field.getText().length());
        int pad = Math.round(20 * context.getResources().getDisplayMetrics().density);
        FrameLayout frame = new FrameLayout(context);
        frame.setPadding(pad, pad / 2, pad, 0);
        frame.addView(field);
        PaletteDialogBuilder builder = new PaletteDialogBuilder(context);
        builder.setTitle(R.string.book_note)
                .setView(frame)
                .setPositiveButton(R.string.bookmark_save, (d, which) -> BookNotes.set(url, field.getText().toString()))
                .setNegativeButton(R.string.cancel, null);
        if (note != null) {
            builder.setNeutralButton(R.string.delete, (d, which) -> BookNotes.set(url, null));
        }
        AlertDialog dialog = builder.create();
        dialog.setCanceledOnTouchOutside(false); // a slip of the finger would lose the text
        if (dialog.getWindow() != null && !Tv.is(context)) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            field.requestFocus();
        }
        return dialog;
    }
}
