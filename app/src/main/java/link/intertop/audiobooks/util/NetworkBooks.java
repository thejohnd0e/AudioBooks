package link.intertop.audiobooks.util;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.pojo.AudioPOJO;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.policy.EmbeddedCover;
import link.intertop.audiobooks.room.BooksAudioEntity;
import link.intertop.audiobooks.smb.SmbFailure;
import link.intertop.audiobooks.smb.SmbMediaSource;
import link.intertop.audiobooks.smb.SmbSession;
import link.intertop.audiobooks.smb.SmbShare;
import link.intertop.audiobooks.smb.SmbShares;
import link.intertop.audiobooks.smb.SmbUri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Books of a network folder: what one folder of it holds, and a book made of it when it is opened. Such a book is an
 * imported one whose chapters are {@link SmbUri} files. It is downloaded and deleted from the device as a
 * site's book; from the server only {@link #delete} takes anything, and only when the user asks for it.
 */
public final class NetworkBooks {
    private static final String TAG = "NetworkBooks";
    /** A whole library taken for one book by mistake stops here. */
    private static final int MAX_FILES = 3000;
    private static final int MAX_DEPTH = 8;
    private static final int MAX_COVER = 12 << 20;
    /** "Географ глобус пропил {Сергей Вензелев}" */
    private static final Pattern WITH_READER = Pattern.compile("^(.*\\S)\\s*[{\\[]\\s*([^{}\\[\\]]+?)\\s*[}\\]]$");

    private NetworkBooks() {
    }

    /** One folder as it is browsed. */
    public static final class Listing {
        /** Names in natural order. */
        @NonNull
        public final List<String> folders;
        /** The files that are each a book of their own: several M4B in one folder. */
        @NonNull
        public final List<String> books;
        /** How many audio files are in the folder itself. */
        public final int tracks;

        Listing(List<String> folders, List<String> books, int tracks) {
            this.folders = folders;
            this.books = books;
            this.tracks = tracks;
        }
    }

    @WorkerThread
    @NonNull
    public static Listing list(@NonNull SmbShare share, @NonNull String path) throws SmbFailure {
        try (SmbSession session = SmbSession.open(share)) {
            return listing(session.list(path));
        }
    }

    @NonNull
    static Listing listing(@NonNull List<SmbSession.Entry> entries) {
        List<String> folders = new ArrayList<>();
        List<String> books = new ArrayList<>();
        int tracks = 0;
        for (SmbSession.Entry entry : entries) {
            if (entry.folder) {
                folders.add(entry.name);
            } else if (FolderBooks.isAudio(entry.name)) {
                tracks++;
                if (entry.name.toLowerCase(Locale.ROOT).endsWith(".m4b")) {
                    books.add(entry.name);
                }
            }
        }
        if (books.size() < 2) {
            books.clear(); // the folder is the book
        }
        Collections.sort(folders, StorageNames.NATURAL_ORDER);
        Collections.sort(books, StorageNames.NATURAL_ORDER);
        return new Listing(folders, books, tracks);
    }

    @WorkerThread
    @NonNull
    public static SmbSession.Contents contents(@NonNull SmbShare share, @NonNull String path) throws SmbFailure {
        try (SmbSession session = SmbSession.open(share)) {
            return session.contents(path);
        }
    }

    /** Deletes the file or folder {@code path} from the server for good; what was downloaded of it stays. */
    @WorkerThread
    public static void delete(@NonNull SmbShare share, @NonNull String path) throws SmbFailure {
        try (SmbSession session = SmbSession.open(share)) {
            session.delete(path);
        }
    }

    /**
     * Whether {@code path} may be deleted: it is below the folder set up, and no folder set up in the same share is it
     * or is inside it. {@code all}: the folders set up on this device.
     */
    public static boolean deletable(@NonNull SmbShare share, @NonNull String path, @NonNull List<SmbShare> all) {
        if (path.isEmpty() || path.equals(share.folder) || !within(path, share.folder)) {
            return false;
        }
        for (SmbShare other : all) {
            if (other.id.equals(share.id) && within(other.folder, path)) {
                return false;
            }
        }
        return true;
    }

    /** Whether {@code path} is {@code folder} or somewhere in it; names are compared as Windows does. */
    public static boolean within(@NonNull String path, @NonNull String folder) {
        return folder.isEmpty() || (path + "/").toLowerCase(Locale.ROOT).startsWith(
                (folder + "/").toLowerCase(Locale.ROOT));
    }

    /** Whether the book {@code bookUrl} loses files when {@code path} of the share {@code id} is deleted. */
    public static boolean touches(@Nullable String bookUrl, @NonNull String id, @NonNull String path) {
        if (!SmbUri.isBook(bookUrl) || !SmbUri.idOf(bookUrl).equals(id)) {
            return false;
        }
        String book = SmbUri.pathOf(bookUrl);
        if (within(book, path)) {
            return true;
        }
        switch (SmbUri.scopeOf(bookUrl)) {
            case ALL:
                return within(path, book);
            case ONE: // its own files only
                return FolderBooks.isAudio(path) && book.equals(path.substring(0, Math.max(0, path.lastIndexOf('/'))));
            default:
                return false;
        }
    }

    /** The book of {@code path}, its chapters and cover stored, ready for the book screen. */
    @WorkerThread
    @NonNull
    public static BookPOJO open(@NonNull Context context, @NonNull SmbShare share, @NonNull String path,
            @NonNull SmbUri.Scope scope) throws SmbFailure {
        Context app = context.getApplicationContext();
        String url = SmbUri.book(share.id, path, scope);
        try (SmbSession session = SmbSession.open(share)) {
            FolderBooks.Folder folder = folderOf(session, share.id, path, scope);
            if (folder.tracks.isEmpty()) {
                throw new SmbFailure(SmbFailure.Kind.MISSING, null);
            }
            String[] names = names(path, share.folder, scope);
            File cover = coverFile(app, url);
            Id3Tag tag = takeCoverAndTag(session, folder, cover);
            BookTags tags = new BookTags(Collections.singletonList(""), Collections.singletonList(tag));
            BookPOJO book = new BookPOJO();
            book.setUrl(url);
            book.setName(names[0]);
            book.setAutor(tags.author.isEmpty() ? names[1] : tags.author);
            book.setArtist(names[2].isEmpty() ? tags.reader : names[2]);
            book.setPhoto(cover.exists() ? cover.getAbsolutePath() : "");
            DownloadStorageHelper.writeChapters(app, new AudioListDBModel(app), url, names[0], folder);
            OwnBookTags.update(app, new OwnBookTags.Book(url, folder, names[2], names[1]));
            return book;
        }
    }

    /**
     * Lists the folder of a book this device has no chapters of: it came with the synced history or favourites of
     * another device that has the same network folder.
     */
    @WorkerThread
    public static void restore(@NonNull Context context, @NonNull String bookUrl) throws SmbFailure {
        SmbShare share = SmbShares.ofBooks(context, SmbUri.idOf(bookUrl));
        if (share == null) {
            throw new SmbFailure(SmbFailure.Kind.NOT_SET_UP, null);
        }
        open(context, share, SmbUri.pathOf(bookUrl), SmbUri.scopeOf(bookUrl));
    }

    /** The chapters of a book of a network folder, listed from it when this device does not have them. */
    @WorkerThread
    @NonNull
    public static List<AudioPOJO> chapters(@NonNull Context context, @NonNull String bookUrl) throws SmbFailure {
        AudioListDBModel model = new AudioListDBModel(context);
        if (model.getRows(bookUrl).isEmpty()) {
            restore(context, bookUrl);
        }
        List<AudioPOJO> chapters = new ArrayList<>();
        for (BooksAudioEntity row : model.getRows(bookUrl)) {
            AudioPOJO chapter = new AudioPOJO();
            chapter.setName(row.nameAudio);
            chapter.setBookName(row.booksName);
            chapter.setUrl(row.urlAudio);
            chapter.setTime(row.time);
            chapter.setTimeStart(row.timeStart);
            chapter.setTimeFinish(row.timeEnd);
            chapters.add(chapter);
        }
        return chapters;
    }

    /** A connection to the network folder of {@code bookUrl}; null for a book that is not of one. */
    @Nullable
    static SmbSession sessionOf(@NonNull Context context, @NonNull String bookUrl) throws SmbFailure {
        if (!SmbUri.isBook(bookUrl)) {
            return null;
        }
        SmbShare share = SmbShares.ofBooks(context, SmbUri.idOf(bookUrl));
        if (share == null) {
            throw new SmbFailure(SmbFailure.Kind.NOT_SET_UP, null);
        }
        return SmbSession.open(share);
    }

    private static FolderBooks.Folder folderOf(SmbSession session, String id, String path, SmbUri.Scope scope)
            throws SmbFailure {
        FolderBooks.Folder book = new FolderBooks.Folder(path);
        if (scope == SmbUri.Scope.FILE) {
            String name = path.substring(path.lastIndexOf('/') + 1);
            try (SmbSession.Remote file = session.file(path)) {
                book.add(name, path, SmbUri.file(id, path), file.modified);
            }
            return book;
        }
        collect(session, id, path, "", scope == SmbUri.Scope.ALL ? MAX_DEPTH : 0, book);
        return book;
    }

    /** The folder's own files first, then each folder's below it: their chapters are named after it too. */
    private static void collect(SmbSession session, String id, String path, String prefix, int depth,
            FolderBooks.Folder book) throws SmbFailure {
        List<SmbSession.Entry> entries = session.list(path);
        Collections.sort(entries, (a, b) -> StorageNames.naturalCompare(a.name, b.name));
        for (SmbSession.Entry entry : entries) {
            if (!entry.folder) {
                String file = join(path, entry.name);
                // a picture's address is its path: it is copied, not shown from there
                book.add(FolderBooks.isAudio(entry.name) ? prefix + entry.name : entry.name, file,
                        FolderBooks.isAudio(entry.name) ? SmbUri.file(id, file) : file, entry.modified);
            }
        }
        if (book.tracks.size() > MAX_FILES) {
            throw new SmbFailure(SmbFailure.Kind.TOO_LARGE, null);
        }
        for (SmbSession.Entry entry : entries) {
            if (entry.folder && depth > 0) {
                collect(session, id, join(path, entry.name), prefix + entry.name + " · ", depth - 1, book);
            }
        }
    }

    @NonNull
    public static String join(@NonNull String path, @NonNull String name) {
        return path.isEmpty() ? name : path + "/" + name;
    }

    /**
     * {title, author, reader} as the folders name them: "Author/Title {Reader}". The author is the folder above,
     * unless browsing starts there or it is a shelf ("_Сборники"); the tags know better and go first.
     */
    @NonNull
    static String[] names(@NonNull String path, @NonNull String start, @NonNull SmbUri.Scope scope) {
        int slash = path.lastIndexOf('/');
        String name = path.substring(slash + 1);
        String above = slash < 0 ? "" : path.substring(0, slash);
        if (scope == SmbUri.Scope.FILE && name.lastIndexOf('.') > 0) {
            name = name.substring(0, name.lastIndexOf('.'));
        }
        String reader = "";
        Matcher matcher = WITH_READER.matcher(name);
        if (matcher.matches()) {
            name = matcher.group(1);
            reader = matcher.group(2);
        }
        String author = above.equals(start) ? "" : above.substring(above.lastIndexOf('/') + 1);
        if (author.startsWith("_") || scope == SmbUri.Scope.FILE) {
            author = "";
        }
        return new String[]{name.replace('_', ' ').trim(), author, reader};
    }

    private static File coverFile(Context app, String url) {
        return new File(new File(app.getFilesDir(), "network_covers"),
                String.format(Locale.ROOT, "%08x%08x", url.hashCode(), new StringBuilder(url).reverse().toString()
                        .hashCode()));
    }

    /**
     * The first file's tag, and the cover: the folder's picture, else the one in that file. A book without a cover
     * plays all the same; a server that went away does not.
     */
    @Nullable
    private static Id3Tag takeCoverAndTag(SmbSession session, FolderBooks.Folder folder, File cover)
            throws SmbFailure {
        FolderBooks.Track first = folder.tracks.get(0);
        try {
            if (!cover.exists() && !folder.cover.isEmpty()) {
                try (SmbSession.Remote file = session.file(folder.cover)) {
                    if (file.size <= MAX_COVER) {
                        save(file.stream(), cover);
                    }
                }
            }
            if (first.name.toLowerCase(Locale.ROOT).endsWith(".mp3")) {
                if (!cover.exists()) {
                    try (SmbSession.Remote file = session.file(first.path)) {
                        save(EmbeddedCover.pictureIn(file.stream()), cover);
                    }
                }
                return OwnBookTags.remote(session, first);
            }
            try (SmbSession.Remote file = session.file(first.path)) {
                MediaMetadataRetriever retriever = new MediaMetadataRetriever();
                try {
                    retriever.setDataSource(new SmbMediaSource(file));
                    if (!cover.exists()) {
                        save(retriever.getEmbeddedPicture(), cover);
                    }
                    return OwnBookTags.tagOf(retriever);
                } finally {
                    retriever.release();
                }
            }
        } catch (SmbFailure e) {
            if (e.mayPass()) {
                throw e;
            }
            Log.w(TAG, "no tag or cover: " + e.kind);
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "no tag or cover: " + e);
        }
        return null;
    }

    private static void save(@Nullable byte[] picture, File file) throws IOException {
        if (picture != null) {
            save(new java.io.ByteArrayInputStream(picture), file);
        }
    }

    /** Whole or not at all. */
    private static void save(InputStream picture, File file) throws IOException {
        File dir = file.getParentFile();
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("no folder for covers");
        }
        File part = new File(dir, file.getName() + ".part");
        try (OutputStream out = new FileOutputStream(part)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = picture.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw e;
        }
        if (!part.renameTo(file)) {
            throw new IOException("the cover cannot be kept");
        }
    }
}
