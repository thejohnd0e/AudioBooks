package link.intertop.audiobooks.util;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.annotation.WorkerThread;
import androidx.media3.common.util.UnstableApi;
import link.intertop.audiobooks.model.Bookmarks;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.BookmarkEntity;
import link.intertop.audiobooks.room.BooksAudioDao;
import link.intertop.audiobooks.room.BooksAudioEntity;
import link.intertop.audiobooks.service.Checkpoint;
import link.intertop.audiobooks.service.MediaPlayerService;
import link.intertop.audiobooks.smb.SmbFailure;
import link.intertop.audiobooks.smb.SmbMediaSource;
import link.intertop.audiobooks.smb.SmbSession;
import link.intertop.audiobooks.smb.SmbUri;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gives the user's own books ({@link FolderBooks}) the chapter names, author and reader of their files' tags, and
 * divides a file that lists chapters inside ({@link Mp4Chapters}) into them ({@link OwnChapters}). A thread
 * of its own: thousands of files take a while, and the storage worker has exports and deletions to do. A book is read
 * once, and again only when its files change.
 */
public final class OwnBookTags {
    private static final String TAG = "OwnBookTags";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private OwnBookTags() {
    }

    static final class Book {
        final String url;
        final FolderBooks.Folder folder;
        /** The reader the folder's name gives, for tags that give none. */
        final String folderReader;
        /** The author the folders' names give, likewise. */
        final String folderAuthor;

        Book(String url, FolderBooks.Folder folder, String folderReader) {
            this(url, folder, folderReader, "");
        }

        Book(String url, FolderBooks.Folder folder, String folderReader, String folderAuthor) {
            this.url = url;
            this.folder = folder;
            this.folderReader = folderReader;
            this.folderAuthor = folderAuthor;
        }

        /** Changes with the files' names, places and times: a tag edited later is read again. */
        private String signature() {
            StringBuilder files = new StringBuilder();
            for (FolderBooks.Track track : folder.tracks) {
                files.append(track.uri).append('|').append(track.modified).append('\n');
            }
            return folder.tracks.size() + ":" + files.toString().hashCode();
        }

        private List<String> files() {
            List<String> files = new ArrayList<>();
            for (FolderBooks.Track track : folder.tracks) {
                files.add(track.uri);
            }
            return files;
        }

        private boolean mayListChapters() {
            for (FolderBooks.Track track : folder.tracks) {
                if (isMp4(track)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * What is kept of the book once it is read. Of files that may list chapters also how many the book has: its
         * rows may be others' (a restored backup), and those read before the lists were are to be read once more.
         */
        private String readMark(AppDatabase db) {
            return mayListChapters() ? READ_WITH_CHAPTERS + signature() + ":" + db.booksAudioDao().count(url) : signature();
        }
    }

    private static SharedPreferences read(Context app) {
        return app.getSharedPreferences("own_book_tags", Context.MODE_PRIVATE);
    }

    /** The books of {@link #divideOpened} whose files were asked: an address, and how many chapters it had then. */
    private static SharedPreferences asked(Context app) {
        return app.getSharedPreferences("own_book_chapters", Context.MODE_PRIVATE);
    }

    /** The book's chapters were written anew, some named after their files: its tags are to be read again. */
    static void forget(@NonNull Context app, @NonNull String bookUrl) {
        read(app).edit().remove(bookUrl).apply();
    }

    /**
     * {@code books} are all the folder scan found: any other of its books is gone. {@code onChanged} runs on the main
     * thread when a book got something new.
     */
    static void update(@NonNull Context app, @NonNull List<Book> books, @Nullable Runnable onChanged) {
        update(app, books, true, onChanged);
    }

    /** A book of a network folder, just opened. */
    static void update(@NonNull Context app, @NonNull Book book) {
        update(app, Collections.singletonList(book), false, null);
    }

    /**
     * A book opened from a list and not from its folder («Продолжить»): when its files were read before the chapters
     * inside them were, it is divided now, and not at the next look into that folder.
     */
    public static void divideOpened(@NonNull Context context, @NonNull String bookUrl) {
        if (!DeletionPlanner.hasNoPage(bookUrl)) {
            return; // a site's book: its chapters are what the site says
        }
        Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            String mark = read(app).getString(bookUrl, "");
            List<BooksAudioEntity> rows = AppDatabase.getDatabase(app).booksAudioDao().getByBookUrl(bookUrl);
            if (mark.startsWith(READ_WITH_CHAPTERS) || asked(app).getInt(bookUrl, -1) == rows.size()) {
                return;
            }
            FolderBooks.Folder folder = new FolderBooks.Folder("");
            List<String> names = new ArrayList<>();
            boolean mayList = false;
            for (BooksAudioEntity row : rows) {
                if (row.urlAudio == null || row.timeStart >= 0) {
                    return;
                }
                String path = SmbUri.isFile(row.urlAudio) ? SmbUri.pathOf(row.urlAudio) : Uri.decode(row.urlAudio);
                FolderBooks.Track track = new FolderBooks.Track(path, path, row.urlAudio, 0);
                mayList |= isMp4(track);
                folder.tracks.add(track);
                names.add(row.nameAudio);
            }
            if (!mayList) {
                return;
            }
            try (SmbSession session = NetworkBooks.sessionOf(app, bookUrl)) {
                List<Mp4Chapters> inside = chaptersOf(app, session, folder);
                if (!inside.contains(null)
                        && divide(app, new Book(bookUrl, folder, ""), names, inside) == Division.SAME) {
                    asked(app).edit().putInt(bookUrl, rows.size()).apply();
                }
            } catch (SmbFailure e) {
                Log.w(TAG, "The network folder is gone: " + e.kind);
            } catch (RuntimeException e) {
                Log.w(TAG, "Cannot divide a book", e);
            }
        });
    }

    /** Starts the mark of a book of files that may list chapters. */
    private static final String READ_WITH_CHAPTERS = "chapters:";

    private static void update(Context app, List<Book> books, boolean all, @Nullable Runnable onChanged) {
        WORKER.execute(() -> {
            long started = SystemClock.elapsedRealtime();
            SharedPreferences read = read(app);
            Set<String> gone = new HashSet<>();
            for (String url : all ? read.getAll().keySet() : Collections.<String>emptySet()) {
                if (!SmbUri.isBook(url)) {
                    gone.add(url);
                }
            }
            int files = 0;
            int changed = 0;
            AppDatabase db = AppDatabase.getDatabase(app);
            for (Book book : books) {
                gone.remove(book.url);
                if (book.readMark(db).equals(read.getString(book.url, null))) {
                    continue;
                }
                try (SmbSession session = NetworkBooks.sessionOf(app, book.url)) {
                    files += book.folder.tracks.size();
                    BookTags tags = tagsOf(app, session, book.folder);
                    List<Mp4Chapters> inside = chaptersOf(app, session, book.folder);
                    Division division = divide(app, book, tags.chapters, inside);
                    if (store(app, book, tags, inside) || division == Division.DONE) {
                        changed++;
                    }
                    if (division != Division.LATER) {
                        read.edit().putString(book.url, book.readMark(db)).apply();
                    }
                } catch (SmbFailure e) {
                    Log.w(TAG, "The network folder is gone: " + e.kind); // read at the next opening
                } catch (RuntimeException e) {
                    Log.w(TAG, "Cannot take the tags of a book", e);
                }
            }
            if (!gone.isEmpty()) {
                SharedPreferences.Editor editor = read.edit();
                for (String url : gone) {
                    editor.remove(url);
                }
                editor.apply();
            }
            if (files > 0) {
                Log.i(TAG, files + " files read, " + changed + " books changed, "
                        + (SystemClock.elapsedRealtime() - started) + " ms");
            }
            if (changed > 0 && onChanged != null) {
                new Handler(Looper.getMainLooper()).post(onChanged);
            }
        });
    }

    @WorkerThread
    private static BookTags tagsOf(Context app, @Nullable SmbSession session, FolderBooks.Folder folder)
            throws SmbFailure {
        List<String> names = new ArrayList<>();
        List<Id3Tag> tags = new ArrayList<>();
        for (FolderBooks.Track track : folder.tracks) {
            names.add(track.baseName());
            Id3Tag tag = null;
            try {
                tag = session != null ? remote(session, track)
                        : isMp3(track) ? id3(app, track.uri) : other(app, track.uri);
            } catch (SmbFailure e) {
                if (e.mayPass()) {
                    throw e; // the rest would fail the same, each after its timeout
                }
                Log.w(TAG, "No tags read: " + e.kind);
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "No tags read: " + e); // the chapter keeps its file's name
            }
            tags.add(tag);
        }
        return new BookTags(names, tags);
    }

    /** The chapters each file lists: none for one that cannot list any, null for one that could not be read. */
    @WorkerThread
    private static List<Mp4Chapters> chaptersOf(Context app, @Nullable SmbSession session, FolderBooks.Folder folder)
            throws SmbFailure {
        List<Mp4Chapters> inside = new ArrayList<>();
        for (FolderBooks.Track track : folder.tracks) {
            Mp4Chapters chapters = null;
            try {
                chapters = !isMp4(track) ? new Mp4Chapters(Collections.<Mp4Chapters.Chapter>emptyList(), 0)
                        : session != null ? remoteChapters(session, track) : localChapters(app, track.uri);
            } catch (SmbFailure e) {
                if (e.mayPass()) {
                    throw e;
                }
                Log.w(TAG, "No chapters read: " + e.kind);
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "No chapters read: " + e);
            }
            inside.add(chapters);
        }
        return inside;
    }

    private static Mp4Chapters remoteChapters(SmbSession session, FolderBooks.Track track) throws IOException {
        try (SmbSession.Remote file = session.file(track.path)) {
            return Mp4Chapters.read(new Mp4Chapters.Source() {
                @Override
                public long size() {
                    return file.size;
                }

                @Override
                public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                    return file.read(buffer, position, offset, length);
                }
            });
        }
    }

    private static Mp4Chapters localChapters(Context app, String uri) throws IOException {
        try (ParcelFileDescriptor file = uri.startsWith("content://")
                ? app.getContentResolver().openFileDescriptor(Uri.parse(uri), "r")
                : ParcelFileDescriptor.open(new File(uri), ParcelFileDescriptor.MODE_READ_ONLY)) {
            if (file == null) {
                throw new IOException("no file");
            }
            try (FileInputStream in = new FileInputStream(file.getFileDescriptor())) {
                FileChannel channel = in.getChannel();
                return Mp4Chapters.read(new Mp4Chapters.Source() {
                    @Override
                    public long size() throws IOException {
                        return channel.size();
                    }

                    @Override
                    public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                        return channel.read(ByteBuffer.wrap(buffer, offset, length), position);
                    }
                });
            }
        }
    }

    private static boolean isMp4(FolderBooks.Track track) {
        String name = track.name.toLowerCase(Locale.ROOT);
        return name.endsWith(".m4b") || name.endsWith(".m4a") || name.endsWith(".mp4");
    }

    private static boolean isMp3(FolderBooks.Track track) {
        return track.name.toLowerCase(Locale.ROOT).endsWith(".mp3");
    }

    /** The tag of a file in a network folder. */
    @Nullable
    static Id3Tag remote(SmbSession session, FolderBooks.Track track) throws IOException {
        try (SmbSession.Remote file = session.file(track.path)) {
            if (isMp3(track)) {
                return Id3Tag.read(file.stream());
            }
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(new SmbMediaSource(file));
                return tagOf(retriever);
            } finally {
                retriever.release();
            }
        }
    }

    @Nullable
    private static Id3Tag id3(Context app, String uri) throws IOException {
        try (InputStream in = uri.startsWith("content://") ? app.getContentResolver().openInputStream(Uri.parse(uri))
                : new FileInputStream(new File(uri))) {
            return in == null ? null : Id3Tag.read(in);
        }
    }

    @NonNull
    private static Id3Tag other(Context app, String uri) throws IOException {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            if (uri.startsWith("content://")) {
                retriever.setDataSource(app, Uri.parse(uri));
            } else {
                retriever.setDataSource(uri);
            }
            return tagOf(retriever);
        } finally {
            retriever.release();
        }
    }

    @NonNull
    static Id3Tag tagOf(MediaMetadataRetriever retriever) {
        Id3Tag tag = new Id3Tag();
        tag.title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
        tag.artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
        tag.albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST);
        return tag;
    }

    /**
     * Held while a book's chapters and the place it was left at change together; who reads both for one book holds it
     * too, or an old chapter would come with a new place.
     */
    public static final Object DIVIDING = new Object();

    private enum Division {
        /** The book's chapters are what its files list already. */
        SAME,
        DONE,
        /** Not now: the rows are of another scan, or a copy of a network book's file is here as one chapter. */
        LATER
    }

    /**
     * Makes the book's rows the chapters its files list, in one transaction with what is kept by them: the place the
     * book was left at, its last chapter and its bookmarks go to the same second of the same file.
     */
    private static Division divide(Context app, Book book, List<String> names, List<Mp4Chapters> inside) {
        AppDatabase db = AppDatabase.getDatabase(app);
        BooksAudioDao dao = db.booksAudioDao();
        List<String> urls = book.files();
        Division[] result = {Division.SAME};
        Runnable divide = () -> {
            List<BooksAudioEntity> before = dao.getByBookUrl(book.url);
            List<OwnChapters.Chapter> chapters = OwnChapters.of(urls, names, inside, before);
            boolean parts = false;
            for (BooksAudioEntity row : before) {
                parts |= row.timeStart >= 0;
            }
            for (OwnChapters.Chapter chapter : chapters) {
                parts |= chapter.start >= 0;
            }
            if (!parts || OwnChapters.sameParts(before, chapters)) {
                return;
            }
            if (!OwnChapters.files(before).equals(urls) || isHeld(book.url, before)) {
                result[0] = Division.LATER;
                return;
            }
            List<BooksAudioEntity> after = new ArrayList<>();
            dao.deleteByUrl(book.url);
            for (OwnChapters.Chapter chapter : chapters) {
                BooksAudioEntity row = new BooksAudioEntity();
                row.urlBook = book.url;
                row.booksName = before.get(0).booksName;
                row.nameAudio = chapter.name;
                row.urlAudio = chapter.url;
                row.time = chapter.seconds;
                row.timeStart = chapter.start;
                row.timeEnd = chapter.end;
                row.ordinal = after.size();
                dao.insert(row);
                after.add(row);
            }
            movePlaces(app, db, book.url, before, after);
            result[0] = Division.DONE;
        };
        synchronized (DIVIDING) {
            db.runInTransaction(divide);
        }
        if (result[0] == Division.DONE) {
            Log.i(TAG, "a book divided into its files' chapters");
            app.sendBroadcast(new Intent(MediaPlayerService.Broadcast_CHAPTERS_RENAMED)
                    .setPackage(app.getPackageName()).putExtra("url", book.url).putExtra("divided", true));
        }
        return result[0];
    }

    /** Whether a network book has a download of a chapter as it is now: its copy is known by that chapter. */
    @OptIn(markerClass = UnstableApi.class)
    private static boolean isHeld(String bookUrl, List<BooksAudioEntity> rows) {
        if (!SmbUri.isBook(bookUrl)) {
            return false;
        }
        for (BooksAudioEntity row : rows) {
            if (row.localUri != null) {
                return true;
            }
        }
        return !DownloadUtil.downloadIdsOfBook(DownloadUtil.getDownloadManager().getDownloadIndex(), bookUrl).isEmpty();
    }

    private static void movePlaces(Context app, AppDatabase db, String url, List<BooksAudioEntity> before,
            List<BooksAudioEntity> after) {
        List<String> names = new ArrayList<>();
        for (BooksAudioEntity row : before) {
            names.add(row.nameAudio);
        }
        for (BookmarkEntity mark : db.bookmarkDao().getByBook(url)) {
            int index = Bookmarks.resolve(names, mark);
            OwnChapters.Place place = index < 0 ? null : OwnChapters.move(before.get(index), mark.positionMs, after);
            if (place != null) {
                mark.chapterIndex = place.index;
                mark.chapterName = after.get(place.index).nameAudio;
                mark.positionMs = place.ms;
                db.bookmarkDao().insert(mark);
            }
        }
        int last = names.indexOf(db.audioDao().getName(url));
        OwnChapters.Place heard = last < 0 ? null
                : OwnChapters.move(before.get(last), db.audioDao().getTime(url) * 1000L, after);
        if (heard != null) {
            db.audioDao().setName(url, after.get(heard.index).nameAudio);
            db.audioDao().setTime(url, (int) (heard.ms / 1000));
        }
        StorageUtil storage = new StorageUtil(app);
        Checkpoint left = storage.loadCheckpoint(url);
        OwnChapters.Place place = left == null || left.chapterIndex >= before.size() ? null // of another device, divided
                : OwnChapters.move(before.get(left.chapterIndex), left.positionMs, after);
        if (place != null) {
            storage.moveCheckpoint(new Checkpoint(url, place.index, place.ms, left.at));
        }
    }

    /** The names in one transaction with what is recorded by them: the last chapter and the bookmarks. */
    private static boolean store(Context app, Book book, BookTags tags, List<Mp4Chapters> inside) {
        BooksDBModel books = new BooksDBModel(app);
        AppDatabase db = books.getDatabase();
        Map<String, String> renamed = new HashMap<>();
        db.runInTransaction(() -> {
            List<BooksAudioEntity> rows = db.booksAudioDao().getByBookUrl(book.url);
            Map<String, String> chapters = new HashMap<>();
            for (OwnChapters.Chapter chapter : OwnChapters.of(book.files(), tags.chapters, inside, rows)) {
                chapters.put(chapter.start + "|" + chapter.url, chapter.name);
            }
            for (BooksAudioEntity row : rows) {
                String name = chapters.get(row.timeStart + "|" + row.urlAudio);
                if (name != null && !name.equals(row.nameAudio)) {
                    renamed.put(row.nameAudio, name);
                    db.booksAudioDao().setName(row.id, name);
                }
            }
            if (renamed.isEmpty()) {
                return;
            }
            String last = renamed.get(db.audioDao().getName(book.url));
            if (last != null) {
                db.audioDao().setName(book.url, last);
            }
            for (BookmarkEntity mark : db.bookmarkDao().getByBook(book.url)) {
                String name = renamed.get(mark.chapterName);
                if (name != null) {
                    mark.chapterName = name;
                    db.bookmarkDao().insert(mark);
                }
            }
        });
        boolean described = books.setPeople(book.url,
                tags.author.isEmpty() ? book.folderAuthor : tags.author,
                tags.reader.isEmpty() ? book.folderReader : tags.reader);
        if (!renamed.isEmpty()) {
            app.sendBroadcast(new Intent(MediaPlayerService.Broadcast_CHAPTERS_RENAMED)
                    .setPackage(app.getPackageName()).putExtra("url", book.url));
        }
        return described || !renamed.isEmpty();
    }
}
