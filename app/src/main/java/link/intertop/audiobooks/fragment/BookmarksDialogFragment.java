package link.intertop.audiobooks.fragment;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.RecyclerView;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.dialogs.OverButtonDialog;
import link.intertop.audiobooks.dialogs.PaletteDialogBuilder;
import link.intertop.audiobooks.model.Bookmarks;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.BookmarkDao;
import io.reactivex.schedulers.Schedulers;
import link.intertop.audiobooks.room.BookmarkEntity;
import link.intertop.audiobooks.util.RussianDates;
import com.google.android.material.button.MaterialButton;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * "Закладки", a window in the middle of the screen, or, from the player, over its «Закладка» button (the thumb is
 * there already), with "add here" at its lower end: the marks of one book, the last made first or in book order (a button switches, the choice is
 * remembered). A tap on a mark goes there, "Заметка" edits its note, the bin
 * removes it (its row then offers it back); "Добавить закладку здесь" marks the place the player is at. Everything is a button:
 * no gesture is the only way to anything.
 */
public class BookmarksDialogFragment extends DialogFragment {

    public static final String TAG = "BookmarksDialogFragment";
    private static final String ARG_URL = "url";
    private static final String ARG_FROM_PLAYER = "fromPlayer";
    /** True: in book order; false, the default: the last made first. */
    private static final String PREF_BOOK_ORDER = "bookmarks_book_order";

    /** The window's width on a tablet and a TV, that of the recordings' window. */
    private static final int WINDOW_DP = 620;

    /** The screen that opened the window: where a mark leads and where a new one is made. */
    public interface Host {
        void onBookmarkChosen(@NonNull BookmarkEntity mark);

        void addBookmarkHere();
    }

    @NonNull
    public static BookmarksDialogFragment newInstance(@NonNull String bookUrl, boolean fromPlayer) {
        BookmarksDialogFragment window = new BookmarksDialogFragment();
        Bundle args = new Bundle();
        args.putString(ARG_URL, bookUrl);
        args.putBoolean(ARG_FROM_PLAYER, fromPlayer);
        window.setArguments(args);
        return window;
    }

    private String mBookUrl = "";
    private final List<BookmarkEntity> mMarks = new ArrayList<>();
    /** Removed since the window opened: each keeps its row, with «Отменить» in it, until the window closes. */
    private final Map<Integer, BookmarkEntity> mRemoved = new HashMap<>();
    private Adapter mAdapter;
    private View mContent;
    private boolean mFromPlayer;
    private TextView mEmpty;
    private TextView mSort;

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        // in the screen's theme: the dialog's own gives every view, each new row too, its flat background
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_bookmarks, null);
        mContent = view;
        view.findViewById(R.id.bookmarksClose).setOnClickListener(v -> dismiss());
        Bundle args = getArguments();
        mBookUrl = args == null || args.getString(ARG_URL) == null ? "" : args.getString(ARG_URL);
        mFromPlayer = args != null && args.getBoolean(ARG_FROM_PLAYER);
        mEmpty = view.findViewById(R.id.bookmarksEmpty);
        RecyclerView list = view.findViewById(R.id.bookmarksList);
        mAdapter = new Adapter();
        list.setAdapter(mAdapter);
        mSort = view.findViewById(R.id.bookmarksSort);
        mSort.setOnClickListener(v -> {
            prefs().edit().putBoolean(PREF_BOOK_ORDER, !bookOrder()).apply();
            reload();
            list.scrollToPosition(0);
        });
        view.findViewById(R.id.bookmarkHere).setOnClickListener(v -> {
            Host host = host();
            if (host != null) {
                host.addBookmarkHere();
            }
            dismiss();
        });
        reload();
        PaletteBinder.watchLists(view); // the rows that scroll in later are painted as well
        if (mFromPlayer) {
            return overThePlayer(view);
        }
        if (lowScreen(getResources().getConfiguration())) {
            // the two buttons share a line, or the list is left with one row
            ((LinearLayout) view.findViewById(R.id.bookmarksTools)).setOrientation(LinearLayout.HORIZONTAL);
        }
        AlertDialog dialog = new PaletteDialogBuilder(requireContext()).setView(view).create();
        dialog.setCanceledOnTouchOutside(true);
        return dialog;
    }

    /** Over the player's button: "add here" goes to the lower end, next to the thumb. */
    private Dialog overThePlayer(@NonNull View card) {
        MaterialButton here = card.findViewById(R.id.bookmarkHere);
        ((ViewGroup) here.getParent()).removeView(here);
        here.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START); // as wide as the card, the icon beside the text
        LinearLayout.LayoutParams last = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        last.setMargins(0, dp(8), dp(16), 0);
        ((LinearLayout) card).addView(here, last);
        return new OverButtonDialog(requireContext(), card,
                () -> getActivity() == null ? null : getActivity().findViewById(R.id.player_action_bookmark));
    }

    private int dp(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    /** A phone on its side. */
    private static boolean lowScreen(@NonNull Configuration screen) {
        return screen.screenHeightDp < 480 && screen.screenWidthDp > screen.screenHeightDp;
    }

    @Override
    public void onStart() {
        super.onStart();
        if (mFromPlayer) {
            return; // painted and placed by itself
        }
        PaletteBinder.applyPaletteToDialog(requireDialog()); // before the first frame: on-show comes after it
        Window window = requireDialog().getWindow();
        Configuration screen = getResources().getConfiguration();
        if (window != null && (screen.screenWidthDp > WINDOW_DP || lowScreen(screen))) {
            window.setLayout((int) (Math.min(WINDOW_DP, screen.screenWidthDp - 48)
                    * getResources().getDisplayMetrics().density), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        mContent.findViewById(R.id.bookmarkHere).requestFocus(); // a remote starts here, not at the cross
    }

    @Nullable
    private Host host() {
        return getActivity() instanceof Host ? (Host) getActivity() : null;
    }

    private BookmarkDao dao() {
        return AppDatabase.getDatabase(requireContext()).bookmarkDao();
    }

    private SharedPreferences prefs() {
        return PreferenceManager.getDefaultSharedPreferences(requireContext());
    }

    private boolean bookOrder() {
        return prefs().getBoolean(PREF_BOOK_ORDER, false);
    }

    private void reload() {
        boolean bookOrder = bookOrder();
        mMarks.clear();
        for (BookmarkEntity mark : dao().getByBook(mBookUrl)) {
            if (!mRemoved.containsKey(mark.id)) { // one may still be on its way out of the database
                mMarks.add(mark);
            }
        }
        mMarks.addAll(mRemoved.values());
        if (bookOrder) {
            Bookmarks.sortBookOrder(mMarks);
        } else {
            Bookmarks.sortNewestFirst(mMarks);
        }
        mAdapter.notifyDataSetChanged();
        mSort.setText(bookOrder ? R.string.bookmarks_sort_book : R.string.bookmarks_sort_newest);
        mSort.setVisibility(mMarks.size() > 1 ? View.VISIBLE : View.GONE);
        mEmpty.setVisibility(mMarks.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /** The row stays where it was and offers the mark back: nothing covers the others, and none changes its place. */
    private void remove(@NonNull BookmarkEntity mark) {
        BookmarkDao dao = dao();
        mRemoved.put(mark.id, mark);
        write(() -> dao.delete(mark.id), null);
    }

    private void restore(@NonNull BookmarkEntity mark) {
        BookmarkDao dao = dao();
        mRemoved.remove(mark.id);
        write(() -> dao.insert(mark), null);
    }

    /**
     * A change of the marks off the main thread (a full storage fails it, which must not close the app), then
     * {@code then} on the main thread.
     */
    private static void write(@NonNull Runnable change, @Nullable Runnable then) {
        Schedulers.io().scheduleDirect(() -> {
            change.run();
            if (then != null) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(then);
            }
        });
    }

    /**
     * The note of a mark, asked for in a dialog; stored on "Сохранить" (an empty text clears it), then {@code done}.
     */
    public static void editNote(@NonNull Context context, int id, @Nullable Runnable done) {
        BookmarkDao dao = AppDatabase.getDatabase(context).bookmarkDao();
        BookmarkEntity mark = dao.get(id);
        if (mark == null) {
            return;
        }
        EditText input = new EditText(context);
        input.setHint(R.string.bookmark_note_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMinLines(2);
        int accent = PaletteBinder.accent(context); // the field's line and cursor are blue by themselves
        input.setBackgroundTintList(ColorStateList.valueOf(accent));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && input.getTextCursorDrawable() != null) {
            input.getTextCursorDrawable().mutate().setTint(accent);
        }
        input.setText(mark.note);
        input.setSelection(input.getText().length());
        int pad = (int) (20 * context.getResources().getDisplayMetrics().density);
        FrameLayout frame = new FrameLayout(context);
        frame.setPadding(pad, pad / 2, pad, 0);
        frame.addView(input);
        new PaletteDialogBuilder(context)
                .setTitle(input.getText().length() == 0 ? R.string.bookmark_note : R.string.bookmark_note_edit)
                .setView(frame)
                .setPositiveButton(R.string.bookmark_save, (d, which) -> {
                    String note = Bookmarks.cleanNote(input.getText().toString());
                    write(() -> dao.updateNote(id, note), done);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_bookmark, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            holder.bind(mMarks.get(position));
        }

        @Override
        public int getItemCount() {
            return mMarks.size();
        }
    }

    private final class Holder extends RecyclerView.ViewHolder {
        private final TextView chapter = itemView.findViewById(R.id.bookmarkChapter);
        private final TextView meta = itemView.findViewById(R.id.bookmarkMeta);
        private final TextView note = itemView.findViewById(R.id.bookmarkNote);
        private final View row = itemView.findViewById(R.id.bookmarkRow);
        private final TextView edit = itemView.findViewById(R.id.bookmarkEdit);
        private final View delete = itemView.findViewById(R.id.bookmarkDelete);

        Holder(@NonNull View view) {
            super(view);
        }

        void bind(@NonNull BookmarkEntity mark) {
            String name = mark.chapterName;
            chapter.setText(!name.isEmpty() && android.text.TextUtils.isDigitsOnly(name)
                    ? getString(R.string.player_chapter_number, name) : name);
            boolean removed = mRemoved.containsKey(mark.id);
            String place = getString(R.string.bookmark_place, Bookmarks.time(mark.positionMs));
            // two lines on a phone, where one never holds both
            String then = getResources().getConfiguration().smallestScreenWidthDp < 600 ? "\n" : " · ";
            meta.setText(removed ? getString(R.string.bookmark_removed) + then + place
                    : place + then + getString(R.string.bookmark_made,
                            RussianDates.moment(mark.createdAt, System.currentTimeMillis())));
            note.setText(mark.note);
            note.setVisibility(mark.note == null ? View.GONE : View.VISIBLE);
            row.setAlpha(removed ? 0.6f : 1f);
            delete.setVisibility(removed ? View.INVISIBLE : View.VISIBLE);
            edit.setText(removed ? R.string.undo : R.string.bookmark_note);
            if (removed) {
                row.setOnClickListener(null);
                row.setClickable(false);
                row.setFocusable(false);
                edit.setOnClickListener(v -> {
                    restore(mark);
                    bind(mark);
                });
                return;
            }
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                Host host = host();
                if (host != null) {
                    host.onBookmarkChosen(mark);
                }
                dismiss();
            });
            edit.setOnClickListener(v -> editNote(v.getContext(), mark.id, () -> {
                if (isAdded()) {
                    reload();
                }
            }));
            delete.setOnClickListener(v -> {
                remove(mark);
                bind(mark);
                edit.requestFocus(); // a remote's focus was on the bin
            });
        }
    }
}
