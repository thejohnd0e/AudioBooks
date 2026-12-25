package link.intertop.audiobooks.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/** The picture searches of the internet for a cover, and what picture their pages mean. */
public final class WebCovers {

    /** A search engine: its page of pictures is shown as it is, the user looks for the cover there. */
    public enum Engine {
        YANDEX("https://yandex.ru/images/search?text="),
        GOOGLE("https://www.google.com/search?udm=2&q=");

        private final String base;

        Engine(String base) {
            this.base = base;
        }

        @NonNull
        public String url(@NonNull String query) {
            try {
                return base + URLEncoder.encode(query, "UTF-8");
            } catch (UnsupportedEncodingException e) {
                throw new AssertionError(e);
            }
        }
    }

    private WebCovers() {
    }

    /** What to look for: «author title обложка книги». */
    @NonNull
    public static String query(@Nullable String author, @Nullable String title) {
        return ((author == null ? "" : author.trim() + ' ') + (title == null ? "" : title.trim() + ' ')
                + "обложка книги").trim();
    }

    /**
     * The addresses to try for a picture, the best first: the original, which the engines keep in the address of an
     * opened result ({@code img_url} of Yandex, {@code imgurl} of Google), then the copy the page shows. Empty when
     * the picture has no web address (built into the page).
     */
    @NonNull
    public static List<String> candidates(@Nullable String link, @Nullable String shown) {
        List<String> out = new ArrayList<>();
        add(out, parameter(link, "img_url"));
        add(out, parameter(link, "imgurl"));
        add(out, shown);
        return out;
    }

    private static void add(List<String> out, @Nullable String url) {
        if (url == null) {
            return;
        }
        String full = url.startsWith("//") ? "https:" + url : url;
        if ((full.startsWith("https://") || full.startsWith("http://")) && !out.contains(full)) {
            out.add(full);
        }
    }

    @Nullable
    private static String parameter(@Nullable String url, String name) {
        if (url == null) {
            return null;
        }
        for (String pair : url.split("[?&#]")) {
            if (pair.startsWith(name + "=")) {
                try {
                    return URLDecoder.decode(pair.substring(name.length() + 1), "UTF-8");
                } catch (UnsupportedEncodingException | IllegalArgumentException e) {
                    return null;
                }
            }
        }
        return null;
    }
}
