package link.intertop.audiobooks.dialogs;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.download.BookDownloader;
import link.intertop.audiobooks.download.SeriesDownloader;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.model.Shelves;
import link.intertop.audiobooks.pojo.BookPOJO;
import io.reactivex.schedulers.Schedulers;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * The windows of the shelves ({@link Shelves}): «На полку…» for one book or several, the name of a new or a renamed
 * shelf, and what a long press on a shelf offers.
 */
public final class ShelfDialog {

    private ShelfDialog() {
    }

    /** The «На полку…» row of the books' long-press sheet (bootom_sheet_books_menu). */
    public static void bindRow(@NonNull View sheet, @NonNull BookPOJO book, @NonNull Dialog dialog,
            @Nullable Runnable done) {
        View row = sheet.findViewById(R.id.toShelf);
        Context context = sheet.getContext();
        row.setVisibility(View.VISIBLE);
        row.setOnClickListener(v -> {
            dialog.dismiss();
            pick(context, Collections.singletonList(book), done);
        });
    }

    /**
     * Asks which shelves have {@code books}; without any shelf yet, the name of the first one at once. {@code done}
     * runs on the main thread after the change.
     */
    public static void pick(@NonNull Context context, @NonNull List<BookPOJO> books, @Nullable Runnable done) {
        pick(context, books, null, done);
    }

    /** As above; a new shelf is offered the name {@code suggested} (of the series the books are). */
    public static void pick(@NonNull Context context, @NonNull List<BookPOJO> books, @Nullable String suggested,
            @Nullable Runnable done) {
        if (books.isEmpty()) {
            return;
        }
        List<Shelves.Shelf> shelves = Shelves.all();
        if (shelves.isEmpty()) {
            askNameFor(context, books, shelves, new boolean[0], new boolean[0], suggested, done);
            return;
        }
        boolean[] was = new boolean[shelves.size()];
        for (int i = 0; i < was.length; i++) {
            was[i] = true; // of several books: ticked when all are there
            for (BookPOJO book : books) {
                was[i] &= Shelves.has(shelves.get(i).id, book.getUrl());
            }
        }
        pick(context, books, shelves, was, was.clone(), suggested, done);
    }

    private static void pick(Context context, List<BookPOJO> books, List<Shelves.Shelf> shelves, boolean[] was,
            boolean[] ticked, @Nullable String suggested, @Nullable Runnable done) {
        CharSequence[] names = new CharSequence[shelves.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = shelves.get(i).name;
        }
        new PaletteDialogBuilder(context)
                .setTitle(books.size() == 1 ? context.getString(R.string.shelf_pick)
                        : context.getString(R.string.shelf_pick_several, books.size()))
                .setMultiChoiceItems(names, ticked, (d, which, on) -> ticked[which] = on)
                .setPositiveButton(R.string.shelf_done,
                        (d, w) -> apply(context, books, shelves, was, ticked, null, done))
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.shelf_new,
                        (d, w) -> askNameFor(context, books, shelves, was, ticked, suggested, done))
                .show();
    }

    /** The name of a new shelf for {@code books}; given up, the ticks are asked for again as they were. */
    private static void askNameFor(Context context, List<BookPOJO> books, List<Shelves.Shelf> shelves, boolean[] was,
            boolean[] ticked, @Nullable String suggested, @Nullable Runnable done) {
        askName(context, null, suggested, books.size() == 1 ? R.string.shelf_exists_book : R.string.shelf_exists_books,
                name -> apply(context, books, shelves, was, ticked, name, done),
                shelves.isEmpty() ? null : () -> pick(context, books, shelves, was, ticked, suggested, done));
    }

    /** Makes the changed ticks, and the shelf {@code newName} with the books on it. Off the main thread. */
    private static void apply(Context context, List<BookPOJO> books, List<Shelves.Shelf> shelves, boolean[] was,
            boolean[] ticked, @Nullable String newName, @Nullable Runnable done) {
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        List<String> urls = new ArrayList<>();
        for (BookPOJO book : books) {
            urls.add(book.getUrl());
        }
        Schedulers.io().scheduleDirect(() -> {
            boolean puts = newName != null;
            for (int i = 0; i < was.length; i++) {
                puts |= ticked[i] && !was[i];
            }
            List<BookPOJO> missing = new ArrayList<>();
            try {
                if (puts) { // first: a shelf has favourites only
                    BooksDBModel model = new BooksDBModel(app);
                    for (BookPOJO book : books) {
                        if (!model.inFavorite(book)) {
                            missing.add(book);
                        }
                    }
                    model.addFavorites(missing);
                }
            } catch (RuntimeException e) {
                Log.w("ShelfDialog", "books not added to the favourites", e);
                main.post(() -> Toast.makeText(app, R.string.shelf_failed, Toast.LENGTH_LONG).show());
                return;
            }
            for (int i = 0; i < was.length; i++) {
                if (ticked[i] != was[i]) {
                    Shelves.set(shelves.get(i).id, urls, ticked[i]);
                }
            }
            if (newName != null) {
                Shelves.set(Shelves.create(newName), urls, true);
            }
            main.post(() -> {
                if (!missing.isEmpty()) {
                    Toast.makeText(app, R.string.shelf_also_favorite, Toast.LENGTH_SHORT).show();
                }
                if (done != null) {
                    done.run();
                }
            });
        });
    }

    /** The «+» of the shelves: a new one, or the one named so; {@code made} gets its id. */
    public static void create(@NonNull Context context, @NonNull Consumer<String> made) {
        askName(context, null, null, R.string.shelf_exists, name -> made.accept(Shelves.create(name)), null);
    }

    /**
     * A long press on a shelf: its books downloaded, another name, or away with it. {@code done} runs after either of
     * the last two.
     */
    public static void manage(@NonNull Activity context, @NonNull Shelves.Shelf shelf, @NonNull Runnable done) {
        List<CharSequence> items = new ArrayList<>();
        if (BookDownloader.available(context)) {
            items.add(context.getString(R.string.download_shelf));
        }
        int download = items.size() - 1;
        items.add(context.getString(R.string.shelf_rename));
        items.add(context.getString(R.string.shelf_delete));
        new PaletteDialogBuilder(context)
                .setTitle(shelf.name)
                .setItems(items.toArray(new CharSequence[0]), (d, which) -> {
                    if (which == download) {
                        SeriesDownloader.askShelf(context, shelf.id);
                    } else if (which == download + 1) {
                        askName(context, shelf, null, R.string.shelf_exists_rename, name -> {
                            Shelves.rename(shelf.id, name);
                            done.run();
                        }, null);
                    } else {
                        confirmDelete(context, shelf, done);
                    }
                })
                .show();
    }

    private static void confirmDelete(Context context, Shelves.Shelf shelf, Runnable done) {
        new PaletteDialogBuilder(context)
                .setTitle(context.getString(R.string.shelf_delete_title, shelf.name))
                .setMessage(R.string.shelf_delete_message)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    Shelves.delete(shelf.id);
                    done.run();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /**
     * Asks for a name: of {@code renamed}, or of a new shelf when null, {@code suggested} for it if not null. A name already taken is said under the field
     * ({@code exists}); a new shelf may then be that one, a renamed one may not.
     */
    private static void askName(Context context, @Nullable Shelves.Shelf renamed, @Nullable String suggested, int exists,
            Consumer<String> named, @Nullable Runnable cancelled) {
        EditText input = new EditText(context);
        input.setHint(R.string.shelf_name_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Shelves.MAX_NAME)});
        input.setTag(R.id.dialog_first_focus, Boolean.TRUE); // a remote starts on the field, not on a button
        if (renamed != null || suggested != null) {
            input.setText(renamed != null ? renamed.name : suggested);
            input.setSelection(input.getText().length());
        }
        TextView taken = new TextView(context);
        taken.setText(exists);
        taken.setPadding(input.getPaddingLeft(), 0, 0, 0);
        taken.setVisibility(View.INVISIBLE);
        LinearLayout frame = new LinearLayout(context);
        frame.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * context.getResources().getDisplayMetrics().density);
        frame.setPadding(pad, pad / 2, pad, 0);
        frame.addView(input);
        frame.addView(taken);
        AlertDialog dialog = new PaletteDialogBuilder(context)
                .setTitle(renamed == null ? R.string.shelf_new : R.string.shelf_rename)
                .setView(frame)
                .setPositiveButton(renamed == null ? R.string.create : R.string.bookmark_save,
                        (d, w) -> named.accept(input.getText().toString()))
                .setNegativeButton(R.string.cancel, (d, w) -> {
                    if (cancelled != null) {
                        cancelled.run();
                    }
                })
                .setOnCancelListener(d -> {
                    if (cancelled != null) {
                        cancelled.run();
                    }
                })
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        dialog.show();
        Button ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Runnable check = () -> {
            String name = input.getText().toString();
            Shelves.Shelf other = Shelves.named(name);
            boolean clash = other != null && (renamed == null || !other.id.equals(renamed.id));
            taken.setVisibility(clash ? View.VISIBLE : View.INVISIBLE);
            ok.setEnabled(!Shelves.cleanName(name).isEmpty() && !(clash && renamed != null));
            ok.setAlpha(ok.isEnabled() ? 1f : 0.4f); // the palette's one colour does not show it
        };
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                check.run();
            }
        });
        input.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_DONE && ok.isEnabled()) {
                ok.performClick();
            }
            return action == EditorInfo.IME_ACTION_DONE;
        });
        check.run();
        input.requestFocus();
    }
}
