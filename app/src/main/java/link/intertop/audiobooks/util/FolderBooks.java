package link.intertop.audiobooks.util;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The folders with audio below the download folder: one folder is one book, as the app's own downloads are laid out.
 * Listed as plain files, or through the tree the user granted: from Android 11 on, plain files show the app only what
 * it wrote itself.
 */
final class FolderBooks {

    /** A folder with audio files directly in it. */
    static final class Folder {
        /** Absolute path, also when listed through a tree. */
        final String path;
        final List<Track> tracks = new ArrayList<>();
        /** The picture in the folder ("cover" or "folder" before any other), as path or URI; or empty. */
        String cover = "";
        private boolean namedCover;

        Folder(String path) {
            this.path = path;
        }

        void add(String name, String filePath, String uri, long modified) {
            if (name == null || name.startsWith(".")) { // "._01.mp3" of a Mac is no audio
                return;
            }
            if (isAudio(name)) {
                tracks.add(new Track(name, filePath, uri, modified));
            } else if (isPicture(name) && !namedCover) {
                String base = name.substring(0, name.lastIndexOf('.')).toLowerCase(Locale.ROOT);
                namedCover = base.equals("cover") || base.equals("folder");
                if (namedCover || cover.isEmpty()) {
                    cover = uri;
                }
            }
        }
    }

    static final class Track {
        final String name;
        final String path;
        /** What the player opens: the path, or the document's URI. */
        final String uri;
        final long modified;

        Track(String name, String path, String uri, long modified) {
            this.name = name;
            this.path = path;
            this.uri = uri;
            this.modified = modified;
        }

        /** The file's name without its extension. */
        String baseName() {
            return name.substring(0, name.lastIndexOf('.'));
        }
    }

    private FolderBooks() {
    }

    @WorkerThread
    @NonNull
    static List<Folder> ofFiles(@NonNull File root) {
        List<Folder> found = new ArrayList<>();
        listFiles(root, found);
        return sorted(found);
    }

    private static void listFiles(File dir, List<Folder> found) {
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        Folder folder = new Folder(dir.getAbsolutePath());
        for (File file : files) {
            if (!file.isDirectory()) {
                folder.add(file.getName(), file.getAbsolutePath(), file.getAbsolutePath(),
                        file.lastModified());
            } else if (!file.getName().startsWith(".")) {
                listFiles(file, found);
            }
        }
        if (!folder.tracks.isEmpty()) {
            found.add(folder);
        }
    }

    /** One query a folder: DocumentFile asks the provider for every name and type of every file separately. */
    @WorkerThread
    @NonNull
    static List<Folder> ofTree(@NonNull Context context, @NonNull Uri tree) {
        List<Folder> found = new ArrayList<>();
        listTree(context, tree, DocumentsContract.getTreeDocumentId(tree), found);
        return sorted(found);
    }

    private static void listTree(Context context, Uri tree, String dirId, List<Folder> found) {
        Folder folder = new Folder(DownloadStorageHelper.pathOfDocumentId(dirId));
        List<String> below = new ArrayList<>();
        try (Cursor c = context.getContentResolver().query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId),
                new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String id = c.getString(0);
                String name = c.getString(1);
                if (!DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))) {
                    folder.add(name, DownloadStorageHelper.pathOfDocumentId(id),
                            DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), c.getLong(3));
                } else if (name != null && !name.startsWith(".")) {
                    below.add(id);
                }
            }
        }
        if (!folder.tracks.isEmpty()) {
            found.add(folder);
        }
        for (String id : below) {
            listTree(context, tree, id, found);
        }
    }

    private static List<Folder> sorted(List<Folder> folders) {
        Collections.sort(folders, (a, b) -> StorageNames.naturalCompare(a.path, b.path));
        for (Folder folder : folders) {
            Collections.sort(folder.tracks, (a, b) -> StorageNames.naturalCompare(a.name, b.name));
        }
        return folders;
    }

    /**
     * {source, title, reader} of the book in the folder {@code path}: the title is the folder's name and the source its
     * parent's. A folder named as a reader's ("Voice", "Озвучка 2") holds one reading of the book its parent names.
     */
    @NonNull
    static String[] names(@NonNull String path) {
        String[] parts = path.split("/");
        String name = part(parts, 1);
        String parent = part(parts, 2);
        String source = "Локально";
        if (parent == null) {
            return new String[]{source, name == null ? "Voice" : name, DEFAULT_READER};
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.equals("defaultvoice") || lower.equals("voice") || lower.startsWith("озвуч")) {
            String above = part(parts, 3);
            return new String[]{above == null ? source : above, parent, name};
        }
        return new String[]{parent, name, DEFAULT_READER};
    }

    /** Stands in the book's address for a reader no folder names; never shown. */
    static final String DEFAULT_READER = "Основной";

    /** The {@code fromEnd}-th name of a path, or null for none and for a storage's own folders. */
    @Nullable
    private static String part(String[] parts, int fromEnd) {
        int i = parts.length - fromEnd;
        String name = i < 0 ? "" : parts[i];
        boolean storage = fromEnd > 1 && (name.equalsIgnoreCase("Download") || name.equals("0")
                || name.equalsIgnoreCase("sdcard"));
        return name.isEmpty() || storage ? null : name;
    }

    static boolean isAudio(@NonNull String name) {
        return hasExtension(name, "mp3", "m4a", "m4b", "aac", "ts", "flac", "ogg", "opus", "wav", "wma", "mp4",
                "mka");
    }

    private static boolean isPicture(String name) {
        return hasExtension(name, "jpg", "jpeg", "png", "webp");
    }

    private static boolean hasExtension(String name, String... extensions) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String extension : extensions) {
            if (lower.endsWith("." + extension)) {
                return true;
            }
        }
        return false;
    }
}
