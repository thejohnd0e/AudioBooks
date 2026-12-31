package link.intertop.audiobooks.sync;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.AppThemes;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.policy.BookSound;
import link.intertop.audiobooks.policy.HiddenBooks;
import link.intertop.audiobooks.search.GenrePicks;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.search.Sources;
import link.intertop.audiobooks.service.RadioService;
import link.intertop.audiobooks.service.SkipSilenceProcessor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * The settings that follow the user to every device, as text in {@link Snapshot#prefs}: a whitelist with the type
 * and the valid values of each, since the app reads them with fixed types. Device matters (paths, proxies and routes,
 * cookies, the parental PIN, caches) are not on it, nor is the equalizer's window: every device has its own speakers,
 * and a boost made for a phone would be far too loud on a TV.
 */
final class SyncedSettings {

    /** Default preferences holding text. */
    private static final List<String> TEXTS = new ArrayList<>(Arrays.asList(AppThemes.PREF_PALETTE, "pref_theme", "books_adapter_layout_pref", "seek_step", "media_keys_step", "force_stop",
            BookSound.PREF_STEP, link.intertop.audiobooks.policy.PersonNames.PREF,
            "pref_sort_favorite", "pref_start_screen", Sources.PREF, Sources.SELECTED,
            GenrePicks.PREF_FAVORITES));
    /** The list settings among them, with the array of their values. */
    private static final Map<String, Integer> LISTS = new HashMap<>();
    /** Default preferences holding a flag; also the search checkbox of every source. */
    private static final List<String> FLAGS = new ArrayList<>(Arrays.asList("history_procent", "autoPlayPref", "reproductionPref",
            "seekToPausePref", "rewind_back",
            BookSound.PREF_ONE,
            "search_pref", "pref_play_last_book", "flip_pause", "pref_check_releases", SkipSilenceProcessor.PREF,
            RadioService.PREF_SHOWN, link.intertop.audiobooks.activity.BookActivity.PREF_BOOK_NAME,
            link.intertop.audiobooks.fragment.AuthorBlock.PREF,
            link.intertop.audiobooks.widgets.Portrait.PREF,
            link.intertop.audiobooks.util.RelatedRows.PREF));
    /** Default preferences holding a whole number. */
    private static final List<String> NUMBERS = Arrays.asList(SkipSilenceProcessor.PREF_LEVEL, BookSound.PREF_ONE_VALUE);
    static {
        TEXTS.addAll(HiddenBooks.TEXTS);
        for (Provider provider : Provider.values()) {
            FLAGS.add(provider.prefKey);
        }
        FLAGS.addAll(HiddenBooks.SWITCHES.keySet());
        LISTS.put(AppThemes.PREF_PALETTE, R.array.settings_palette_values);
        LISTS.put("pref_theme", R.array.settings_them_values);
        LISTS.put("books_adapter_layout_pref", R.array.books_adapter_layout_values);
        LISTS.put(link.intertop.audiobooks.policy.PersonNames.PREF, R.array.people_names_values);
        LISTS.put("seek_step", R.array.seek_step_values);
        LISTS.put("media_keys_step", R.array.media_keys_step_values);
        LISTS.put("force_stop", R.array.force_stop_values);
        LISTS.put(BookSound.PREF_STEP, R.array.sound_step_values);
        LISTS.put("pref_sort_favorite", R.array.settings_sort_values);
        LISTS.put("pref_start_screen", R.array.settings_start_screen_values);
    }

    private SyncedSettings() {
    }

    /** The synced settings that are set here, as text. */
    static Map<String, String> read(Context app) {
        Map<String, String> out = new TreeMap<>();
        Map<String, ?> values = PreferenceManager.getDefaultSharedPreferences(app).getAll();
        for (String key : TEXTS) {
            if (values.get(key) instanceof String) {
                out.put(key, (String) values.get(key));
            }
        }
        for (String key : FLAGS) {
            if (values.get(key) instanceof Boolean) {
                out.put(key, values.get(key).toString());
            }
        }
        for (String key : NUMBERS) {
            if (values.get(key) instanceof Integer) {
                out.put(key, values.get(key).toString());
            }
        }
        return out;
    }

    /**
     * Writes the settings {@code to} changed against {@code was}, each with its type, unless it changed here
     * meanwhile; a value this version does not take stays in {@code kept} as it is here. Then what holds a setting
     * in memory (the sources, the night mode) follows it.
     */
    static void apply(Context app, Map<String, String> was, Map<String, String> to, Map<String, String> kept) {
        SharedPreferences main = PreferenceManager.getDefaultSharedPreferences(app);
        Map<String, String> now = read(app);
        SharedPreferences.Editor mainEdit = main.edit();
        Set<String> written = new HashSet<>();
        for (Map.Entry<String, String> e : to.entrySet()) {
            String key = e.getKey(), value = e.getValue();
            if (value.equals(was.get(key))) {
                continue;
            }
            if (!allowed(app, key, value)) {
                DeviceState.unapplied(kept, was, key);
                continue;
            }
            if (!Objects.equals(now.get(key), was.get(key))) {
                continue;
            }
            if (FLAGS.contains(key)) {
                mainEdit.putBoolean(key, Boolean.parseBoolean(value));
            } else if (NUMBERS.contains(key)) {
                mainEdit.putInt(key, Integer.parseInt(value));
            } else {
                mainEdit.putString(key, value);
            }
            written.add(key);
        }
        if (written.isEmpty()) {
            return;
        }
        mainEdit.apply();
        new Handler(Looper.getMainLooper()).post(() -> {
            if (written.contains(Sources.PREF) || written.contains(Sources.SELECTED)) {
                Sources.load(main); // may change the selection: it must stay an active source
                String selected = main.getString(Sources.SELECTED, null);
                if (selected != null) {
                    Consts.setSOURCE(selected);
                }
            }
            if (written.contains(AppThemes.PREF_PALETTE) || written.contains("pref_theme")) {
                AppThemes.applyNightMode(app);
                App.recreateActivities();
            }
        });
    }

    /** Whether this version takes {@code value} for the synced setting {@code key}. */
    private static boolean allowed(Context app, String key, String value) {
        Integer values = LISTS.get(key);
        if (values != null) { // one of the list's values: the start screen, for one, is read as a number
            return Arrays.asList(app.getResources().getStringArray(values)).contains(value);
        }
        if (FLAGS.contains(key)) {
            return value.equals("true") || value.equals("false");
        }
        if (HiddenBooks.TEXTS.contains(key)) {
            return true; // lines of the listener's own; a genre of another version is skipped when read
        }
        switch (key) {
            case SkipSilenceProcessor.PREF_LEVEL:
                try {
                    int level = Integer.parseInt(value);
                    return level >= SkipSilenceProcessor.MIN_LEVEL && level <= SkipSilenceProcessor.MAX_LEVEL;
                } catch (NumberFormatException e) {
                    return false;
                }
            case BookSound.PREF_ONE_VALUE:
                return BookSound.isOneValue(value);
            case Sources.PREF:
                return true; // Sources.load keeps the known sources of any text
            case Sources.SELECTED:
                for (Provider provider : Provider.values()) {
                    if (provider.prefValue.equals(value)) {
                        return true;
                    }
                }
                return false;
            case GenrePicks.PREF_FAVORITES: // every name one of this version's genres
                return value.isEmpty() || GenrePicks.parse(value).size() == value.split(",", -1).length;
            default:
                return false; // not synced by this version
        }
    }
}
