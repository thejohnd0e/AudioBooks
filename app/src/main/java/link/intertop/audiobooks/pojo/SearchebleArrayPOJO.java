package link.intertop.audiobooks.pojo;

import androidx.annotation.NonNull;
import link.intertop.audiobooks.Consts;

public class SearchebleArrayPOJO {

    private final String name;

    private final String url;

    public SearchebleArrayPOJO(@NonNull String name, @NonNull String url) {
        if (name.isEmpty()) {
            throw new NullPointerException();
        }
        if (!Consts.REGEXP_URL.matcher(url).matches()) {
            throw new IllegalArgumentException(
                    "Value must be url");
        }
        this.name = name;
        this.url = url;
    }

    private SearchebleArrayPOJO(@NonNull String name) {
        this.name = name;
        this.url = null;
    }

    /** A person by name alone, without a page on any one site: their books are looked for on every site. */
    public static SearchebleArrayPOJO person(@NonNull String name) {
        if (name.trim().isEmpty()) {
            throw new IllegalArgumentException("no name");
        }
        return new SearchebleArrayPOJO(name.trim());
    }

    public String getName() {
        return name;
    }

    /** Null for a {@link #person}. */
    public String getUrl() {
        return url;
    }
}
