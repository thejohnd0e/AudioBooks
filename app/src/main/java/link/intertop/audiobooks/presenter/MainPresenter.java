package link.intertop.audiobooks.presenter;

import static android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.arellomobile.mvp.InjectViewState;
import com.arellomobile.mvp.MvpPresenter;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.fragment.AboutFragment;
import link.intertop.audiobooks.fragment.BooksFragment;
import link.intertop.audiobooks.fragment.FavoriteFragment;
import link.intertop.audiobooks.fragment.FavoritesSwitcher;
import link.intertop.audiobooks.fragment.HomeFragment;
import link.intertop.audiobooks.fragment.SettingsFragment;
import link.intertop.audiobooks.fragment.SourcesFragment;
import link.intertop.audiobooks.fragment.NetworkFragment;
import link.intertop.audiobooks.fragment.RadioFragment;
import link.intertop.audiobooks.fragment.StatsFragment;
import link.intertop.audiobooks.interface_pacatge.main.MainView;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.search.ListingFilters;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.service.MediaPlayerService;
import link.intertop.audiobooks.source.Sort;

@InjectViewState
public class MainPresenter extends MvpPresenter<MainView> implements
        link.intertop.audiobooks.interface_pacatge.main.MainPresenter {

    private static final String TAG = "MainPresenter";
    /** The settings link's url for Оформление → Панель книги (the book screen's "Настройки панели…"). */
    private static final String BOOK_TOOLBAR = "book_toolbar";

    private final Context mContext;

    public MainPresenter(@NonNull Context context) {
        mContext = context;
    }

    /** Opens a drawer section of the selected source at {@code url}; a source without the section says so. */
    private boolean openSection(String url, int title, int modelId, String tag) {
        if (url == null) {
            getViewState().showToast(R.string.section_not_available);
            return false;
        }
        getViewState().showFragment(BooksFragment.newInstance(url, title, modelId), tag);
        return true;
    }

    /** A section the app starts on: a source without it (the start screen, a source switch) starts on its books. */
    private void startSection(Provider source, String url, int title, int modelId, String tag) {
        if (source != null && !openSection(url, title, modelId, tag)) {
            openAudiobooks(source);
        }
    }

    private void openAudiobooks(Provider source) {
        openSection(source.index, R.string.menu_audiobooks, Consts.MODEL_BOOKS, "audioBook");
    }

    private void openTop(Provider source, boolean fallbackToCatalog) {
        Sort top = ListingFilters.topSort(source);
        String url = top == null ? null : ListingFilters.sorted(source, top, source.index);
        if (url == null) {
            if (fallbackToCatalog) {
                openAudiobooks(source);
            } else {
                getViewState().showToast(R.string.section_not_available);
            }
            return;
        }
        getViewState().showFragment(
                BooksFragment.newInstance(url, R.string.menu_top, top.label, Consts.MODEL_BOOKS),
                "topBooks");
    }

    @Override
    public void onItemSelected(int id) {
        if (id == R.id.nav_home || id == R.id.layout_nav_home) {
            // the books to continue need no source
            getViewState().showFragment(new HomeFragment(), HomeFragment.TAG);
            return;
        }
        if (id == R.id.nav_network || id == R.id.layout_nav_network) {
            getViewState().showFragment(new NetworkFragment(), NetworkFragment.TAG);
            return;
        }
        if (id == R.id.nav_radio || id == R.id.layout_nav_radio) {
            getViewState().showFragment(new RadioFragment(), RadioFragment.TAG);
            return;
        }
        if (id == R.id.nav_stats || id == R.id.layout_nav_stats) {
            getViewState().showFragment(new StatsFragment(), StatsFragment.TAG);
            return;
        }
        if (id == R.id.nav_sources || id == R.id.layout_nav_sources) {
            // every site, not a section of the selected one
            getViewState().showFragment(new SourcesFragment(), SourcesFragment.TAG);
            return;
        }
        Provider source = Provider.current();
        if (source == null) {
            return;
        }
        if (id == R.id.nav_search || id == R.id.layout_nav_search) {
            // the catalog with its search screen on top: the found books come back to the catalog
            BooksFragment catalog = BooksFragment.newInstance(source.index, R.string.menu_audiobooks,
                    Consts.MODEL_BOOKS);
            catalog.getArguments().putBoolean(BooksFragment.ARG_OPEN_SEARCH, true);
            getViewState().showFragment(catalog, "audioBook");
        } else if (id == R.id.nav_audiobooks || id == R.id.layout_nav_audiobooks) {
            openAudiobooks(source);
        } else if (id == R.id.nav_top || id == R.id.layout_nav_top) {
            openTop(source, false);
        } else if (id == R.id.nav_genre || id == R.id.layout_nav_genre) {
            openSection(source.sections, R.string.menu_genre, Consts.MODEL_GENRE, "genre");
        } else if (id == R.id.nav_autor || id == R.id.layout_nav_autor) {
            openSection(source.authors, R.string.menu_autor, Consts.MODEL_AUTOR, "autor");
        } else if (id == R.id.nav_artist || id == R.id.layout_nav_artist) {
            openSection(source.performers, R.string.menu_artist, Consts.MODEL_ARTIST, "artist");
        } else if (id == R.id.nav_favorite || id == R.id.layout_nav_favorite) {
            // the list chosen last: books, authors or readers
            getViewState().showFragment(FavoritesSwitcher.remembered(mContext), FavoritesSwitcher.TAG);

        } else if (id == R.id.nav_history || id == R.id.layout_nav_history) {
            Fragment fragment = FavoriteFragment.newInstance(R.string.menu_history,
                    Consts.TABLE_HISTORY);
            getViewState().showFragment(fragment, "history");

        } else if (id == R.id.nav_settings || id == R.id.layout_nav_settings) {
            getViewState().showFragment(new SettingsFragment(), "settings");


        } else if (id == R.id.nav_about || id == R.id.layout_nav_about) {
            getViewState().showFragment(new AboutFragment(), "about");
        } else if (id == R.id.nav_saved || id == R.id.layout_nav_saved) {
            Fragment fragment = FavoriteFragment.newInstance(R.string.menu_saved,
                    Consts.TABLE_SAVED);
            getViewState().showFragment(fragment, "saved");
        } else if (id == R.id.nav_now_playing || id == R.id.layout_nav_now_playing) {
            // the activity opens it, so parental control can ask for the PIN on screen
            BookPOJO book = MediaPlayerService.currentBook();
            if (book != null) {
                getViewState().showBooksActivity(book);
            }
        }
    }

    @Override
    public void onDestroy() {

    }

    @Override
    public void startFragment(int fragmentID, String url) {

        if (url.isEmpty()) {
            startFragment(fragmentID, false);
            return;
        }

        Fragment fragment;

        switch (fragmentID) {
            case Consts.FRAGMENT_AUDIOBOOK:
                fragment = BooksFragment.newInstance(url,
                        R.string.menu_audiobooks, Consts.MODEL_BOOKS);
                getViewState().showFragment(fragment, "audioBook");
                break;
            case Consts.FRAGMENT_GENRE:
                fragment = BooksFragment.newInstance(url,
                        R.string.menu_genre, Consts.MODEL_GENRE);
                getViewState().showFragment(fragment, "genre");
                break;
            case Consts.FRAGMENT_AUTOR:
                fragment = BooksFragment.newInstance(url,
                        R.string.menu_autor, Consts.MODEL_AUTOR);
                getViewState().showFragment(fragment, "autor");
                break;
            case Consts.FRAGMENT_ARTIST:
                fragment = BooksFragment.newInstance(
                        url, R.string.menu_artist, Consts.MODEL_ARTIST);
                getViewState().showFragment(fragment, "artist");
                break;
            case Consts.FRAGMENT_SETTINGS:
                if (BOOK_TOOLBAR.equals(url)) {
                    // Settings → Оформление, each on the back stack, so Back walks up
                    getViewState().showFragment(new SettingsFragment(), "settings");
                    getViewState().showFragment(SettingsFragment.withRoot("group_appearance"),
                            "settings:group_appearance");
                } else {
                    startFragment(fragmentID, false);
                }
                break;
            case Consts.FRAGMENT_FAVORITE:
            case Consts.FRAGMENT_HISTORY:
            case Consts.FRAGMENT_SAVED:
                startFragment(fragmentID, false);
                break;
        }
    }

    @Override
    public void startFragment(int fragmentID, boolean b) {
        System.out.println(getViewState());
        Provider source = Provider.current();
        Fragment fragment;
        if (fragmentID == Consts.FRAGMENT_HOME) {
            getViewState().showFragment(new HomeFragment(), HomeFragment.TAG);
        } else if (fragmentID == Consts.FRAGMENT_AUDIOBOOK) {
            if (source != null) {
                openAudiobooks(source);
            }
        } else if (fragmentID == Consts.FRAGMENT_TOP) {
            if (source != null) {
                openTop(source, true);
            }
        } else if (fragmentID == Consts.FRAGMENT_GENRE) {
            startSection(source, source == null ? null : source.sections, R.string.menu_genre, Consts.MODEL_GENRE,
                    "genre");
        } else if (fragmentID == Consts.FRAGMENT_AUTOR) {
            startSection(source, source == null ? null : source.authors, R.string.menu_autor, Consts.MODEL_AUTOR,
                    "autor");
        } else if (fragmentID == Consts.FRAGMENT_ARTIST) {
            startSection(source, source == null ? null : source.performers, R.string.menu_artist,
                    Consts.MODEL_ARTIST, "artist");
        } else if (fragmentID == Consts.FRAGMENT_FAVORITE) {
            getViewState().showFragment(FavoritesSwitcher.remembered(mContext), FavoritesSwitcher.TAG);

        } else if (fragmentID == Consts.FRAGMENT_HISTORY) {
            fragment = FavoriteFragment.newInstance(R.string.menu_history,
                    Consts.TABLE_HISTORY);
            getViewState().showFragment(fragment, "history");
        } else if (fragmentID == Consts.FRAGMENT_SAVED) {
            fragment = FavoriteFragment.newInstance(R.string.menu_saved,
                    Consts.TABLE_SAVED);
            getViewState().showFragment(fragment, "saved");
        } else if (fragmentID == Consts.LAST_BOOK) {
            if (source != null) {
                openAudiobooks(source);
            }
            if (!b) {
                BooksDBModel booksDBModel = new BooksDBModel(mContext);
                BookPOJO bookPOJO = booksDBModel.getHistory();
                getViewState().showBooksActivity(bookPOJO);
            }
        } else if (fragmentID == Consts.FRAGMENT_SETTINGS) {
            getViewState().showFragment(new SettingsFragment(), "settings");
        }
    }

    @Override
    public void openSettingsOptimizeBattery(@NonNull DialogInterface dialogInterface) {
        try {
            getViewState().openActivity(
                    new Intent(ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (ActivityNotFoundException e) {
            getViewState().setBattaryOptimizeDisenbled(true);
        }
    }
}
