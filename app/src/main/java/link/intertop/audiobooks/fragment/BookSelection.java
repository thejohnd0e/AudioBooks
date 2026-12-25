package link.intertop.audiobooks.fragment;

import android.graphics.drawable.Drawable;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.view.ActionMode;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.adapter.BooksListAddapter;
import link.intertop.audiobooks.pojo.BookPOJO;
import java.util.List;
import java.util.function.Consumer;

/**
 * Choosing several books of a list (the row menu's «Выбрать несколько»): a bar in place of the toolbar with their
 * number, «Все», «На полку…» and the bin. «Назад» or the last book let go ends it.
 */
final class BookSelection implements ActionMode.Callback {
    private final AppCompatActivity activity;
    private final BooksListAddapter adapter;
    /** Asks, and removes the books. */
    private final Consumer<List<BookPOJO>> remove;
    /** Asks for the shelves of the books. */
    private final Consumer<List<BookPOJO>> shelve;
    @Nullable
    private ActionMode mode;

    BookSelection(@NonNull AppCompatActivity activity, @NonNull BooksListAddapter adapter,
            @NonNull Consumer<List<BookPOJO>> remove, @NonNull Consumer<List<BookPOJO>> shelve) {
        this.activity = activity;
        this.adapter = adapter;
        this.remove = remove;
        this.shelve = shelve;
    }

    boolean isActive() {
        return mode != null;
    }

    void start(@NonNull BookPOJO first) {
        if (mode != null) {
            return;
        }
        adapter.startSelection(first);
        mode = activity.startSupportActionMode(this);
        if (mode == null) {
            adapter.stopSelection();
            return;
        }
        View toolbar = activity.findViewById(R.id.toolbar);
        View bar = activity.findViewById(androidx.appcompat.R.id.action_mode_bar);
        Drawable.ConstantState background = toolbar == null || toolbar.getBackground() == null ? null
                : toolbar.getBackground().getConstantState();
        if (bar != null && background != null) {
            bar.setBackground(background.newDrawable().mutate()); // the palette chosen in the settings
        }
        refresh();
    }

    void toggle(int position) {
        adapter.toggleSelection(position);
        refresh();
    }

    /** The number of the books chosen; the list may have lost some of them. */
    void refresh() {
        if (mode == null) {
            return;
        }
        int count = adapter.getSelection().size();
        if (count == 0) {
            mode.finish();
        } else {
            mode.setTitle(activity.getString(R.string.selected_books, count));
        }
    }

    void finish() {
        if (mode != null) {
            mode.finish();
        }
    }

    @Override
    public boolean onCreateActionMode(ActionMode mode, Menu menu) {
        mode.getMenuInflater().inflate(R.menu.book_selection_menu, menu);
        Consts.setColorPrimeriTextInIconItemMenu(menu.findItem(R.id.selection_delete), activity);
        Consts.setColorPrimeriTextInIconItemMenu(menu.findItem(R.id.selection_shelf), activity);
        return true;
    }

    @Override
    public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
        return false;
    }

    @Override
    public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
        if (item.getItemId() == R.id.selection_all) {
            adapter.selectAll();
            refresh();
            return true;
        }
        if (item.getItemId() == R.id.selection_shelf) {
            shelve.accept(new java.util.ArrayList<>(adapter.getSelection()));
            return true;
        }
        if (item.getItemId() == R.id.selection_delete) {
            remove.accept(adapter.getSelection());
            return true;
        }
        return false;
    }

    @Override
    public void onDestroyActionMode(ActionMode mode) {
        this.mode = null;
        adapter.stopSelection();
    }
}
