package com.fanok.audiobooks.util;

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

    private ShareLink() {
    }

    /** The page of the book at {@code url}; {@code url} itself when it is not a web address. */
    @NonNull
    public static String of(@NonNull String url, @Nullable String name, @Nullable String author,
            @Nullable String reader, @Nullable String cover) {
        HttpUrl book = HttpUrl.parse(url.trim());
        if (book == null) {
            return url;
        }
        String query = book.encodedQuery();
        return "https://" + HOST + PATH + book.host() + book.encodedPath() + "?"
                + (query == null || query.isEmpty() ? "" : query + "&") + ABOUT + "="
                + encode(text(name) + "\n" + text(author) + "\n" + text(reader) + "\n" + cover(cover, book.host()) + "\n"); // the line break: never a '-' or '_' at the end, where messengers cut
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

    private static String text(@Nullable String value) {
        String s = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        if (s.length() <= MAX_TEXT) {
            return s;
        }
        int end = Character.isHighSurrogate(s.charAt(MAX_TEXT - 2)) ? MAX_TEXT - 2 : MAX_TEXT - 1;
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
