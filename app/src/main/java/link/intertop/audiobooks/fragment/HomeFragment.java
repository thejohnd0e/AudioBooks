package link.intertop.audiobooks.fragment;

import link.intertop.audiobooks.Bars;
import link.intertop.audiobooks.dialogs.BookNoteDialogFragment;
import link.intertop.audiobooks.room.PersonBookDao;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.MainActivity;
import link.intertop.audiobooks.adapter.CoverBinder;
import link.intertop.audiobooks.adapter.FavoriteText;
import link.intertop.audiobooks.dialogs.PaletteDialogBuilder;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.model.ContinueListening;
import link.intertop.audiobooks.model.ContinueModel;
import link.intertop.audiobooks.model.ContinueVisibility;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.model.ListenedMarks;
import link.intertop.audiobooks.model.NewReleases;
import link.intertop.audiobooks.model.NextBook;
import link.intertop.audiobooks.policy.HiddenBooks;
import link.intertop.audiobooks.policy.HideRules;
import link.intertop.audiobooks.policy.ParentalControl;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.PersonBookEntity;
import link.intertop.audiobooks.service.ContinuePlaybackState;
import link.intertop.audiobooks.service.MediaPlayerService;
import link.intertop.audiobooks.util.BookHeader;
import link.intertop.audiobooks.util.RemainingTime;
import link.intertop.audiobooks.util.Tv;
import link.intertop.audiobooks.util.TvFocus;
import link.intertop.audiobooks.util.WatchNext;
import com.google.android.material.navigation.NavigationView;
import com.google.android.material.snackbar.Snackbar;
import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * "Продолжить": the books listened to and not finished with a play button that resumes them where they stopped,
 * and the downloaded ones below. Read from the database only, so it opens at once; read again whenever the screen
 * comes back, since listening moves the places. Without either it offers the catalog.
 *
 * <p>A row's ⋮ takes the book out of the list ({@link ContinueVisibility}) with an undo: a snackbar on a phone, a
 * pinned bar on a TV, where the remote reaches it and it does not time out. A row's ▶/⏸ shows what the player's own
 * button shows for that book ({@link ContinuePlaybackState}) and does it.
 */
public class HomeFragment extends Fragment {

    public static final String TAG = "home";
    private static final String LOG = "HomeFragment";
    /** New books of the favourite people shown in the lane. */
    private static final int FRESH_LIMIT = 20;
    /** The rows' play buttons follow the player: only the icon and its description change. */
    private static final Object PAYLOAD_PLAYBACK = new Object();

    /** What one read returned. */
    private static final class Content {
        final List<ContinueListening.Item> keep;
        final List<BookPOJO> saved;
        /** New books of the favourite people (search.ReleaseCheck). */
        final List<BookPOJO> fresh;

        Content(List<ContinueListening.Item> keep, List<BookPOJO> saved, List<BookPOJO> fresh) {
            this.keep = keep;
            this.saved = saved;
            this.fresh = fresh;
        }
    }

    /** The read under way: a newer one replaces it. */
    @Nullable
    private Disposable mLoadTask;
    private final ContinueAdapter mContinue = new ContinueAdapter();
    private final SavedAdapter mSaved = new SavedAdapter();
    private final SavedAdapter mFresh = new SavedAdapter();
    private View mNewTitle;
    private View mNewList;
    private View mContinueTitle;
    private View mSavedTitle;
    private View mSavedList;
    private RecyclerView mContinueList;
    private View mEmpty;
    private View mScroll;
    private View mOpenCatalog;
    private View mUndoBar;
    private View mUndoButton;
    private TextView mUndoText;
    private boolean mTv;

    /** Only the newest read is shown: an older one finishing later would bring back a book just taken out. */
    private int mLoadGeneration;
    /** The book the undo would bring back and the token of that hide; null while no undo is offered. */
    @Nullable
    private String mUndoUrl;
    @Nullable
    private String mUndoToken;
    /** The undo on offer takes off a listened mark ({@link ListenedMarks}), not a hide. */
    private boolean mUndoListened;
    @Nullable
    private Snackbar mUndoSnackbar;
    /** On a TV: the card the remote goes to once the list shows this book again. */
    @Nullable
    private String mFocusUrl;
    @NonNull
    private ContinuePlaybackState mPlayback = ContinuePlaybackState.EMPTY;

    private final ContinuePlaybackState.Listener mPlaybackListener = state -> {
        mPlayback = state;
        mContinue.playbackChanged();
    };

    /** The lists changed elsewhere (a cloud sync): read them again, once for a batch. */
    private final BroadcastReceiver mListsChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            View view = getView();
            if (view != null) {
                view.removeCallbacks(mLoadAfterMarks);
                view.postDelayed(mLoadAfterMarks, 150);
            }
        }
    };

    /** A cover chosen here or on another device. */
    private final link.intertop.audiobooks.policy.CustomCover.Listener mCustomCover = key -> {
        View view = getView();
        if (view != null) {
            view.removeCallbacks(this.mLoadAfterMarks);
            view.postDelayed(this.mLoadAfterMarks, 150);
        }
    };

    private final Runnable mLoadAfterMarks = () -> {
        if (getView() != null) {
            load();
        }
    };

    /**
     * A mark changed (here, or the player took one off when the book started): the list and the undo follow. It also
     * hears the listened marks ({@link ListenedMarks}): a book marked listened leaves the list.
     */
    private final SharedPreferences.OnSharedPreferenceChangeListener mHiddenListener = (prefs, url) -> {
        if (getView() == null) {
            return;
        }
        if (mUndoUrl != null && mUndoUrl.equals(url) && (mUndoListened
                ? !ListenedMarks.isMarked(requireContext(), mUndoUrl)
                : !Objects.equals(ContinueVisibility.hiddenToken(requireContext(), mUndoUrl), mUndoToken))) {
            closeUndo(); //that hide or mark is gone (the player took it off): nothing left to undo
        }
        //one read for a batch of changes (a cloud sync changes many marks at once)
        View view = getView();
        view.removeCallbacks(mLoadAfterMarks);
        view.postDelayed(mLoadAfterMarks, 150);
    };


    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_home, container, false);
        mTv = Tv.is(requireContext());
        mContinueTitle = view.findViewById(R.id.homeContinueTitle);
        mSavedTitle = view.findViewById(R.id.homeSavedTitle);
        mEmpty = view.findViewById(R.id.homeEmpty);
        mScroll = view.findViewById(R.id.homeScroll);
        mContinueList = view.findViewById(R.id.homeContinueList);
        mSavedList = view.findViewById(R.id.homeSavedList);
        mContinueList.setAdapter(mContinue);
        RecyclerView saved = (RecyclerView) mSavedList;
        saved.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        saved.setAdapter(mSaved);
        mNewTitle = view.findViewById(R.id.homeNewTitle);
        mNewList = view.findViewById(R.id.homeNewList);
        RecyclerView fresh = (RecyclerView) mNewList;
        fresh.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        fresh.setAdapter(mFresh);
        mOpenCatalog = view.findViewById(R.id.homeOpenCatalog);
        mOpenCatalog.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openSection(R.id.nav_audiobooks);
            }
        });
        mUndoBar = view.findViewById(R.id.homeContinueUndoBar);
        mUndoButton = view.findViewById(R.id.homeContinueUndo);
        mUndoText = view.findViewById(R.id.homeContinueUndoText);
        mUndoButton.setOnClickListener(v -> undoHideFromContinue());
        mUndoButton.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_DPAD_UP) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                View above = aboveUndo();
                if (above != null) {
                    above.requestFocus();
                }
            }
            return true; //up from the bar stays in this screen, never the side menu
        });
        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        ContinueVisibility.addListener(requireContext(), mHiddenListener);
        ListenedMarks.addListener(requireContext(), mHiddenListener);
        link.intertop.audiobooks.policy.CustomCover.listen(mCustomCover);
        ContinuePlaybackState.addListener(mPlaybackListener);
        // a cloud sync brings books opened and places played on other devices after this screen read its list
        ContextCompat.registerReceiver(requireContext(), mListsChanged, new IntentFilter(BooksDBModel.ACTION_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override
    public void onResume() {
        super.onResume();
        requireActivity().setTitle(R.string.menu_home);
        if (getActivity() instanceof MainActivity) {
            MainActivity activity = (MainActivity) getActivity();
            NavigationView navigationView = activity.getNavigationView();
            if (navigationView != null) {
                navigationView.setCheckedItem(R.id.nav_home);
            } else {
                activity.highlightNav(R.id.layout_nav_home);
            }
        }
        load();
    }

    @Override
    public void onStop() {
        requireContext().unregisterReceiver(mListsChanged);
        ContinuePlaybackState.removeListener(mPlaybackListener);
        ContinueVisibility.removeListener(requireContext(), mHiddenListener);
        ListenedMarks.removeListener(requireContext(), mHiddenListener);
        link.intertop.audiobooks.policy.CustomCover.unlisten(mCustomCover);
        if (getView() != null) {
            getView().removeCallbacks(mLoadAfterMarks);
        }
        closeUndo(); //the undo belongs to this visit of the screen
        mFocusUrl = null; //nor may a focus waiting for a read take the remote on a later visit
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        if (mLoadTask != null) {
            mLoadTask.dispose();
            mLoadTask = null;
        }
        mUndoSnackbar = null;
        mScroll = null;
        super.onDestroyView();
    }

    private void load() {
        final Context app = requireContext().getApplicationContext();
        final int generation = ++mLoadGeneration;
        if (mLoadTask != null) {
            mLoadTask.dispose();
        }
        mLoadTask = Single.fromCallable(() -> {
            BooksDBModel books = new BooksDBModel(app);
            try {
                List<BookPOJO> saved = new ArrayList<>();
                for (BookPOJO book : books.getAllSaved()) {
                    if (ParentalControl.isAllowed(app, book)) {
                        saved.add(book);
                    }
                }
                List<BookPOJO> fresh = new ArrayList<>();
                PersonBookDao people = AppDatabase.getDatabase(app).personBookDao();
                FavoritePeople followed = FavoritePeople.get(app);
                HiddenBooks.readListened(app);
                HideRules hide = HiddenBooks.rules(app);
                long since = System.currentTimeMillis() - NewReleases.FRESH_MS;
                // as the marks in Избранное → Авторы / Чтецы count them: a book on two sites once, opened on one none
                for (PersonBookEntity row : NewReleases.unopened(people.getFresh(-1, since),
                        new NewReleases.Opened(people.getOpened()), one -> {
                            BookPOJO book = one.toPojo();
                            // of somebody no longer followed the rows go at the next check, the books already now
                            return followed.hasKey(one.kind, one.personKey) && !hide.hidesNews(one.kind, book)
                                    && ParentalControl.isAllowed(app, book);
                        })) {
                    if (fresh.size() < FRESH_LIMIT) {
                        fresh.add(row.toPojo());
                    }
                }
                return new Content(ContinueModel.load(app, ContinueListening.LIMIT), saved, fresh);
            } finally {
                books.closeDB();
            }
        }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
                .subscribe(content -> {
                    if (generation == mLoadGeneration) {
                        show(content);
                    }
                }, e -> {
                    mFocusUrl = null;
                    Log.w(LOG, "cannot read the home screen", e);
                });
    }

    private void show(@NonNull Content content) {
        if (getView() == null) {
            return;
        }
        boolean undoHadFocus = mUndoButton.hasFocus();
        mContinue.set(content.keep);
        mSaved.set(content.saved);
        mFresh.set(content.fresh);
        showSections();
        if (mFocusUrl != null) {
            focusCard(mFocusUrl);
            mFocusUrl = null;
        } else if (undoHadFocus && mUndoBar.getVisibility() == View.VISIBLE) {
            mUndoButton.requestFocus();
        }
    }

    /** The titles and lists that have something, or the empty start. */
    private void showSections() {
        boolean any = mContinue.getItemCount() > 0;
        boolean anySaved = mSaved.getItemCount() > 0;
        boolean anyFresh = mFresh.getItemCount() > 0;
        mNewTitle.setVisibility(anyFresh ? View.VISIBLE : View.GONE);
        mNewList.setVisibility(anyFresh ? View.VISIBLE : View.GONE);
        mContinueTitle.setVisibility(any ? View.VISIBLE : View.GONE);
        mContinueList.setVisibility(any ? View.VISIBLE : View.GONE);
        mSavedTitle.setVisibility(anySaved ? View.VISIBLE : View.GONE);
        mSavedList.setVisibility(anySaved ? View.VISIBLE : View.GONE);
        mEmpty.setVisibility(any || anySaved || anyFresh ? View.GONE : View.VISIBLE);
    }

    private void open(@NonNull BookPOJO book) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showBooksActivity(book);
        }
    }

    /** Starts the book where it stopped, as the lock screen's and the car's play does; the screen stays. */
    private void resume(@NonNull BookPOJO book) {
        String url = book.getUrl();
        if (url == null) {
            return;
        }
        try {
            MediaPlayerService.ensureEnabled(requireContext());
            ContextCompat.startForegroundService(requireContext(),
                    new Intent(requireContext(), MediaPlayerService.class).setAction(MediaPlayerService.ACTION_PLAY)
                            .putExtra(MediaPlayerService.EXTRA_BOOK_URL, url));
            Toast.makeText(requireContext(), getString(R.string.home_resuming, book.getName()), Toast.LENGTH_SHORT)
                    .show();
        } catch (RuntimeException e) { // ForegroundServiceStartNotAllowedException is an IllegalStateException
            Log.w(LOG, "resume: the player cannot start", e);
            open(book);
        }
    }

    /** The book's chapters are not on this device: its page reads them and starts the book where it stopped. */
    private void playOnPage(@NonNull BookPOJO book) {
        if (book.getUrl() != null) {
            NextBook.playOnOpen(book.getUrl());
        }
        open(book);
    }

    /** Pauses this book only: if another one plays by the time the command lands, it goes on. */
    private void pause(@NonNull BookPOJO book) {
        String url = book.getUrl();
        if (url == null || !MediaPlayerService.isRunning()) {
            return;
        }
        try {
            requireContext().startService(new Intent(requireContext(), MediaPlayerService.class)
                    .setAction(MediaPlayerService.ACTION_PAUSE).putExtra(MediaPlayerService.EXTRA_BOOK_URL, url));
        } catch (RuntimeException e) {
            Log.w(LOG, "pause: the player refused the command", e);
        }
    }

    /**
     * The row's ⋮: «Убрать из списка» and «Отметить как прослушанную»; a popup menu on a phone, a list the remote
     * stands on (on its first item) on a TV.
     */
    private void showActions(@NonNull View anchor, @NonNull BookPOJO book) {
        if (mTv) {
            //the palette's dialog draws the remote's ring and puts it on the list (TvFocus.attach, focusList);
            //Back closes it with nothing changed and the remote back on ⋮
            new PaletteDialogBuilder(requireContext())
                    .setTitle(book.getName())
                    .setItems(new CharSequence[]{getString(R.string.continue_remove),
                            getString(R.string.book_mark_listened),
                            getString(BookNoteDialogFragment.title(book.getUrl()))}, (d, which) -> {
                        d.dismiss();
                        act(which, book);
                    })
                    .show();
            return;
        }
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(Menu.NONE, 0, 0, R.string.continue_remove);
        menu.getMenu().add(Menu.NONE, 1, 1, R.string.book_mark_listened);
        menu.getMenu().add(Menu.NONE, 2, 2, BookNoteDialogFragment.title(book.getUrl()));
        menu.setOnMenuItemClickListener(item -> {
            act(item.getItemId(), book);
            return true;
        });
        menu.show();
    }

    private void act(int which, @NonNull BookPOJO book) {
        if (which == 0) {
            hideFromContinue(book);
        } else if (which == 1) {
            markListenedFromContinue(book);
        } else if (isAdded()) {
            BookNoteDialogFragment.open(getParentFragmentManager(), book.getUrl());
        }
    }

    /**
     * Marks the book listened ({@link ListenedMarks}): it leaves the list at once, with an undo that takes the mark
     * off; its place in the book stays. The TV home screen's row follows the mark by itself (App's listener).
     */
    public void markListenedFromContinue(@NonNull BookPOJO book) {
        String url = book.getUrl();
        if (url == null || getView() == null) {
            return;
        }
        ListenedMarks.mark(requireContext(), url); //tells mHiddenListener, which reads the list again
        mUndoUrl = url;
        mUndoToken = null;
        mUndoListened = true;
        //on a TV the remote leaves the row before it goes, as after a hide
        offerUndo();
        mContinue.remove(url);
        showSections();
    }

    /** Takes the book out of the list at once, with an undo; its place, history and downloads stay. */
    public void hideFromContinue(@NonNull BookPOJO book) {
        String url = book.getUrl();
        if (url == null || getView() == null) {
            return;
        }
        Context context = requireContext();
        String token = ContinueVisibility.hide(context, url); //tells mHiddenListener, which reads the list again
        mUndoUrl = url;
        mUndoToken = token;
        mUndoListened = false;
        //on a TV the remote leaves the row before it goes: a scroll view resized around a focused view on its way
        //out of the list throws
        offerUndo();
        mContinue.remove(url);
        showSections();
        WatchNext.sync(context);
    }

    /**
     * Brings back the book of the undo on offer: takes off its listened mark, or its hide if it is still hidden by
     * that same hide.
     */
    public void undoHideFromContinue() {
        String url = mUndoUrl;
        String token = mUndoToken;
        boolean listened = mUndoListened;
        closeUndo();
        if (url == null || getView() == null) {
            return;
        }
        if (mTv) {
            mFocusUrl = url; //the remote goes to the book once it is back
        }
        if (listened) {
            if (!ListenedMarks.unmark(requireContext(), url)) { //mHiddenListener reads the list that shows it
                mFocusUrl = null;
            }
            return;
        }
        if (ContinueVisibility.reveal(requireContext(), url, token)) {
            WatchNext.sync(requireContext()); //mHiddenListener has already started the read that shows it
        } else {
            mFocusUrl = null;
        }
    }

    private void offerUndo() {
        int text = mUndoListened ? R.string.book_marked_listened : R.string.continue_removed;
        if (mTv) {
            mUndoText.setText(text);
            mUndoBar.setVisibility(View.VISIBLE);
            mUndoButton.requestFocus();
            //the ring is drawn only around a view with a size: once the bar is laid out, ring the focused button
            final View bar = mUndoBar;
            bar.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override
                public void onGlobalLayout() {
                    bar.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                    if (getView() == null || bar.getVisibility() != View.VISIBLE) {
                        return;
                    }
                    if (mUndoButton.isFocused()) {
                        TvFocus.attach(mUndoButton.getRootView());
                    } else {
                        mUndoButton.requestFocus();
                    }
                }
            });
            return;
        }
        Snackbar previous = mUndoSnackbar;
        Snackbar snackbar = Bars.make(requireView(), text, Snackbar.LENGTH_LONG)
                .setAction(R.string.undo, v -> undoHideFromContinue());
        snackbar.addCallback(new Snackbar.Callback() {
            @Override
            public void onDismissed(Snackbar bar, int event) {
                if (mUndoSnackbar == bar) {
                    //timed out or swiped away: that undo is gone
                    mUndoSnackbar = null;
                    mUndoUrl = null;
                    mUndoToken = null;
                    mUndoListened = false;
                }
            }
        });
        mUndoSnackbar = snackbar;
        if (previous != null) {
            previous.dismiss();
        }
        snackbar.show();
    }

    /** No undo on offer any more; on a TV the remote stays in this screen. */
    private void closeUndo() {
        mUndoUrl = null;
        mUndoToken = null;
        mUndoListened = false;
        Snackbar snackbar = mUndoSnackbar;
        mUndoSnackbar = null;
        if (snackbar != null) {
            snackbar.dismiss();
        }
        if (mUndoBar != null && mUndoBar.getVisibility() == View.VISIBLE) {
            if (mUndoButton.hasFocus()) {
                //into the screen first, then the bar goes: the focus never falls out of the window
                View above = aboveUndo();
                if (above != null) {
                    above.requestFocus();
                }
            }
            mUndoBar.setVisibility(View.GONE);
        }
    }

    /** What the remote goes to up from the undo bar: the nearest card or button of the screen above it. */
    @Nullable
    private View aboveUndo() {
        if (!(mScroll instanceof ViewGroup)) {
            return null;
        }
        ViewGroup scroll = (ViewGroup) mScroll;
        ArrayList<View> candidates = new ArrayList<>();
        scroll.addFocusables(candidates, View.FOCUS_UP);
        Rect visible = new Rect();
        scroll.getDrawingRect(visible);
        Rect rect = new Rect();
        View best = null;
        int bestBottom = Integer.MIN_VALUE;
        int bestLeft = Integer.MAX_VALUE;
        for (View view : candidates) {
            View row = rowOf(view);
            if (row != null) {
                if (mContinueList.getChildAdapterPosition(row) == RecyclerView.NO_POSITION) {
                    continue; //a row on its way out of the list: it is about to be detached
                }
                view = row.findViewById(R.id.continueCard); //where OK opens the book
            }
            if (view == null || view == scroll || view instanceof RecyclerView || !view.isShown()) {
                continue;
            }
            view.getDrawingRect(rect);
            scroll.offsetDescendantRectToMyCoords(view, rect);
            if (!Rect.intersects(rect, visible)) {
                continue;
            }
            //the lowest on screen, the leftmost of a row: the nearest above the bar
            if (rect.bottom > bestBottom || (rect.bottom == bestBottom && rect.left < bestLeft)) {
                best = view;
                bestBottom = rect.bottom;
                bestLeft = rect.left;
            }
        }
        if (best != null) {
            return best;
        }
        return mOpenCatalog.isShown() ? mOpenCatalog : null;
    }

    /** The row of «Продолжить слушать» that holds {@code view}, or null. */
    @Nullable
    private View rowOf(@NonNull View view) {
        for (View child = view; child.getParent() instanceof View; child = (View) child.getParent()) {
            if (child.getParent() == mContinueList) {
                return child;
            }
        }
        return null;
    }

    /** The remote on the card of {@code url}, once the list has laid it out. */
    private void focusCard(@NonNull String url) {
        int position = mContinue.positionOf(url);
        if (position < 0) {
            return;
        }
        mContinueList.scrollToPosition(position);
        mContinueList.post(() -> {
            if (getView() == null) {
                return;
            }
            RecyclerView.ViewHolder holder = mContinueList.findViewHolderForAdapterPosition(position);
            if (holder != null) {
                holder.itemView.findViewById(R.id.continueCard).requestFocus();
            }
        });
    }

    private final class ContinueAdapter extends RecyclerView.Adapter<ContinueAdapter.Holder> {
        private final List<ContinueListening.Item> mItems = new ArrayList<>();

        void set(@NonNull List<ContinueListening.Item> items) {
            mItems.clear();
            mItems.addAll(items);
            notifyDataSetChanged();
        }

        void remove(@NonNull String url) {
            int position = positionOf(url);
            if (position >= 0) {
                mItems.remove(position);
                notifyItemRemoved(position);
            }
        }

        int positionOf(@NonNull String url) {
            for (int i = 0; i < mItems.size(); i++) {
                if (url.equals(mItems.get(i).book.getUrl())) {
                    return i;
                }
            }
            return -1;
        }

        void playbackChanged() {
            notifyItemRangeChanged(0, mItems.size(), PAYLOAD_PLAYBACK);
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_continue, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            holder.bind(mItems.get(position));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position, @NonNull List<Object> payloads) {
            if (!payloads.isEmpty() && onlyPlayback(payloads)) {
                holder.bindPlay(mItems.get(position).book); //the same views: the remote keeps its place
                return;
            }
            super.onBindViewHolder(holder, position, payloads);
        }

        /** Several updates of the player in one frame come merged: still only the icon changes. */
        private boolean onlyPlayback(@NonNull List<Object> payloads) {
            for (Object payload : payloads) {
                if (payload != PAYLOAD_PLAYBACK) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            private final ImageView cover = itemView.findViewById(R.id.continueCover);
            private final TextView title = itemView.findViewById(R.id.continueTitle);
            private final TextView author = itemView.findViewById(R.id.continueAuthor);
            private final TextView meta = itemView.findViewById(R.id.continueMeta);
            private final ProgressBar progress = itemView.findViewById(R.id.continueProgress);
            private final View card = itemView.findViewById(R.id.continueCard);
            private final ImageButton play = itemView.findViewById(R.id.continuePlay);
            private final ImageButton more = itemView.findViewById(R.id.continueMore);

            Holder(@NonNull View view) {
                super(view);
            }

            void bind(@NonNull ContinueListening.Item item) {
                BookPOJO book = item.book;
                title.setText(BookHeader.title(book.getAutor(), book.getName()));
                CharSequence authors = FavoriteText.of(requireContext(), FavoritePeople.AUTHOR, book.getAutor());
                author.setText(authors);
                author.setVisibility(TextUtils.isEmpty(authors) ? View.GONE : View.VISIBLE);
                String chapter = ContinueListening.place(book, item.chapter);
                if (!chapter.isEmpty() && TextUtils.isDigitsOnly(chapter)) {
                    chapter = getString(R.string.player_chapter_number, chapter);
                }
                // what is left first: a long name of the chapter is cut, the time never is
                String left = item.leftSeconds < 0 ? "" : RemainingTime.format(item.leftSeconds);
                String line = left.isEmpty() ? chapter : chapter.isEmpty() ? getString(R.string.home_left, left)
                        : getString(R.string.home_left_chapter, left, chapter);
                meta.setText(line);
                meta.setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
                progress.setVisibility(item.percent >= 0 ? View.VISIBLE : View.GONE);
                progress.setProgress(Math.max(0, item.percent));
                CoverBinder.bind(cover, book);
                card.setOnClickListener(v -> open(book));
                bindPlay(book);
                //the decision is taken at the press, from what the player shows then
                play.setOnClickListener(v -> {
                    if (mPlayback.showsPauseFor(book.getUrl())) {
                        pause(book);
                    } else if (item.canResume()) {
                        resume(book);
                    } else {
                        playOnPage(book);
                    }
                });
                more.setContentDescription(getString(R.string.continue_actions, book.getName()));
                more.setOnClickListener(v -> showActions(v, book));
                //the remote, within a row: card → ▶/⏸ → ⋮ and back
                card.setNextFocusRightId(R.id.continuePlay);
                play.setNextFocusLeftId(R.id.continueCard);
                play.setNextFocusRightId(R.id.continueMore);
                more.setNextFocusLeftId(R.id.continuePlay);
                more.setNextFocusRightId(R.id.continueMore);
            }

            void bindPlay(@NonNull BookPOJO book) {
                boolean pause = mPlayback.showsPauseFor(book.getUrl());
                play.setImageResource(pause ? R.drawable.ic_pause : R.drawable.ic_play);
                play.setContentDescription(getString(pause ? R.string.home_pause_book : R.string.home_play_book,
                        book.getName()));
            }
        }
    }

    private final class SavedAdapter extends RecyclerView.Adapter<SavedAdapter.Holder> {
        private final List<BookPOJO> mBooks = new ArrayList<>();

        void set(@NonNull List<BookPOJO> books) {
            mBooks.clear();
            mBooks.addAll(books);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(
                    LayoutInflater.from(parent.getContext()).inflate(R.layout.item_home_saved, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            BookPOJO book = mBooks.get(position);
            holder.title.setText(BookHeader.title(book.getAutor(), book.getName()));
            CoverBinder.bind(holder.cover, book);
            holder.itemView.setOnClickListener(v -> open(book));
        }

        @Override
        public int getItemCount() {
            return mBooks.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            private final ImageView cover = itemView.findViewById(R.id.savedCover);
            private final TextView title = itemView.findViewById(R.id.savedTitle);

            Holder(@NonNull View view) {
                super(view);
            }
        }
    }
}
