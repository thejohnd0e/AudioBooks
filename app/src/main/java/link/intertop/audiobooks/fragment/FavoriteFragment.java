package link.intertop.audiobooks.fragment;
import link.intertop.audiobooks.Bars;
import static link.intertop.audiobooks.Consts.TABLE_FAVORITE;
import static link.intertop.audiobooks.Consts.TABLE_HISTORY;
import static link.intertop.audiobooks.Consts.TABLE_SAVED;
import static link.intertop.audiobooks.Consts.getAttributeColor;
import static link.intertop.audiobooks.Consts.setColorPrimeriTextInIconItemMenu;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;
import androidx.appcompat.widget.SearchView;
import androidx.core.content.ContextCompat;
import androidx.core.view.MenuHost;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.arellomobile.mvp.MvpAppCompatFragment;
import com.arellomobile.mvp.presenter.InjectPresenter;
import com.arellomobile.mvp.presenter.ProvidePresenter;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.GridSpacingItemDecoration;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.BookActivity;
import link.intertop.audiobooks.activity.ClearSavedActivity;
import link.intertop.audiobooks.activity.MainActivity;
import link.intertop.audiobooks.activity.SearchableActivity;
import link.intertop.audiobooks.adapter.BookSheetDownload;
import link.intertop.audiobooks.adapter.BookSheetPeople;
import link.intertop.audiobooks.adapter.BooksListAddapter;
import link.intertop.audiobooks.adapter.ListFocus;
import link.intertop.audiobooks.databinding.FragmentFavoriteBinding;
import link.intertop.audiobooks.dialogs.ShelfDialog;
import link.intertop.audiobooks.interface_pacatge.favorite.FavoriteView;
import link.intertop.audiobooks.download.BookDownloader;
import link.intertop.audiobooks.download.SeriesDownloader;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.model.HistoryFilter;
import link.intertop.audiobooks.model.SavedFilter;
import link.intertop.audiobooks.model.Shelves;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.util.DeletionPlanner;
import link.intertop.audiobooks.policy.CustomCover;
import link.intertop.audiobooks.policy.DefaultCover;
import link.intertop.audiobooks.policy.ParentalControl;
import link.intertop.audiobooks.presenter.FavoritePresenter;
import link.intertop.audiobooks.search.Provider;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.chip.Chip;
import com.google.android.material.navigation.NavigationView;
import com.google.android.material.snackbar.BaseTransientBottomBar;
import com.google.android.material.snackbar.Snackbar;
import com.squareup.picasso.Picasso;
import it.xabaras.android.recyclerview.swipedecorator.RecyclerViewSwipeDecorator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;

public class FavoriteFragment extends MvpAppCompatFragment implements FavoriteView {
    private static final String TAG = "FavoriteFragment";
    private static final String ARG_TITLE = "title";
    private static final String ARG_TABLE = "table";
    /** The {@code sourceId} of the site the list opens narrowed to (a source card's counter). */
    private static final String ARG_SOURCE = "source";
    /** Seconds before "Yes" of the clear-all question can be pressed. */
    private static final int CLEAR_CONFIRM_DELAY_S = 3;

    @InjectPresenter
    FavoritePresenter mPresenter;

    private BooksListAddapter mAddapterBooks;

    /** A TV remote's row, kept across reloads (the history moves the book just played to the top). */
    private final ListFocus mListFocus = new ListFocus();
    /** The parental-control version the visible covers were bound with. */
    private long mParentalVersion;

    private int titleId;

    private int table;

    private SearchView searchView;

    private FragmentFavoriteBinding binding;

    private BottomSheetDialog bookMenu;

    /** Choosing several books; made with the list, gone with it. */
    @Nullable
    private BookSelection selection;

    /**
     * The toolbar's title is a switcher: the lists of the whole favorites (not a site's part of them), the
     * listening status of the history, or the downloads manager of Загруженные.
     */
    private boolean switcher;

    /** The bin of the toolbar empties the favourites: not offered on a shelf. */
    @Nullable
    private MenuItem clearItem;

    /** In its place on a shelf: downloads the shelf's books. */
    @Nullable
    private MenuItem downloadShelfItem;

    /** The subtitle the presenter set last (a filter); the history puts its period before it. */
    @NonNull
    private String lastSubtitle = "";

    public static FavoriteFragment newInstance(int title, int table) {
        FavoriteFragment fragment = new FavoriteFragment();
        Bundle args = new Bundle();
        args.putInt(ARG_TITLE, title);
        args.putInt(ARG_TABLE, table);
        fragment.setArguments(args);
        return fragment;
    }

    /** The favorites, the history or the downloads ({@code table}) narrowed to {@code source} (a source card's counter). */
    public static FavoriteFragment newInstance(int table, @NonNull Provider source) {
        FavoriteFragment fragment = newInstance(table == TABLE_HISTORY ? R.string.menu_history
                : table == TABLE_SAVED ? R.string.menu_saved : R.string.menu_favorite, table);
        fragment.requireArguments().putInt(ARG_SOURCE, source.sourceId);
        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        Log.d(TAG, "onCreate: called");
        super.onCreate(savedInstanceState);
        Bundle arg = getArguments();
        if (arg != null) {
            titleId = arg.getInt(ARG_TITLE, 0);
            table = arg.getInt(ARG_TABLE, 0);
        }
        mPresenter.onCreate(requireContext().getApplicationContext());

    }

    private final ActivityResultLauncher<Intent> searchActivityLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                Intent data = result.getData();
                String url = data == null ? null : data.getStringExtra("url");
                if (result.getResultCode() == Activity.RESULT_OK && url != null) {
                    // an author, series or collection chosen in the search opens as its listing
                    String tag = data.getStringExtra("tag");
                    mPresenter.openListing(url, data.getStringExtra("name"), tag == null ? "searchebleBooks" : tag);
                }
            });

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
            Bundle savedInstanceState) {
        binding = FragmentFavoriteBinding.inflate(inflater, container, false);
        if (table == TABLE_FAVORITE && !link.intertop.audiobooks.util.Tv.is(requireContext())) {
            binding.btnRecommendAi.setVisibility(View.VISIBLE);
            binding.btnRecommendAi.setOnClickListener(v -> {
                Shelves.Shelf shelf = Shelves.get(mPresenter.shelf());
                if (shelf != null) {
                    RecommendAiDialogFragment.show(getParentFragmentManager(), shelf);
                } else {
                    RecommendAiDialogFragment.show(getParentFragmentManager());
                }
            });
        }
        mListFocus.attach(ListFocus.isTv(requireContext()), savedInstanceState);

        MenuHost menuHost = requireActivity();
        menuHost.addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
                inflater.inflate(R.menu.favorite_options_menu, menu);
                MenuItem item = menu.findItem(R.id.app_bar_search);
                SharedPreferences pref = PreferenceManager
                        .getDefaultSharedPreferences(requireContext());

                Consts.setColorPrimeriTextInIconItemMenu(item, requireContext());

                if (pref.getBoolean("search_pref", false)) {
                    item.setActionView(null);
                    item.setOnMenuItemClickListener(menuItem -> {
                        showSearchActivity(Consts.MODEL_BOOKS);
                        return true;
                    });
                } else {
                    searchView = (SearchView) item.getActionView();
                    Objects.requireNonNull(searchView).setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                        @Override
                        public boolean onQueryTextChange(String s) {
                            getPresenter().onSearch(s);
                            return false;
                        }

                        @Override
                        public boolean onQueryTextSubmit(String s) {
                            return false;
                        }
                    });
                }


                if(table==TABLE_SAVED){
                    menu.findItem(R.id.saved).setVisible(false);
                    menu.findItem(R.id.saved_filter).setVisible(false);
                }

                if (table == TABLE_FAVORITE || table == TABLE_SAVED) {
                    menu.findItem(R.id.order).setVisible(true);
                    menu.findItem(R.id.filter).setVisible(true);
                    setColorPrimeriTextInIconItemMenu(
                            menu.findItem(R.id.order), requireContext());
                    String sort = pref.getString("pref_sort_favorite", getString(R.string.sort_value_date));
                    setColorPrimeriTextInIconItemMenu(
                            menu.findItem(R.id.filter), requireContext());

                    if (getString(R.string.sort_value_name).equals(sort)) {
                        menu.findItem(R.id.name).setChecked(true);
                    } else if (getString(R.string.sort_value_genre).equals(sort)) {
                        menu.findItem(R.id.genre).setChecked(true);
                    } else if (getString(R.string.sort_value_autor).equals(sort)) {
                        menu.findItem(R.id.autor).setChecked(true);
                    } else if (getString(R.string.sort_value_artist).equals(sort)) {
                        menu.findItem(R.id.artist).setChecked(true);
                    } else if (getString(R.string.sort_value_series).equals(sort)) {
                        menu.findItem(R.id.series).setChecked(true);
                    } else if (getString(R.string.sort_value_saved).equals(sort)&&table!=TABLE_SAVED){
                        menu.findItem(R.id.saved).setChecked(true);
                    }else {
                        menu.findItem(R.id.date).setChecked(true);
                    }
                    MenuItem picked = menu.findItem(mPresenter.getSortId()); // the order picked here stays
                    if (picked != null && picked.isVisible()) {
                        picked.setChecked(true);
                    }
                }

                setColorPrimeriTextInIconItemMenu(menu.findItem(R.id.app_bar_search), requireContext());

                if (table == TABLE_HISTORY) {
                    // the source filter only: a source card opens the history narrowed to its site
                    MenuItem filter = menu.findItem(R.id.filter);
                    filter.setVisible(true);
                    setColorPrimeriTextInIconItemMenu(filter, requireContext());
                    for (int id : new int[]{R.id.genre_filter, R.id.autor_filter, R.id.artist_filter,
                            R.id.series_filter, R.id.saved_filter}) {
                        menu.findItem(id).setVisible(false);
                    }
                    MenuItem period = menu.findItem(R.id.history_period);
                    period.setVisible(true);
                    setColorPrimeriTextInIconItemMenu(period, requireContext());
                    menu.findItem(HistoryFilter.PERIOD_ITEMS[HistoryFilter.period(requireContext())])
                            .setChecked(true);
                }

                if (table == TABLE_FAVORITE || table == TABLE_HISTORY) {
                    MenuItem clear = menu.findItem(R.id.clear_list);
                    clearItem = clear;
                    downloadShelfItem = menu.findItem(R.id.download_shelf);
                    setColorPrimeriTextInIconItemMenu(clear, requireContext());
                    setColorPrimeriTextInIconItemMenu(downloadShelfItem, requireContext());
                    showShelfItems();
                }
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem item) {
                if (item.getItemId() == R.id.clear_list) {
                    confirmClear();
                    return true;
                }
                if (item.getItemId() == R.id.download_shelf) {
                    String shelf = mPresenter.shelf();
                    if (shelf != null) {
                        SeriesDownloader.askShelf(requireActivity(), shelf);
                    }
                    return true;
                }
                if (item.getItemId() == R.id.history_period) {
                    return true; // its submenu opens
                }
                int period = HistoryFilter.periodOf(item.getItemId());
                if (period >= 0) {
                    item.setChecked(true);
                    if (period != HistoryFilter.period(requireContext())) {
                        HistoryFilter.setPeriod(requireContext(), period);
                        setSubTitle(lastSubtitle);
                        mPresenter.reloadHistory();
                    }
                    return true;
                }
                mPresenter.onOptionsItemSelected(item.getItemId());
                item.setChecked(true);
                return true;
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);

        if (titleId != 0) {
            requireActivity().setTitle(titleId);
        }
        switcher = (table == TABLE_FAVORITE && !requireArguments().containsKey(ARG_SOURCE)) || table == TABLE_HISTORY
                || table == TABLE_SAVED;
        if (table == TABLE_HISTORY) {
            installHistorySwitcher();
        } else if (table == TABLE_SAVED) {
            installSavedSwitcher();
        } else if (switcher) {
            FavoritesSwitcher.install(this, FavoritesSwitcher.BOOKS);
        }
        setSubTitle(""); // the previous screen's subtitle; an active filter sets its own on view-state replay

        SharedPreferences pref = PreferenceManager
                .getDefaultSharedPreferences(requireContext());

        mAddapterBooks = new BooksListAddapter(pref.getBoolean("history_procent", true));
        binding.list.setAdapter(mAddapterBooks);
        selection = new BookSelection((MainActivity) requireActivity(), mAddapterBooks, this::confirmRemove,
                books -> ShelfDialog.pick(requireContext(), books, () -> {
                    if (selection != null) {
                        selection.finish();
                    }
                    shelvesChanged();
                }));
        mAddapterBooks.setListener((view, position) -> {
            if (selection != null && selection.isActive()) {
                selection.toggle(position);
            } else if (position != RecyclerView.NO_POSITION) {
                mPresenter.onBookItemClick(position);
            }
        });

        mAddapterBooks.setLongListener((view, position) -> {
            if (selection != null && selection.isActive()) {
                selection.toggle(position);
            } else if (position != RecyclerView.NO_POSITION) {
                mPresenter.onBookItemLongClick(position);
            }
        });

        binding.placeholder.placeholderRetry.setOnClickListener(v -> mPresenter.loadBooks());

        ItemTouchHelper.SimpleCallback simpleItemTouchCallback = new ItemTouchHelper.SimpleCallback(
                0, ItemTouchHelper.LEFT) {

            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView,
                    @NonNull RecyclerView.ViewHolder viewHolder,
                    @NonNull RecyclerView.ViewHolder target) {
                return false;
            }

            @Override
            public int getSwipeDirs(@NonNull RecyclerView recyclerView,
                    @NonNull RecyclerView.ViewHolder viewHolder) {
                return selection != null && selection.isActive() ? 0
                        : super.getSwipeDirs(recyclerView, viewHolder);
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                int position = viewHolder.getBindingAdapterPosition();
                BookPOJO book = mPresenter.bookAt(position);
                if (book != null && isOwnFiles(book)) {
                    mAddapterBooks.notifyItemChanged(position); // back in its place until the answer
                    confirmRemove(Collections.singletonList(book));
                } else if (book != null) {
                    mPresenter.onRemove(book);
                }
            }

            @Override
            public void onChildDraw(@NonNull Canvas c, @NonNull RecyclerView recyclerView,
                    @NonNull RecyclerView.ViewHolder viewHolder, float dX, float dY,
                    int actionState, boolean isCurrentlyActive) {
                new RecyclerViewSwipeDecorator.Builder(c, recyclerView, viewHolder, dX, dY,
                        actionState, isCurrentlyActive)
                        .addBackgroundColor(getAttributeColor(requireContext(), R.attr.deleteColor))
                        .addActionIcon(R.drawable.ic_delete_swipe)
                        .setIconHorizontalMargin(TypedValue.COMPLEX_UNIT_DIP, 24)
                        .create()
                        .decorate();
                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState,
                        isCurrentlyActive);
            }
        };

        ItemTouchHelper itemTouchHelper = new ItemTouchHelper(simpleItemTouchCallback);
        itemTouchHelper.attachToRecyclerView(binding.list);


        int orientation = this.getResources().getConfiguration().orientation;

        int isTablet = getResources().getInteger(R.integer.isTablet);

        if (isTablet == 0) {
            if (orientation == Configuration.ORIENTATION_PORTRAIT) {
                setLayoutManager();
            } else {
                setLayoutManager(2);
            }
        }
        if (isTablet > 0) {
            if (orientation == Configuration.ORIENTATION_PORTRAIT) {
                setLayoutManager(2);
            } else {
                setLayoutManager(3);
            }
        }
        return binding.getRoot();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        mListFocus.onSaveInstanceState(outState);
    }

    @Override
    public void onDestroyView() {
        mListFocus.onDestroyView();
        if (bookMenu != null) {
            bookMenu.dismiss();
            bookMenu = null;
        }
        if (selection != null) {
            selection.finish();
            selection = null;
        }
        if (mAddapterBooks != null) {
            mAddapterBooks.close();
        }
        mAddapterBooks = null;
        searchView = null;
        clearItem = null;
        downloadShelfItem = null;
        FavoritesSwitcher.uninstall(this);
        super.onDestroyView();
        binding = null;
    }

    @Override
    public void setLayoutManager(int count) {
        binding.list.setLayoutManager(new GridLayoutManager(this.getContext(), count));
        setItemDecoration(count);
    }

    @Override
    public void setLayoutManager() {
        binding.list.setLayoutManager(new LinearLayoutManager(this.getContext()));
        setItemDecoration(1);
    }

    @Override
    public void showData(@NonNull ArrayList<BookPOJO> bookPOJOS) {
        if (mAddapterBooks != null && binding != null) {
            String focused = mListFocus.beforeUpdate(binding.list);
            mAddapterBooks.setItem(bookPOJOS);
            mListFocus.afterUpdate(binding.list, focused, this);
        } else if (mAddapterBooks != null) {
            mAddapterBooks.setItem(bookPOJOS);
        }
        if (binding != null) {
            showShelves();
            showPlaceholder(!bookPOJOS.isEmpty() ? 0
                    : mPresenter.shelfIsEmpty() ? R.string.shelf_empty : R.string.list_empty, false);
        }
        if (selection != null) {
            selection.refresh();
        }
    }

    /**
     * The row of the shelves over the favourite books: «Все», every shelf and «+»; none until the user has made a
     * shelf. A long press on a shelf renames or deletes it. Rebuilt only when the shelves change, so that a remote
     * keeps its place in it.
     */
    private void showShelves() {
        if (table != TABLE_FAVORITE || requireArguments().containsKey(ARG_SOURCE)) {
            return;
        }
        String shown = mPresenter.shelf();
        showShelfItems();
        if (!link.intertop.audiobooks.util.Tv.is(requireContext())) {
            // on a shelf the same button asks about its books; an empty one gives nothing to ask by
            binding.btnRecommendAi.setText(shown == null ? R.string.recommend_ai_button : R.string.recommend_ai_shelf_button);
            binding.btnRecommendAi.setVisibility(mPresenter.shelfIsEmpty() ? View.GONE : View.VISIBLE);
        }
        List<Shelves.Shelf> shelves = Shelves.all();
        binding.shelvesScroll.setVisibility(shelves.isEmpty() ? View.GONE : View.VISIBLE);
        StringBuilder signature = new StringBuilder();
        for (Shelves.Shelf shelf : shelves) {
            signature.append(shelf.id).append(shelf.name).append('\n');
        }
        if (!signature.toString().equals(binding.shelves.getTag())) {
            binding.shelves.setTag(signature.toString());
            binding.shelves.removeAllViews();
            addShelfChip(getString(R.string.all), "").setOnClickListener(v -> chooseShelf(null));
            for (Shelves.Shelf shelf : shelves) {
                Chip chip = addShelfChip(shelf.name, shelf.id);
                chip.setOnClickListener(v -> chooseShelf(shelf.id));
                chip.setOnLongClickListener(v -> {
                    ShelfDialog.manage(requireActivity(), shelf, this::shelvesChanged);
                    return true;
                });
            }
            Chip plus = addShelfChip("+", null);
            plus.setCheckable(false);
            plus.setContentDescription(getString(R.string.shelf_new));
            plus.setOnClickListener(v -> ShelfDialog.create(requireContext(), this::chooseShelf));
        }
        for (int i = 0; i < binding.shelves.getChildCount(); i++) {
            Chip chip = (Chip) binding.shelves.getChildAt(i);
            boolean on = (shown == null ? "" : shown).equals(chip.getTag());
            if (on && !chip.isChecked()) {
                // a shelf just made may be past the edge
                binding.shelvesScroll.post(() -> chip.requestRectangleOnScreen(
                        new android.graphics.Rect(0, 0, chip.getWidth(), chip.getHeight())));
            }
            chip.setChecked(on);
        }
    }

    /** The toolbar's last icon: the bin of all the favourites, or the download of the open shelf. */
    private void showShelfItems() {
        boolean onShelf = mPresenter.shelf() != null;
        if (clearItem != null) {
            clearItem.setVisible(!onShelf);
        }
        if (downloadShelfItem != null) {
            downloadShelfItem.setVisible(onShelf && BookDownloader.available(requireContext()));
        }
    }

    private Chip addShelfChip(@NonNull String text, @Nullable String tag) {
        Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_review_source_chip, binding.shelves, false);
        chip.setText(text);
        chip.setTag(tag);
        chip.setCheckedIconVisible(false);
        // the chosen one filled with the palette's accent: a tint alone is faint on a dark screen, on a TV most of all
        Context context = requireContext();
        int accent = link.intertop.audiobooks.PaletteBinder.accent(context);
        int onAccent = androidx.core.graphics.ColorUtils.calculateLuminance(accent) > 0.18 ? 0xFF000000 : 0xFFFFFFFF;
        int[][] states = {{android.R.attr.state_checked}, {}};
        chip.setChipBackgroundColor(new android.content.res.ColorStateList(states,
                new int[]{accent, getAttributeColor(context, R.attr.backgroundItem)}));
        chip.setTextColor(new android.content.res.ColorStateList(states,
                new int[]{onAccent, getAttributeColor(context, R.attr.colorPrimaryText)}));
        binding.shelves.addView(chip);
        return chip;
    }

    private void chooseShelf(@Nullable String id) {
        if (binding == null) {
            return;
        }
        if (selection != null) {
            selection.finish();
        }
        if (Objects.equals(id, mPresenter.shelf())) {
            showShelves(); // the tap took the mark off the chosen one
            return;
        }
        mPresenter.showShelf(id);
    }

    /** The shelves or their books were changed here. */
    private void shelvesChanged() {
        if (binding != null) {
            mPresenter.loadBooks();
        }
    }

    /** The centred message instead of the list; {@code 0} hides it. */
    private void showPlaceholder(int message, boolean retry) {
        if (message == 0) {
            binding.placeholder.getRoot().setVisibility(View.GONE);
            return;
        }
        binding.placeholder.placeholderText.setText(message);
        binding.placeholder.placeholderRetry.setVisibility(retry ? View.VISIBLE : View.GONE);
        binding.placeholder.getRoot().setVisibility(View.VISIBLE);
    }

    @Override
    public void showError(boolean b) {
        if (binding == null) {
            return;
        }
        if (b) {
            showPlaceholder(R.string.error_load_data, true);
        } else if (binding.placeholder.placeholderRetry.getVisibility() == View.VISIBLE) {
            showPlaceholder(0, false);
        }
    }

    @Override
    public void updateFilter() {
        if (table == TABLE_SAVED) {
            installSavedSwitcher(); // whether there are own files to tell apart is known once the list is read
            setSubTitle(lastSubtitle);
        }
        if (searchView != null) {
            mPresenter.onSearch(searchView.getQuery().toString());
        }
    }


    @Override
    public void clearData() {
        if (mAddapterBooks != null) mAddapterBooks.clearItem();
    }

    @Override
    public void showToast(int message) {
        Toast.makeText(this.getContext(), getResources().getText(message),
                Toast.LENGTH_LONG).show();
    }

    @Override
    public void showToast(String message) {
        Toast.makeText(this.getContext(), message, Toast.LENGTH_LONG).show();
    }

    @Override
    public void showProgres(boolean b) {
        if (b) {
            binding.progressBarLayout.getRoot().setVisibility(View.VISIBLE);
        } else {
            binding.progressBarLayout.getRoot().setVisibility(View.GONE);
        }
    }

    @Override
    public void setSubTitle(@NotNull String text) {
        lastSubtitle = text;
        String shown = table == TABLE_HISTORY ? withPeriod(text) : text;
        if (switcher && FavoritesSwitcher.setSubtitle(this, shown)) {
            return;
        }
        MainActivity mainActivity = (MainActivity) getActivity();
        if (mainActivity != null) {
            Objects.requireNonNull(mainActivity.getSupportActionBar()).setSubtitle(shown);
        }
    }

    /** The history's subtitle: a period other than "За всё время" comes first ("За неделю · <сайт>"). */
    @NonNull
    private String withPeriod(@NonNull String text) {
        Context context = getContext();
        int period = context == null ? HistoryFilter.PERIOD_ALL : HistoryFilter.period(context);
        if (period == HistoryFilter.PERIOD_ALL) {
            return text;
        }
        String name = context.getString(HistoryFilter.PERIOD_TITLES[period]);
        return text.isEmpty() ? name : context.getString(R.string.history_subtitle, name, text);
    }

    /** The history's title: its listening status ("Слушаю ⌄"), a menu of the four. */
    private void installHistorySwitcher() {
        Context context = requireContext();
        int status = HistoryFilter.status(context);
        String[] names = new String[HistoryFilter.STATUS_TITLES.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = context.getString(HistoryFilter.STATUS_TITLES[i]);
        }
        FavoritesSwitcher.install(this, R.drawable.ic_menu_history, names[status],
                context.getString(R.string.history_switcher_desc, names[status]),
                (activity, anchor, arrow) -> FavoritesSwitcher.choose(activity, anchor, arrow, names, status,
                        chosen -> {
                            if (binding == null || chosen == status) {
                                return;
                            }
                            HistoryFilter.setStatus(context, chosen);
                            installHistorySwitcher();
                            setSubTitle(lastSubtitle);
                            mPresenter.reloadHistory();
                        }));
    }

    /**
     * The title of Загруженные: "⬇ Загруженные ⌄", a menu of all books, the app's downloads and the user's own (only
     * while there are some), and the progress of the downloads (ClearSavedActivity).
     */
    private void installSavedSwitcher() {
        Context context = requireContext();
        int kind = mPresenter.savedFilter();
        int kinds = mPresenter.offersSavedFilter() ? SavedFilter.TITLES.length : 1;
        String[] names = new String[kinds + 1];
        for (int i = 0; i < kinds; i++) {
            names[i] = context.getString(SavedFilter.TITLES[i]);
        }
        names[kinds] = context.getString(R.string.downloads_manager);
        String title = context.getString(kind == SavedFilter.ALL ? R.string.menu_saved : SavedFilter.TITLES[kind]);
        FavoritesSwitcher.install(this, R.drawable.ic_menu_saved, title,
                context.getString(R.string.saved_switcher_desc, title),
                (activity, anchor, arrow) -> FavoritesSwitcher.choose(activity, anchor, arrow, names, kind, chosen -> {
                    if (binding == null || chosen == kind) {
                        return;
                    }
                    if (chosen == kinds) {
                        ClearSavedActivity.startActivity(activity); // as Settings → Загрузки → Ход загрузок does
                        return;
                    }
                    SavedFilter.set(context, chosen);
                    installSavedSwitcher();
                    mPresenter.reloadSaved();
                }));
    }

    @Override
    public void showFragment(@NonNull Fragment fragment, @NonNull String tag) {
        MainActivity activity = (MainActivity) getActivity();
        if (activity != null) {
            activity.showFragment(fragment, tag);
        }
    }

    private void confirmClear() {
        int message = table != TABLE_HISTORY ? R.string.confirm_clear_favorite
                : HistoryFilter.active(requireContext()) ? R.string.history_confirm_clear_shown
                : R.string.confirm_clear_history;
        confirmClear(requireContext(), titleId != 0 ? titleId : R.string.app_name, message,
                () -> mPresenter.clearAll());
    }

    /**
     * Asks before emptying a list; "Yes" counts down {@link #CLEAR_CONFIRM_DELAY_S} seconds before it can be
     * pressed, so a stray tap on the toolbar icon clears nothing.
     */
    static void confirmClear(@NonNull Context context, int title, int message, @NonNull Runnable clear) {
        confirmClear(context, context.getString(title), context.getString(message), clear);
    }

    private static void confirmClear(@NonNull Context context, @NonNull String title, @NonNull String message,
            @NonNull Runnable clear) {
        final String yes = context.getString(R.string.yes);
        final AlertDialog dialog = new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(context)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(yes, (d, which) -> clear.run())
                .setNegativeButton(R.string.cancel, null)
                .show();
        final Button button = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        button.setEnabled(false);
        button.post(new Runnable() {
            private int left = CLEAR_CONFIRM_DELAY_S;

            @Override
            public void run() {
                if (!dialog.isShowing()) {
                    return;
                }
                if (left > 0) {
                    // the dialog's context: the fragment may have left the screen while the dialog stays
                    button.setText(dialog.getContext().getString(R.string.yes_countdown, yes, left--));
                    button.postDelayed(this, 1000);
                } else {
                    button.setText(yes);
                    button.setEnabled(true);
                }
            }
        });
    }

    /** In Загруженные: removing the book erases the user's own files, which nothing brings back. */
    private boolean isOwnFiles(@NonNull BookPOJO book) {
        return table == TABLE_SAVED && DeletionPlanner.isImportedBook(book.getUrl());
    }

    /** Asks once for all of {@code books}; the user's own files take the delayed "Yes" of emptying a list. */
    private void confirmRemove(@NonNull List<BookPOJO> books) {
        if (books.isEmpty()) {
            return;
        }
        int own = 0;
        for (BookPOJO book : books) {
            own += isOwnFiles(book) ? 1 : 0;
        }
        String title = getString(mPresenter.shelf() != null ? R.string.shelf_take_off_several
                : table == TABLE_FAVORITE ? R.string.remove_books_favorite
                : table == TABLE_HISTORY ? R.string.remove_books_history : R.string.remove_books, books.size());
        String message = table != TABLE_SAVED ? "" : own == 0 ? getString(R.string.remove_books_downloaded)
                : own == books.size() ? getString(R.string.remove_books_own)
                : getString(R.string.remove_books_mixed, own);
        if (books.size() == 1) {
            message = message.isEmpty() ? books.get(0).getName() : books.get(0).getName() + "\n\n" + message;
        }
        final java.util.function.Consumer<Boolean> removeBooks = shelfOnly -> {
            if (selection != null) {
                selection.finish();
            }
            mPresenter.removeAll(books, shelfOnly);
        };
        final Runnable remove = () -> removeBooks.accept(false);
        if (mPresenter.shelf() != null) {
            new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(requireContext())
                    .setTitle(title)
                    .setMessage(message.isEmpty() ? null : message)
                    .setPositiveButton(R.string.shelf_take_off, (d, which) -> removeBooks.accept(true))
                    .setNeutralButton(R.string.remove_favorite, (d, which) -> remove.run())
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return;
        }
        if (own > 0) {
            confirmClear(requireContext(), title, message, remove);
            return;
        }
        new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(requireContext())
                .setTitle(title)
                .setMessage(message.isEmpty() ? null : message)
                .setPositiveButton(R.string.remove, (d, which) -> remove.run())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** The swiped book is gone from the list; it is deleted unless "undo" is tapped before the bar leaves (UI-10). */
    @Override
    public void showUndoRemove(@NonNull BookPOJO book) {
        if (binding == null) {
            mPresenter.commitRemove();
            return;
        }
        Bars.make(binding.getRoot(), mPresenter.leavesShelfOnly() ? R.string.shelf_taken_off
                : R.string.book_removed, Snackbar.LENGTH_LONG)
                .setAction(R.string.undo, v -> mPresenter.undoRemove())
                .addCallback(new BaseTransientBottomBar.BaseCallback<Snackbar>() {
                    @Override
                    public void onDismissed(Snackbar transientBottomBar, int event) {
                        if (event != DISMISS_EVENT_ACTION) {
                            // this bar's book only: a newer swipe's bar replaced it and offers its own undo
                            mPresenter.commitRemove(book);
                        }
                    }
                })
                .show();
    }

    @Override
    public void showFilterValues(int filterId, @NonNull ArrayList<String> values) {
        if (binding == null) {
            return;
        }
        PopupMenu popupMenu = new PopupMenu(requireContext(), binding.view, Gravity.END);
        popupMenu.getMenu().add(1, 0, 0, R.string.all);
        for (int i = 0; i < values.size(); i++) {
            popupMenu.getMenu().add(1, i + 1, 0, values.get(i));
        }
        popupMenu.setOnMenuItemClickListener(item -> {
            int index = item.getItemId();
            mPresenter.onFilterSelected(filterId, index == 0 ? null : values.get(index - 1));
            return true;
        });
        link.intertop.audiobooks.util.TvMenu.show(requireContext(), popupMenu);
    }

    @SuppressLint("InflateParams")
    @Override
    public void showBookMenu(@NonNull BookPOJO book) {
        if (bookMenu != null) {
            bookMenu.dismiss();
        }
        View layout = getLayoutInflater().inflate(R.layout.bootom_sheet_books_menu, null);
        final BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        dialog.setContentView(layout);
        bookMenu = dialog;
        dialog.setOnDismissListener(d -> {
            if (bookMenu == dialog) {
                bookMenu = null;
            }
        });

        TextView open = layout.findViewById(R.id.open);
        TextView add = layout.findViewById(R.id.addFavorite);
        TextView remove = layout.findViewById(R.id.removeFavorite);
        TextView genre = layout.findViewById(R.id.genre);
        TextView author = layout.findViewById(R.id.author);
        TextView artist = layout.findViewById(R.id.artist);
        TextView series = layout.findViewById(R.id.series);

        ImageView imageView = layout.findViewById(R.id.imageView);
        Drawable mask = ParentalControl.coverMask(imageView.getContext(), book);
        if (mask != null) {
            imageView.setImageDrawable(mask);
        } else if (DefaultCover.replaces(CustomCover.of(book))) {
            imageView.setImageDrawable(DefaultCover.drawable(imageView.getContext(), book.getUrl()));
        } else {
            Picasso.get()
                    .load(CustomCover.of(book))
                    .error(android.R.drawable.ic_menu_gallery)
                    .placeholder(android.R.drawable.ic_menu_gallery)
                    .into(imageView);
        }

        TextView title = layout.findViewById(R.id.title);
        title.setText(book.getName());

        TextView authorName = layout.findViewById(R.id.authorName);
        if (book.getAutor() != null) {
            authorName.setText(link.intertop.audiobooks.policy.PersonNames.show(book.getAutor()));
            authorName.setVisibility(View.VISIBLE);
        } else {
            authorName.setVisibility(View.GONE);
        }

        add.setVisibility(View.GONE);
        remove.setVisibility(View.VISIBLE);
        // on a shelf: off it only, or out of the favourites altogether
        boolean onShelf = mPresenter.shelf() != null;
        remove.setText(onShelf ? R.string.remove_favorite : R.string.remove);
        TextView takeOff = layout.findViewById(R.id.takeOffShelf);
        takeOff.setVisibility(onShelf ? View.VISIBLE : View.GONE);
        takeOff.setOnClickListener(view1 -> {
            dialog.dismiss();
            mPresenter.onRemove(book);
        });
        remove.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_minus_circle, 0, 0, 0);

        open.setOnClickListener(view1 -> {
            dialog.dismiss();
            mPresenter.open(book);
        });

        remove.setOnClickListener(view1 -> {
            dialog.dismiss();
            if (isOwnFiles(book)) {
                confirmRemove(Collections.singletonList(book));
            } else if (onShelf) {
                mPresenter.removeFromFavorites(book);
            } else {
                mPresenter.onRemove(book);
            }
        });

        TextView several = layout.findViewById(R.id.selectSeveral);
        several.setVisibility(View.VISIBLE);
        several.setOnClickListener(view1 -> {
            dialog.dismiss();
            if (selection != null) {
                selection.start(book);
            }
        });

        genre.setVisibility(book.getUrlGenre() != null ? View.VISIBLE : View.GONE);
        genre.setOnClickListener(view1 -> {
            dialog.dismiss();
            mPresenter.onMenuGenre(book.getUrlGenre(), book.getGenre());
        });

        author.setVisibility(book.getUrlAutor() != null ? View.VISIBLE : View.GONE);
        author.setOnClickListener(view1 -> {
            dialog.dismiss();
            mPresenter.onMenuAutor(book.getUrlAutor(), book.getAutor());
        });

        artist.setVisibility(book.getUrlArtist() != null ? View.VISIBLE : View.GONE);
        artist.setOnClickListener(view1 -> {
            dialog.dismiss();
            mPresenter.onMenuArtist(book.getUrlArtist(), book.getArtist());
        });

        series.setVisibility(book.getSeries() != null && book.getUrlSeries() != null ? View.VISIBLE : View.GONE);
        series.setOnClickListener(view12 -> {
            dialog.dismiss();
            mPresenter.onMenuSeries(book.getUrlSeries(), book.getSeries());
        });
        BookSheetPeople.bind(layout, book); // the stars of the author and reader rows, once their visibility is set
        BookSheetDownload.bind(layout, book, dialog);
        ShelfDialog.bindRow(layout, book, dialog, this::shelvesChanged);
        link.intertop.audiobooks.dialogs.BookNoteDialogFragment.bindRow(layout, book.getUrl(), dialog);
        dialog.show();
        link.intertop.audiobooks.PaletteBinder.forRemote(dialog, layout);
    }

    protected FavoritePresenter getPresenter() {
        return mPresenter;
    }

    /** The lists changed behind this screen while it shows them. */
    private final BroadcastReceiver changed = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            mPresenter.loadBooks();
        }
    };

    @Override
    public void onPause() {
        requireContext().unregisterReceiver(changed);
        super.onPause();
        mListFocus.onPause(binding == null ? null : binding.list);
    }

    @Override
    public void onResume() {
        super.onResume();
        mListFocus.onResume(true); // loadBooks below
        ContextCompat.registerReceiver(requireContext(), changed, new IntentFilter(BooksDBModel.ACTION_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        long parentalVersion = ParentalControl.version(requireContext());
        if (parentalVersion != mParentalVersion && mAddapterBooks != null) {
            mAddapterBooks.refreshItem();
        }
        mParentalVersion = parentalVersion;
        MainActivity activity = (MainActivity) getActivity();
        if (activity != null) {
            NavigationView navigationView = activity.getNavigationView();
            switch (table) {
                case TABLE_FAVORITE:
                    if (navigationView != null) {
                        navigationView.setCheckedItem(R.id.nav_favorite);
                    } else {
                        activity.highlightNav(R.id.layout_nav_favorite);
                    }
                    break;
                case TABLE_HISTORY:
                    if (navigationView != null) {
                        navigationView.setCheckedItem(R.id.nav_history);
                    } else {
                        activity.highlightNav(R.id.layout_nav_history);
                    }
                    break;
                case TABLE_SAVED:
                    if (navigationView != null) {
                        navigationView.setCheckedItem(R.id.nav_saved);
                    } else {
                        activity.highlightNav(R.id.layout_nav_saved);
                    }
                    break;
            }
        }
        mPresenter.loadBooks();
    }

    @Override
    public void showBooksActivity(@NotNull @NonNull BookPOJO bookPOJO) {
        BookActivity.startNewActivity(requireContext(), bookPOJO);
    }

    private void setItemDecoration(int count) {
        int spacing = (int) getResources().getDimension(R.dimen.recycler_item_margin);
        boolean includeEdge = true;
        binding.list.addItemDecoration(new GridSpacingItemDecoration(count, spacing, includeEdge));
    }

    @ProvidePresenter
    FavoritePresenter provide() {
        Bundle arg = getArguments();
        Provider source = null;
        if (arg != null) {
            table = arg.getInt(ARG_TABLE, 0);
            source = Provider.ofSource(arg.getInt(ARG_SOURCE, -1));
        }
        return new FavoritePresenter(table, source);
    }

    @Override
    public void showSearchActivity(int modelId) {
        Intent intent = new Intent(getContext(), SearchableActivity.class);
        intent.putExtra(Consts.ARG_MODEL, modelId);
        searchActivityLauncher.launch(intent);
    }
}
