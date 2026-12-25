package link.intertop.audiobooks.util;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.BookmarkEntity;
import link.intertop.audiobooks.room.BooksAudioEntity;
import link.intertop.audiobooks.service.MediaPlayerService;
import link.intertop.audiobooks.smb.SmbFailure;
import link.intertop.audiobooks.smb.SmbMediaSource;
import link.intertop.audiobooks.smb.SmbSession;
import link.intertop.audiobooks.smb.SmbUri;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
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
 * Gives the user's own books ({@link FolderBooks}) the chapter names, author and reader of their files' tags. A thread
 * of its own: thousands of files take a while, and the storage worker has exports and deletions to do. A book is read
 * once, and again only when its files change.
 */
final class OwnBookTags {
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
    }

    private static SharedPreferences read(Context app) {
        return app.getSharedPreferences("own_book_tags", Context.MODE_PRIVATE);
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
            for (Book book : books) {
                gone.remove(book.url);
                String signature = book.signature();
                if (signature.equals(read.getString(book.url, null))) {
                    continue;
                }
                try (SmbSession session = NetworkBooks.sessionOf(app, book.url)) {
                    files += book.folder.tracks.size();
                    if (store(app, book, tagsOf(app, session, book.folder))) {
                        changed++;
                    }
                    read.edit().putString(book.url, signature).apply();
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

    /** The names in one transaction with what is recorded by them: the last chapter and the bookmarks. */
    private static boolean store(Context app, Book book, BookTags tags) {
        BooksDBModel books = new BooksDBModel(app);
        AppDatabase db = books.getDatabase();
        Map<String, String> chapters = new HashMap<>();
        for (int i = 0; i < tags.chapters.size(); i++) {
            chapters.put(book.folder.tracks.get(i).uri, tags.chapters.get(i));
        }
        Map<String, String> renamed = new HashMap<>();
        db.runInTransaction(() -> {
            for (BooksAudioEntity row : db.booksAudioDao().getByBookUrl(book.url)) {
                String name = chapters.get(row.urlAudio);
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
