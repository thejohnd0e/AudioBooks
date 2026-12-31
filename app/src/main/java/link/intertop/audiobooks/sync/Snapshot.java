package link.intertop.audiobooks.sync;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.model.ListenedMarks;
import link.intertop.audiobooks.model.Shelves;
import link.intertop.audiobooks.policy.HiddenBooks;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.BookmarkPOJO;
import link.intertop.audiobooks.pojo.FavoritePersonPOJO;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.function.BinaryOperator;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The synced state of one device: the cloud file, and the device's copy of what it last agreed on with the cloud.
 * Every collection is a map by a natural key, merged three-way against that copy, so a deletion spreads without
 * tombstones or schema changes: a key the base had and one side dropped is dropped. Pure Java, tested on the JVM.
 */
final class Snapshot {

    static final int VERSION = 1;

    /** Present in every document: one missing makes the file unreadable rather than a deletion of its content. */
    private static final List<String> SECTIONS = Arrays.asList("seq", "books", "fav", "hist", "people", "pos", "prefs");

    /**
     * Sections a file may lack: it then has none of them, as a file written before them. Unlike {@link #SECTIONS},
     * their absence is no reason to refuse the document.
     */
    private static final List<String> OPTIONAL_SECTIONS = Arrays.asList("bookmarks", "listened", "lengths",
            "covers", "sound", "shelves", "questions", "notes", "skips");

    /** The optional sections of the versions that did not yet note which ones they know ({@link SyncRun}). */
    static final String FIRST_SECTIONS = "bookmarks,listened,lengths,covers,sound";

    private static final Gson GSON = new Gson();

    /** A favourite, or a favourite person, is the same as long as it is there: its metadata never spreads alone. */
    private static final BiPredicate<Object, Object> PRESENT = (a, b) -> true;

    int v = VERSION;
    /** Writes of the file per device (a vector clock): whether the cloud copy has seen every write a base saw. */
    Map<String, Integer> seq = new TreeMap<>();
    /** When the file was written (epoch ms). */
    long at;
    /** Metadata of the books of {@link #fav} and {@link #hist}, without the annotation the book page reloads. */
    Map<String, BookPOJO> books = new TreeMap<>();
    /** Favourite books, newest first; the value is unused. */
    Map<String, Long> fav = new LinkedHashMap<>();
    /** When each book page of the history was last opened (epoch ms, 0 unknown). */
    Map<String, Long> hist = new LinkedHashMap<>();
    /** Favourite authors and readers by {@link #person}. */
    Map<String, FavoritePersonPOJO> people = new LinkedHashMap<>();
    /** Where each book was left. */
    Map<String, Pos> pos = new TreeMap<>();
    /** The bookmarks in books, by {@link link.intertop.audiobooks.model.Bookmarks#key}; the value carries the note and when it was made. */
    Map<String, BookmarkPOJO> bookmarks = new LinkedHashMap<>();
    /**
     * Books marked listened by hand ({@link link.intertop.audiobooks.model.ListenedMarks}): when the mark was put
     * (positive) or taken off (negative). Merged against the base as the rest: a change made on one side only wins
     * whatever the devices' clocks say; changed on both, the later one ({@link ListenedMarks#later}).
     */
    Map<String, Long> listened = new TreeMap<>();
    /**
     * The chapter lengths of the listed books in seconds, in the book's chapter order, "120,300,0" (0 = unknown):
     * what one device learned (the sites without lengths) the others need not play or fetch again. Lengths only add
     * up: merged, each side fills the other's gaps ({@link #fillLengths}).
     */
    Map<String, String> lengths = new TreeMap<>();
    /** The covers the user chose: book → the picture's URL ({@link link.intertop.audiobooks.policy.CustomCover}). */
    Map<String, String> covers = new TreeMap<>();
    /**
     * Each book's speed and pitch ({@link link.intertop.audiobooks.policy.BookSound}): book → "speed|pitch"; a book at
     * the defaults has none. Changed on both sides, the cloud's wins, as a setting does.
     */
    Map<String, String> sound = new TreeMap<>();
    /** The user's shelves and the books on them, as {@link Shelves#entries} keeps them. */
    Map<String, String> shelves = new TreeMap<>();
    /** The questions to an AI the user made or changed, as {@link link.intertop.audiobooks.model.AiQuestions#entries} keeps them. */
    Map<String, String> questions = new TreeMap<>();
    /** The listener's notes on books: book → text ({@link link.intertop.audiobooks.model.BookNotes}). */
    Map<String, String> notes = new TreeMap<>();
    /** The seconds each book skips in its chapters ({@link link.intertop.audiobooks.policy.BookSkip}): book → "start|end". */
    Map<String, String> skips = new TreeMap<>();
    /** Synced settings as text, typed and filtered by CloudSync. */
    Map<String, String> prefs = new TreeMap<>();
    /** Members a newer version of the format added: written back as they came, so an older app does not drop them. */
    transient JsonObject rest;
    /** {@link #seq} lost an entry of the wrong form: it no longer tells what this copy has seen. */
    transient boolean torn;

    /** The place of a book: chapter by its position in the book's list, offset, when it was reached, chapter title. */
    static final class Pos {
        int c;
        long ms;
        long t;
        @Nullable
        String n;

        Pos() {
        }

        Pos(int c, long ms, long t, @Nullable String n) {
            this.c = c;
            this.ms = ms;
            this.t = t;
            this.n = n;
        }

        /** The very start of the book: where a book only opened, never played, stands. */
        boolean start() {
            return c == 0 && ms == 0;
        }

        /** The same place, whenever and however titled: a place reached anew is no change. */
        @Override
        public boolean equals(Object o) {
            return o instanceof Pos && ((Pos) o).c == c && ((Pos) o).ms == ms;
        }

        @Override
        public int hashCode() {
            return 31 * c + Long.hashCode(ms);
        }

        @NonNull
        @Override
        public String toString() {
            return c + ":" + ms + "@" + t;
        }
    }

    /** The cloud file wrote a newer format than this app reads: it must not be overwritten. */
    static final class NewerException extends Exception {
        NewerException(int version) {
            super("Sync file version " + version);
        }
    }

    /**
     * {@code mine}'s lengths with its gaps filled from {@code theirs}; lists of different lengths (the site changed
     * the book's chapters): {@code theirs}.
     */
    @NonNull
    static String fillLengths(@NonNull String mine, @NonNull String theirs) {
        String[] a = mine.split(",", -1), b = theirs.split(",", -1);
        if (a.length != b.length) {
            return theirs;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < a.length; i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append(seconds(a[i]) > 0 ? a[i].trim() : String.valueOf(Math.max(0, seconds(b[i]))));
        }
        return out.toString();
    }

    /** One length of {@link #lengths}; 0 for an unknown or unreadable one. */
    static int seconds(@NonNull String length) {
        try {
            return Math.max(0, Integer.parseInt(length.trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The key of a person in {@link #people}. */
    @NonNull
    static String person(int kind, @Nullable String key) {
        return kind + "|" + key;
    }

    /**
     * {@code mine} and {@code theirs} merged against {@code base}, the state both last agreed on (empty when unknown:
     * the merge is then a union). A key changed on one side only takes that change, a deletion included; changed on
     * both, an edit beats a deletion, a later opening or place beats an earlier one (a place past the book's start
     * beats its start), and the cloud's setting wins (a new device's defaults never override the user's settings), but the
     * lists of «Не показывать» are merged entry by entry.
     * Order and book metadata come from {@code mine} first; {@link #seq} is left to the caller.
     */
    @NonNull
    static Snapshot merge(@NonNull Snapshot base, @NonNull Snapshot mine, @NonNull Snapshot theirs) {
        Snapshot out = new Snapshot();
        out.fav = merge(base.fav, mine.fav, theirs.fav, PRESENT, (a, b) -> b);
        out.hist = merge(base.hist, mine.hist, theirs.hist, Long::equals, Math::max);
        out.people = merge(base.people, mine.people, theirs.people, PRESENT, (a, b) -> b);
        // a book only opened on one side stands at its start, stamped when opened: the place reached on the other wins
        out.pos = merge(base.pos, mine.pos, theirs.pos, Pos::equals,
                (a, b) -> a.start() != b.start() ? (a.start() ? b : a) : a.t > b.t ? a : b);
        out.prefs = merge(base.prefs, mine.prefs, theirs.prefs, String::equals, (a, b) -> b);
        HiddenBooks.merge(base.prefs, mine.prefs, theirs.prefs, out.prefs); // lists, not one value: by their entries
        // the key is the place, so only the note can differ: the cloud's note is kept unless it was cleared there
        out.bookmarks = merge(base.bookmarks, mine.bookmarks, theirs.bookmarks, Snapshot::sameMark,
                (a, b) -> b.getNote() != null ? b : a);
        out.listened = merge(base.listened, mine.listened, theirs.listened, Long::equals, ListenedMarks::later);
        out.lengths = merge(base.lengths, mine.lengths, theirs.lengths, String::equals, Snapshot::fillLengths);
        out.covers = merge(base.covers, mine.covers, theirs.covers, String::equals, (a, b) -> b);
        out.sound = merge(base.sound, mine.sound, theirs.sound, String::equals, (a, b) -> b);
        out.skips = merge(base.skips, mine.skips, theirs.skips, String::equals, (a, b) -> b);
        // shelves of one name made on two devices become one; a book that left the favourites leaves its shelves
        out.shelves = Shelves.normalized(merge(base.shelves, mine.shelves, theirs.shelves, String::equals,
                (a, b) -> b), out.fav.keySet());
        out.questions = merge(base.questions, mine.questions, theirs.questions, String::equals, (a, b) -> b);
        out.notes = merge(base.notes, mine.notes, theirs.notes, String::equals,
                link.intertop.audiobooks.model.BookNotes::merged);
        Set<String> urls = new HashSet<>(out.fav.keySet());
        urls.addAll(out.hist.keySet());
        for (String url : urls) {
            BookPOJO book = mine.books.get(url);
            book = book != null ? book : theirs.books.get(url);
            book = book != null ? book : base.books.get(url);
            if (book != null) {
                out.books.put(url, book);
            }
        }
        out.rest = theirs.rest;
        return out;
    }

    static <V> Map<String, V> merge(Map<String, V> base, Map<String, V> mine, Map<String, V> theirs,
            BiPredicate<? super V, ? super V> same, BinaryOperator<V> both) {
        Set<String> keys = new LinkedHashSet<>(mine.keySet());
        keys.addAll(theirs.keySet());
        keys.addAll(base.keySet());
        Map<String, V> out = new LinkedHashMap<>();
        for (String key : keys) {
            V m = mine.get(key), t = theirs.get(key), b = base.get(key);
            V v = same(m, t, same) || same(t, b, same) ? m
                    : same(m, b, same) ? t
                    : m == null ? t : t == null ? m : both.apply(m, t);
            if (v != null) {
                out.put(key, v);
            }
        }
        return out;
    }

    private static <V> boolean same(@Nullable V a, @Nullable V b, BiPredicate<? super V, ? super V> same) {
        return a == null ? b == null : b != null && same.test(a, b);
    }

    /** Whether {@code o} holds the same data, as the merge compares it: nothing to upload. */
    boolean sameData(@NonNull Snapshot o) {
        return sameMap(fav, o.fav, PRESENT) && sameMap(hist, o.hist, Long::equals)
                && sameMap(people, o.people, PRESENT) && sameMap(pos, o.pos, Pos::equals)
                && sameMap(prefs, o.prefs, String::equals) && sameMap(bookmarks, o.bookmarks, Snapshot::sameMark)
                && listened.equals(o.listened) && lengths.equals(o.lengths) && covers.equals(o.covers)
                && sound.equals(o.sound) && shelves.equals(o.shelves)
                && questions.equals(o.questions) && notes.equals(o.notes) && skips.equals(o.skips);
    }

    /** The same mark: the place is the key, so the note is all there is to differ. */
    private static boolean sameMark(BookmarkPOJO a, BookmarkPOJO b) {
        return Objects.equals(a.getNote(), b.getNote());
    }

    /**
     * Drops every entry of the books {@code drop} names, by their URL: the books made of a device's own files, which
     * no other device can play.
     */
    void dropBooks(@NonNull java.util.function.Predicate<String> drop) {
        for (Map<String, ?> section : Arrays.<Map<String, ?>>asList(books, fav, hist, pos, listened, lengths, covers,
                sound, notes, skips)) {
            section.keySet().removeIf(drop);
        }
        shelves.keySet().removeIf(key -> Shelves.bookOf(key) != null && drop.test(Shelves.bookOf(key)));
        bookmarks.values().removeIf(mark -> mark.getUrlBook() != null && drop.test(mark.getUrlBook()));
    }

    /** The optional sections this version knows, as {@link #dropUnknownTo} takes them. */
    @NonNull
    static String sections() {
        return String.join(",", OPTIONAL_SECTIONS);
    }

    /**
     * Empties the sections that the version which kept this base did not know ({@code known}: {@link #sections} of
     * that version). It carried them along unread ({@link #rest}) without ever having them on the device, so read now
     * as agreed on, they would look deleted here, and the sync would delete them everywhere. A section added later
     * goes here too.
     */
    void dropUnknownTo(@NonNull String known) {
        List<String> sections = Arrays.asList(known.split(","));
        if (!sections.contains("shelves")) {
            shelves.clear();
        }
        if (!sections.contains("questions")) {
            questions.clear();
        }
        if (!sections.contains("notes")) {
            notes.clear();
        }
        if (!sections.contains("skips")) {
            skips.clear();
        }
    }

    /** A copy whose maps change on their own. */
    @NonNull
    Snapshot copy() {
        Snapshot s = new Snapshot();
        s.seq.putAll(seq);
        s.at = at;
        s.books.putAll(books);
        s.fav.putAll(fav);
        s.hist.putAll(hist);
        s.people.putAll(people);
        s.pos.putAll(pos);
        s.prefs.putAll(prefs);
        s.bookmarks.putAll(bookmarks);
        s.listened.putAll(listened);
        s.lengths.putAll(lengths);
        s.covers.putAll(covers);
        s.sound.putAll(sound);
        s.shelves.putAll(shelves);
        s.questions.putAll(questions);
        s.notes.putAll(notes);
        s.skips.putAll(skips);
        s.rest = rest;
        return s;
    }

    private static <V> boolean sameMap(Map<String, V> a, Map<String, V> b, BiPredicate<? super V, ? super V> same) {
        if (!a.keySet().equals(b.keySet())) {
            return false;
        }
        for (Map.Entry<String, V> e : a.entrySet()) {
            if (!same.test(e.getValue(), b.get(e.getKey()))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether this copy has seen every write {@code base} had seen, so base is a common ancestor of both sides. Not
     * so when the file was deleted or recreated, belongs to another account, or a parallel write replaced ours.
     */
    boolean descends(@NonNull Snapshot base) {
        if (torn || base.torn) {
            return false;
        }
        for (Map.Entry<String, Integer> e : base.seq.entrySet()) {
            Integer n = seq.get(e.getKey());
            if (n == null || n < e.getValue()) {
                return false;
            }
        }
        return true;
    }

    /** Stamps a write by {@code device} that follows every write the {@code seen} copies (null: none) had seen. */
    void count(@NonNull String device, @Nullable Snapshot... seen) {
        for (Snapshot s : seen) {
            if (s != null) {
                for (Map.Entry<String, Integer> e : s.seq.entrySet()) {
                    seq.merge(e.getKey(), e.getValue(), Math::max);
                }
            }
        }
        seq.merge(device, 1, Integer::sum);
    }

    private static <V> void section(JsonObject json, String name, Class<V> type, Map<String, V> into) {
        for (Map.Entry<String, JsonElement> e : json.getAsJsonObject(name).entrySet()) {
            try {
                V value = GSON.fromJson(e.getValue(), type);
                if (value != null) {
                    into.put(e.getKey(), value);
                }
            } catch (RuntimeException ignored) {
                // an entry of another form: dropped, the others kept
            }
        }
    }

    /** gzip-compressed JSON. */
    @NonNull
    byte[] toBytes() throws IOException {
        JsonObject json = GSON.toJsonTree(this).getAsJsonObject();
        if (rest != null) {
            for (Map.Entry<String, JsonElement> e : rest.entrySet()) {
                json.add(e.getKey(), e.getValue());
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Writer writer = new OutputStreamWriter(new GZIPOutputStream(out), StandardCharsets.UTF_8)) {
            writer.write(json.toString());
        }
        return out.toByteArray();
    }

    /**
     * The document in {@code data} (gzip or plain JSON), or null when it is none: unreadable, or missing a section.
     * An entry of the wrong form is dropped alone, so one bad entry never costs the rest of the file.
     *
     * @throws NewerException when a newer app wrote it
     */
    @Nullable
    static Snapshot parse(@NonNull byte[] data) throws NewerException {
        JsonObject json;
        try {
            InputStream in = new ByteArrayInputStream(data);
            // a server may already have inflated it (Content-Encoding): gunzip only what is gzip
            if (data.length > 1 && (data[0] & 0xff) == 0x1f && (data[1] & 0xff) == 0x8b) {
                in = new GZIPInputStream(in);
            }
            json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            int version = json.get("v").getAsInt();
            if (version > VERSION) {
                throw new NewerException(version);
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
        for (String section : SECTIONS) {
            if (!(json.get(section) instanceof JsonObject)) {
                return null;
            }
        }
        Snapshot s = new Snapshot();
        s.at = json.get("at") instanceof JsonPrimitive && json.getAsJsonPrimitive("at").isNumber()
                ? json.get("at").getAsLong() : 0;
        section(json, "seq", Integer.class, s.seq);
        s.torn = s.seq.size() != json.getAsJsonObject("seq").size();
        section(json, "books", BookPOJO.class, s.books);
        section(json, "fav", Long.class, s.fav);
        section(json, "hist", Long.class, s.hist);
        section(json, "people", FavoritePersonPOJO.class, s.people);
        section(json, "pos", Pos.class, s.pos);
        section(json, "prefs", String.class, s.prefs);
        if (json.get("bookmarks") instanceof JsonObject) {
            section(json, "bookmarks", BookmarkPOJO.class, s.bookmarks);
        }
        if (json.get("lengths") instanceof JsonObject) {
            section(json, "lengths", String.class, s.lengths);
        }
        if (json.get("listened") instanceof JsonObject) {
            section(json, "listened", Long.class, s.listened);
        }
        if (json.get("covers") instanceof JsonObject) {
            section(json, "covers", String.class, s.covers);
        }
        if (json.get("sound") instanceof JsonObject) {
            section(json, "sound", String.class, s.sound);
        }
        if (json.get("shelves") instanceof JsonObject) {
            section(json, "shelves", String.class, s.shelves);
        }
        if (json.get("questions") instanceof JsonObject) {
            section(json, "questions", String.class, s.questions);
        }
        if (json.get("notes") instanceof JsonObject) {
            section(json, "notes", String.class, s.notes);
        }
        if (json.get("skips") instanceof JsonObject) {
            section(json, "skips", String.class, s.skips);
        }
        s.rest = new JsonObject();
        for (Map.Entry<String, JsonElement> e : json.entrySet()) {
            if (!e.getKey().equals("v") && !e.getKey().equals("at") && !SECTIONS.contains(e.getKey())
                    && !OPTIONAL_SECTIONS.contains(e.getKey())) {
                s.rest.add(e.getKey(), e.getValue());
            }
        }
        return s;
    }
}
