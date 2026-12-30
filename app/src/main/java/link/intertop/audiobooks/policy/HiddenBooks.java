package link.intertop.audiobooks.policy;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.model.FavoritePeople;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.schedulers.Schedulers;
import link.intertop.audiobooks.search.TextNorm;
import link.intertop.audiobooks.search.Topic;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * The listener's own lists behind {@link HideRules}, in the default preferences: they are synced and backed up with the
 * other settings. All of them are empty until the listener fills them, so nothing is hidden by default. Each list is
 * text, one entry to a line; the genres are {@link Topic} names with commas.
 */
public final class HiddenBooks {

    public static final String TOPICS = "hide_topics";
    public static final String AUTHORS = "hide_authors";
    public static final String READERS = "hide_readers";
    public static final String SERIES = "hide_series";
    /** Entries of {@link HideRules#book}. */
    public static final String BOOKS = "hide_books";
    public static final String WORDS = "hide_words";
    /** {@link Era#key}s, and {@link HideRules#UNKNOWN} when the authors nobody has heard of go with them. */
    public static final String ERAS = "hide_eras";
    /** Always shown, whatever their genre or words. */
    public static final String KEPT_AUTHORS = "show_authors";
    public static final String KEPT_BOOKS = "show_books";
    /** Whether the search hides them too; off by default: a search asks for what it names. */
    public static final String IN_SEARCH = "hide_in_search";
    /** Whether the books listened to are hidden ({@link ListenedBooks}); off by default. */
    public static final String LISTENED = "hide_listened";
    /** Whether anything is hidden at all; off, the lists wait untouched. On by default: they are empty at first. */
    public static final String ON = "hide_on";

    /** Every list, for the sync. */
    public static final List<String> TEXTS = Collections.unmodifiableList(
            Arrays.asList(TOPICS, WORDS, ERAS, AUTHORS, READERS, SERIES, BOOKS, KEPT_AUTHORS, KEPT_BOOKS));

    /** The switches with their defaults, for the sync and the backup. */
    public static final Map<String, Boolean> SWITCHES;

    static {
        Map<String, Boolean> switches = new TreeMap<>();
        switches.put(IN_SEARCH, false);
        switches.put(LISTENED, false);
        switches.put(ON, true);
        SWITCHES = Collections.unmodifiableMap(switches);
    }

    private static final String TAG = "HiddenBooks";
    private static final Object READING = new Object();

    private static String sKey;
    private static HideRules sRules = HideRules.NONE;
    /** The books listened to as {@link #readListened} last found them; null before the first time. */
    @Nullable
    private static ListenedBooks sListened;
    @Nullable
    private static ListenedBooks sRulesListened;

    private HiddenBooks() {
    }

    /** The rules as the lists are now; the same object until one of them changes. None while switched off ({@link #ON}). */
    @NonNull
    public static synchronized HideRules rules(@NonNull Context context) {
        SharedPreferences prefs = prefs(context);
        if (!prefs.getBoolean(ON, true)) {
            return HideRules.NONE;
        }
        ListenedBooks listened = null;
        if (prefs.getBoolean(LISTENED, false)) {
            listened = sListened;
            if (listened == null) {
                refresh(context, null);
            }
        }
        StringBuilder all = new StringBuilder();
        for (String key : TEXTS) {
            all.append(prefs.getString(key, "")).append('\u0000');
        }
        String key = all.toString();
        if (!key.equals(sKey) || listened != sRulesListened) {
            FavoritePeople favorites = FavoritePeople.get(context);
            sRules = new HideRules(topics(prefs.getString(TOPICS, "")), entries(context, AUTHORS),
                    entries(context, READERS), entries(context, SERIES), entries(context, BOOKS),
                    entries(context, WORDS), entries(context, ERAS),
                    entries(context, ERAS).isEmpty() ? AuthorFacts.NONE : AuthorFacts.get(context),
                    entries(context, KEPT_AUTHORS), entries(context, KEPT_BOOKS),
                    new HideRules.Favorites() {
                        @Override
                        public boolean has(@NonNull String author) {
                            return favorites.has(FavoritePeople.AUTHOR, author);
                        }

                        @Override
                        public boolean hasReader(@NonNull String reader) {
                            return favorites.has(FavoritePeople.READER, reader);
                        }
                    });
            if (listened != null && !listened.isEmpty()) {
                sRules = new HideRules(sRules, listened);
            }
            sKey = key;
            sRulesListened = listened;
        }
        return sRules;
    }

    /**
     * Finds out in the background which books are listened to now, where they are hidden, and then calls {@code done} on
     * the main thread: a book may have been finished or marked since a list was shown.
     */
    public static void refresh(@NonNull Context context, @Nullable Runnable done) {
        Context app = context.getApplicationContext();
        if (!hidesListened(app)) {
            return;
        }
        Schedulers.io().scheduleDirect(() -> {
            readListened(app);
            if (done != null) {
                AndroidSchedulers.mainThread().scheduleDirect(done);
            }
        });
    }

    /** {@link #refresh} on this thread. */
    @WorkerThread
    public static void readListened(@NonNull Context context) {
        if (!hidesListened(context)) {
            return;
        }
        synchronized (READING) {
            ListenedBooks now;
            try {
                now = ListenedBooks.read(context);
            } catch (RuntimeException e) {
                Log.w(TAG, "cannot read the listened books", e);
                now = ListenedBooks.NONE;
            }
            synchronized (HiddenBooks.class) {
                if (sListened == null || !sListened.isSame(now)) {
                    sListened = now;
                }
            }
        }
    }

    private static boolean hidesListened(@NonNull Context context) {
        return isOn(context) && prefs(context).getBoolean(LISTENED, false);
    }

    public static boolean isOn(@NonNull Context context) {
        return prefs(context).getBoolean(ON, true);
    }

    public static void setListened(@NonNull Context context, boolean on) {
        prefs(context).edit().putBoolean(LISTENED, on).apply();
    }

    /** The rules of the search: none unless the listener wants them there too. */
    @NonNull
    public static HideRules searchRules(@NonNull Context context) {
        return inSearch(context) ? rules(context) : HideRules.NONE;
    }

    public static boolean inSearch(@NonNull Context context) {
        return prefs(context).getBoolean(IN_SEARCH, false);
    }

    public static void setInSearch(@NonNull Context context, boolean on) {
        prefs(context).edit().putBoolean(IN_SEARCH, on).apply();
    }

    @NonNull
    public static Set<Topic> topics(@NonNull Context context) {
        return topics(prefs(context).getString(TOPICS, ""));
    }

    public static void setTopics(@NonNull Context context, @NonNull Set<Topic> topics) {
        prefs(context).edit().putString(TOPICS, join(topics)).apply();
    }

    @NonNull
    public static List<String> entries(@NonNull Context context, @NonNull String key) {
        return entries(prefs(context).getString(key, ""));
    }

    /** Adds {@code entry} to the list {@code key} and takes it off the opposite one; what to put back to undo it. */
    @NonNull
    public static Runnable add(@NonNull Context context, @NonNull String key, @NonNull String entry) {
        String opposite = opposite(key);
        return change(context, key, with(entries(context, key), key, entry), opposite,
                opposite == null ? null : withoutOpposite(entries(context, opposite), opposite, entry));
    }

    /** A book leaves the opposite list however its author is written there. */
    @NonNull
    static List<String> withoutOpposite(@NonNull List<String> entries, @NonNull String key, @NonNull String entry) {
        List<String> out = without(entries, key, entry);
        if (key.equals(BOOKS) || key.equals(KEPT_BOOKS)) {
            for (Iterator<String> one = out.iterator(); one.hasNext(); ) {
                if (BookList.isOne(one.next(), entry)) {
                    one.remove();
                }
            }
        }
        return out;
    }

    @NonNull
    public static Runnable remove(@NonNull Context context, @NonNull String key, @NonNull String entry) {
        return change(context, key, without(entries(context, key), key, entry), null, null);
    }

    /** Shows the genre again. */
    @NonNull
    public static Runnable remove(@NonNull Context context, @NonNull Topic topic) {
        Context app = context.getApplicationContext();
        Set<Topic> before = topics(app);
        Set<Topic> after = EnumSet.noneOf(Topic.class);
        after.addAll(before);
        after.remove(topic);
        setTopics(app, after);
        return () -> setTopics(app, before);
    }

    @NonNull
    private static Runnable change(@NonNull Context context, @NonNull String key, @NonNull List<String> entries,
            @Nullable String other, @Nullable List<String> otherEntries) {
        SharedPreferences prefs = prefs(context);
        String before = prefs.getString(key, "");
        String otherBefore = other == null ? null : prefs.getString(other, "");
        put(prefs, key, String.join("\n", entries), other, other == null ? null : String.join("\n", otherEntries));
        return () -> put(prefs, key, before, other, otherBefore);
    }

    private static void put(@NonNull SharedPreferences prefs, @NonNull String key, @NonNull String text,
            @Nullable String other, @Nullable String otherText) {
        SharedPreferences.Editor edit = prefs.edit().putString(key, text);
        if (other != null) {
            edit.putString(other, otherText);
        }
        edit.apply();
    }

    /** The lists that have something and whether the search follows them, for a backup. */
    @NonNull
    public static Map<String, String> lists(@NonNull Context context) {
        SharedPreferences prefs = prefs(context);
        Map<String, String> lists = new TreeMap<>();
        for (String key : TEXTS) {
            String text = prefs.getString(key, "");
            if (!text.isEmpty()) {
                lists.put(key, text);
            }
        }
        for (Map.Entry<String, Boolean> one : SWITCHES.entrySet()) {
            if (prefs.contains(one.getKey())) {
                lists.put(one.getKey(), String.valueOf(prefs.getBoolean(one.getKey(), one.getValue())));
            }
        }
        return lists;
    }

    /** A backup's lists in place of this device's. */
    public static void restore(@NonNull Context context, @NonNull Map<String, String> lists) {
        SharedPreferences.Editor edit = prefs(context).edit();
        for (String key : TEXTS) {
            String text = lists.get(key);
            edit.putString(key, text == null ? "" : text);
        }
        for (Map.Entry<String, Boolean> one : SWITCHES.entrySet()) {
            String value = lists.get(one.getKey());
            edit.putBoolean(one.getKey(), value == null ? one.getValue() : value.equals("true"));
        }
        edit.apply();
    }

    /**
     * The lists of two devices in {@code out}, entry by entry against {@code base}, what both had last: what one added
     * stays, what one took out is gone. An entry that one device hides and the other always shows is as {@code theirs},
     * the cloud, has it.
     */
    public static void merge(@NonNull Map<String, String> base, @NonNull Map<String, String> mine,
            @NonNull Map<String, String> theirs, @NonNull Map<String, String> out) {
        for (String key : TEXTS) {
            String b = text(base, key);
            String m = text(mine, key);
            String t = text(theirs, key);
            if (!m.equals(t) && !m.equals(b) && !t.equals(b)) { // else one side's list is already there whole
                out.put(key, merge(key, b, m, t));
            }
        }
        for (String key : new String[] {AUTHORS, BOOKS}) {
            String opposite = opposite(key);
            List<String> hidden = entries(text(out, key));
            List<String> shown = entries(text(out, opposite));
            Set<Object> inBoth = identities(key, hidden).keySet();
            inBoth.retainAll(identities(opposite, shown).keySet());
            if (inBoth.isEmpty()) {
                continue;
            }
            Set<Object> hiddenThere = identities(key, entries(text(theirs, key))).keySet();
            for (Object one : inBoth) {
                boolean hide = hiddenThere.contains(one);
                for (Iterator<String> entry = (hide ? shown : hidden).iterator(); entry.hasNext(); ) {
                    if (one.equals(identity(key, entry.next()))) {
                        entry.remove();
                    }
                }
            }
            out.put(key, String.join("\n", hidden));
            out.put(opposite, String.join("\n", shown));
        }
    }

    @NonNull
    private static String merge(@NonNull String key, @NonNull String base, @NonNull String mine, @NonNull String theirs) {
        Map<Object, String> had = identities(key, parts(key, base));
        Map<Object, String> here = identities(key, parts(key, mine));
        Map<Object, String> there = identities(key, parts(key, theirs));
        List<String> merged = new ArrayList<>();
        for (Map.Entry<Object, String> one : there.entrySet()) {
            if (here.containsKey(one.getKey()) || !had.containsKey(one.getKey())) {
                merged.add(one.getValue());
            }
        }
        for (Map.Entry<Object, String> one : here.entrySet()) {
            if (!there.containsKey(one.getKey()) && !had.containsKey(one.getKey())) {
                merged.add(one.getValue());
            }
        }
        return String.join(key.equals(TOPICS) ? "," : "\n", merged);
    }

    @NonNull
    private static String text(@NonNull Map<String, String> prefs, @NonNull String key) {
        String text = prefs.get(key);
        return text == null ? "" : text;
    }

    /** The genres are names with commas; one of another version stays as it is. */
    @NonNull
    private static List<String> parts(@NonNull String key, @NonNull String text) {
        return key.equals(TOPICS) ? entries(text.replace(',', '\n')) : entries(text);
    }

    @NonNull
    private static Map<Object, String> identities(@NonNull String key, @NonNull List<String> entries) {
        Map<Object, String> out = new LinkedHashMap<>();
        for (String entry : entries) {
            Object identity = key.equals(TOPICS) ? entry : identity(key, entry);
            if (identity != null) {
                out.put(identity, entry);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- the text of a list

    /** The genres named in {@code text}; a name of another version is skipped. */
    @NonNull
    static Set<Topic> topics(@NonNull String text) {
        Set<Topic> topics = EnumSet.noneOf(Topic.class);
        for (String name : text.split(",")) {
            for (Topic topic : Topic.values()) {
                if (topic.name().equals(name)) {
                    topics.add(topic);
                }
            }
        }
        return topics;
    }

    @NonNull
    static String join(@NonNull Set<Topic> topics) {
        StringBuilder text = new StringBuilder();
        for (Topic topic : topics) {
            text.append(text.length() == 0 ? "" : ",").append(topic.name());
        }
        return text.toString();
    }

    @NonNull
    static List<String> entries(@NonNull String text) {
        List<String> entries = new ArrayList<>();
        for (String line : text.split("\n")) {
            if (!line.trim().isEmpty()) {
                entries.add(line);
            }
        }
        return entries;
    }

    /** {@code entries} with {@code entry} last, in place of one that means the same; unchanged when it means nothing. */
    @NonNull
    static List<String> with(@NonNull List<String> entries, @NonNull String key, @NonNull String entry) {
        String line = line(key, entry);
        if (identity(key, line) == null) {
            return entries;
        }
        List<String> out = without(entries, key, line);
        out.add(line);
        return out;
    }

    @NonNull
    static List<String> without(@NonNull List<String> entries, @NonNull String key, @NonNull String entry) {
        Object identity = identity(key, line(key, entry));
        List<String> out = new ArrayList<>();
        for (String one : entries) {
            if (!Objects.equals(identity(key, one), identity)) {
                out.add(one);
            }
        }
        return out;
    }

    private static String line(@NonNull String key, @NonNull String entry) {
        return key.equals(BOOKS) || key.equals(KEPT_BOOKS) ? entry.replace('\n', ' ')
                : key.equals(SERIES) ? HideRules.series(entry) : HideRules.clean(entry);
    }

    /** What makes two entries of a list the same; null for one that names nothing. */
    @Nullable
    private static Object identity(@NonNull String key, @NonNull String entry) {
        switch (key) {
            case AUTHORS:
            case READERS:
            case KEPT_AUTHORS:
                return HideRules.personKey(entry);
            case SERIES:
                return HideRules.seriesKey(entry);
            case ERAS:
                return entry.equals(HideRules.UNKNOWN) ? entry : Era.of(entry).isAny() ? null : Era.of(entry);
            case WORDS:
                List<String> words = TextNorm.tokens(entry);
                return words.isEmpty() ? null : words;
            default:
                return HideRules.entryKey(entry);
        }
    }

    @Nullable
    private static String opposite(@NonNull String key) {
        switch (key) {
            case AUTHORS:
                return KEPT_AUTHORS;
            case KEPT_AUTHORS:
                return AUTHORS;
            case BOOKS:
                return KEPT_BOOKS;
            case KEPT_BOOKS:
                return BOOKS;
            default:
                return null;
        }
    }

    private static SharedPreferences prefs(@NonNull Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
    }
}
