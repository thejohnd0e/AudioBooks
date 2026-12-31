package link.intertop.audiobooks.pojo;

import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.service.Checkpoint;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;

public class BackupPOJO {
    /** Format this app writes. Version 1 is the earlier format, which carried no version field. */
    public static final int VERSION = 2;
    private static final int LEGACY_VERSION = 1;
    private static final String KEY_VERSION = "mVersion";
    private static final String[] COLLECTIONS = {
            "mBooksFavorite", "mBooksHistory", "mBooksSaved", "mAudio", "mAudioList", "mPeopleFavorite", "mBookmarks",
            "mListenDays", "mFinished", "mListened", "mCovers", "mSound", "mShelves",
            "mQuestions", "mPlaces", "mHidden", "mNotes", "mSkips"};

    private int mVersion = VERSION;
    private ArrayList<BookPOJO> mBooksFavorite;
    private ArrayList<BookPOJO> mBooksHistory;
    private ArrayList<BookPOJO> mBooksSaved;
    private ArrayList<TimeStartPOJO> mAudio;
    private ArrayList<AudioListPOJO> mAudioList;
    /** Favourite authors and readers, newest first; absent in files written before them. */
    private ArrayList<FavoritePersonPOJO> mPeopleFavorite;
    /** The marks in books; absent in files written before them. */
    private ArrayList<BookmarkPOJO> mBookmarks;
    /** The statistics: the days listened and the books finished; absent in files written before them. */
    private ArrayList<ListenDayPOJO> mListenDays;
    private ArrayList<FinishedBookPOJO> mFinished;
    /**
     * Books marked listened by hand: URL → when the mark was put (positive) or taken off (negative), as
     * {@link link.intertop.audiobooks.model.ListenedMarks} keeps them; absent in files written before them.
     */
    private java.util.Map<String, Long> mListened;
    /** The covers the user chose: book → the picture's URL; absent in files written before them. */
    private java.util.Map<String, String> mCovers;
    /** Each book's speed and pitch: book → "speed|pitch"; absent in files written before them. */
    private java.util.Map<String, String> mSound;
    /** The user's shelves and their books ({@link link.intertop.audiobooks.model.Shelves}); absent in files before them. */
    private java.util.Map<String, String> mShelves;
    /** The questions to an AI ({@link link.intertop.audiobooks.model.AiQuestions}); absent in files before them. */
    private java.util.Map<String, String> mQuestions;
    /** The notes on books ({@link link.intertop.audiobooks.model.BookNotes}): book → text; absent in files before them. */
    private java.util.Map<String, String> mNotes;
    /** The seconds each book skips in its chapters: book → "start|end"; absent in files before them. */
    private java.util.Map<String, String> mSkips;
    /** What the listener does not want to see ({@link link.intertop.audiobooks.policy.HiddenBooks}); absent before. */
    private java.util.Map<String, String> mHidden;
    /**
     * Where each book was left, as the player keeps it ({@link Checkpoint}): book → checkpoint. Absent in files written
     * before them and of the app this one grew out of: those have only the chapter's title and its seconds in mAudio.
     */
    private java.util.Map<String, String> mPlaces;
    /** Rows left out of this backup because they could not be read; not written to the file. */
    private transient int mSkippedRows;

    /** The document is not a restorable backup. Thrown before anything has been written. */
    public static class InvalidBackupException extends Exception {
        InvalidBackupException(String message) {
            super(message);
        }

        InvalidBackupException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Parses and validates a backup document. Every item of every collection must be storable as is. A
     * collection that is absent (or null) is returned as null and means "leave that table alone"; an empty one
     * means "clear it". A document without a version field is accepted as version 1 only when it carries at least
     * one known collection, so {@code {}} and unrelated JSON are rejected. The backup of the app this one grew out of
     * ({@link OldBackup}) is such a version 1 too, once its names are put back.
     */
    public static BackupPOJO parse(String json) throws InvalidBackupException {
        if (json == null || json.trim().isEmpty()) {
            throw new InvalidBackupException("Backup is empty");
        }
        JsonObject root;
        BackupPOJO backup;
        try {
            JsonElement element = JsonParser.parseString(json);
            if (!element.isJsonObject()) {
                throw new InvalidBackupException("Backup is not a JSON object");
            }
            root = element.getAsJsonObject();
            JsonObject old = OldBackup.read(root);
            if (old != null) {
                root = old;
            }
            backup = new Gson().fromJson(root, BackupPOJO.class);
        } catch (RuntimeException e) {
            throw new InvalidBackupException("Backup is malformed", e);
        }

        boolean hasCollection = false;
        for (String key : COLLECTIONS) {
            hasCollection |= root.has(key) && !root.get(key).isJsonNull();
        }
        if (!hasCollection) {
            throw new InvalidBackupException("Backup contains no known collection");
        }
        JsonElement version = root.get(KEY_VERSION);
        if (version == null) {
            backup.mVersion = LEGACY_VERSION;
        } else if (!version.isJsonPrimitive()) {
            throw new InvalidBackupException("Backup version is not a number");
        }
        if (backup.mVersion < LEGACY_VERSION || backup.mVersion > VERSION) {
            throw new InvalidBackupException("Unsupported backup version " + backup.mVersion);
        }

        validateBooks("mBooksFavorite", backup.mBooksFavorite);
        validateBooks("mBooksHistory", backup.mBooksHistory);
        validateBooks("mBooksSaved", backup.mBooksSaved);
        if (backup.mAudio != null) {
            for (int i = 0; i < backup.mAudio.size(); i++) {
                TimeStartPOJO audio = backup.mAudio.get(i);
                require(audio != null && notBlank(audio.getUrl()) && audio.getName() != null
                        && audio.getTime() >= 0, "mAudio", i);
            }
        }
        if (backup.mAudioList != null) {
            for (int i = 0; i < backup.mAudioList.size(); i++) {
                AudioListPOJO audio = backup.mAudioList.get(i);
                require(audio != null && notBlank(audio.getBookUrl()) && audio.getBookName() != null
                        && audio.getTime() >= 0, "mAudioList", i);
            }
        }
        if (backup.mPeopleFavorite != null) {
            for (int i = 0; i < backup.mPeopleFavorite.size(); i++) {
                FavoritePersonPOJO person = backup.mPeopleFavorite.get(i);
                require(person != null
                        && FavoritePeople.isKind(person.getKind())
                        && notBlank(person.getName()) && FavoritePeople.key(person.getKind(), person.getName()) != null,
                        "mPeopleFavorite", i);
            }
        }
        if (backup.mBookmarks != null) {
            for (int i = 0; i < backup.mBookmarks.size(); i++) {
                BookmarkPOJO mark = backup.mBookmarks.get(i);
                require(mark != null && notBlank(mark.getUrlBook()) && mark.getChapterName() != null
                        && mark.getChapterIndex() >= 0 && mark.getPositionMs() >= 0, "mBookmarks", i);
            }
        }
        if (backup.mListenDays != null) {
            for (int i = 0; i < backup.mListenDays.size(); i++) {
                ListenDayPOJO day = backup.mListenDays.get(i);
                require(day != null && day.getListenedMs() >= 0, "mListenDays", i);
            }
        }
        if (backup.mListened != null) {
            int i = 0;
            for (java.util.Map.Entry<String, Long> mark : backup.mListened.entrySet()) {
                require(notBlank(mark.getKey()) && mark.getValue() != null && mark.getValue() != 0, "mListened", i++);
            }
        }
        if (backup.mCovers != null) {
            int i = 0;
            for (java.util.Map.Entry<String, String> cover : backup.mCovers.entrySet()) {
                require(notBlank(cover.getKey()) && notBlank(cover.getValue()), "mCovers", i++);
            }
        }
        if (backup.mSound != null) {
            int i = 0;
            for (java.util.Map.Entry<String, String> sound : backup.mSound.entrySet()) {
                require(notBlank(sound.getKey()) && notBlank(sound.getValue()), "mSound", i++);
            }
        }
        if (backup.mSkips != null) {
            int i = 0;
            for (java.util.Map.Entry<String, String> skip : backup.mSkips.entrySet()) {
                require(notBlank(skip.getKey()) && notBlank(skip.getValue()), "mSkips", i++);
            }
        }
        if (backup.mShelves != null) {
            int i = 0;
            for (java.util.Map.Entry<String, String> entry : backup.mShelves.entrySet()) {
                require(notBlank(entry.getKey()) && notBlank(entry.getValue()), "mShelves", i++);
            }
        }
        if (backup.mQuestions != null) {
            int i = 0;
            for (java.util.Map.Entry<String, String> entry : backup.mQuestions.entrySet()) {
                require(notBlank(entry.getKey()) && notBlank(entry.getValue()), "mQuestions", i++);
            }
        }
        if (backup.mPlaces != null) {
            int i = 0;
            for (java.util.Map.Entry<String, String> place : backup.mPlaces.entrySet()) {
                Checkpoint checkpoint = Checkpoint.parse(place.getValue());
                require(checkpoint != null && checkpoint.bookUrl.equals(place.getKey()), "mPlaces", i++);
            }
        }
        if (backup.mFinished != null) {
            for (int i = 0; i < backup.mFinished.size(); i++) {
                FinishedBookPOJO book = backup.mFinished.get(i);
                require(book != null && notBlank(book.getUrlBook()), "mFinished", i);
            }
        }
        return backup;
    }

    private static void validateBooks(String key, List<BookPOJO> books) throws InvalidBackupException {
        if (books == null) {
            return;
        }
        for (int i = 0; i < books.size(); i++) {
            BookPOJO book = books.get(i);
            require(book != null && !book.isNull() && notBlank(book.getUrl()) && notBlank(book.getName()), key, i);
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static void require(boolean valid, String key, int index) throws InvalidBackupException {
        if (!valid) {
            throw new InvalidBackupException("Invalid item " + index + " in " + key);
        }
    }

    public int getVersion() {
        return mVersion;
    }

    public int getSkippedRows() {
        return mSkippedRows;
    }

    public void setSkippedRows(int skippedRows) {
        mSkippedRows = skippedRows;
    }

    public ArrayList<AudioListPOJO> getAudioList() {
        return mAudioList;
    }

    public void setAudioList(ArrayList<AudioListPOJO> audioList) {
        mAudioList = audioList;
    }

    public ArrayList<BookPOJO> getBooksFavorite() {
        return mBooksFavorite;
    }

    public void setBooksFavorite(ArrayList<BookPOJO> booksFavorite) {
        mBooksFavorite = booksFavorite;
    }

    public ArrayList<BookPOJO> getBooksHistory() {
        return mBooksHistory;
    }

    public void setBooksHistory(ArrayList<BookPOJO> booksHistory) {
        mBooksHistory = booksHistory;
    }

    public ArrayList<BookPOJO> getBooksSaved() {
        return mBooksSaved;
    }

    public void setBooksSaved(ArrayList<BookPOJO> booksSaved) {
        mBooksSaved = booksSaved;
    }

    public ArrayList<FavoritePersonPOJO> getPeopleFavorite() {
        return mPeopleFavorite;
    }

    public void setPeopleFavorite(ArrayList<FavoritePersonPOJO> peopleFavorite) {
        mPeopleFavorite = peopleFavorite;
    }

    public java.util.Map<String, Long> getListened() {
        return mListened;
    }

    public void setListened(java.util.Map<String, Long> listened) {
        mListened = listened;
    }

    public java.util.Map<String, String> getCovers() {
        return mCovers;
    }

    public void setCovers(java.util.Map<String, String> covers) {
        mCovers = covers;
    }

    public java.util.Map<String, String> getSound() {
        return mSound;
    }

    public void setSound(java.util.Map<String, String> sound) {
        mSound = sound;
    }

    public java.util.Map<String, String> getSkips() {
        return mSkips;
    }

    public void setSkips(java.util.Map<String, String> skips) {
        mSkips = skips;
    }

    public java.util.Map<String, String> getShelves() {
        return mShelves;
    }

    public void setShelves(java.util.Map<String, String> shelves) {
        mShelves = shelves;
    }

    public java.util.Map<String, String> getQuestions() {
        return mQuestions;
    }

    public void setQuestions(java.util.Map<String, String> questions) {
        mQuestions = questions;
    }

    public java.util.Map<String, String> getNotes() {
        return mNotes;
    }

    public void setNotes(java.util.Map<String, String> notes) {
        mNotes = notes;
    }

    public java.util.Map<String, String> getHidden() {
        return mHidden;
    }

    public void setHidden(java.util.Map<String, String> hidden) {
        mHidden = hidden;
    }

    public java.util.Map<String, String> getPlaces() {
        return mPlaces;
    }

    public void setPlaces(java.util.Map<String, String> places) {
        mPlaces = places;
    }

    public ArrayList<BookmarkPOJO> getBookmarks() {
        return mBookmarks;
    }

    public void setBookmarks(ArrayList<BookmarkPOJO> bookmarks) {
        mBookmarks = bookmarks;
    }

    public ArrayList<ListenDayPOJO> getListenDays() {
        return mListenDays;
    }

    public void setListenDays(ArrayList<ListenDayPOJO> listenDays) {
        mListenDays = listenDays;
    }

    public ArrayList<FinishedBookPOJO> getFinished() {
        return mFinished;
    }

    public void setFinished(ArrayList<FinishedBookPOJO> finished) {
        mFinished = finished;
    }

    public ArrayList<TimeStartPOJO> getAudio() {
        return mAudio;
    }

    public void setAudio(ArrayList<TimeStartPOJO> audio) {
        mAudio = audio;
    }
}
