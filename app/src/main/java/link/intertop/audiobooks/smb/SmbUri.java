package link.intertop.audiobooks.smb;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The addresses of what a network folder holds, with the folder's id in place of the server's name. A file is
 * {@code smb://id/path}; a book is an imported one ({@code DeletionPlanner.isImportedBook}) whose address tells the
 * folder it is made of, so it can be listed anew: {@code https://network.smb/imported/id/one|all/path}
 * ({@link Scope}).
 */
public final class SmbUri {
    private static final String FILE = "smb://";
    private static final String BOOK = "https://network.smb/imported/";
    private static final String HEX = "0123456789ABCDEF";

    /** What of a path is the book. */
    public enum Scope {
        /** The audio files of the folder itself. */
        ONE,
        /** Those of the folders below it too. */
        ALL,
        /** The path is a file that is a whole book. */
        FILE
    }

    private SmbUri() {
    }

    public static boolean isFile(@Nullable String url) {
        return url != null && url.startsWith(FILE);
    }

    public static boolean isBook(@Nullable String url) {
        return url != null && url.startsWith(BOOK);
    }

    @NonNull
    public static String file(@NonNull String id, @NonNull String path) {
        return FILE + id + "/" + encode(path);
    }

    @NonNull
    public static String book(@NonNull String id, @NonNull String path, @NonNull Scope scope) {
        return BOOK + id + "/" + scope.name().toLowerCase(Locale.ROOT) + "/" + encode(path);
    }

    @NonNull
    public static Scope scopeOf(@NonNull String bookUrl) {
        int from = bookUrl.indexOf('/', BOOK.length());
        for (Scope scope : Scope.values()) {
            if (from > 0 && bookUrl.startsWith("/" + scope.name().toLowerCase(Locale.ROOT) + "/", from)) {
                return scope;
            }
        }
        return Scope.ONE;
    }

    /** The network folder's id in the address of a file or of a book. */
    @NonNull
    public static String idOf(@NonNull String url) {
        int from = isBook(url) ? BOOK.length() : FILE.length();
        int to = url.indexOf('/', from);
        return to < 0 ? url.substring(from) : url.substring(from, to);
    }

    /** The path from the share's root in the address of a file or of a book. */
    @NonNull
    public static String pathOf(@NonNull String url) {
        boolean book = isBook(url);
        int slash = url.indexOf('/', book ? BOOK.length() : FILE.length());
        if (book && slash >= 0) {
            slash = url.indexOf('/', slash + 1); // past the scope
        }
        return slash < 0 ? "" : decode(url.substring(slash + 1));
    }

    /** Everything but letters, digits and "-_.~/" of ASCII as its UTF-8 bytes. */
    private static String encode(String path) {
        StringBuilder out = new StringBuilder();
        for (byte b : path.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xff;
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "-_.~/".indexOf(c) >= 0) {
                out.append((char) c);
            } else {
                out.append('%').append(HEX.charAt(c >> 4)).append(HEX.charAt(c & 0xf));
            }
        }
        return out.toString();
    }

    private static String decode(String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '%' && i + 2 < text.length()) {
                out.write(Integer.parseInt(text.substring(i + 1, i + 3), 16));
                i += 2;
            } else {
                out.write(c);
            }
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
