package link.intertop.audiobooks.fragment;

import link.intertop.audiobooks.Bars;
import static android.content.Context.UI_MODE_SERVICE;
import static link.intertop.audiobooks.Consts.MODEL_ARTIST;
import static link.intertop.audiobooks.Consts.MODEL_AUTOR;
import static link.intertop.audiobooks.Consts.MODEL_BOOKS;
import static link.intertop.audiobooks.Consts.MODEL_GENRE;
import static link.intertop.audiobooks.Consts.setColorPrimeriTextInIconItemMenu;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.UiModeManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.SubMenu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SearchView;
import androidx.core.view.MenuCompat;
import androidx.core.view.MenuHost;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.arellomobile.mvp.MvpAppCompatFragment;
import com.arellomobile.mvp.presenter.InjectPresenter;
import com.arellomobile.mvp.presenter.ProvidePresenter;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.GridSpacingItemDecoration;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.activity.BookActivity;
import link.intertop.audiobooks.activity.MainActivity;
import link.intertop.audiobooks.activity.SearchableActivity;
import link.intertop.audiobooks.activity.SourceActivity;
import link.intertop.audiobooks.adapter.BooksListAddapter;
import link.intertop.audiobooks.adapter.ListFocus;
import link.intertop.audiobooks.adapter.GenreListAddapter;
import link.intertop.audiobooks.databinding.DialogDurationFilterBinding;
import link.intertop.audiobooks.databinding.FragmentBooksBinding;
import link.intertop.audiobooks.interface_pacatge.books.BooksView;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.GenrePOJO;
import link.intertop.audiobooks.dialogs.EraDialog;
import link.intertop.audiobooks.policy.Era;
import link.intertop.audiobooks.policy.ParentalControl;
import link.intertop.audiobooks.presenter.BooksPresenter;
import link.intertop.audiobooks.search.Genre;
import link.intertop.audiobooks.search.GenrePicks;
import link.intertop.audiobooks.search.GenreSort;
import link.intertop.audiobooks.search.ListingFilters;
import link.intertop.audiobooks.search.ListingFilters.Duration;
import link.intertop.audiobooks.search.PeopleIndex;
import link.intertop.audiobooks.activity.ActivityCookies;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.search.Sources;
import link.intertop.audiobooks.source.Sort;
import com.google.android.material.navigation.NavigationView;
import com.google.android.material.slider.RangeSlider;
import com.google.android.material.snackbar.Snackbar;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;


public class BooksFragment extends MvpAppCompatFragment implements BooksView {
    private static final String TAG = "BooksFragment";
    /** Set by the drawer's «Поиск»: the catalog opens its search screen at once, once. */
    public static final String ARG_OPEN_SEARCH = "open_search";
    private static final String ARG_URL = "url";
    private static final String ARG_TITLE = "title";
    private static final String ARG_SUB_TITLE = "sub_title";
    private static final String ARG_SUB_TITLE_STRING = "sub_title_string";
    private static final String ARG_MODEL = "model_id";
    /** A genre list narrowed to the site genres that name this {@link Genre#name()} (Избранное → Жанры). */
    private static final String ARG_GENRE = "genre";
    /** The filter-bar period, kept next to the URL it rewrote ({@link #rememberUrl}). */
    private static final String ARG_PERIOD = "period";
    /** The URL the listing was opened on, never rewritten: MainActivity tells a re-tapped root by it. */
    public static final String ARG_OPENED_URL = "opened_url";
    /** The labels of {@link Duration#PRESETS}, in that order. */
    private static final int[] DURATION_PRESET_LABELS = {R.string.duration_any, R.string.duration_under_30m,
            R.string.duration_30m_1h, R.string.duration_1h_2h, R.string.duration_over_2h};


    @InjectPresenter
    BooksPresenter mPresenter;

    private BooksListAddapter mAddapterBooks;
    /** The parental-control version the visible covers were bound with. */
    private long mParentalVersion;

    private GenreListAddapter mAddapterGenre;

    private FragmentBooksBinding binding;

    private int titleId;
    private int subTitleId;
    private String subTitleString;
    private int modelID;
    private String mUrl;

    private boolean isTelevision;

    /** A TV remote's row, kept across reloads and back from the screens this list opens. */
    private final ListFocus mListFocus = new ListFocus();

    private MenuProvider mMenuProvider;

    /** The filter state last shown: the toolbar's filter item is prepared from it. */
    private ListingFilters.Bar mBar = ListingFilters.Bar.HIDDEN;


    public static BooksFragment newInstance(@NonNull String url, int title, int modelID) {
        BooksFragment fragment = new BooksFragment();
        if (url == null || url.isEmpty()) {
            throw new IllegalArgumentException(
                    "Variable 'url' contains not url");
        }
        Bundle args = new Bundle();
        args.putString(ARG_URL, url);
        args.putString(ARG_OPENED_URL, url);
        args.putInt(ARG_TITLE, title);
        args.putInt(ARG_MODEL, modelID);
        fragment.setArguments(args);
        return fragment;
    }

    public static BooksFragment newInstance(@NonNull String url, int title, int subTitle,
            int modelID) {
        BooksFragment fragment = new BooksFragment();
        if (url == null || url.isEmpty()) {
            throw new IllegalArgumentException(
                    "Variable 'url' contains not url");
        }
        Bundle args = new Bundle();
        args.putString(ARG_URL, url);
        args.putString(ARG_OPENED_URL, url);
        args.putInt(ARG_TITLE, title);
        args.putInt(ARG_SUB_TITLE, subTitle);
        args.putInt(ARG_MODEL, modelID);
        fragment.setArguments(args);
        return fragment;
    }

    public static BooksFragment newInstance(@NonNull String url, int title, String subTitle,
            int modelID) {
        BooksFragment fragment = new BooksFragment();
        if (url == null || url.isEmpty()) {
            throw new IllegalArgumentException(
                    "Variable 'url' contains not url");
        }
        Bundle args = new Bundle();
        args.putString(ARG_URL, url);
        args.putString(ARG_OPENED_URL, url);
        args.putInt(ARG_TITLE, title);
        args.putString(ARG_SUB_TITLE_STRING, subTitle);
        args.putInt(ARG_MODEL, modelID);
        fragment.setArguments(args);
        return fragment;
    }

    /** The site's genre list at {@code url} narrowed to those that name {@code genre}, titled {@code title}. */
    public static BooksFragment newInstance(@NonNull String url, @NonNull Genre genre, @NonNull String title) {
        BooksFragment fragment = newInstance(url, R.string.menu_genre, title, Consts.MODEL_GENRE);
        fragment.requireArguments().putString(ARG_GENRE, genre.name());
        return fragment;
    }

    @SuppressLint("UnsafeOptInUsageError")
    @Override
    public void onCreate(Bundle savedInstanceState) {
        Log.d(TAG, "onCreate: called");
        super.onCreate(savedInstanceState);
        Bundle arg = getArguments();
        String url = "";
        if (arg != null) {
            url = arg.getString(ARG_URL, "");
            titleId = arg.getInt(ARG_TITLE, 0);
            subTitleId = arg.getInt(ARG_SUB_TITLE, 0);
            subTitleString = arg.getString(ARG_SUB_TITLE_STRING, "");
            modelID = arg.getInt(ARG_MODEL, -1);
        }
        if (url.isEmpty()) {
            throw new IllegalArgumentException("Variable 'url' contains not url");
        }
        if (modelID == -1) {
            throw new IllegalArgumentException("Illegal model id");
        }
        mUrl = url;


    }

    /** The browser check of a site that refused the list: passed, the list loads again. */
    private final ActivityResultLauncher<Intent> siteCheckLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && mPresenter != null) {
                    mPresenter.onRefresh();
                }
            });

    private final ActivityResultLauncher<Intent> searchActivityLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK) {
                    Intent data = result.getData();
                    if (data != null) {
                        mPresenter.onActivityResult(data);
                    }
                }
            });


    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
            Bundle savedInstanceState) {

        binding = FragmentBooksBinding.inflate(inflater, container, false);

        UiModeManager uiModeManager = (UiModeManager) requireContext().getApplicationContext().getSystemService(UI_MODE_SERVICE);
        isTelevision = (uiModeManager != null && uiModeManager.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION);
        mListFocus.attach(isTelevision, savedInstanceState);


        MenuHost menuHost = requireActivity();
        mMenuProvider = new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {


                menu.clear();

                Provider provider = Provider.ofUrl(mUrl); // null for an unknown host: no sorts
                String listing = Url.canonical(mUrl); // as the presenter lists it
                inflater.inflate(R.menu.books_source_options_menu, menu);
                if (provider != null) {
                    fillOrderMenu(menu, provider.parser.sorts(listing));
                }

                if (modelID != Consts.MODEL_BOOKS ? !isSectionRoot() : mUrl.contains("reader") || mUrl.contains("author")
                        || mUrl.contains("genre") || mUrl.contains("serie") || mUrl.contains("performer")
                        || mUrl.contains("narrator") || mUrl.contains("xfsearch") || mUrl.contains("/tags/")
                        || mUrl.contains("zhanr")) {
                    MenuItem sourceItem = menu.findItem(R.id.source);
                    if (sourceItem != null) sourceItem.setVisible(false);
                    mSourceChoice = false;
                } else {
                    mSourceChoice = true;
                    setColorPrimeriTextInIconItemMenu(menu.findItem(R.id.source), requireContext());
                }

                boolean noSort = provider == null || !provider.parser.hasSort(listing);
                if (modelID == Consts.MODEL_GENRE) {
                    fillGenreSortMenu(menu);
                    setGenreSearch(menu.findItem(R.id.app_bar_search));
                } else if (modelID == Consts.MODEL_AUTOR || modelID == Consts.MODEL_ARTIST) {
                    fillGenreSortMenu(menu);
                    if (PeopleIndex.isBuiltIn(mUrl)) {
                        setGenreSearch(menu.findItem(R.id.app_bar_search)); // the whole list is here
                    }
                } else if (modelID != Consts.MODEL_BOOKS || noSort) {
                    MenuItem orderItem = menu.findItem(R.id.order);
                    if (orderItem != null) orderItem.setVisible(false);
                } else {
                    setColorPrimeriTextInIconItemMenu(menu.findItem(R.id.order), requireContext());
                }



                setColorPrimeriTextInIconItemMenu(menu.findItem(R.id.app_bar_search), requireContext());
                fillFilterMenu(menu);
                            }

                            @Override
                            public void onPrepareMenu(@NonNull Menu menu) {
                prepareFilterMenu(menu);
                MenuItem genreSort = menu.findItem(GENRE_SORT_ITEM_BASE + getPresenter().getGenreSort().ordinal());
                if (genreSort != null) {
                    genreSort.setChecked(true);
                }
                            }

                            @Override
                            public boolean onMenuItemSelected(@NonNull MenuItem item) {
                if (item.getActionView() instanceof SearchView) {
                    return false; // a genre list's search opens in the toolbar
                }
                if (item.getGroupId() == R.id.genre_sort_group) {
                    item.setChecked(true);
                    getPresenter().onGenreSortSelected(GenreSort.values()[item.getItemId() - GENRE_SORT_ITEM_BASE]);
                } else if (item.getItemId() == R.id.source) {
                    showSourceMenu();
                } else if (!onFilterItemSelected(item)) {
                    getPresenter().onOptionItemSelected(item.getItemId());
                }
                return true;
            }
        };
        menuHost.addMenuProvider(mMenuProvider, getViewLifecycleOwner(), Lifecycle.State.RESUMED);


        if (titleId != 0) {
            requireActivity().setTitle(titleId);
        }
        ActionBar toolbar = ((AppCompatActivity) requireActivity()).getSupportActionBar();
        // the site is named here once instead of on every card; a TV's cards name it themselves
        Provider listed = modelID == Consts.MODEL_BOOKS && !isTelevision ? Provider.ofUrl(mUrl) : null;
        if (toolbar != null) {
            String line = !subTitleString.isEmpty() ? subTitleString : subTitleId != 0 ? getString(subTitleId) : "";
            toolbar.setSubtitle(listed == null ? line : line.isEmpty() ? listed.title : line + " · " + listed.title);
        }

        switch (modelID) {
            case Consts.MODEL_BOOKS:
                mAddapterBooks = new BooksListAddapter();
                if (listed != null && toolbar != null) {
                    mAddapterBooks.setOneSite();
                }
                binding.list.setAdapter(mAddapterBooks);
                break;
            case Consts.MODEL_GENRE:
            case Consts.MODEL_AUTOR:
            case Consts.MODEL_ARTIST:
                mAddapterGenre = new GenreListAddapter();
                if (modelID == Consts.MODEL_GENRE) {
                    Bundle arg = getArguments();
                    mAddapterGenre.showGenreStars(GenrePicks.genre(arg != null ? arg.getString(ARG_GENRE) : null));
                } else {
                    mAddapterGenre.showStars(modelID == Consts.MODEL_AUTOR
                            ? FavoritePeople.AUTHOR : FavoritePeople.READER);
                }
                binding.list.setAdapter(mAddapterGenre);
                break;
        }


        binding.placeholder.placeholderRetry.setOnClickListener(v -> {
            Provider site = Provider.ofUrl(mUrl);
            if (mCheckUrl != null && site != null) {
                siteCheckLauncher.launch(ActivityCookies.intent(requireContext(), site, mCheckUrl, false));
                return;
            }
            mListFocus.onButtonPressed(binding.list);
            getPresenter().onRetry();
        });
        binding.placeholder.placeholderOther.setOnClickListener(v -> showSourceMenu());
        binding.placeholder.placeholderReport.setOnClickListener(v -> {
            if (mReport != null) {
                link.intertop.audiobooks.dialogs.ReportDialogFragment.open(getParentFragmentManager(), mReport);
            }
        });

        if (isTelevision){
            binding.refresh.setEnabled(false);
        }else {
            binding.refresh.setOnRefreshListener(() -> getPresenter().onRefresh());
        }

        binding.durationChip.setOnClickListener(v -> getPresenter().onDurationChipClick());
        binding.durationChip.setCloseIconContentDescription(getString(R.string.filter_clear));
        binding.durationChip.setOnCloseIconClickListener(v -> getPresenter().onDurationSelected(Duration.ANY));
        binding.eraChip.setOnClickListener(v -> getPresenter().onEraClick());
        binding.eraChip.setCloseIconContentDescription(getString(R.string.filter_clear));
        binding.eraChip.setOnCloseIconClickListener(v -> getPresenter().onEraSelected(Era.ANY));
        binding.filterMore.setOnClickListener(v -> getPresenter().onFilterMore());
        binding.hiddenMore.setOnClickListener(v -> getPresenter().onFilterMore());
        binding.hiddenToggle.setOnClickListener(v -> getPresenter().onHiddenToggle());

        binding.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);
                if (modelID == Consts.MODEL_GENRE) {
                    return;
                }
                if (dy > 0) {
                    int lastVisible = ((LinearLayoutManager) Objects.requireNonNull(
                            recyclerView.getLayoutManager())).findLastVisibleItemPosition();
                    if (lastVisible > getCount() - 15) {
                        getPresenter().loadOnScroll();
                    }
                } else if (dy == 0) {
                    fillScreen(); // a layout changed the visible range: a page came, the view came back, a resize
                }
            }
        });

        if (mAddapterGenre != null) {
            mAddapterGenre.setClickListner(
                    (view1, position) -> mPresenter.onGenreItemClick(view1, position));
        }

        if (mAddapterBooks != null) {
            mAddapterBooks.setListener(this::onItemSelected);

            mAddapterBooks.setLongListener(
                    (view13, position) -> mPresenter.onBookItemLongClick(view13, position,
                            getLayoutInflater()));
        }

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
    public void onPause() {
        super.onPause();
        mListFocus.onPause(binding == null ? null : binding.list);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        mListFocus.onSaveInstanceState(outState);
    }

    @Override
    public void onDestroyView() {
        if (mSkeletonPulse != null) {
            mSkeletonPulse.cancel(); // endless: it would hold the views of a screen that is gone
            mSkeletonPulse = null;
        }
        mListFocus.onDestroyView();
        if (mRouteOffer != null) {
            mRouteOffer.dismiss(); // it would outlive the screen on the activity's layout
            mRouteOffer = null;
        }
        if (mAddapterBooks != null) {
            mAddapterBooks.close();
        }
        mAddapterBooks = null;
        mAddapterGenre = null;
        super.onDestroyView();
        binding = null;
    }

    /**
     * This list is the drawer's «Жанры», «Авторы» or «Исполнители» of the catalog source, not a list opened from
     * another screen: the source can be switched from it, as from «Аудиокниги».
     */
    private boolean isSectionRoot() {
        Provider source = Provider.current();
        Bundle args = getArguments();
        if (source == null || args != null && args.getString(ARG_GENRE) != null) {
            return false;
        }
        return mUrl.equals(modelID == Consts.MODEL_GENRE ? source.sections
                : modelID == Consts.MODEL_AUTOR ? source.authors : source.performers);
    }

    /** After a source switch: the same drawer section of the new source. */
    @Override
    public void recreate() {
        if (getActivity() == null) return;
        int section = modelID == Consts.MODEL_GENRE ? Consts.FRAGMENT_GENRE
                : modelID == Consts.MODEL_AUTOR ? Consts.FRAGMENT_AUTOR
                : modelID == Consts.MODEL_ARTIST ? Consts.FRAGMENT_ARTIST
                : titleId == R.string.menu_top ? Consts.FRAGMENT_TOP
                : Consts.FRAGMENT_AUDIOBOOK;
        MainActivity.restartOnCatalog(getActivity(), section);
    }

    @Override
    public void showBooksActivity(@NotNull @NonNull BookPOJO bookPOJO) {
        BookActivity.startNewActivity(requireContext(), bookPOJO);
    }

    @ProvidePresenter
    BooksPresenter provideBookPresenter() {
        Bundle arg = getArguments();
        String url = "";
        if (arg != null) {
            url = arg.getString(ARG_URL, "");
            titleId = arg.getInt(ARG_TITLE, 0);
            subTitleId = arg.getInt(ARG_SUB_TITLE, 0);
            subTitleString = arg.getString(ARG_SUB_TITLE_STRING, "");
            modelID = arg.getInt(ARG_MODEL, -1);
        }
        if (url.isEmpty()) {
            throw new IllegalArgumentException("Variable 'url' contains not url");
        }
        if (modelID == -1) {
            throw new IllegalArgumentException("Illegal model id");
        }
        mUrl = url;
        String subTitle = "";
        if (!subTitleString.isEmpty()) {
            subTitle = subTitleString;
        } else if (subTitleId != 0) {
            subTitle = getResources().getString(subTitleId);
        }
        return new BooksPresenter(url, modelID, subTitle,
                ListingFilters.Period.of(arg != null ? arg.getString(ARG_PERIOD) : null),
                GenrePicks.genre(arg != null ? arg.getString(ARG_GENRE) : null),
                requireContext().getApplicationContext());
    }

    @Override
    public void setLayoutManager() {
        binding.list.setLayoutManager(new LinearLayoutManager(this.getContext()) {
            @Override
            public View onInterceptFocusSearch(@NonNull View focused, int direction) {
                return overFirstRow(focused, direction, 1);
            }
        });
        setItemDecoration(1);
    }

    /**
     * Where a remote's "up" goes from the first row while books are hidden: to the strip's button. It stands at the right
     * edge, so from a card on the left Android would rather take the side menu. Null leaves the search to the list.
     */
    @Nullable
    private View overFirstRow(@NonNull View focused, int direction, int columns) {
        if (direction != View.FOCUS_UP || binding == null || !binding.hiddenToggle.isShown()) {
            return null;
        }
        View row = binding.list.findContainingItemView(focused);
        int position = row == null ? RecyclerView.NO_POSITION : binding.list.getChildAdapterPosition(row);
        return position >= 0 && position < columns ? binding.hiddenToggle : null;
    }

    @Override
    public void showDataBooks(@NonNull ArrayList<BookPOJO> books) {
        if (mAddapterBooks != null) {
            String focused = mListFocus.beforeUpdate(binding.list);
            mAddapterBooks.setItem(books);
            mListFocus.afterUpdate(binding.list, focused, this);
            // after the layout: a page that added no card (all filtered out, or an empty page) moves no visible
            // range, so no scroll event asks for the next one
            binding.list.post(this::fillScreen);
            updateEmpty();
        } else {
            // Если адаптер еще не создан, это может быть ошибкой в логике,
            // но на всякий случай можно добавить обработку.
            showToast(R.string.error_display_data);
        }
    }

    @Override
    public void showHiddenReasons(@NonNull java.util.Map<String, String> reasons) {
        if (mAddapterBooks != null) {
            mAddapterBooks.setHiddenReasons(reasons);
        }
    }

    @Override
    public void showUndoable(@NonNull String text, @NonNull Runnable undo) {
        if (binding != null) {
            Bars.make(binding.getRoot(), text, Snackbar.LENGTH_LONG)
                    .setAction(R.string.undo, v -> undo.run())
                    .show();
        }
    }

    @Override
    public void showDataGenres(@NonNull ArrayList<GenrePOJO> genres) {
        if (mAddapterGenre != null) {
            String focused = mListFocus.beforeUpdate(binding.list);
            mAddapterGenre.setItem(genres);
            mListFocus.afterUpdate(binding.list, focused, this);
            updateEmpty();
        } else {
            showToast(R.string.error_display_data);
        }
    }


    @Override
    public void clearData() {
        if (mAddapterBooks != null) mAddapterBooks.clearItem();
        if (mAddapterGenre != null) mAddapterGenre.clearItem();
    }

    @Override
    public void setLayoutManager(int count) {
        binding.list.setLayoutManager(new GridLayoutManager(this.getContext(), count) {
            @Override
            public View onInterceptFocusSearch(@NonNull View focused, int direction) {
                return overFirstRow(focused, direction, count);
            }
        });
        setItemDecoration(count);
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

    /** Long enough to read the site's name and decide. */
    private static final int ROUTE_OFFER_MS = 8000;
    private Snackbar mRouteOffer;

    @Override
    public void showRouteOffer(int message, @NonNull String site, int action, boolean openProxySettings) {
        if (binding == null) {
            getPresenter().onRouteOfferDismissed();
            return;
        }
        mRouteOffer = Bars.make(binding.getRoot(), getString(message, site), ROUTE_OFFER_MS)
                .setAction(action, v -> {
                    if (!isAdded()) {
                        return;
                    }
                    if (openProxySettings) {
                        new ProxyDialogFragment().show(getChildFragmentManager(), ProxyDialogFragment.TAG);
                    } else {
                        getPresenter().onRouteOfferAccepted();
                    }
                })
                .addCallback(new Snackbar.Callback() {
                    @Override
                    public void onDismissed(Snackbar bar, int event) {
                        if (mRouteOffer == bar) {
                            mRouteOffer = null;
                        }
                        if (event != DISMISS_EVENT_ACTION) {
                            getPresenter().onRouteOfferDismissed();
                        }
                    }
                });
        mRouteOffer.show();
    }

    @Override
    public void showSiteCheckOffer(@NonNull Provider site, @Nullable String url) {
        if (binding == null) {
            return;
        }
        if (mRouteOffer != null) {
            mRouteOffer.dismiss();
        }
        mRouteOffer = Bars.make(binding.getRoot(), getString(R.string.site_check_offer, site.title),
                        Snackbar.LENGTH_INDEFINITE)
                .setAction(R.string.site_check_action, v -> {
                    if (isAdded()) {
                        siteCheckLauncher.launch(ActivityCookies.intent(requireContext(), site, url != null ? url : mUrl, false));
                    }
                });
        mRouteOffer.show();
    }

    @Override
    public void setPosition(int position) {
        Objects.requireNonNull(binding.list.getLayoutManager()).scrollToPosition(position);
    }

    @Override
    public void showProgres(boolean b) {
        if (b) {
            binding.mProgressBarLayout.getRoot().setVisibility(View.VISIBLE);
        } else {
            binding.mProgressBarLayout.getRoot().setVisibility(View.GONE);
        }
        updateEmpty();
    }

    /** The last page did not arrive: "nothing here" would be untrue. */
    private boolean mFailed;
    /** The page on which the site asks for its browser check; null when it does not. */
    @Nullable
    private String mCheckUrl;
    /** What the user may send us about that failure; null when the app is not to blame. */
    @Nullable
    private link.intertop.audiobooks.util.ReportDraft mReport;
    /** The screen's toolbar lets the user choose another site: a section's root, not the books of an author. */
    private boolean mSourceChoice;

    @Override
    public void showFailed(boolean failed, @Nullable String checkUrl,
            @Nullable link.intertop.audiobooks.util.ReportDraft report) {
        mFailed = failed;
        mCheckUrl = checkUrl;
        mReport = report;
        updateEmpty();
    }

    /** The placeholder's pulse: runs while it shows. */
    private android.animation.ObjectAnimator mSkeletonPulse;

    private void showSkeleton(boolean show) {
        View skeleton = binding.skeleton.getRoot();
        if (show == (skeleton.getVisibility() == View.VISIBLE)) {
            return;
        }
        skeleton.setVisibility(show ? View.VISIBLE : View.GONE);
        if (mSkeletonPulse != null) {
            mSkeletonPulse.cancel();
            mSkeletonPulse = null;
        }
        skeleton.setAlpha(1f);
        if (show && link.intertop.audiobooks.Motion.on(skeleton.getContext())) {
            mSkeletonPulse = android.animation.ObjectAnimator.ofFloat(skeleton, View.ALPHA, 1f, 0.45f);
            mSkeletonPulse.setDuration(800);
            mSkeletonPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            mSkeletonPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            mSkeletonPulse.start();
        }
    }

    /**
     * The empty list's message, once the layout has settled: shown while nothing is listed, nothing loads and no
     * refresh runs. A cancel followed by a reload in one pass never flashes it: the check runs after both.
     */
    private void updateEmpty() {
        if (binding == null) {
            return;
        }
        binding.list.post(() -> {
            if (binding == null) {
                return;
            }
            RecyclerView.Adapter<?> adapter = binding.list.getAdapter();
            boolean empty = adapter != null && adapter.getItemCount() == 0
                    && binding.mProgressBarLayout.getRoot().getVisibility() != View.VISIBLE
                    && !binding.refresh.isRefreshing();
            boolean retry = empty && mFailed;
            boolean retryShown = binding.placeholder.getRoot().getVisibility() == View.VISIBLE
                    && binding.placeholder.placeholderRetry.getVisibility() == View.VISIBLE;
            binding.placeholder.placeholderRetry.setText(mCheckUrl != null ? R.string.list_pass_check : R.string.retry);
            binding.placeholder.placeholderRetry.setVisibility(retry ? View.VISIBLE : View.GONE);
            binding.placeholder.placeholderOther.setVisibility(retry && mSourceChoice ? View.VISIBLE : View.GONE);
            binding.placeholder.placeholderReport.setVisibility(retry && mReport != null ? View.VISIBLE : View.GONE);
            binding.placeholder.getRoot().setVisibility(empty ? View.VISIBLE : View.GONE);
            if (retry && !retryShown) {
                mListFocus.onButtonShown(binding.placeholder.placeholderRetry, binding.list, this);
            } else if (!retry) {
                mListFocus.onButtonGone(binding.list);
            }
            // the first page of a book list on its way: rows of grey blocks, not a blank screen with a bar
            boolean loading = adapter != null && adapter.getItemCount() == 0
                    && binding.mProgressBarLayout.getRoot().getVisibility() == View.VISIBLE
                    && modelID == MODEL_BOOKS;
            showSkeleton(loading);
            if (empty) {
                Provider site = Provider.ofUrl(mUrl);
                binding.placeholder.placeholderText.setText(!mFailed
                        ? getString(!mBar.era.isAny() ? mBar.end ? R.string.list_none_of_era_end : R.string.list_none_of_era
                        : mBar.hidden > 0 && !mBar.isFiltering() ? R.string.list_all_hidden
                        : R.string.books_list_empty)
                        : site == null ? getString(R.string.list_failed)
                        : getString(mCheckUrl != null ? R.string.list_site_check : R.string.list_failed_site, site.title));
            }
        });
    }

    @Override
    public void showFragment(@NonNull Fragment fragment, @NonNull String tag) {
        MainActivity activity = (MainActivity) getActivity();
        if (activity != null) {
            activity.showFragment(fragment, tag);
        }
    }

    @Override
    public void showSearchActivity(int modelId) {
        Intent intent = new Intent(getContext(), SearchableActivity.class);
        intent.putExtra(Consts.ARG_MODEL, modelId);
        searchActivityLauncher.launch(intent);
    }

    @Override
    public void showRefreshing(boolean b) {
        binding.refresh.setRefreshing(b);
    }

    @Override
    public void showFilterBar(@NonNull ListingFilters.Bar bar) {
        if (binding == null) {
            return;
        }
        boolean menuChanged = bar.visible != mBar.visible || bar.durationAvailable != mBar.durationAvailable
                || !bar.duration.equals(mBar.duration) || !bar.era.equals(mBar.era) || bar.period != mBar.period
                || !bar.periods.equals(mBar.periods);
        mBar = bar;
        if (menuChanged) {
            requireActivity().invalidateMenu();
        }
        binding.hiddenStrip.setVisibility(bar.hidden > 0 ? View.VISIBLE : View.GONE);
        binding.hiddenStatus.setText(getString(R.string.hide_strip, bar.hidden));
        binding.hiddenToggle.setText(bar.revealed ? R.string.hide_strip_hide : R.string.hide_strip_show);
        binding.hiddenMore.setVisibility(bar.hiddenLeftFew ? View.VISIBLE : View.GONE);
        binding.hiddenMore.setEnabled(bar.canSearchMore);
        updateEmpty();
        // the strip is there only while a duration filter is on: nothing else takes room above the list
        boolean filtering = bar.visible && bar.isFiltering();
        binding.filterStrip.setVisibility(filtering ? View.VISIBLE : View.GONE);
        if (!filtering) {
            return;
        }
        // a ranking narrowed to a genre on the device has always shown the chip of the duration, to add one
        binding.durationChip.setVisibility(bar.isByDuration() || bar.genre && bar.durationAvailable && bar.era.isAny()
                ? View.VISIBLE : View.GONE);
        binding.durationChip.setText(durationLabel(requireContext(), bar.duration));
        binding.eraChip.setVisibility(bar.era.isAny() ? View.GONE : View.VISIBLE);
        binding.eraChip.setText(EraDialog.label(requireContext(), bar.era));
        binding.filterStatus.setText(getString(
                bar.end && bar.scanned > 0 ? R.string.filter_status_end : R.string.filter_status,
                bar.shown, bar.scanned));
        // stays in place while a page loads (disabled, keeping the TV focus); gone only at the real end
        binding.filterMore.setVisibility(bar.end ? View.GONE : View.VISIBLE);
        binding.filterMore.setEnabled(bar.canSearchMore);
    }

    @Override
    public void rememberUrl(@NonNull String url, ListingFilters.Period period) {
        Bundle args = getArguments();
        if (args != null) {
            args.putString(ARG_URL, url);
            args.putString(ARG_PERIOD, period == null ? null : period.name());
        }
        mUrl = url;
    }

    /** Fills the filter item's submenu: the duration item, then one radio item per period. */
    private void fillFilterMenu(@NonNull Menu menu) {
        MenuItem filter = menu.findItem(R.id.filter);
        SubMenu sub = filter == null ? null : filter.getSubMenu();
        if (sub == null) {
            return;
        }
        sub.add(Menu.NONE, R.id.filter_duration, Menu.NONE, R.string.filter_duration_menu);
        sub.add(Menu.NONE, R.id.filter_era, Menu.NONE, R.string.filter_era_menu);
        for (ListingFilters.Period period : ListingFilters.Period.values()) {
            sub.add(R.id.filter_period_group, Menu.FIRST + period.ordinal(), Menu.NONE, periodLabel(period));
        }
        sub.setGroupCheckable(R.id.filter_period_group, true, true);
        MenuCompat.setGroupDividerEnabled(sub, true);
    }

    /**
     * The filter item where the listing can filter, with a dot while a filter is on. It opens a submenu: the duration,
     * the years and the country, then the periods a ranking takes. Where only the years and the country are offered
     * there is no visible submenu item, so a tap goes straight to their dialog ({@link #onFilterItemSelected}).
     */
    private void prepareFilterMenu(@NonNull Menu menu) {
        MenuItem filter = menu.findItem(R.id.filter);
        if (filter == null) {
            return;
        }
        filter.setVisible((modelID == Consts.MODEL_BOOKS || modelID == Consts.MODEL_AUTOR) && mBar.visible);
        if (!filter.isVisible()) {
            return;
        }
        if (mBar.isFiltering()) {
            filter.setIcon(R.drawable.ic_filter_active); // drawn in the menu color already: no tint over the dot
            filter.setTitle(R.string.filter_on); // in the «⋮» menu the dot is not seen: the title says it
        } else {
            filter.setIcon(R.drawable.ic_filter);
            filter.setTitle(R.string.filter);
            setColorPrimeriTextInIconItemMenu(filter, requireContext());
        }
        SubMenu sub = filter.getSubMenu();
        if (sub == null) {
            return;
        }
        MenuItem duration = sub.findItem(R.id.filter_duration);
        if (duration != null) {
            duration.setVisible(mBar.durationAvailable);
            duration.setTitle(mBar.isByDuration()
                    ? getString(R.string.filter_duration_menu_on, durationLabel(requireContext(), mBar.duration))
                    : getString(R.string.filter_duration_menu));
        }
        MenuItem era = sub.findItem(R.id.filter_era);
        if (era != null) {
            era.setVisible(mBar.durationAvailable || !mBar.periods.isEmpty());
            era.setTitle(mBar.era.isAny() ? getString(R.string.filter_era_menu)
                    : EraDialog.label(requireContext(), mBar.era));
        }
        for (ListingFilters.Period period : ListingFilters.Period.values()) {
            MenuItem item = sub.findItem(Menu.FIRST + period.ordinal());
            if (item != null) {
                item.setVisible(mBar.periods.contains(period));
                if (period == mBar.period) {
                    item.setChecked(true);
                }
            }
        }
    }

    /** What a source of the globe's list is to the presenter: {@code SOURCE_ITEM_BASE + sourceId} (the period items use Menu.FIRST + n). */
    private static final int SOURCE_ITEM_BASE = Menu.FIRST + 100;

    /** The provider a source menu item selects, or null for any other item. */
    /** The Order submenu of a source's listing, from {@link link.intertop.audiobooks.source.SourceParser#sorts}. */
    private static void fillOrderMenu(Menu menu, List<Sort.Entry> sorts) {
        MenuItem order = menu.findItem(R.id.order);
        SubMenu items = order == null ? null : order.getSubMenu();
        if (items == null) {
            return;
        }
        for (Sort.Entry entry : sorts) {
            if (entry.items.isEmpty()) {
                items.add(Menu.NONE, entry.sort.menuId, Menu.NONE, entry.title);
            } else {
                SubMenu submenu = items.addSubMenu(entry.title);
                for (Sort sort : entry.items) {
                    submenu.add(Menu.NONE, sort.menuId, Menu.NONE, sort.title);
                }
            }
        }
    }

    public static Provider sourceOf(int itemId) {
        return itemId < SOURCE_ITEM_BASE ? null : Provider.ofSource(itemId - SOURCE_ITEM_BASE);
    }

    /**
     * The globe's panel ({@link SourceMenu}): the active sources in the user's order and, under them, the card of the
     * listing's site.
     */
    private void showSourceMenu() {
        View anchor = requireActivity().findViewById(R.id.source);
        if (anchor == null) {
            return;
        }
        SourceMenu.show(anchor, Provider.ofUrl(mUrl), new SourceMenu.Listener() {
            @Override
            public void onSource(@NonNull Provider source) {
                getPresenter().onOptionItemSelected(SOURCE_ITEM_BASE + source.sourceId);
            }

            @Override
            public void onAbout(@NonNull Provider site) {
                SourceActivity.start(requireContext(), site);
            }
        });
    }

    /** Item ids of the genre list's sort submenu: {@code GENRE_SORT_ITEM_BASE + GenreSort.ordinal()}. */
    private static final int GENRE_SORT_ITEM_BASE = Menu.FIRST + 200;

    /**
     * On a genre, author or performer list the "order" item sorts the loaded items locally: its site sorts give way
     * to {@link GenreSort}. People are listed by the site in order of popularity, and favorite genres are for genres.
     */
    private void fillGenreSortMenu(@NonNull Menu menu) {
        MenuItem order = menu.findItem(R.id.order);
        SubMenu sub = order == null ? null : order.getSubMenu();
        if (sub == null) {
            return;
        }
        sub.clear();
        boolean people = modelID != Consts.MODEL_GENRE;
        for (GenreSort sort : GenreSort.values()) {
            if (people && sort == GenreSort.FAVORITE) {
                continue;
            }
            int title = people && sort == GenreSort.NONE ? R.string.people_sort_popular : sort.title;
            sub.add(R.id.genre_sort_group, GENRE_SORT_ITEM_BASE + sort.ordinal(), Menu.NONE, title);
        }
        sub.setGroupCheckable(R.id.genre_sort_group, true, true);
        order.setIcon(R.drawable.ic_sort).setTitle(R.string.order).setVisible(true);
        setColorPrimeriTextInIconItemMenu(order, requireContext());
    }

    /**
     * A genre list's search narrows the loaded genres as one types (no site searches its genres). The query lives
     * in the presenter: it outlives the menu rebuilt on return from a genre, and is shown again there.
     */
    private void setGenreSearch(MenuItem item) {
        if (item == null) {
            return;
        }
        ActionBar actionBar = ((AppCompatActivity) requireActivity()).getSupportActionBar();
        SearchView searchView = new SearchView(actionBar != null ? actionBar.getThemedContext() : requireContext());
        searchView.setQueryHint(getString(R.string.search));
        item.setActionView(searchView);
        item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS | MenuItem.SHOW_AS_ACTION_COLLAPSE_ACTION_VIEW);
        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextChange(String s) {
                // leaving the screen clears the menu, which collapses the view: that is not the user's clearing
                if (isResumed()) {
                    getPresenter().onGenreQuery(s);
                }
                return true;
            }

            @Override
            public boolean onQueryTextSubmit(String s) {
                searchView.clearFocus();
                return true;
            }
        });
        String query = getPresenter().getGenreQuery();
        if (!query.isEmpty()) {
            // on the fragment's view: a collapsed action view is not attached, so it would never run its own posts
            requireView().post(() -> {
                if (isResumed()) {
                    View focused = requireActivity().getCurrentFocus();
                    item.expandActionView();
                    searchView.setQuery(query, false);
                    searchView.clearFocus();
                    // cleared focus goes to the first focusable view, on a TV the side menu: the remote keeps its place
                    if (isTelevision && focused != null && focused.isAttachedToWindow()) {
                        focused.requestFocus();
                    }
                }
            });
        }
    }

    /** The filter item and its submenu items; false for any other item. */
    private boolean onFilterItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.filter) {
            // the item opens its submenu by itself; with nothing in it it is the filter by years and country
            if (mBar.periods.isEmpty() && !mBar.durationAvailable) {
                getPresenter().onEraClick();
            }
            return true;
        }
        if (item.getItemId() == R.id.filter_era) {
            getPresenter().onEraClick();
            return true;
        }
        if (item.getItemId() == R.id.filter_duration) {
            getPresenter().onDurationChipClick();
            return true;
        }
        if (item.getGroupId() == R.id.filter_period_group) {
            getPresenter().onPeriodSelected(ListingFilters.Period.values()[item.getItemId() - Menu.FIRST]);
            return true;
        }
        return false;
    }

    /**
     * The duration dialog: presets in a dropdown over a two-thumb slider on {@link Duration#STOPS}. A preset moves
     * the thumbs; moved thumbs show the matching preset, or "custom range". On a TV the D-pad's centre opens the
     * presets, and the slider takes left/right as usual.
     */
    @Override
    public void showDurationPicker(@NonNull Duration current) {
        AlertDialog.Builder builder = new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(requireContext());
        final Context context = builder.getContext();
        final DialogDurationFilterBinding dialog = DialogDurationFilterBinding.inflate(LayoutInflater.from(context));
        final List<Duration> presets = Duration.PRESETS;
        final String[] labels = new String[presets.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = context.getString(DURATION_PRESET_LABELS[i]);
        }
        dialog.durationPreset.setSimpleItems(labels);
        final RangeSlider slider = dialog.durationSlider;
        slider.setValueTo(Duration.STOPS.length - 1);
        slider.setMinSeparationValue(1);
        slider.setLabelFormatter(value -> minutesLabel(context, Duration.STOPS[Math.round(value)]));
        slider.setValues((float) current.fromStop(), (float) current.toStop());
        final Runnable sync = () -> {
            Duration picked = pickedDuration(slider);
            dialog.durationRange.setText(durationBounds(context, picked));
            int preset = presets.indexOf(picked);
            // no filtering: the list keeps every preset
            dialog.durationPreset.setText(preset >= 0 ? labels[preset] : context.getString(R.string.duration_custom),
                    false);
        };
        sync.run();
        slider.addOnChangeListener((s, value, fromUser) -> sync.run());
        dialog.durationPreset.setOnItemClickListener((parent, view, position, id) -> {
            Duration preset = presets.get(position);
            slider.setValues((float) preset.fromStop(), (float) preset.toStop());
        });
        EraDialog.openByRemote(dialog.durationPreset);
        builder.setTitle(R.string.filter_duration)
                .setView(dialog.getRoot())
                .setPositiveButton(R.string.apply,
                        (d, which) -> getPresenter().onDurationSelected(pickedDuration(slider)))
                .setNeutralButton(R.string.reset, (d, which) -> getPresenter().onDurationSelected(Duration.ANY))
                .show();
    }

    @Override
    public void showEraPicker(@NonNull Era current) {
        EraDialog.show(requireContext(), current, false, era -> getPresenter().onEraSelected(era));
    }

    private static Duration pickedDuration(@NonNull RangeSlider slider) {
        List<Float> values = slider.getValues();
        return Duration.ofStops(Math.round(values.get(0)), Math.round(values.get(values.size() - 1)));
    }

    /** The range as the chip and the menu name it: a preset's own label, else its bounds, compactly. */
    private static String durationLabel(@NonNull Context context, @NonNull Duration duration) {
        int preset = Duration.PRESETS.indexOf(duration);
        if (preset >= 0) {
            return context.getString(DURATION_PRESET_LABELS[preset]);
        }
        if (duration.fromMinutes == 0) {
            return context.getString(R.string.duration_to, minutesLabel(context, duration.toMinutes));
        }
        if (duration.isUnbounded()) {
            return context.getString(R.string.duration_from, minutesLabel(context, duration.fromMinutes));
        }
        if (duration.toMinutes <= 60) {
            return context.getString(R.string.duration_minutes_range, duration.fromMinutes, duration.toMinutes);
        }
        if (duration.fromMinutes % 60 == 0 && duration.toMinutes % 60 == 0) {
            return context.getString(R.string.duration_hours_range, duration.fromMinutes / 60,
                    duration.toMinutes / 60);
        }
        return context.getString(R.string.duration_between, minutesLabel(context, duration.fromMinutes),
                minutesLabel(context, duration.toMinutes));
    }

    /** The range spelled out for the dialog's live label, e.g. "от 1 ч до 2 ч". */
    private static String durationBounds(@NonNull Context context, @NonNull Duration duration) {
        if (duration.isAny()) {
            return context.getString(R.string.duration_bounds_any);
        }
        if (duration.fromMinutes == 0) {
            return context.getString(R.string.duration_bounds_to, minutesLabel(context, duration.toMinutes));
        }
        if (duration.isUnbounded()) {
            return context.getString(R.string.duration_bounds_from, minutesLabel(context, duration.fromMinutes));
        }
        return context.getString(R.string.duration_bounds_between, minutesLabel(context, duration.fromMinutes),
                minutesLabel(context, duration.toMinutes));
    }

    /** "45 мин", "2 ч", "1 ч 30 мин"; the open end of the scale is "∞". */
    private static String minutesLabel(@NonNull Context context, int minutes) {
        if (minutes == Duration.UNBOUNDED) {
            return context.getString(R.string.duration_unbounded);
        }
        if (minutes < 60) {
            return context.getString(R.string.duration_minutes, minutes);
        }
        if (minutes % 60 == 0) {
            return context.getString(R.string.duration_hours, minutes / 60);
        }
        return context.getString(R.string.duration_hours_minutes, minutes / 60, minutes % 60);
    }

    private static int periodLabel(ListingFilters.Period period) {
        switch (period) {
            case DAY: return R.string.in_day;
            case THREE_DAYS: return R.string.in_3_days;
            case WEEK: return R.string.in_week;
            case TWO_WEEKS: return R.string.in_2_weeks;
            case MONTH: return R.string.in_month;
            case QUARTER: return R.string.in_quarter;
            case HALF_YEAR: return R.string.in_half_year;
            case YEAR: return R.string.in_year;
            default: return R.string.all_time;
        }
    }

    protected BooksPresenter getPresenter() {
        return mPresenter;
    }

    @Override
    public void onResume() {
        super.onResume();
        mListFocus.onResume(false);
        if (getPresenter().isInactiveSourceRoot() && Sources.isActive(Provider.current())) {
            // its site was switched off (in the settings, maybe opened from a book): the app opens on the selected one;
            // a selected source that is itself inactive would open this same screen again, over and over
            recreate();
            return;
        }
        Bundle arguments = getArguments();
        if (arguments != null && arguments.getBoolean(ARG_OPEN_SEARCH, false)) {
            arguments.remove(ARG_OPEN_SEARCH);
            showSearchActivity(Consts.MODEL_BOOKS);
        }
        long parentalVersion = ParentalControl.version(requireContext());
        if (parentalVersion != mParentalVersion && mAddapterBooks != null) {
            mAddapterBooks.refreshItem();
        }
        mParentalVersion = parentalVersion;
        if (mAddapterGenre != null) {
            mAddapterGenre.refreshStars(); // a person or genre may have left the favourites on another screen
        }
        MainActivity activity = (MainActivity) getActivity();
        if (activity != null) {
            NavigationView navigationView = activity.getNavigationView();
            switch (modelID) {
                case MODEL_BOOKS:
                    boolean isTop = titleId == R.string.menu_top;
                    if (navigationView != null) {
                        navigationView.setCheckedItem(isTop ? R.id.nav_top : R.id.nav_audiobooks);
                    } else {
                        activity.highlightNav(isTop ? R.id.layout_nav_top : R.id.layout_nav_audiobooks);
                    }
                    break;
                case MODEL_GENRE:
                    if (navigationView != null) {
                        navigationView.setCheckedItem(R.id.nav_genre);
                    } else {
                        activity.highlightNav(R.id.layout_nav_genre);
                    }
                    break;
                case MODEL_AUTOR:
                    if (navigationView != null) {
                        navigationView.setCheckedItem(R.id.nav_autor);
                    } else {
                        activity.highlightNav(R.id.layout_nav_autor);
                    }
                    break;
                case MODEL_ARTIST:
                    if (navigationView != null) {
                        navigationView.setCheckedItem(R.id.nav_artist);
                    } else {
                        activity.highlightNav(R.id.layout_nav_artist);
                    }
                    break;
            }
        }
    }

    /** A list that ends on screen (a page fits a tablet's grid) leaves nothing to scroll for the next page. */
    private void fillScreen() {
        if (binding != null && modelID != Consts.MODEL_GENRE && !binding.list.canScrollVertically(1)) {
            getPresenter().loadToFill();
        }
    }

    private int getCount() {
        if (mAddapterBooks != null) {
            return mAddapterBooks.getItemCount();
        } else if (mAddapterGenre != null) {
            return mAddapterGenre.getItemCount();
        } else {
            return 0;
        }
    }

    private void setItemDecoration(int count) {
        int spacing = (int) getResources().getDimension(R.dimen.recycler_item_margin);
        boolean includeEdge = true;
        binding.list.addItemDecoration(new GridSpacingItemDecoration(count, spacing, includeEdge));
    }

    private void onItemSelected(View view12, int position) {
        mPresenter.onBookItemClick(view12, position);
    }
}
