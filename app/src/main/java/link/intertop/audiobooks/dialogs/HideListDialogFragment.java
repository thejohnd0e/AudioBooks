package link.intertop.audiobooks.dialogs;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.policy.Era;
import link.intertop.audiobooks.policy.HiddenBooks;
import link.intertop.audiobooks.policy.HideRules;
import link.intertop.audiobooks.search.Topic;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * One list of «Настройки → Не показывать» ({@link HiddenBooks}): its entries, each gone by a tap, and a field for a new
 * one. A book is only taken off here: it is added by a long press on it, where its author and title are known.
 */
public class HideListDialogFragment extends DialogFragment {

    private static final String TAG = "HideListDialog";
    private static final String ARG_KEY = "key";
    /** A summary names this many entries and counts the rest. */
    private static final int MAX_NAMED = 6;

    private LinearLayout list;
    @Nullable
    private EditText field;

    public static void open(@NonNull FragmentManager fm, @NonNull String key) {
        if (!fm.isStateSaved() && fm.findFragmentByTag(TAG) == null) {
            HideListDialogFragment dialog = new HideListDialogFragment();
            Bundle args = new Bundle();
            args.putString(ARG_KEY, key);
            dialog.setArguments(args);
            dialog.show(fm, TAG);
        }
    }

    @NonNull
    private String key() {
        return requireArguments().getString(ARG_KEY, HiddenBooks.WORDS);
    }

    @StringRes
    public static int title(@NonNull String key) {
        switch (key) {
            case HiddenBooks.TOPICS:
                return R.string.hide_topics;
            case HiddenBooks.AUTHORS:
                return R.string.hide_authors;
            case HiddenBooks.ERAS:
                return R.string.hide_eras;
            case HiddenBooks.READERS:
                return R.string.hide_readers;
            case HiddenBooks.SERIES:
                return R.string.hide_series;
            case HiddenBooks.BOOKS:
                return R.string.hide_books;
            case HiddenBooks.KEPT_AUTHORS:
                return R.string.show_authors;
            case HiddenBooks.KEPT_BOOKS:
                return R.string.show_books;
            default:
                return R.string.hide_words;
        }
    }

    /** What to write in the field; 0 for the lists of books, which have none. */
    @StringRes
    private static int hint(@NonNull String key) {
        switch (key) {
            case HiddenBooks.AUTHORS:
            case HiddenBooks.READERS:
            case HiddenBooks.KEPT_AUTHORS:
                return R.string.hide_authors_hint;
            case HiddenBooks.SERIES:
                return R.string.hide_series_hint;
            case HiddenBooks.WORDS:
                return R.string.hide_words_hint;
            default:
                return 0;
        }
    }

    @StringRes
    private static int note(@NonNull String key) {
        switch (key) {
            case HiddenBooks.WORDS:
                return R.string.hide_words_note;
            case HiddenBooks.AUTHORS:
                return R.string.hide_authors_note;
            case HiddenBooks.ERAS:
                return R.string.hide_eras_note;
            case HiddenBooks.READERS:
                return R.string.hide_readers_note;
            case HiddenBooks.BOOKS:
                return R.string.hide_books_note;
            case HiddenBooks.KEPT_AUTHORS:
                return R.string.show_authors_note;
            case HiddenBooks.KEPT_BOOKS:
                return R.string.show_books_note;
            default:
                return 0;
        }
    }

    /** An entry as the listener reads it. */
    @NonNull
    public static String label(@NonNull Context context, @NonNull String key, @NonNull String entry) {
        if (key.equals(HiddenBooks.ERAS)) {
            return entry.equals(HideRules.UNKNOWN) ? context.getString(R.string.hide_unknown)
                    : EraDialog.label(context, Era.of(entry));
        }
        return key.equals(HiddenBooks.BOOKS) || key.equals(HiddenBooks.KEPT_BOOKS) ? HideRules.bookTitle(entry) : entry;
    }

    /** What is on the list, the latest first; "" for an empty one. */
    @NonNull
    public static String summary(@NonNull Context context, @NonNull String key) {
        List<String> names = new ArrayList<>();
        if (key.equals(HiddenBooks.TOPICS)) {
            for (Topic topic : HiddenBooks.topics(context)) {
                names.add(context.getString(topic.title));
            }
        } else {
            for (String entry : HiddenBooks.entries(context, key)) {
                names.add(0, label(context, key, entry));
            }
        }
        int rest = names.size() - MAX_NAMED;
        String text = TextUtils.join(", ", rest > 0 ? names.subList(0, MAX_NAMED) : names);
        return rest > 0 ? context.getString(R.string.hide_and_more, text, rest) : text;
    }

    /** The genres are a fixed list with checkmarks; each is kept at once, so the turned screen loses none. */
    private Dialog topicsDialog() {
        Topic[] all = Topic.values();
        Set<Topic> hidden = HiddenBooks.topics(requireContext());
        CharSequence[] names = new CharSequence[all.length];
        boolean[] checked = new boolean[all.length];
        for (int i = 0; i < all.length; i++) {
            names[i] = getString(all[i] == Topic.SF_FANTASY ? R.string.hide_topics_mixed : all[i].title);
            checked[i] = hidden.contains(all[i]);
        }
        return new PaletteDialogBuilder(requireContext())
                .setTitle(R.string.hide_topics)
                .setMultiChoiceItems(names, checked, (d, which, on) -> {
                    if (on) {
                        hidden.add(all[which]);
                    } else {
                        hidden.remove(all[which]);
                    }
                    HiddenBooks.setTopics(requireContext(), hidden);
                })
                .setPositiveButton(R.string.search_scope_done, null)
                .create();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        if (key().equals(HiddenBooks.TOPICS)) {
            return topicsDialog();
        }
        PaletteDialogBuilder builder = new PaletteDialogBuilder(requireContext());
        Context context = builder.getContext();
        LinearLayout all = new LinearLayout(context);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setPadding(0, dp(8), 0, 0);
        if (note(key()) != 0) {
            TextView note = text(context, getString(note(key())), 13, R.attr.subTextColor);
            note.setPadding(dp(24), 0, dp(24), dp(8));
            all.addView(note);
        }
        if (hint(key()) != 0) {
            all.addView(entryRow(context));
        } else if (key().equals(HiddenBooks.ERAS)) {
            MaterialButton add = new MaterialButton(context, null, androidx.appcompat.R.attr.borderlessButtonStyle);
            add.setText(R.string.hide_eras_add);
            add.setAllCaps(false);
            add.setTextColor(PaletteBinder.accent(context));
            add.setOnClickListener(v -> EraDialog.show(requireContext(), Era.ANY, true, era -> {
                HiddenBooks.add(requireContext(), key(), era.key());
                render();
            }));
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            at.setMarginStart(dp(8));
            all.addView(add, at);
        }
        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        all.addView(list);
        if (key().equals(HiddenBooks.ERAS)) {
            all.addView(unknownRow(context));
        }
        ScrollView scroll = new ScrollView(context);
        scroll.addView(all);
        render();
        return builder.setTitle(title(key()))
                .setView(scroll)
                .setPositiveButton(R.string.search_scope_done, (d, w) -> addWritten()) // what was written is meant
                .create();
    }

    /** Whether the authors nobody has heard of go with the rules. */
    private View unknownRow(@NonNull Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(16), dp(8), dp(24), 0);
        CheckBox box = new CheckBox(context);
        box.setText(R.string.hide_eras_unknown);
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        box.setTextColor(MaterialColors.getColor(context, R.attr.colorPrimaryText, 0xFFECEDE8));
        box.setMinHeight(dp(48));
        box.setSaveEnabled(false); // the list keeps it
        box.setChecked(HiddenBooks.entries(requireContext(), key()).contains(HideRules.UNKNOWN));
        box.setOnCheckedChangeListener((v, on) -> {
            if (on) {
                HiddenBooks.add(requireContext(), key(), HideRules.UNKNOWN);
            } else {
                HiddenBooks.remove(requireContext(), key(), HideRules.UNKNOWN);
            }
        });
        row.addView(box);
        TextView note = text(context, getString(R.string.hide_eras_unknown_note), 13, R.attr.subTextColor);
        note.setPadding(dp(8), 0, 0, dp(8));
        row.addView(note);
        return row;
    }

    private View entryRow(@NonNull Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), 0, dp(12), 0);
        field = new EditText(context);
        field.setId(R.id.hide); // keeps what is being written when the screen turns
        field.setHint(hint(key()));
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | (key().equals(HiddenBooks.WORDS) ? 0
                : key().equals(HiddenBooks.SERIES) ? InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                : InputType.TYPE_TEXT_FLAG_CAP_WORDS));
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        field.setTextColor(MaterialColors.getColor(context, R.attr.colorPrimaryText, 0xFFECEDE8));
        field.setHintTextColor(MaterialColors.getColor(context, R.attr.subTextColor, 0xFFA0A0A0));
        field.setOnEditorActionListener((v, action, event) -> {
            addWritten();
            return true; // the keyboard stays for the next one
        });
        row.addView(field, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        MaterialButton add = new MaterialButton(context, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        add.setText(R.string.hide_add);
        add.setAllCaps(false);
        add.setTextColor(PaletteBinder.accent(context));
        add.setOnClickListener(v -> addWritten());
        row.addView(add);
        return row;
    }

    private void addWritten() {
        String written = field == null ? "" : field.getText().toString().trim();
        if (!written.isEmpty()) {
            HiddenBooks.add(requireContext(), key(), written);
            field.setText("");
            render();
        }
    }

    private void render() {
        list.removeAllViews();
        Context context = list.getContext();
        List<String> entries = HiddenBooks.entries(requireContext(), key());
        entries.remove(HideRules.UNKNOWN); // a checkmark of its own
        if (entries.isEmpty()) {
            TextView empty = text(context, getString(R.string.hide_empty), 15, R.attr.subTextColor);
            empty.setPadding(dp(24), dp(12), dp(24), dp(12));
            list.addView(empty);
        }
        for (int i = entries.size() - 1; i >= 0; i--) { // the latest first, next to the field
            String entry = entries.get(i);
            String label = label(context, key(), entry);
            TextView row = text(context, label, 16, R.attr.colorPrimaryText);
            row.setPadding(dp(24), dp(12), dp(20), dp(12));
            row.setMinimumHeight(dp(48));
            row.setGravity(Gravity.CENTER_VERTICAL);
            android.graphics.drawable.Drawable cross = ContextCompat.getDrawable(context, R.drawable.ic_close);
            if (cross != null) {
                cross = cross.mutate();
                cross.setTint(MaterialColors.getColor(context, R.attr.subTextColor, 0xFFA0A0A0));
                row.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, cross, null);
                row.setCompoundDrawablePadding(dp(12));
            }
            row.setContentDescription(getString(R.string.hide_remove_entry, label));
            TypedValue ripple = new TypedValue();
            context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            row.setBackgroundResource(ripple.resourceId);
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                int at = list.indexOfChild(v);
                HiddenBooks.remove(requireContext(), key(), entry);
                render();
                View next = list.getChildAt(Math.min(at, list.getChildCount() - 1));
                if (next != null && next.isFocusable() && !v.isInTouchMode()) {
                    next.requestFocus(); // a remote goes on from here
                }
            });
            list.addView(row);
        }
    }

    private TextView text(@NonNull Context context, @NonNull String text, int size, int color) {
        TextView view = new TextView(context);
        view.setBackground(null); // the window's theme gives every view the plain surface, and the window is lighter
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setTextColor(MaterialColors.getColor(context, color, 0xFFECEDE8));
        return view;
    }

    private int dp(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
