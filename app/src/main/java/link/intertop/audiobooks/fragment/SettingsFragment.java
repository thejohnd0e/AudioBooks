package link.intertop.audiobooks.fragment;

import static android.content.Context.UI_MODE_SERVICE;
import static android.os.Build.VERSION.SDK_INT;
import static android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.UiModeManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.PowerManager;
import android.provider.SearchRecentSuggestions;
import android.util.Log;
import android.text.format.Formatter;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import link.intertop.audiobooks.dialogs.HideListDialogFragment;
import link.intertop.audiobooks.policy.HiddenBooks;
import link.intertop.audiobooks.PaletteBinder;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.media3.common.util.UnstableApi;
import androidx.preference.CheckBoxPreference;
import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.MultiSelectListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.AppThemes;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.MySuggestionProvider;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.FontScale;
import link.intertop.audiobooks.Motion;
import link.intertop.audiobooks.activity.ActivityImport;
import link.intertop.audiobooks.activity.ClearSavedActivity;
import link.intertop.audiobooks.activity.MainActivity;
import link.intertop.audiobooks.activity.ParentalControlActivity;
import link.intertop.audiobooks.adapter.ListFocus;
import link.intertop.audiobooks.download.StoreLocation;
import link.intertop.audiobooks.model.AudioDBModel;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.net.AppProxy;
import link.intertop.audiobooks.net.ProxyFinder;
import link.intertop.audiobooks.pojo.BackupPOJO;
import link.intertop.audiobooks.pojo.BookmarkPOJO;
import link.intertop.audiobooks.pojo.FinishedBookPOJO;
import link.intertop.audiobooks.pojo.ListenDayPOJO;
import link.intertop.audiobooks.service.RadioService;
import link.intertop.audiobooks.service.SeekStep;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.policy.BookSound;
import link.intertop.audiobooks.presenter.BookPresenter;
import link.intertop.audiobooks.presenter.FavoritePresenter;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.search.ReleaseCheck;
import link.intertop.audiobooks.search.Sources;
import link.intertop.audiobooks.util.DownloadStorageHelper;

import com.google.android.material.navigation.NavigationView;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;


import org.jetbrains.annotations.NotNull;
import pub.devrel.easypermissions.EasyPermissions;

public class SettingsFragment extends PreferenceFragmentCompat implements
        SharedPreferences.OnSharedPreferenceChangeListener, EasyPermissions.PermissionCallbacks {

    /** The "Управление источниками" entry ({@link SourcesDialogFragment}). */
    private static final String SOURCES_DIALOG = "sources_dialog";
    /** The "Активные источники" entry ({@link SourceCountDialogFragment}). */
    private static final String SOURCES_COUNT = "sources_count";
    /** An argument of {@link #withSourcesDialog}: open the sources dialog over the screen, once. */
    private static final String ARG_OPEN_SOURCES = "openSourcesDialog";
    /** An argument of {@link #withSourcesDialog(boolean)}: the sources dialog starts "Автоподбор" as it opens. */
    private static final String ARG_AUTO_RANK = "autoRankSources";

    /** "Источники и сеть" with the sources dialog open: where the source screens send "Управление источниками". */
    @NonNull
    public static SettingsFragment withSourcesDialog() {
        return withSourcesDialog(false);
    }

    /** {@link #withSourcesDialog()}; with {@code autoRank} the dialog starts "Автоподбор" as it opens. */
    @NonNull
    public static SettingsFragment withSourcesDialog(boolean autoRank) {
        SettingsFragment fragment = new SettingsFragment();
        Bundle args = new Bundle();
        args.putString("rootKey", "group_sources");
        args.putBoolean(ARG_OPEN_SOURCES, true);
        args.putBoolean(ARG_AUTO_RANK, autoRank);
        fragment.setArguments(args);
        return fragment;
    }

    /** The nested PreferenceScreen {@code rootKey} of the settings, as {@link #onNavigateToScreen} opens it. */
    @NonNull
    public static SettingsFragment withRoot(@NonNull String rootKey) {
        SettingsFragment fragment = new SettingsFragment();
        Bundle args = new Bundle();
        args.putString("rootKey", rootKey);
        fragment.setArguments(args);
        return fragment;
    }

    private static final int EXTERNAL_STORAGE_PERMISSION_REQUEST_CODE = 342;

    /** TV: the remote's row, kept across this screen's views (a group opened over it) and re-creations (a theme). */
    private final ListFocus mListFocus = new ListFocus();

    private final ActivityResultLauncher<Intent> createBackupLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == android.app.Activity.RESULT_OK && result.getData() != null && result.getData().getData() != null) {
                    Uri uri = result.getData().getData();
                    Context context = getContext();
                    if (context == null) return;
                    new Thread(() -> {
                        int skipped = -1;
                        try (java.io.OutputStream os = context.getContentResolver().openOutputStream(uri)) {
                            if (os != null) {
                                skipped = performBackupToStream(context, os);
                            }
                        } catch (Exception e) {
                            Log.e("SettingsFragment", "Error writing backup to URI", e);
                        }
                        int finalSkipped = skipped;
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(() -> {
                                Toast.makeText(getContext(), backupResultMessage(finalSkipped),
                                        Toast.LENGTH_SHORT).show();
                            });
                        }
                    }).start();
                }
            });

    private final ActivityResultLauncher<Intent> restoreBackupLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == android.app.Activity.RESULT_OK && result.getData() != null && result.getData().getData() != null) {
                    Uri uri = result.getData().getData();
                    Context context = getContext();
                    if (context == null) return;
                    new Thread(() -> {
                        boolean success = false;
                        try (java.io.InputStream is = context.getContentResolver().openInputStream(uri)) {
                            if (is != null) {
                                success = performRestoreFromStream(context, is);
                            }
                        } catch (Exception e) {
                            Log.e("SettingsFragment", "Error reading restore from URI", e);
                        }
                        boolean finalSuccess = success;
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(() -> {
                                Toast.makeText(getContext(),
                                        finalSuccess ? getString(R.string.restored) : getString(R.string.error_restored),
                                        Toast.LENGTH_SHORT).show();
                            });
                        }
                    }).start();
                }
            });

    private final DialogInterface.OnClickListener mOnClickListener = (dialogInterface, i) -> {
        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            SimpleDateFormat formatForDateNow = new SimpleDateFormat("'AudioBook_backup_'yyyy_MM_dd_HH_mm_ss'.json'", Locale.forLanguageTag("UK"));
            intent.putExtra(Intent.EXTRA_TITLE, formatForDateNow.format(new Date()));
            createBackupLauncher.launch(intent);
        } catch (Exception e) {
            Context context = getContext();
            if (context != null) {
                new Thread(() -> {
                    String path = DownloadStorageHelper.getDownloadPath(context);
                    int skipped = backup(context, path);
                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> {
                            Toast.makeText(getContext(), backupResultMessage(skipped),
                                    Toast.LENGTH_SHORT).show();
                        });
                    }
                }).start();
            }
        }
    };

    private final DialogInterface.OnClickListener restoreClickListnere = (dialogInterface, i) -> {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            restoreBackupLauncher.launch(intent);
        } catch (Exception e) {
            e.printStackTrace();
        }
    };

    /** The sources the search checkboxes were built for: they are rebuilt only when the active sources change. */
    private List<Provider> mSearchSources;

    /**
     * The source list and the search-source checkboxes are the active sources ({@link Sources}), in the user's order,
     * not the xml. The nested "source_search" screen is filled both as a child of the main screen (an empty screen is
     * not clickable) and when it is the screen shown; it is rebuilt when the active sources changed.
     */
    private void fillSources() {
        List<Provider> providers = Sources.active();
        ListPreference source = findPreference("sorce_books");
        if (source != null) {
            CharSequence[] titles = new CharSequence[providers.size()];
            CharSequence[] values = new CharSequence[providers.size()];
            for (int i = 0; i < providers.size(); i++) {
                titles[i] = providers.get(i).title;
                values[i] = providers.get(i).prefValue;
            }
            source.setEntries(titles);
            source.setEntryValues(values);
            // the sources dialog may have selected another source behind the preference's back
            Provider current = Provider.current();
            if (current != null) {
                source.setValue(current.prefValue);
            }
            source.setSummary(source.getEntry());
        }
        PreferenceScreen search = findPreference("source_search");
        if (search == null && "source_search".equals(getPreferenceScreen().getKey())) {
            search = getPreferenceScreen();
        }
        if (search != null && !providers.equals(mSearchSources)) {
            mSearchSources = new ArrayList<>(providers);
            search.removeAll();
            for (Provider provider : providers) {
                CheckBoxPreference box = new CheckBoxPreference(search.getContext());
                box.setKey(provider.prefKey);
                box.setTitle(provider.title);
                box.setDefaultValue(true);
                search.addPreference(box);
            }
        }
    }

    /** The system's page of this app, where the sites' links are given to it once; there is none before Android 12. */
    private void initSiteLinks() {
        Preference links = findPreference("site_links");
        if (links == null) {
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || link.intertop.audiobooks.util.Tv.is(links.getContext())) {
            links.setVisible(false);
            return;
        }
        links.setOnPreferenceClickListener(preference -> {
            android.net.Uri app = android.net.Uri.parse("package:" + requireContext().getPackageName());
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, app));
            } catch (android.content.ActivityNotFoundException e) { // a build without the page
                startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app));
            }
            return true;
        });
    }

    /**
     * "Управление источниками": how many are active and how many take the proxy; the dialog does the rest. With it,
     * "Активные источники" ({@link SourceCountDialogFragment}).
     */
    private void initSourcesEntry() {
        Preference count = findPreference(SOURCES_COUNT);
        if (count != null) {
            count.setSummary(SourceCountDialogFragment.summary(count.getContext()));
            count.setOnPreferenceClickListener(preference -> {
                if (getChildFragmentManager().findFragmentByTag(SourceCountDialogFragment.TAG) == null) {
                    new SourceCountDialogFragment().show(getChildFragmentManager(), SourceCountDialogFragment.TAG);
                }
                return true;
            });
        }
        Preference entry = findPreference(SOURCES_DIALOG);
        if (entry == null) {
            return;
        }
        int proxied = 0;
        for (Provider provider : Sources.active()) {
            if (!AppProxy.isDirect(provider)) {
                proxied++;
            }
        }
        entry.setSummary(getString(R.string.sources_entry_summary, Sources.activeCount(), Provider.values().length,
                proxied));
        entry.setOnPreferenceClickListener(preference -> {
            if (getChildFragmentManager().findFragmentByTag(SourcesDialogFragment.TAG) == null) {
                new SourcesDialogFragment().show(getChildFragmentManager(), SourcesDialogFragment.TAG);
            }
            return true;
        });
    }

    @Override
    public void onNavigateToScreen(PreferenceScreen preferenceScreen) {
        SettingsFragment settingsFragment = new SettingsFragment();
        Bundle args = new Bundle();
        args.putString("rootKey", preferenceScreen.getKey());
        settingsFragment.setArguments(args);
        if (getActivity() != null) {
            getActivity().getSupportFragmentManager()
                    .beginTransaction()
                    .replace(getId(), settingsFragment)
                    .addToBackStack(null)
                    .commit();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        // Set up a listener whenever a key changes
        getPreferenceScreen().getSharedPreferences()
                .registerOnSharedPreferenceChangeListener(this);
        ProxyFinder.get(requireContext()).addListener(proxyListener);
        updateProxySummary();
        // back from the drawer's sources or another screen: the active sources and the selection may have changed
        fillSources();
        initSourcesEntry();

        MainActivity activity = (MainActivity) getActivity();
        if (activity != null) {
            // a group shows its own name; here, not in onCreatePreferences, so Back from a group restores the title
            CharSequence group = getArguments() != null ? getPreferenceScreen().getTitle() : null;
            activity.setTitle(group != null ? group : getString(R.string.menu_settings));
            NavigationView navigationView = activity.getNavigationView();
            if (navigationView != null) {
                navigationView.setCheckedItem(R.id.nav_settings);
            } else {
                activity.highlightNav(R.id.layout_nav_settings);
            }
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mListFocus.restore(this, savedInstanceState);
        PaletteBinder.bindPreferences(this);
    }

    @Override
    public void onPause() {
        super.onPause();
        mListFocus.onPause(this);
        // Unregister the listener whenever a key changes
        getPreferenceScreen().getSharedPreferences()
                .unregisterOnSharedPreferenceChangeListener(this);
        ProxyFinder.get(requireContext()).removeListener(proxyListener);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        mListFocus.onSaveInstanceState(outState);
    }

    @Override
    public void onDestroyView() {
        mListFocus.onDestroyView();
        super.onDestroyView();
    }

    /** The proxy entry's summary follows the mode and the automatic search while the settings are visible. */
    private final ProxyFinder.Listener proxyListener = state -> updateProxySummary();

    private void updateProxySummary() {
        Preference proxy = findPreference(AppProxy.PREF);
        Context context = getContext();
        if (proxy != null && context != null) {
            proxy.setSummary(ProxyDialogFragment.summary(context));
        }
    }

    private final ActivityResultLauncher<String> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                   showAllert(requireContext(), R.string.confirm_backup, mOnClickListener);
                } else {
                    Toast.makeText(getContext(),
                            getString(R.string.worning_not_allowed_write_storege),
                            Toast.LENGTH_LONG).show();
                }
            });

    @UnstableApi
    @SuppressLint("InlinedApi")
    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        if (getArguments() != null) {
            String key = getArguments().getString("rootKey");
            setPreferencesFromResource(R.xml.preferences, key);
        } else {
            setPreferencesFromResource(R.xml.preferences, rootKey);
        }
        PreferenceManager.setDefaultValues(
                requireActivity().getApplicationContext(), R.xml.preferences,
                false);
        ListPreference longSeek = findPreference(SeekStep.PREF_LONG);
        if (longSeek != null && longSeek.getValue() == null) {
            longSeek.setValue(String.valueOf(SeekStep.longSeconds(requireContext())));
        }
        fillSources(); // before the summaries: the source list's summary is its chosen entry
        initSummary(getPreferenceScreen());
        initSourcesEntry();
        initSiteLinks();
        if (savedInstanceState == null && getArguments() != null && getArguments().getBoolean(ARG_OPEN_SOURCES)
                && getChildFragmentManager().findFragmentByTag(SourcesDialogFragment.TAG) == null) {
            (getArguments().getBoolean(ARG_AUTO_RANK) ? SourcesDialogFragment.autoRanking()
                    : new SourcesDialogFragment()).show(getChildFragmentManager(), SourcesDialogFragment.TAG);
        }
        getChildFragmentManager().setFragmentResultListener(SourcesDialogFragment.RESULT_CLOSED, this,
                (requestKey, result) -> {
                    fillSources();
                    initSourcesEntry();
                });

        Preference checkNow = findPreference("pref_check_releases_now");
        if (checkNow != null) {
            checkNow.setOnPreferenceClickListener(p -> {
                Context app = requireContext().getApplicationContext();
                Toast.makeText(app, R.string.check_releases_started, Toast.LENGTH_SHORT).show();
                ReleaseCheck.checkNow(app, () -> Toast.makeText(app, R.string.check_releases_done,
                        Toast.LENGTH_LONG).show());
                return true;
            });
        }

        if (link.intertop.audiobooks.util.Tv.is(requireContext())) {
            // a remote cannot pick colours: a TV has the ready palettes only, and no downloads without a drive
            androidx.preference.ListPreference palettes = findPreference("pref_palette");
            if (palettes != null) {
                java.util.List<CharSequence> titles = new java.util.ArrayList<>();
                java.util.List<CharSequence> values = new java.util.ArrayList<>();
                CharSequence[] t = palettes.getEntries();
                CharSequence[] v = palettes.getEntryValues();
                for (int i = 0; i < v.length; i++) {
                    if (!AppThemes.PALETTE_CUSTOM.contentEquals(v[i])) {
                        titles.add(t[i]);
                        values.add(v[i]);
                    }
                }
                palettes.setEntries(titles.toArray(new CharSequence[0]));
                palettes.setEntryValues(values.toArray(new CharSequence[0]));
                if (AppThemes.PALETTE_CUSTOM.equals(palettes.getValue())) {
                    palettes.setValue(requireContext().getString(R.string.palette_steel_value));
                }
            }
            Preference downloads = findPreference("group_downloads");
            if (downloads != null && !link.intertop.audiobooks.download.BookDownloader.available(requireContext())) {
                downloads.setVisible(false);
            }
        }

        Preference screenOff = findPreference(link.intertop.audiobooks.util.ScreenOff.PREF_MINUTES);
        if (screenOff != null && !link.intertop.audiobooks.util.Tv.is(requireContext())) {
            screenOff.setVisible(false);
        }

        if (link.intertop.audiobooks.util.Tv.is(requireContext())) {
            // no phone sensor, no touch buttons of the player and no AI apps on a TV; its player always names the book
            for (String key : new String[] {"flip_pause", SeekStep.PREF_LONG, "ai_questions",
                    link.intertop.audiobooks.activity.BookActivity.PREF_BOOK_NAME, AuthorBlock.PREF,
                    link.intertop.audiobooks.widgets.Portrait.PREF}) {
                Preference unneeded = findPreference(key);
                if (unneeded != null) {
                    unneeded.setVisible(false);
                }
            }
        }

        ListPreference folders = findPreference(DownloadStorageHelper.PREF_FOLDER_LAYOUT);
        if (folders != null) {
            folders.setOnPreferenceChangeListener((p, value) -> {
                if (!DownloadStorageHelper.LAYOUT_CUSTOM.equals(value)) {
                    return true;
                }
                link.intertop.audiobooks.dialogs.FolderTemplateDialogFragment.show(getParentFragmentManager());
                return false; // chosen once the template is saved: onSharedPreferenceChanged
            });
        }

        for (String key : HiddenBooks.TEXTS) {
            preferenceClickListner(key, p -> {
                HideListDialogFragment.open(getChildFragmentManager(), key);
                return true;
            });
        }
        fillHidden();

        Preference questions = findPreference("ai_questions");
        if (questions != null) {
            questions.setOnPreferenceClickListener(p -> {
                link.intertop.audiobooks.dialogs.AiQuestionsDialogFragment.show(requireActivity());
                return true;
            });
        }

        Preference customEditPref = findPreference("pref_custom_palette_edit");
        if (customEditPref != null) {
            String current = AppThemes.currentPalette(requireContext());
            customEditPref.setVisible(AppThemes.PALETTE_CUSTOM.equals(current)
                    && !link.intertop.audiobooks.util.Tv.is(requireContext()));
            customEditPref.setOnPreferenceClickListener(p -> {
                showCustomPaletteMenu();
                return true;
            });
        }

        preferenceChangeListner(AppThemes.PREF_PALETTE, (preference, newValue) -> {
            if (customEditPref != null) {
                customEditPref.setVisible(AppThemes.PALETTE_CUSTOM.equals(newValue));
            }
            requireActivity().getWindow().getDecorView().post(App::recreateActivities);
            return true;
        });

        SliderPreference fontScale = findPreference(FontScale.PREF);
        if (fontScale != null) {
            fontScale.setFormatter(value -> getString(R.string.font_scale_value, Math.round(value)));
        }
        preferenceChangeListner(FontScale.PREF, (preference, newValue) -> {
            // stored after this returns: then every screen is built anew at the new size
            requireActivity().getWindow().getDecorView().post(App::recreateActivities);
            return true;
        });

        Preference motion = findPreference(Motion.PREF);
        if (motion != null && !Motion.allowed(requireContext())) {
            motion.setSummary(R.string.animations_off_in_system);
            motion.setEnabled(false);
        }
        preferenceChangeListner(Motion.PREF, (preference, newValue) -> {
            requireActivity().getWindow().getDecorView().post(App::recreateActivities); // it is in their themes
            return true;
        });

        CheckBoxPreference oneSpeed = findPreference(BookSound.PREF_ONE);
        if (oneSpeed != null) {
            oneSpeed.setSummaryProvider(p -> ((CheckBoxPreference) p).isChecked()
                    ? getString(R.string.one_speed_on, BookPresenter.speedText(BookSound.speed(null)))
                    : getString(R.string.one_speed_off));
            oneSpeed.setOnPreferenceChangeListener((preference, newValue) -> {
                if (Boolean.TRUE.equals(newValue)) { // from now on every book is at the speed of the last one played
                    BookSound.setOne(BookSound.ownSpeed(
                            new StorageUtil(requireContext().getApplicationContext()).loadLastPlayedUrl()));
                }
                return true;
            });
        }

        preferenceChangeListner("bufferSize", (preference, newValue) -> {
            String value = (String) newValue;
            if (value.equals("0")) return false;
            return value.matches("\\d{1,3}");
        });

        preferenceChangeListner("sorce_books", (preference, newValue) -> {
            Provider chosen = null;
            for (Provider provider : Provider.values()) {
                if (provider.prefValue.equals(newValue.toString())) {
                    chosen = provider;
                }
            }
            if (!Sources.isActive(chosen)) {
                fillSources(); // the list was filled before the active sources changed: only the active ones now
                return false;
            }
            Consts.setSOURCE(newValue.toString());
            return true;
        });

        preferenceClickListner("clear_history_search", preference -> {
            showAllert(preference.getContext(), R.string.confirm_clear_history_search,
                    (dialogInterface, i) -> {
                        SearchRecentSuggestions suggestions = new SearchRecentSuggestions(
                                preference.getContext(),
                                MySuggestionProvider.AUTHORITY, MySuggestionProvider.MODE);
                        suggestions.clearHistory();
                        // the saved last search holds the queries too
                        new link.intertop.audiobooks.search.SearchSnapshot.Store(
                                link.intertop.audiobooks.presenter.SearchbalePresenter.snapshotDir(
                                        preference.getContext())).clear();
                    });
            return true;
        });

        // database work on the storage worker, never on the main thread (DATA-07)
        preferenceClickListner("clear_history", preference -> {
            final Context app = preference.getContext().getApplicationContext();
            showAllert(preference.getContext(), R.string.confirm_clear_history,
                    (dialogInterface, i) -> FavoritePresenter.clearTable(app, Consts.TABLE_HISTORY, null));
            return true;
        });

        preferenceClickListner("clear_favorite", preference -> {
            final Context app = preference.getContext().getApplicationContext();
            showAllert(preference.getContext(), R.string.confirm_clear_favorite,
                    (dialogInterface, i) -> FavoritePresenter.clearTable(app, Consts.TABLE_FAVORITE, null));
            return true;
        });

        preferenceClickListner("clear_audio_list", preference -> {
            final Context app = preference.getContext().getApplicationContext();
            showAllert(preference.getContext(), R.string.confirm_clear_audio_list,
                    (dialogInterface, i) -> DownloadStorageHelper.submit(() -> {
                        AudioListDBModel dbModel = new AudioListDBModel(app);
                        dbModel.clearAll();
                        dbModel.closeDB();
                    }));
            return true;
        });

        preferenceClickListner("clear_savind", preference -> {
            final Context app = preference.getContext().getApplicationContext();
            showAllert(preference.getContext(), R.string.confirm_clear_saved,
                    (dialogInterface, i) -> DownloadStorageHelper.submit(() -> {
                        // every saved book: rows and recorded copies; imported books lose rows only
                        BooksDBModel dbModel = new BooksDBModel(app);
                        List<String> urls = new ArrayList<>();
                        for (BookPOJO book : dbModel.getAllSaved()) {
                            if (book.getUrl() != null) {
                                urls.add(book.getUrl());
                            }
                        }
                        dbModel.closeDB();
                        DownloadStorageHelper.removeBooks(app, urls);
                    }));
            return true;
        });

        preferenceClickListner("parentalControl", preference -> {
            startActivity(new Intent(getContext(), ParentalControlActivity.class));
            return true;
        });

        preferenceClickListner("backup", preference -> {
            try {
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("application/json");
                SimpleDateFormat formatForDateNow = new SimpleDateFormat("'AudioBook_backup_'yyyy_MM_dd_HH_mm_ss'.json'", Locale.forLanguageTag("UK"));
                intent.putExtra(Intent.EXTRA_TITLE, formatForDateNow.format(new Date()));
                createBackupLauncher.launch(intent);
            } catch (Exception e) {
                Toast.makeText(requireContext(), R.string.backup_not_created, Toast.LENGTH_SHORT).show();
            }
            return true;
        });

        preferenceClickListner(AppProxy.PREF, preference -> {
            if (getChildFragmentManager().findFragmentByTag(ProxyDialogFragment.TAG) == null) {
                new ProxyDialogFragment().show(getChildFragmentManager(), ProxyDialogFragment.TAG);
            }
            return true;
        });
        getChildFragmentManager().setFragmentResultListener(ProxyDialogFragment.RESULT_CLOSED, this,
                (requestKey, result) -> updateProxySummary());
        preferenceClickListner("pref_proxy_custom", preference -> {
            if (getChildFragmentManager().findFragmentByTag(CustomProxyDialogFragment.TAG) == null) {
                new CustomProxyDialogFragment().show(getChildFragmentManager(), CustomProxyDialogFragment.TAG);
            }
            return true;
        });
        // saving may have switched the built-in mode on or off
        getChildFragmentManager().setFragmentResultListener(CustomProxyDialogFragment.RESULT_CLOSED, this,
                (requestKey, result) -> updateProxySummary());
        updateProxySummary();

        boolean ignor;

        PowerManager pm = (PowerManager) requireContext().getSystemService(
                Context.POWER_SERVICE);
        if (pm != null) {

            UiModeManager uiModeManager = (UiModeManager) requireContext().getApplicationContext().getSystemService(
                    UI_MODE_SERVICE);

            if (uiModeManager == null || uiModeManager.getCurrentModeType()
                    == Configuration.UI_MODE_TYPE_TELEVISION) {
                ignor = true;
            } else {
                ignor = pm.isIgnoringBatteryOptimizations(requireContext().getPackageName());
            }
        } else {
            ignor = true;
        }

        if (ignor) {
            Preference preference = findPreference("reqest_ignor_battery_optimizetion");
            if (preference != null) {
                preference.setVisible(false);
            }
        } else {
            preferenceClickListner("reqest_ignor_battery_optimizetion",
                    preference -> {
                        try {
                            startActivity(new Intent(ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                        } catch (ActivityNotFoundException e) {
                            new StorageUtil(requireContext()).storeBattaryOptimizeDisenbled(true);
                        }
                        return true;
                    });
        }

        preferenceClickListner("restore", preference -> {
            try {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                restoreBackupLauncher.launch(intent);
            } catch (Exception e) {
                Toast.makeText(requireContext(), R.string.error_restored, Toast.LENGTH_SHORT).show();
            }
            return true;
        });

        preferenceClickListner("import_kniga_v_uhe", preference -> {
            ActivityImport.startActivity(requireActivity(), Consts.IMPORT_SITE_KNIGA_V_UHE);
            return true;
        });

        preferenceClickListner("import_abook", preference -> {
            ActivityImport.startActivity(requireActivity(), Consts.IMPORT_SITE_ABOOK);
            return true;
        });

        preferenceClickListner("download", preference -> {
            ClearSavedActivity.startActivity(requireActivity());
            return true;
        });

        Preference downloadPathPref = findPreference(DownloadStorageHelper.PREF_DOWNLOAD_PATH);
        if (downloadPathPref != null) {
            downloadPathPref.setSummary(folderSummary(requireContext()));
        }

        preferenceClickListner("pref_download_path", preference -> {
            showDownloadFolderDialog();
            return true;
        });

        Preference storePref = findPreference("pref_store_dir");
        if (storePref != null) {
            File store = App.getInstance().getDownloadCacheDir();
            storePref.setSummary(getString(R.string.store_dir_summary, store.getAbsolutePath(),
                    Formatter.formatShortFileSize(requireContext(), store.getUsableSpace())));
            storePref.setOnPreferenceClickListener(preference -> {
                showStoreDialog();
                return true;
            });
        }

        preferenceChangeListner(DownloadStorageHelper.PREF_AUTO_EXPORT, (preference, newValue) -> {
            if (Boolean.TRUE.equals(newValue)) {
                // once the value is stored: downloads completed while it was off go to the download folder now
                Context app = requireContext().getApplicationContext();
                new android.os.Handler(android.os.Looper.getMainLooper())
                        .post(() -> DownloadStorageHelper.exportPending(app));
            }
            return true;
        });
    }

    /** The volumes the download store can live on, the current one checked; another one moves it there. */
    private void showStoreDialog() {
        Context context = requireContext();
        List<StoreLocation.Volume> volumes = StoreLocation.volumes(context);
        File current = App.getInstance().getDownloadCacheDir();
        CharSequence[] items = new CharSequence[volumes.size()];
        int checked = -1;
        for (int i = 0; i < items.length; i++) {
            StoreLocation.Volume volume = volumes.get(i);
            items[i] = getString(R.string.store_volume_item,
                    getString(volume.removable ? R.string.store_volume_removable : R.string.store_volume_primary),
                    Formatter.formatShortFileSize(context, volume.freeBytes()), volume.store.getAbsolutePath());
            if (volume.store.equals(current)) {
                checked = i;
            }
        }
        new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(context)
                .setTitle(R.string.store_dir_dialog)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    dialog.dismiss();
                    File target = volumes.get(which).store;
                    if (!target.equals(current)) {
                        confirmStoreMove(current, target);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void confirmStoreMove(@NonNull File current, @NonNull File target) {
        final Context app = requireContext().getApplicationContext();
        DownloadStorageHelper.submit(() -> {
            long size = StoreLocation.size(current);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                Context context = getContext();
                if (context == null) {
                    return;
                }
                String where = target.getAbsolutePath();
                String message = size > 0
                        ? getString(R.string.store_move_confirm, Formatter.formatShortFileSize(context, size), where)
                        : getString(R.string.store_switch_confirm, where);
                new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(context)
                        .setTitle(R.string.store_dir_dialog)
                        .setMessage(message)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.ok, (d, w) -> {
                            AlertDialog progress = new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(context)
                                    .setMessage(R.string.store_moving)
                                    .setCancelable(false)
                                    .show();
                            StoreLocation.move(app, target, error -> {
                                try {
                                    if (progress.isShowing()) {
                                        progress.dismiss();
                                    }
                                } catch (IllegalArgumentException ignored) {
                                    // the activity was recreated meanwhile: the dialog's window went with it
                                }
                                Toast.makeText(app, error, Toast.LENGTH_LONG).show();
                            });
                        })
                        .show();
            });
        });
    }

    /** The folder, and that the user may put books there too. */
    private static String folderSummary(@NonNull Context context) {
        return DownloadStorageHelper.getDownloadPath(context) + "\n" + context.getString(R.string.download_folder_own_books);
    }

    private void showDownloadFolderDialog() {
        Context context = getContext();
        if (context == null) return;

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 101);
            }
        }

        CharSequence[] options = new CharSequence[]{"Выбрать папку (Проводник)", "Сбросить на стандартную"};
        AlertDialog.Builder builder = new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(context);
        builder.setTitle("Папка для скачивания");
        builder.setItems(options, (dialog, which) -> {
            if (which == 0) {
                if (!DownloadStorageHelper.openFolderPicker(folderPickerLauncher)) {
                    showFallbackFolderSelectionDialog(context);
                }
            } else if (which == 1) {
                DownloadStorageHelper.resetToDefault(context);
                Preference pref = findPreference(DownloadStorageHelper.PREF_DOWNLOAD_PATH);
                if (pref != null) {
                    pref.setSummary(folderSummary(context));
                }
                DownloadStorageHelper.scanAndImportDownloadedBooks(context.getApplicationContext());
                Toast.makeText(context, "Сброшено на стандартную папку", Toast.LENGTH_SHORT).show();
            }
        });
        builder.show();
    }

    private void showFallbackFolderSelectionDialog(Context context) {
        java.util.List<DownloadStorageHelper.StorageOption> options = DownloadStorageHelper.getAvailableStorageOptions(context);
        ArrayList<String> titles = new ArrayList<>();
        for (DownloadStorageHelper.StorageOption opt : options) {
            titles.add(opt.title + "\n" + opt.path);
        }
        titles.add("✏️ Указать свой путь вручную");

        new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(context)
                .setTitle("Выберите место для скачивания книг")
                .setItems(titles.toArray(new CharSequence[0]), (dialog, which) -> {
                    if (which < options.size()) {
                        DownloadStorageHelper.StorageOption selected = options.get(which);
                        File dir = new File(selected.path);
                        if (!dir.exists()) {
                            dir.mkdirs();
                        }
                        DownloadStorageHelper.saveDownloadPath(context, selected.path);
                        Preference pref = findPreference(DownloadStorageHelper.PREF_DOWNLOAD_PATH);
                        if (pref != null) {
                            pref.setSummary(folderSummary(context));
                        }
                        DownloadStorageHelper.scanAndImportDownloadedBooks(context.getApplicationContext());
                        Toast.makeText(context, "Папка установлена: " + selected.path, Toast.LENGTH_LONG).show();
                    } else {
                        showManualPathInputDialog(context);
                    }
                })
                .show();
    }

    private void showManualPathInputDialog(Context context) {
        android.widget.EditText input = new android.widget.EditText(context);
        input.setHint("/storage/emulated/0/Download/AudioBooks");
        input.setText(DownloadStorageHelper.getDownloadPath(context));
        new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(context)
                .setTitle("Укажите путь к папке")
                .setView(input)
                .setPositiveButton("ОК", (dialog, which) -> {
                    String path = input.getText().toString().trim();
                    if (!path.isEmpty()) {
                        File dir = new File(path);
                        if (!dir.exists()) {
                            dir.mkdirs();
                        }
                        DownloadStorageHelper.saveDownloadPath(context, path);
                        Preference pref = findPreference(DownloadStorageHelper.PREF_DOWNLOAD_PATH);
                        if (pref != null) {
                            pref.setSummary(folderSummary(context));
                        }
                        DownloadStorageHelper.scanAndImportDownloadedBooks(context.getApplicationContext());
                        Toast.makeText(context, "Папка установлена: " + path, Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private final ActivityResultLauncher<Intent> folderPickerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                try {
                    if (result.getResultCode() == android.app.Activity.RESULT_OK && result.getData() != null) {
                        Context context = getContext();
                        if (context != null) {
                            DownloadStorageHelper.saveDownloadUri(context.getApplicationContext(), result.getData());
                            Preference pref = findPreference(DownloadStorageHelper.PREF_DOWNLOAD_PATH);
                            if (pref != null) {
                                pref.setSummary(folderSummary(context));
                            }
                            DownloadStorageHelper.scanAndImportDownloadedBooks(context.getApplicationContext());
                        }
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
            });

    @Override
    public void onPermissionsGranted(int requestCode, @NonNull List<String> perms) {
        if (requestCode == EXTERNAL_STORAGE_PERMISSION_REQUEST_CODE) {
            showAllert(requireContext(), R.string.confirm_restore,
                    restoreClickListnere);
        }
    }

    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences,
            String key) {
        if (AppProxy.PREF_MODE.equals(key)) {
            updateProxySummary();
        }
        if (DownloadStorageHelper.PREF_FOLDER_LAYOUT.equals(key)
                || DownloadStorageHelper.PREF_FOLDER_TEMPLATE.equals(key)) { // the template's window writes both
            ListPreference folders = findPreference(DownloadStorageHelper.PREF_FOLDER_LAYOUT);
            if (folders != null) {
                folders.setValue(sharedPreferences.getString(DownloadStorageHelper.PREF_FOLDER_LAYOUT,
                        DownloadStorageHelper.LAYOUT_NESTED));
                updatePrefSummary(folders);
            }
        }
        if (AppThemes.PREF_PALETTE.equals(key) && getActivity() != null) {
            requireActivity().getWindow().getDecorView().post(App::recreateActivities);
        }
        if (RadioService.PREF_SHOWN.equals(key) && getActivity() instanceof MainActivity) {
            if (!RadioService.isShown(requireContext())) {
                RadioService.stop(requireContext());
            }
            ((MainActivity) requireActivity()).updateRadioEntry();
        }
        if (Sources.PREF.equals(key) && getView() != null) {
            // posted: the save that wrote the list moves the catalog source right after it (an undo too)
            getView().post(() -> {
                if (isAdded()) {
                    fillSources();
                    initSourcesEntry();
                }
            });
        }
        if (HiddenBooks.TEXTS.contains(key)) {
            fillHidden();
        }
        updatePrefSummary(findPreference(key));
    }

    /** «Не показывать»: each list says what is on it, the latest first. */
    private void fillHidden() {
        for (String key : HiddenBooks.TEXTS) {
            Preference list = findPreference(key);
            if (list != null) {
                String entries = HideListDialogFragment.summary(requireContext(), key);
                list.setSummary(entries.isEmpty() ? getString(R.string.hide_none) : entries);
            }
        }
    }

    /** Writes a backup; returns the number of unreadable rows left out, or -1 when nothing was written. */
    private int performBackupToStream(Context context, java.io.OutputStream os) {
        try {
            BackupPOJO backup = createBackup(context);
            Gson gson = new GsonBuilder().create();
            try (java.io.OutputStreamWriter writer = new java.io.OutputStreamWriter(os, java.nio.charset.StandardCharsets.UTF_8)) {
                writer.write(gson.toJson(backup));
                writer.flush();
            }
            return backup.getSkippedRows();
        } catch (Exception e) {
            Log.e("SettingsFragment", "Backup error", e);
            return -1;
        }
    }

    /** Every table restore reads, plus the format version; rows that cannot be read are skipped and counted. */
    private static BackupPOJO createBackup(Context context) {
        BooksDBModel booksDBModel = new BooksDBModel(context);
        AudioDBModel audioDBModel = new AudioDBModel(context);
        AudioListDBModel audioListDBModel = new AudioListDBModel(context);
        BackupPOJO backup = new BackupPOJO();
        backup.setBooksFavorite(booksDBModel.getAllFavorite());
        backup.setBooksHistory(booksDBModel.getAllHistory());
        backup.setBooksSaved(booksDBModel.getAllSaved());
        backup.setAudio(audioDBModel.getAll());
        backup.setAudioList(audioListDBModel.getAll());
        backup.setPeopleFavorite(FavoritePeople.get(context).backup());
        backup.setBookmarks(BookmarkPOJO.ofAll(
                link.intertop.audiobooks.room.AppDatabase.getDatabase(context).bookmarkDao().getAll()));
        link.intertop.audiobooks.room.AppDatabase stats = link.intertop.audiobooks.room.AppDatabase.getDatabase(context);
        ArrayList<ListenDayPOJO> listenDays = new ArrayList<>();
        for (link.intertop.audiobooks.room.ListenDayEntity day : stats.listenDayDao().getAll()) {
            listenDays.add(new ListenDayPOJO(day.day, day.listenedMs));
        }
        backup.setListenDays(listenDays);
        ArrayList<FinishedBookPOJO> finished = new ArrayList<>();
        for (link.intertop.audiobooks.room.FinishedBookEntity book : stats.finishedBookDao().getAll()) {
            finished.add(new FinishedBookPOJO(book.urlBook, book.finishedAt, book.name, book.author,
                    book.artist, book.series, book.time));
        }
        backup.setFinished(finished);
        backup.setListened(link.intertop.audiobooks.model.ListenedMarks.entries(context));
        backup.setCovers(link.intertop.audiobooks.policy.CustomCover.entries());
        backup.setSound(link.intertop.audiobooks.policy.BookSound.entries());
        backup.setSkips(link.intertop.audiobooks.policy.BookSkip.entries());
        backup.setShelves(link.intertop.audiobooks.model.Shelves.entries());
        backup.setQuestions(link.intertop.audiobooks.model.AiQuestions.entries());
        backup.setNotes(link.intertop.audiobooks.model.BookNotes.entries());
        backup.setHidden(HiddenBooks.lists(context));
        backup.setPlaces(new link.intertop.audiobooks.pojo.StorageUtil(context).checkpoints());
        backup.setSkippedRows(booksDBModel.getSkippedRows() + audioDBModel.getSkippedRows());
        if (backup.getSkippedRows() > 0) {
            Log.w("SettingsFragment", "Backup left out " + backup.getSkippedRows() + " unreadable rows");
        }
        return backup;
    }

    private String backupResultMessage(int skipped) {
        if (skipped > 0) return getString(R.string.backup_created_skipped, skipped);
        return getString(skipped == 0 ? R.string.backup_created : R.string.backup_not_created);
    }

    private boolean performRestoreFromStream(Context context, java.io.InputStream is) {
        try {
            StringBuilder sb = new StringBuilder();
            try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(is, java.nio.charset.StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append("\n");
                }
            }
            return restore(context, sb.toString());
        } catch (Exception e) {
            Log.e("SettingsFragment", "Restore error", e);
            return false;
        }
    }

    /** Returns the number of unreadable rows left out of the written file, or -1 when nothing was written. */
    private int backup(@NotNull Context context, @NotNull String dir) {
        BackupPOJO backup = createBackup(context);
        GsonBuilder builder = new GsonBuilder();
        Gson gson = builder.create();
        FileWriter writer;
        Date dateNow = new Date();
        SimpleDateFormat formatForDateNow = new SimpleDateFormat(
                "'AudioBook_backup_'yyyy_MM_dd_HH_mm_ss",
                Locale.forLanguageTag("UK"));

        String name = dir + "/" + formatForDateNow.format(dateNow) + ".json";

        try {
            File targetDir = new File(dir);
            if (!targetDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                targetDir.mkdirs();
            }
            writer = new FileWriter(name);
            writer.write(gson.toJson(backup));
            writer.close();
        } catch (IOException e) {
            try {
                Context ctx = getContext();
                if (ctx != null) {
                    File fallbackDir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    if (fallbackDir != null) {
                        if (!fallbackDir.exists()) {
                            //noinspection ResultOfMethodCallIgnored
                            fallbackDir.mkdirs();
                        }
                        name = fallbackDir.getAbsolutePath() + "/" + formatForDateNow.format(dateNow) + ".json";
                        writer = new FileWriter(name);
                        writer.write(gson.toJson(backup));
                        writer.close();
                        return backup.getSkippedRows();
                    }
                }
            } catch (Exception ignored) {}
            return -1;
        }

        return backup.getSkippedRows();
    }

    private void initSummary(Preference p) {
        if (p instanceof PreferenceGroup) {
            PreferenceGroup pGrp = (PreferenceGroup) p;
            for (int i = 0; i < pGrp.getPreferenceCount(); i++) {
                initSummary(pGrp.getPreference(i));
            }
        } else {
            updatePrefSummary(p);
        }
    }

    private void preferenceChangeListner(@NotNull String key,
            @NotNull Preference.OnPreferenceChangeListener change) {
        Preference preference = findPreference(key);
        if (preference != null) {
            preference.setOnPreferenceChangeListener(change);
        }
    }

    private void preferenceClickListner(@NotNull String key,
            @NotNull Preference.OnPreferenceClickListener click) {
        Preference preference = findPreference(key);
        if (preference != null) {
            preference.setOnPreferenceClickListener(click);
        }
    }

    private String readTextFile(File file) {
        StringBuilder myData = new StringBuilder();
        try {
            FileInputStream fis = new FileInputStream(file);
            DataInputStream in = new DataInputStream(fis);
            BufferedReader br = new BufferedReader(new InputStreamReader(in));

            String strLine;
            while ((strLine = br.readLine()) != null) {
                myData.append(strLine).append("\n");
            }
            br.close();
            in.close();
            fis.close();
        } catch (IOException e) {
            Log.e("login activity", "Can not read file: " + e);
        }
        return myData.toString();
    }

    /**
     * Validates the whole document first, then replaces every table it carries in one transaction, so a bad
     * file or a failed write leaves the database as it was. A table whose collection is absent is not touched.
     */
    private boolean restore(@NotNull Context context, @NotNull String file) {
        final BackupPOJO backup;
        try {
            backup = BackupPOJO.parse(file);
        } catch (BackupPOJO.InvalidBackupException e) {
            Log.w("SettingsFragment", "Backup rejected", e);
            return false;
        }
        BooksDBModel booksDBModel = new BooksDBModel(context);
        AudioDBModel audioDBModel = new AudioDBModel(context);
        AudioListDBModel audioListDBModel = new AudioListDBModel(context);
        link.intertop.audiobooks.room.AppDatabase database = booksDBModel.getDatabase();
        try {
            database.runInTransaction(() -> {
                if (backup.getBooksFavorite() != null) {
                    database.favoriteDao().deleteAll();
                    for (int i = 0; i < backup.getBooksFavorite().size(); i++) {
                        booksDBModel.addFavorite(backup.getBooksFavorite().get(
                                backup.getBooksFavorite().size() - 1 - i));
                    }
                }

                if (backup.getBooksHistory() != null) {
                    database.historyDao().deleteAll();
                    for (int i = 0; i < backup.getBooksHistory().size(); i++) {
                        // undated (0): restored rows show only in «За всё время», never as opened today
                        booksDBModel.addHistory(
                                backup.getBooksHistory().get(backup.getBooksHistory().size() - 1 - i), 0);
                    }
                }

                if (backup.getBooksSaved() != null) {
                    database.savedDao().deleteAll();
                    for (int i = 0; i < backup.getBooksSaved().size(); i++) {
                        booksDBModel.addSaved(
                                backup.getBooksSaved().get(backup.getBooksSaved().size() - 1 - i));
                    }
                }

                if (backup.getAudio() != null) {
                    database.audioDao().deleteAll();
                    for (int i = 0; i < backup.getAudio().size(); i++) {
                        audioDBModel.add(backup.getAudio().get(backup.getAudio().size() - 1 - i));
                    }
                }

                if (backup.getAudioList() != null) {
                    audioListDBModel.clearAll();
                    for (int i = 0; i < backup.getAudioList().size(); i++) {
                        audioListDBModel.add(backup.getAudioList().get(i));
                    }
                }

                if (backup.getListenDays() != null) {
                    database.listenDayDao().deleteAll();
                    for (ListenDayPOJO day : backup.getListenDays()) {
                        link.intertop.audiobooks.room.ListenDayEntity row = new link.intertop.audiobooks.room.ListenDayEntity();
                        row.day = day.getDay();
                        row.listenedMs = day.getListenedMs();
                        database.listenDayDao().insert(row);
                    }
                }
                if (backup.getFinished() != null) {
                    database.finishedBookDao().deleteAll();
                    for (FinishedBookPOJO book : backup.getFinished()) {
                        link.intertop.audiobooks.room.FinishedBookEntity row =
                                new link.intertop.audiobooks.room.FinishedBookEntity();
                        row.urlBook = book.getUrlBook();
                        row.finishedAt = book.getFinishedAt();
                        row.name = book.getName();
                        row.author = book.getAuthor();
                        row.artist = book.getArtist();
                        row.series = book.getSeries();
                        row.time = book.getTime();
                        database.finishedBookDao().insert(row);
                    }
                }
                if (backup.getBookmarks() != null) {
                    database.bookmarkDao().deleteAll();
                    for (BookmarkPOJO mark : backup.getBookmarks()) {
                        database.bookmarkDao().insert(mark.toEntity());
                    }
                }
                if (backup.getPeopleFavorite() != null) {
                    FavoritePeople.replaceAll(database, backup.getPeopleFavorite());
                }
            });
            if (backup.getPeopleFavorite() != null) {
                FavoritePeople.get(context).reload();
            }
            if (backup.getListened() != null) {
                link.intertop.audiobooks.model.ListenedMarks.restore(context, backup.getListened());
            }
            if (backup.getCovers() != null) {
                link.intertop.audiobooks.policy.CustomCover.restore(backup.getCovers());
            }
            if (backup.getSound() != null) {
                link.intertop.audiobooks.policy.BookSound.restore(backup.getSound());
            }
            if (backup.getSkips() != null) {
                link.intertop.audiobooks.policy.BookSkip.restore(backup.getSkips());
            }
            if (backup.getShelves() != null) {
                link.intertop.audiobooks.model.Shelves.restore(backup.getShelves());
            }
            if (backup.getQuestions() != null) {
                link.intertop.audiobooks.model.AiQuestions.restore(backup.getQuestions());
            }
            if (backup.getNotes() != null) {
                link.intertop.audiobooks.model.BookNotes.restore(backup.getNotes());
            }
            if (backup.getHidden() != null) {
                HiddenBooks.restore(context, backup.getHidden());
            }
            link.intertop.audiobooks.model.BackupPlaces.restore(context, backup);
            return true;
        } catch (RuntimeException e) {
            Log.e("SettingsFragment", "Restore failed, database left unchanged", e);
            return false;
        }
    }

    private void showAllert(@NotNull Context context, int message,
            DialogInterface.OnClickListener onClickListener) {
        AlertDialog.Builder alert = new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(context);
        alert.setTitle(R.string.app_name);
        alert.setMessage(message);
        alert.setPositiveButton(R.string.yes, onClickListener);
        alert.setCancelable(true);
        alert.setNegativeButton(R.string.cancel, null);
        alert.show();
    }

    /** An accent this dark makes the labels and icons it colours unreadable on a dark surface. */
    private boolean isTooDarkForText(int color) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(color, hsv);
        return hsv[2] < 0.25f;
    }

    private void showCustomPaletteMenu() {
        Context context = requireContext();
        String[] items = new String[] {
                getString(R.string.custom_color_bg) + " (" + AppThemes.formatHex(AppThemes.getCustomColor(context, AppThemes.SLOT_BG)) + ")",
                getString(R.string.custom_color_surface) + " (" + AppThemes.formatHex(AppThemes.getCustomColor(context, AppThemes.SLOT_SURFACE)) + ")",
                getString(R.string.custom_color_accent) + " (" + AppThemes.formatHex(AppThemes.getCustomColor(context, AppThemes.SLOT_ACCENT)) + ")"
        };

        com.google.android.material.dialog.MaterialAlertDialogBuilder builder =
                new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(context)
                .setTitle(R.string.custom_colors_title)
                .setItems(items, (dialog, which) -> {
                    int slot = which;
                    int initial = AppThemes.getCustomColor(context, slot);
                    String title = (slot == AppThemes.SLOT_BG) ? getString(R.string.custom_color_bg)
                            : (slot == AppThemes.SLOT_SURFACE) ? getString(R.string.custom_color_surface)
                            : getString(R.string.custom_color_accent);
                    boolean isDarkClamped = (slot != AppThemes.SLOT_ACCENT);

                    link.intertop.audiobooks.dialogs.ColorPickerDialog.show(context, title, initial, isDarkClamped, newColor -> {
                        AppThemes.setCustomColor(context, slot, newColor);
                        if (slot == AppThemes.SLOT_ACCENT && isTooDarkForText(newColor)) {
                            Toast.makeText(context, R.string.custom_accent_too_dark, Toast.LENGTH_LONG).show();
                        }
                        PaletteBinder.bindPreferences(SettingsFragment.this);
                        if (getListView() != null && getListView().getAdapter() != null) {
                            getListView().getAdapter().notifyDataSetChanged();
                        }
                        if (getActivity() != null) {
                            requireActivity().getWindow().getDecorView().post(App::recreateActivities);
                        }
                    });
                })
                .setNegativeButton(R.string.cancel, null);

        androidx.appcompat.app.AlertDialog dialog = builder.create();
        dialog.show();
    }

    private void updatePrefSummary(Preference p) {
        if (p instanceof ListPreference) {
            ListPreference listPref = (ListPreference) p;
            p.setSummary(SeekStep.PREF.equals(p.getKey())
                    ? getString(R.string.seek_step_summary, listPref.getEntry())
                    : SeekStep.PREF_LONG.equals(p.getKey())
                            ? getString(R.string.seek_step_long_summary,
                                    String.valueOf(listPref.getEntry()).toLowerCase(new java.util.Locale("ru")))
                    : SeekStep.PREF_KEYS.equals(p.getKey())
                            ? getString(R.string.media_keys_step_summary,
                                    String.valueOf(listPref.getEntry()).toLowerCase(new java.util.Locale("ru")))
                    : BookSound.PREF_STEP.equals(p.getKey())
                            ? getString(R.string.sound_step_summary, listPref.getEntry())
                    : "force_stop".equals(p.getKey())
                            ? ("0".equals(listPref.getValue()) || listPref.getValue() == null
                                    ? getString(R.string.force_stop_off)
                                    : getString(R.string.force_stop_summary,
                                            String.valueOf(listPref.getEntry()).replace(' ', '\u00A0')))
                    : DownloadStorageHelper.PREF_FOLDER_LAYOUT.equals(p.getKey())
                            ? (DownloadStorageHelper.LAYOUT_CUSTOM.equals(listPref.getValue())
                                    ? getString(R.string.folder_template_summary, PreferenceManager
                                            .getDefaultSharedPreferences(requireContext())
                                            .getString(DownloadStorageHelper.PREF_FOLDER_TEMPLATE, ""))
                                    : getString(R.string.folder_layout_summary, listPref.getEntry()))
                            : listPref.getEntry());
        } else if (p instanceof EditTextPreference) {
            EditTextPreference editTextPref = (EditTextPreference) p;
            if (p.getTitle().toString().toLowerCase().contains("password")) {
                p.setSummary("******");
            } else {
                p.setSummary(editTextPref.getText());
            }
        } else if (p instanceof MultiSelectListPreference) {
            MultiSelectListPreference multiSelectPref = (MultiSelectListPreference) p;
            Set<String> values = multiSelectPref.getValues();
            CharSequence[] entries = multiSelectPref.getEntries();
            CharSequence[] entryValues = multiSelectPref.getEntryValues();
            StringBuilder summary = new StringBuilder();
            boolean isFirst = true;
            for (String value : values) {
                for (int i = 0; i < entryValues.length; i++) {
                    if (entryValues[i].equals(value)) {
                        if (!isFirst) {
                            summary.append(", ");
                        }
                        summary.append(entries[i]);
                        isFirst = false;
                        break;
                    }
                }
            }
            p.setSummary(summary.toString());
        }
    }

    @Override
    public void onPermissionsDenied(int requestCode, @NonNull List<String> perms) {
        if (requestCode == EXTERNAL_STORAGE_PERMISSION_REQUEST_CODE) {
            Toast.makeText(getContext(), getString(R.string.worning_not_allowed_read_storege),
                    Toast.LENGTH_SHORT).show();
        }
    }

}
