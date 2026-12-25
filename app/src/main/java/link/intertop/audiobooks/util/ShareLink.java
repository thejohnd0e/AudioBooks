package link.intertop.audiobooks.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import okhttp3.HttpUrl;
import okio.ByteString;

/**
 * The link of a book's page on the app's site, {@code https://abooks.intertop.link/b/<the book's address>?_=<what it is>}.
 * The page (site/functions/b) shows the book to somebody without the app and offers to install it; with the app the
 * link opens the book. Everything the page shows is in the link, so the site stores nothing, and {@link #unwrap} needs
 * no network. Links live for years in other people's chats: both sides must keep reading the old ones.
 */
public final class ShareLink {

    private static final String HOST = "abooks.intertop.link";
    /** The site's first address, in the links of 8.9.15; some Russian providers block all of pages.dev. */
    private static final String OLD_HOST = "abooks.pages.dev";
    private static final String PATH = "/b/";
    /** The query parameter with the description; the others belong to the book's own address. */
    private static final String ABOUT = "_";
    private static final int MAX_TEXT = 120;
    private static final int MAX_COVER = 300;
    /** In a QR code: the shorter the link, the bigger its squares and the farther it is read from. */
    private static final int MAX_QR_TEXT = 60;
    /** The app's page, as its QR code gives it: the site counts the downloads that came this way. */
    public static final String APP_QR = "https://" + HOST + "/?qr";
    public static final String APP = "https://" + HOST + "/";

    private ShareLink() {
    }

    /** The page of the book at {@code url}; {@code url} itself when it is not a web address. */
    @NonNull
    public static String of(@NonNull String url, @Nullable String name, @Nullable String author,
            @Nullable String reader, @Nullable String cover) {
        HttpUrl book = HttpUrl.parse(url.trim());
        return book == null ? url : page(book, text(name, MAX_TEXT) + "\n" + text(author, MAX_TEXT) + "\n"
                + text(reader, MAX_TEXT) + "\n" + cover(cover, book.host()) + "\n");
    }

    /** {@link #of} for a QR code: without the cover, and marked "q" for the site's count of downloads. */
    @NonNull
    public static String ofQr(@NonNull String url, @Nullable String name, @Nullable String author,
            @Nullable String reader) {
        HttpUrl book = HttpUrl.parse(url.trim());
        return book == null ? url : page(book, text(name, MAX_QR_TEXT) + "\n" + text(author, MAX_QR_TEXT) + "\n"
                + text(reader, MAX_QR_TEXT) + "\n\nq\n");
    }

    /** {@code about} ends with a line break: never a '-' or '_' at the link's end, where messengers cut. */
    private static String page(HttpUrl book, String about) {
        String query = book.encodedQuery();
        return "https://" + HOST + PATH + book.host() + book.encodedPath() + "?"
                + (query == null || query.isEmpty() ? "" : query + "&") + ABOUT + "="
                + encode(about);
    }

    /** The book's own address when {@code link} is its page on the app's site; any other link as it is. */
    @Nullable
    public static String unwrap(@Nullable String link) {
        HttpUrl page = link == null ? null : HttpUrl.parse(link.trim());
        if (page == null || !(page.host().equals(HOST) || page.host().equals(OLD_HOST))
                || !page.encodedPath().startsWith(PATH)) {
            return link;
        }
        String query = page.newBuilder().removeAllQueryParameters(ABOUT).build().encodedQuery();
        return "https://" + page.encodedPath().substring(PATH.length())
                + (query == null || query.isEmpty() ? "" : "?" + query);
    }

    private static String text(@Nullable String value, int max) {
        String s = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        if (s.length() <= max) {
            return s;
        }
        int end = Character.isHighSurrogate(s.charAt(max - 2)) ? max - 2 : max - 1;
        return s.substring(0, end).trim() + "…";
    }

    /** The cover's address without its scheme, and without the host when it is the book's; empty when not on the web. */
    private static String cover(@Nullable String cover, String bookHost) {
        HttpUrl url = cover == null ? null : HttpUrl.parse(cover.trim());
        if (url == null) {
            return "";
        }
        String path = url.encodedPath() + (url.encodedQuery() == null ? "" : "?" + url.encodedQuery());
        String s = url.host().equals(bookHost) ? path : url.host() + path;
        return s.length() > MAX_COVER ? "" : s;
    }

    /** Base64 for links; the first character names the charset: Russian takes half the length in windows-1251. */
    private static String encode(String s) {
        Charset cyrillic = Charset.forName("windows-1251");
        boolean fits = cyrillic.newEncoder().canEncode(s);
        return (fits ? "1" : "8") + ByteString.encodeString(s, fits ? cyrillic : StandardCharsets.UTF_8)
                .base64Url().replace("=", "");
    }
}
