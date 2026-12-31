package link.intertop.audiobooks.sync;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.model.AudioDBModel;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.model.Bookmarks;
import link.intertop.audiobooks.model.ListenedMarks;
import link.intertop.audiobooks.model.AiQuestions;
import link.intertop.audiobooks.model.Shelves;
import link.intertop.audiobooks.policy.BookSound;
import link.intertop.audiobooks.policy.CustomCover;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.BookmarkPOJO;
import link.intertop.audiobooks.pojo.FavoritePersonPOJO;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.pojo.TimeStartPOJO;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.BookBaseEntity;
import link.intertop.audiobooks.room.BookmarkEntity;
import link.intertop.audiobooks.room.BooksAudioEntity;
import link.intertop.audiobooks.room.FavoriteEntity;
import link.intertop.audiobooks.room.HistoryEntity;
import link.intertop.audiobooks.service.Checkpoint;
import link.intertop.audiobooks.util.DeletionPlanner;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * What this device holds of the synced state, read as a {@link Snapshot} and changed to match a merged one: the
 * favourite books, the history, the favourite people (Room), the books marked listened, the listening positions (the
 * player's checkpoints and the book lists' last-chapter rows) and the {@link SyncedSettings}.
 */
final class DeviceState {

    private DeviceState() {
    }

    /**
     * A book made of this device's own files (a folder on it, not a network folder): only this device can play it,
     * so it is never synced.
     */
    static boolean deviceOnly(@Nullable String url) {
        return DeletionPlanner.isImportedBook(url);
    }

    /** This device's state now, without the {@link #deviceOnly} books. */
    static Snapshot read(Context app) {
        dropOthersOwnBooks(app);
        Snapshot s = new Snapshot();
        AppDatabase db = AppDatabase.getDatabase(app);
        List<FavoriteEntity> favorites = db.favoriteDao().getAll();
        for (int i = favorites.size() - 1; i >= 0; i--) { // newest first
            s.fav.put(favorites.get(i).urlBook, 0L);
            s.books.put(favorites.get(i).urlBook, book(favorites.get(i)));
        }
        for (HistoryEntity e : db.historyDao().getAll()) {
            s.hist.put(e.urlBook, e.openedAt);
            s.books.put(e.urlBook, book(e));
        }
        for (FavoritePersonPOJO p : FavoritePeople.get(app).backup()) {
            s.people.put(Snapshot.person(p.getKind(), FavoritePeople.key(p.getKind(), p.getName())), p);
        }
        for (BookmarkEntity mark : db.bookmarkDao().getAll()) {
            s.bookmarks.put(Bookmarks.key(mark), BookmarkPOJO.of(mark));
        }
        Map<String, String> chapters = new HashMap<>();
        for (TimeStartPOJO audio : new AudioDBModel(app).getAll()) {
            chapters.put(audio.getUrl(), audio.getName());
        }
        String prefix = Checkpoint.key("");
        for (Map.Entry<String, ?> e : storage(app).getAll().entrySet()) {
            Checkpoint c = e.getKey().startsWith(prefix) && e.getValue() instanceof String
                    ? Checkpoint.parse((String) e.getValue()) : null;
            if (c != null && e.getKey().equals(Checkpoint.key(c.bookUrl))) {
                s.pos.put(c.bookUrl, new Snapshot.Pos(c.chapterIndex, c.positionMs, c.at, chapters.get(c.bookUrl)));
            }
        }
        s.listened.putAll(ListenedMarks.entries(app));
        s.covers.putAll(CustomCover.entries());
        s.sound.putAll(BookSound.entries());
        s.skips.putAll(link.intertop.audiobooks.policy.BookSkip.entries());
        s.shelves.putAll(Shelves.entries());
        s.questions.putAll(AiQuestions.entries());
        s.notes.putAll(link.intertop.audiobooks.model.BookNotes.entries());
        readLengths(app, s);
        s.prefs = SyncedSettings.read(app);
        s.dropBooks(DeviceState::deviceOnly);
        return s;
    }

    /**
     * Another device's own books, which syncs before they were left out brought here: in the history or the
     * favourites with no chapter of theirs on this device, they cannot play. They go, with their places.
     */
    private static void dropOthersOwnBooks(Context app) {
        BooksDBModel books = new BooksDBModel(app);
        AudioListDBModel chapters = new AudioListDBModel(app);
        AudioDBModel places = new AudioDBModel(app);
        boolean changed = false;
        try {
            List<BookPOJO> listed = new ArrayList<>(books.getAllHistory());
            listed.addAll(books.getAllFavorite());
            Set<String> gone = new HashSet<>();
            for (BookPOJO book : listed) {
                String url = book.getUrl();
                if (!deviceOnly(url) || chapters.isset(url) || !gone.add(url)) { // its own book, or seen
                    continue;
                }
                if (books.inHistory(book)) {
                    books.removeHistory(book);
                }
                if (books.inFavorite(url)) {
                    books.removeFavorite(book);
                }
                places.remove(url);
                storage(app).edit().remove(Checkpoint.key(url)).apply();
                android.util.Log.i("CloudSync", "dropped another device's own book " + url);
                changed = true;
            }
        } finally {
            chapters.closeDB();
            places.closeDB();
        }
        if (changed) {
            app.sendBroadcast(new Intent(BooksDBModel.ACTION_CHANGED).setPackage(app.getPackageName()));
        }
    }

    /**
     * Writes what {@code merged} changed against {@code mine} and returns the state this device now shares with the
     * cloud: its next base. What cannot be applied here (a book without a title, a setting this version does not
     * take) stays in it as this device has it, so the next merge reads the cloud's value as the cloud's, not as one
     * deleted here. A value that changed here since {@code mine} was read (a book opened, a place played meanwhile)
     * is left as it is: it is newer, and the next sync takes it up.
     */
    static Snapshot apply(Context app, Snapshot mine, Snapshot merged) throws Exception {
        Snapshot kept = merged.copy();
        boolean books = applyBooks(app, mine, merged, kept);
        boolean people = applyPeople(app, mine, merged, kept);
        boolean places = applyPlaces(app, mine, merged, kept);
        applyMarks(app, mine, merged);
        // a mark changed here since mine was read stays, and the next sync takes it up
        ListenedMarks.applySynced(app, mine.listened, merged.listened);
        CustomCover.applySynced(mine.covers, merged.covers);
        BookSound.applySynced(mine.sound, merged.sound);
        link.intertop.audiobooks.policy.BookSkip.applySynced(mine.skips, merged.skips);
        boolean shelves = Shelves.applySynced(mine.shelves, merged.shelves);
        AiQuestions.applySynced(mine.questions, merged.questions);
        link.intertop.audiobooks.model.BookNotes.applySynced(mine.notes, merged.notes);
        applyLengths(app, mine, merged, kept);
        SyncedSettings.apply(app, mine.prefs, merged.prefs, kept.prefs);
        // «Продолжить» (the home screen, the TV row) reads the history and the places again
        if (books || people || places || shelves) {
            app.sendBroadcast(new Intent(BooksDBModel.ACTION_CHANGED).setPackage(app.getPackageName()));
        }
        return kept;
    }

    /**
     * The bookmarks in books: those the cloud has and this device lacks are added, those dropped on the other device and
     * still as they were here are removed, a note changed there is taken unless it was written here since.
     */
    private static void applyMarks(Context app, Snapshot mine, Snapshot merged) {
        AppDatabase db = AppDatabase.getDatabase(app);
        db.runInTransaction(() -> {
            Map<String, BookmarkEntity> now = new HashMap<>();
            for (BookmarkEntity mark : db.bookmarkDao().getAll()) {
                now.put(Bookmarks.key(mark), mark);
            }
            for (Map.Entry<String, BookmarkPOJO> e : merged.bookmarks.entrySet()) {
                BookmarkPOJO theirs = e.getValue();
                BookmarkPOJO was = mine.bookmarks.get(e.getKey());
                BookmarkEntity here = now.get(e.getKey());
                if (was == null) {
                    if (here == null && theirs.getUrlBook() != null && !theirs.getUrlBook().trim().isEmpty()
                            && theirs.getChapterName() != null) {
                        db.bookmarkDao().insert(theirs.toEntity());
                    }
                } else if (here != null && !Objects.equals(here.note, theirs.getNote())
                        && Objects.equals(here.note, was.getNote())) {
                    db.bookmarkDao().updateNote(here.id, theirs.getNote());
                }
            }
            for (Map.Entry<String, BookmarkPOJO> e : mine.bookmarks.entrySet()) {
                BookmarkEntity here = now.get(e.getKey());
                if (!merged.bookmarks.containsKey(e.getKey()) && here != null
                        && Objects.equals(here.note, e.getValue().getNote())) {
                    db.bookmarkDao().delete(here.id);
                }
            }
            return null;
        });
    }

    /** The favourites and the history, in one transaction; whether any row changed. */
    private static boolean applyBooks(Context app, Snapshot mine, Snapshot merged, Snapshot kept) {
        AppDatabase db = AppDatabase.getDatabase(app);
        BooksDBModel books = new BooksDBModel(app);
        return db.runInTransaction(() -> {
            boolean changed = false;
            List<String> added = new ArrayList<>();
            for (String url : merged.fav.keySet()) {
                if (!mine.fav.containsKey(url)) {
                    added.add(url);
                }
            }
            for (int i = added.size() - 1; i >= 0; i--) { // oldest first: the newest ends on top
                String url = added.get(i);
                BookPOJO book = valid(url, merged.books.get(url));
                if (book == null) {
                    unapplied(kept.fav, mine.fav, url);
                } else if (!books.inFavorite(url)) {
                    books.addFavorite(book);
                    changed = true;
                }
            }
            for (String url : mine.fav.keySet()) {
                if (!merged.fav.containsKey(url) && books.inFavorite(url)) {
                    books.removeFavorite(mine.books.get(url));
                    changed = true;
                }
            }
            for (Map.Entry<String, Long> e : merged.hist.entrySet()) {
                String url = e.getKey();
                Long was = mine.hist.get(url);
                if (e.getValue().equals(was)) {
                    continue;
                }
                BookPOJO book = valid(url, merged.books.get(url));
                HistoryEntity now = db.historyDao().getByUrl(url);
                if (book == null) {
                    unapplied(kept.hist, mine.hist, url);
                } else if (Objects.equals(now == null ? null : now.openedAt, was)) {
                    books.addHistory(book, e.getValue());
                    changed = true;
                }
            }
            for (Map.Entry<String, Long> e : mine.hist.entrySet()) {
                HistoryEntity now = merged.hist.containsKey(e.getKey()) ? null
                        : db.historyDao().getByUrl(e.getKey());
                if (now != null && now.openedAt == e.getValue()) {
                    books.removeHistory(mine.books.get(e.getKey()));
                    changed = true;
                }
            }
            return changed;
        });
    }

    /** The favourite people, through FavoritePeople's own write thread; whether any row changed. */
    private static boolean applyPeople(Context app, Snapshot mine, Snapshot merged, Snapshot kept) throws Exception {
        List<FavoritePersonPOJO> added = new ArrayList<>(), removed = new ArrayList<>();
        for (Map.Entry<String, FavoritePersonPOJO> e : merged.people.entrySet()) {
            FavoritePersonPOJO p = e.getValue();
            if (mine.people.containsKey(e.getKey())) {
                continue;
            }
            // a person keyed by another version's name rules would come back here under another key
            String key = FavoritePeople.key(p.getKind(), p.getName());
            if (FavoritePeople.isKind(p.getKind()) && key != null
                    && e.getKey().equals(Snapshot.person(p.getKind(), key))) {
                added.add(p);
            } else {
                unapplied(kept.people, mine.people, e.getKey());
            }
        }
        for (Map.Entry<String, FavoritePersonPOJO> e : mine.people.entrySet()) {
            if (!merged.people.containsKey(e.getKey())) {
                removed.add(e.getValue());
            }
        }
        if (added.isEmpty() && removed.isEmpty()) {
            return false;
        }
        FavoritePeople.get(app).update(added, removed);
        return true;
    }

    /**
     * The listening positions: the player's checkpoints, then the book lists' last chapter and its seconds; whether
     * any moved.
     */
    private static boolean applyPlaces(Context app, Snapshot mine, Snapshot merged, Snapshot kept) {
        SharedPreferences storage = storage(app);
        SharedPreferences.Editor places = storage.edit();
        // the database waits until the places are written: a place the player saves between this loop's check
        // and the apply would be overwritten, so that window stays as short as the loop
        Map<String, Snapshot.Pos> moved = new HashMap<>();
        for (Map.Entry<String, Snapshot.Pos> e : merged.pos.entrySet()) {
            String url = e.getKey();
            Snapshot.Pos to = e.getValue(), was = mine.pos.get(url);
            if (to.equals(was)) {
                continue;
            }
            // the place of a book neither listed nor played here would only fill the storage
            if (url.isEmpty() || to.c < 0 || to.ms < 0
                    || was == null && !merged.fav.containsKey(url) && !merged.hist.containsKey(url)) {
                unapplied(kept.pos, mine.pos, url);
                continue;
            }
            Checkpoint now = Checkpoint.parse(storage.getString(Checkpoint.key(url), null));
            boolean same = Objects.equals(now == null ? null
                    : new Snapshot.Pos(now.chapterIndex, now.positionMs, 0, null), was);
            android.util.Log.i("CloudSync", "apply place " + url + " " + was + " -> " + to
                    + (same ? "" : ", kept: changed here meanwhile (" + now + ")"));
            if (same) {
                // a player holding this book takes the place up at its next Play
                places.putString(Checkpoint.key(url), new Checkpoint(url, to.c, to.ms, to.t).serialize());
                moved.put(url, to);
            }
        }
        places.apply();
        AudioDBModel audio = new AudioDBModel(app);
        for (Map.Entry<String, Snapshot.Pos> e : moved.entrySet()) {
            String title = e.getValue().n;
            if (title != null && !title.isEmpty()) {
                audio.add(e.getKey(), title);
                audio.setTime(e.getKey(), (int) (e.getValue().ms / 1000));
            }
        }
        return !moved.isEmpty();
    }

    /** The chapter lengths of the listed books (favourites, history) that know any. */
    private static void readLengths(Context app, Snapshot s) {
        AudioListDBModel model = new AudioListDBModel(app);
        Set<String> urls = new HashSet<>(s.fav.keySet());
        urls.addAll(s.hist.keySet());
        for (String url : urls) {
            List<BooksAudioEntity> rows = model.getRows(url);
            StringBuilder lengths = new StringBuilder();
            boolean any = false;
            for (BooksAudioEntity row : rows) {
                if (lengths.length() > 0) {
                    lengths.append(',');
                }
                lengths.append(Math.max(0, row.time));
                any |= row.time > 0;
            }
            if (any) {
                s.lengths.put(url, lengths.toString());
            }
        }
    }

    /**
     * The lengths another device learned fill this one's unknown chapters (a known length is never changed); a book
     * whose chapter list here differs, or is not stored, keeps this device's value for the next merge.
     */
    private static void applyLengths(Context app, Snapshot mine, Snapshot merged, Snapshot kept) {
        AudioListDBModel model = new AudioListDBModel(app);
        AppDatabase db = AppDatabase.getDatabase(app);
        for (Map.Entry<String, String> e : merged.lengths.entrySet()) {
            String url = e.getKey();
            if (e.getValue().equals(mine.lengths.get(url))) {
                continue;
            }
            List<BooksAudioEntity> rows = model.getRows(url);
            String[] lengths = e.getValue().split(",", -1);
            if (rows.size() != lengths.length) {
                unapplied(kept.lengths, mine.lengths, url);
                continue;
            }
            for (int i = 0; i < lengths.length; i++) {
                int seconds = Snapshot.seconds(lengths[i]);
                if (seconds > 0 && rows.get(i).time <= 0) {
                    db.booksAudioDao().setTimeIfUnknown(rows.get(i).id, seconds);
                }
            }
        }
    }

    /** {@code key} stays in {@code kept} as this device has it: the cloud's value is not taken here. */
    static <V> void unapplied(Map<String, V> kept, Map<String, V> mine, String key) {
        V value = mine.get(key);
        if (value == null) {
            kept.remove(key);
        } else {
            kept.put(key, value);
        }
    }

    /** {@code book} when a row of {@code url} can be made of it. */
    @Nullable
    private static BookPOJO valid(String url, @Nullable BookPOJO book) {
        return book != null && !book.isNull() && url.equals(book.getUrl()) && book.getName() != null
                && !book.getName().trim().isEmpty() ? book : null;
    }

    private static BookPOJO book(BookBaseEntity e) {
        BookPOJO book = e.toPojo();
        book.setDesc(null);
        return book;
    }

    private static SharedPreferences storage(Context app) {
        return app.getSharedPreferences(StorageUtil.STORAGE, Context.MODE_PRIVATE);
    }
}
