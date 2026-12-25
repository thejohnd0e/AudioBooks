package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.SystemClock;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import link.intertop.audiobooks.model.AudioDBModel;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.model.Bookmarks;
import link.intertop.audiobooks.pojo.AudioListPOJO;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.BookmarkEntity;
import link.intertop.audiobooks.room.BooksAudioEntity;
import link.intertop.audiobooks.service.Checkpoint;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** A book of the user's own files is divided into the chapters inside them, and nothing kept of it is lost. */
public class OwnBookChaptersTest {
    private static final String BOOK = "https://test.org/imported/0000/OwnBookChaptersTest/Основной";

    private Context app;
    private AppDatabase db;
    private AudioListDBModel model;
    private File dir;

    @Before
    public void setUp() {
        app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        db = AppDatabase.getDatabase(app);
        model = new AudioListDBModel(app);
        dir = new File(app.getCacheDir(), "own-book-chapters-test");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        clean();
    }

    @After
    public void clean() {
        db.booksAudioDao().deleteByUrl(BOOK);
        db.bookmarkDao().deleteByBook(BOOK);
        db.audioDao().deleteByUrl(BOOK);
        OwnBookTags.forget(app, BOOK);
        app.getSharedPreferences(StorageUtil.STORAGE, Context.MODE_PRIVATE).edit().remove(Checkpoint.key(BOOK)).commit();
        for (File file : dir.listFiles()) {
            assertTrue(file.delete());
        }
    }

    private void addFile(String name) throws IOException {
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("chapters.m4b");
                FileOutputStream out = new FileOutputStream(new File(dir, name))) {
            byte[] buffer = new byte[8192];
            for (int n = in.read(buffer); n > 0; n = in.read(buffer)) {
                out.write(buffer, 0, n);
            }
        }
    }

    private FolderBooks.Folder folder(String... names) {
        FolderBooks.Folder folder = new FolderBooks.Folder(dir.getPath());
        for (String name : names) {
            File file = new File(dir, name);
            folder.add(name, file.getPath(), file.getPath(), file.lastModified());
        }
        return folder;
    }

    private void scan(FolderBooks.Folder folder) {
        DownloadStorageHelper.writeChapters(app, model, BOOK, "Книга", folder);
    }

    private String rows() {
        StringBuilder text = new StringBuilder();
        for (BooksAudioEntity row : model.getRows(BOOK)) {
            text.append(row.nameAudio).append(' ').append(row.timeStart).append("..").append(row.timeEnd).append('=')
                    .append(row.time).append('\n');
        }
        return text.toString();
    }

    private List<Integer> ids() {
        List<Integer> ids = new ArrayList<>();
        for (BooksAudioEntity row : model.getRows(BOOK)) {
            ids.add(row.id);
        }
        return ids;
    }

    private void readTags(FolderBooks.Folder folder, int chapters) {
        OwnBookTags.update(app, new OwnBookTags.Book(BOOK, folder, ""));
        for (int i = 0; i < 100 && model.getRows(BOOK).size() != chapters; i++) {
            SystemClock.sleep(50);
        }
        SystemClock.sleep(300); // and no more than that
        assertEquals(rows(), chapters, model.getRows(BOOK).size());
    }

    private void mark(int index, String chapter, long ms) {
        db.bookmarkDao().insert(Bookmarks.create(BOOK, index, chapter, ms, "заметка", 7));
    }

    private String marks() {
        StringBuilder text = new StringBuilder();
        for (BookmarkEntity mark : db.bookmarkDao().getByBook(BOOK)) {
            text.append(mark.chapterIndex).append(' ').append(mark.chapterName).append(' ').append(mark.positionMs)
                    .append(' ').append(mark.note).append(' ').append(mark.createdAt).append('\n');
        }
        return text.toString();
    }

    /** «Продолжить» after the update: the folder is not looked into, the book is divided all the same. */
    @Test
    public void aBookOpenedFromAListIsDividedToo() throws IOException {
        addFile("1.m4b");
        scan(folder("1.m4b"));
        new StorageUtil(app).storeCheckpoint(new Checkpoint(BOOK, 0, 3_000, 12345), false, true);

        OwnBookTags.divideOpened(app, BOOK);
        for (int i = 0; i < 100 && model.getRows(BOOK).size() != 3; i++) {
            SystemClock.sleep(50);
        }

        assertEquals("Пролог 0..2=2\nГлава 1. Начало 2..4=2\nЭпилог 4..-1=4\n", rows());
        assertEquals("2|1|1000|12345|" + BOOK, new StorageUtil(app).loadCheckpoint(BOOK).serialize());
        List<Integer> ids = ids();
        OwnBookTags.divideOpened(app, BOOK);
        SystemClock.sleep(300);
        assertEquals(ids, ids());
    }

    @Test
    public void aBookListenedToIsDividedAndKeepsItsPlaces() throws IOException {
        addFile("1.m4b");
        addFile("2.m4b");
        FolderBooks.Folder two = folder("1.m4b", "2.m4b");
        scan(two);
        assertEquals("1 -1..-1=0\n2 -1..-1=0\n", rows());
        StorageUtil storage = new StorageUtil(app);
        storage.storeCheckpoint(new Checkpoint(BOOK, 1, 3_000, 12345), false, true);
        AudioDBModel last = new AudioDBModel(app);
        last.add(BOOK, "2");
        last.setTime(BOOK, 3);
        mark(0, "1", 1_500);
        mark(1, "2", 7_250);

        readTags(two, 6);

        String divided = "Пролог · 1 0..2=2\nГлава 1. Начало · 1 2..4=2\nЭпилог · 1 4..-1=4\n"
                + "Пролог · 2 0..2=2\nГлава 1. Начало · 2 2..4=2\nЭпилог · 2 4..-1=4\n";
        assertEquals(divided, rows());
        assertEquals("2|4|1000|12345|" + BOOK, storage.loadCheckpoint(BOOK).serialize());
        assertEquals("2|4|1000|12345|" + BOOK, storage.loadLastCheckpoint().serialize());
        assertEquals("Глава 1. Начало · 2 1", last.getName(BOOK) + " " + last.getTime(BOOK));
        assertEquals("0 Пролог · 1 1500 заметка 7\n5 Эпилог · 2 3250 заметка 7\n", marks());

        // the next scans of the folder find the same book
        List<Integer> ids = ids();
        scan(two);
        readTags(two, 6);
        assertEquals(ids, ids());

        // another file comes: the chapters of the others stay, its own follow
        addFile("3.m4b");
        FolderBooks.Folder three = folder("1.m4b", "2.m4b", "3.m4b");
        scan(three);
        assertEquals(divided + "3 -1..-1=0\n", rows());
        readTags(three, 9);
        assertEquals(divided + "Пролог · 3 0..2=2\nГлава 1. Начало · 3 2..4=2\nЭпилог · 3 4..-1=4\n", rows());
        assertEquals("2|4|1000|12345|" + BOOK, storage.loadCheckpoint(BOOK).serialize());

        // a backup made before brings its undivided list back: the files are read again
        db.booksAudioDao().deleteByUrl(BOOK);
        for (String name : new String[] {"1", "2", "3"}) {
            AudioListPOJO row = new AudioListPOJO();
            row.setBookUrl(BOOK);
            row.setBookName("Книга");
            row.setAudioName(name);
            row.setAudioUrl(new File(dir, name + ".m4b").getPath());
            model.add(row);
        }
        scan(three);
        assertEquals("1 -1..-1=0\n2 -1..-1=0\n3 -1..-1=0\n", rows());
        readTags(three, 9);
    }
}
