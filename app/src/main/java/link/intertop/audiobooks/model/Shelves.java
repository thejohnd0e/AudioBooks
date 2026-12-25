package link.intertop.audiobooks.model;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.pojo.BookPOJO;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The user's shelves: named parts of the favourite books, a book on any number of them. A shelf has only books that
 * are favourites: putting one on a shelf makes it a favourite (dialogs.ShelfDialog), and a book leaving the favourites
 * leaves every shelf ({@link #forget}). An empty shelf stays until the user deletes it.
 *
 * <p>Kept as flat entries, which the sync merges one by one: {@code s:<id>} → "created|name" for a shelf, and
 * {@code b:<id>|<canonical book URL>} → when the book was put there. Synced and backed up as these entries
 * ({@link #entries}, {@link #applySynced}, {@link #restore}), always {@link #normalized}.
 */
public final class Shelves {

    public static final int MAX_NAME = 40;

    /** One shelf; its id never changes, its name may. */
    public static final class Shelf {
        @NonNull
        public final String id;
        @NonNull
        public final String name;
        final long created;

        Shelf(@NonNull String id, @NonNull String name, long created) {
            this.id = id;
            this.name = name;
            this.created = created;
        }
    }

    private static final String FILE = "shelves";
    private static final String SHELF = "s:", BOOK = "b:";
    private static final Object LOCK = new Object();
    /** Told when the user changed the shelves on this device, not when a sync did. */
    @Nullable
    private static volatile Runnable userListener;

    private Shelves() {
    }

    // ---------------------------------------------------------------- reading

    /** Every shelf, the first made first. */
    @NonNull
    public static List<Shelf> all() {
        return shelves(entries());
    }

    @Nullable
    public static Shelf get(@Nullable String id) {
        return id == null ? null : shelf(SHELF + id, prefs().getString(SHELF + id, null));
    }

    /** The shelf named so, whatever the case and the spaces around; null when there is none. */
    @Nullable
    public static Shelf named(@NonNull String name) {
        for (Shelf shelf : all()) {
            if (sameName(shelf.name, name)) {
                return shelf;
            }
        }
        return null;
    }

    public static boolean has(@NonNull String id, @NonNull String bookUrl) {
        return prefs().contains(bookKey(id, bookUrl));
    }

    /** The books of {@code books} on the shelf {@code id}, in their order. */
    @NonNull
    public static ArrayList<BookPOJO> only(@NonNull List<BookPOJO> books, @NonNull String id) {
        ArrayList<BookPOJO> result = new ArrayList<>();
        for (BookPOJO book : books) {
            if (book.getUrl() != null && has(id, book.getUrl())) {
                result.add(book);
            }
        }
        return result;
    }

    /** The one follower of the user's own changes (the sync, which sends them). */
    public static void setUserListener(@Nullable Runnable listener) {
        userListener = listener;
    }

    // ---------------------------------------------------------------- the user's changes

    /** Makes a shelf, or finds the one named so; returns its id. The name must not be blank. */
    @NonNull
    public static String create(@NonNull String name) {
        synchronized (LOCK) {
            Shelf existing = named(name);
            if (existing != null) {
                return existing.id;
            }
            String id = UUID.randomUUID().toString().substring(0, 8);
            prefs().edit().putString(SHELF + id, System.currentTimeMillis() + "|" + cleanName(name)).apply();
            changed();
            return id;
        }
    }

    /** Gives the shelf another name; a blank one, or another shelf's, changes nothing. */
    public static void rename(@NonNull String id, @NonNull String name) {
        synchronized (LOCK) {
            Shelf shelf = get(id);
            Shelf other = named(name);
            if (shelf == null || cleanName(name).isEmpty() || other != null && !other.id.equals(id)) {
                return;
            }
            prefs().edit().putString(SHELF + id, shelf.created + "|" + cleanName(name)).apply();
            changed();
        }
    }

    /** Deletes the shelf; its books stay favourites. */
    public static void delete(@NonNull String id) {
        synchronized (LOCK) {
            SharedPreferences.Editor edit = prefs().edit().remove(SHELF + id);
            for (String key : prefs().getAll().keySet()) {
                if (key.startsWith(BOOK + id + "|")) {
                    edit.remove(key);
                }
            }
            edit.apply();
            changed();
        }
    }

    /** Puts the books on the shelf or takes them off it. */
    public static void set(@NonNull String id, @NonNull Collection<String> bookUrls, boolean on) {
        synchronized (LOCK) {
            if (get(id) == null) {
                return;
            }
            SharedPreferences.Editor edit = prefs().edit();
            for (String url : bookUrls) {
                String key = bookKey(id, url);
                if (!on) {
                    edit.remove(key);
                } else if (!prefs().contains(key)) {
                    edit.putString(key, String.valueOf(System.currentTimeMillis()));
                }
            }
            edit.apply();
            changed();
        }
    }

    /** The book is no favourite any more: it leaves every shelf. */
    static void forget(@Nullable String bookUrl) {
        if (bookUrl != null) {
            String url = Url.canonical(bookUrl);
            removeBooks(url::equals);
        }
    }

    /** The favourites were emptied: the shelves stay, without books. */
    static void forgetBooks() {
        removeBooks(url -> true);
    }

    private static void removeBooks(@NonNull Predicate<String> which) {
        synchronized (LOCK) {
            SharedPreferences.Editor edit = null;
            for (String key : prefs().getAll().keySet()) {
                String book = bookOf(key);
                if (book != null && which.test(book)) {
                    edit = edit == null ? prefs().edit() : edit;
                    edit.remove(key);
                }
            }
            if (edit != null) {
                edit.apply();
            }
        }
    }

    private static void changed() {
        Runnable listener = userListener;
        if (listener != null) {
            listener.run();
        }
    }

    // ---------------------------------------------------------------- the cloud and the backup

    @NonNull
    public static Map<String, String> entries() {
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, ?> e : prefs().getAll().entrySet()) {
            if (e.getValue() instanceof String) {
                out.put(e.getKey(), (String) e.getValue());
            }
        }
        return out;
    }

    /**
     * Takes a synced state: what {@code merged} changed against {@code mine}, the {@link #entries} the sync read,
     * unless the entry changed here since. Whether anything changed.
     */
    public static boolean applySynced(@NonNull Map<String, String> mine, @NonNull Map<String, String> merged) {
        Set<String> keys = new HashSet<>(mine.keySet());
        keys.addAll(merged.keySet());
        boolean changed = false;
        synchronized (LOCK) {
            SharedPreferences.Editor edit = prefs().edit();
            for (String key : keys) {
                String was = mine.get(key), to = merged.get(key);
                if (Objects.equals(was, to) || !Objects.equals(prefs().getString(key, null), was)) {
                    continue; // the same, or changed here meanwhile: the next sync takes it up
                }
                if (to == null) {
                    edit.remove(key);
                } else {
                    edit.putString(key, to);
                }
                changed = true;
            }
            edit.apply();
        }
        return changed;
    }

    /** A backup's shelves in place of this device's, as its favourites are. */
    public static void restore(@NonNull Map<String, String> backup) {
        applySynced(entries(), normalized(backup, null));
    }

    /** The book of an entry ({@link #entries}), by its canonical URL; null for a shelf's own entry. */
    @Nullable
    public static String bookOf(@NonNull String key) {
        int bar = key.startsWith(BOOK) ? key.indexOf('|') : -1;
        return bar < 0 ? null : key.substring(bar + 1);
    }

    /**
     * The entries as they may be kept: shelves of one name (made on two devices) become the one made first, with the
     * books of all; a book on no shelf, or not among {@code favorites} (book URLs; null: not checked), is left out.
     * The same on every device for the same entries.
     */
    @NonNull
    public static Map<String, String> normalized(@NonNull Map<String, String> entries,
            @Nullable Collection<String> favorites) {
        Map<String, String> out = new TreeMap<>();
        Map<String, String> idByName = new HashMap<>(), kept = new HashMap<>();
        for (Shelf shelf : shelves(entries)) {
            String first = idByName.putIfAbsent(nameKey(shelf.name), shelf.id);
            kept.put(shelf.id, first == null ? shelf.id : first);
            if (first == null) {
                out.put(SHELF + shelf.id, entries.get(SHELF + shelf.id));
            }
        }
        Set<String> listed = null;
        if (favorites != null) {
            listed = new HashSet<>();
            for (String url : favorites) {
                listed.add(Url.canonical(url));
            }
        }
        for (Map.Entry<String, String> e : entries.entrySet()) {
            String book = bookOf(e.getKey());
            if (book == null || e.getValue() == null || listed != null && !listed.contains(book)) {
                continue;
            }
            String id = kept.get(e.getKey().substring(BOOK.length(), e.getKey().indexOf('|')));
            if (id != null) {
                out.merge(BOOK + id + "|" + book, e.getValue(), (a, b) -> a.compareTo(b) <= 0 ? a : b);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- the entries

    /** The name as it is kept: one line, no spaces around, at most {@link #MAX_NAME} characters. */
    @NonNull
    public static String cleanName(@NonNull String name) {
        String clean = name.replaceAll("\\s+", " ").trim();
        return clean.length() > MAX_NAME ? clean.substring(0, MAX_NAME).trim() : clean;
    }

    public static boolean sameName(@NonNull String a, @NonNull String b) {
        return nameKey(a).equals(nameKey(b));
    }

    /** «Ё» is «е», as people type it. */
    private static String nameKey(String name) {
        return cleanName(name).toLowerCase(Locale.ROOT).replace('ё', 'е');
    }

    @NonNull
    static List<Shelf> shelves(@NonNull Map<String, String> entries) {
        List<Shelf> out = new ArrayList<>();
        for (Map.Entry<String, String> e : entries.entrySet()) {
            Shelf shelf = shelf(e.getKey(), e.getValue());
            if (shelf != null) {
                out.add(shelf);
            }
        }
        out.sort((a, b) -> a.created != b.created ? Long.compare(a.created, b.created) : a.id.compareTo(b.id));
        return out;
    }

    @Nullable
    private static Shelf shelf(String key, @Nullable String value) {
        int bar = value == null || !key.startsWith(SHELF) ? -1 : value.indexOf('|');
        if (bar < 0) {
            return null;
        }
        String name = cleanName(value.substring(bar + 1));
        try {
            return name.isEmpty() ? null : new Shelf(key.substring(SHELF.length()), name,
                    Long.parseLong(value.substring(0, bar)));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String bookKey(String id, String bookUrl) {
        return BOOK + id + "|" + Url.canonical(bookUrl);
    }

    private static SharedPreferences prefs() {
        return App.getInstance().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
