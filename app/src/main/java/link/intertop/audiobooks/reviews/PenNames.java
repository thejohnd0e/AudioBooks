package link.intertop.audiobooks.reviews;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * An author's other names: one site keeps a book under "Роберт Гэлбрейт", another under "Дж. К. Роулинг", a third under
 * "Robert Galbraith". Fantlab knows them; it is asked only when the title is found, but by somebody else.
 */
final class PenNames {

    private static final int MAX_AUTHORS = 30;
    private static final Map<String, List<String>> KNOWN = Collections.synchronizedMap(
            new LinkedHashMap<String, List<String>>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, List<String>> eldest) {
                    return size() > MAX_AUTHORS;
                }
            });

    interface Loader {
        @NonNull
        String load(@NonNull String url) throws IOException;
    }

    interface Lookup<T> {
        @Nullable
        T by(@NonNull String author);
    }

    @NonNull
    static volatile Loader sLoader = FantlabReviewSource::loadJson;

    private PenNames() {
    }

    /** The author's book, under this name or another one of the author's; a namesake of somebody else is no book. */
    @Nullable
    static <T> T find(@NonNull String author, @NonNull Lookup<T> lookup) {
        T found = lookup.by(author);
        if (found != null || author.trim().isEmpty() || lookup.by("") == null) {
            return found;
        }
        for (String name : of(author)) {
            found = lookup.by(name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    @NonNull
    private static List<String> of(@NonNull String author) {
        String name = BookQueryNormalizer.cleanAuthor(author);
        String key = name.toLowerCase(Locale.ROOT);
        List<String> known = KNOWN.get(key);
        if (known == null) {
            try {
                known = parse(sLoader.load(FantlabReviewSource.buildAuthorsUrl(name)), name);
            } catch (IOException | RuntimeException e) {
                return Collections.emptyList(); // asked again with the next book
            }
            KNOWN.put(key, known);
        }
        return known;
    }

    /** The other names of the first author found who bears this one. */
    @NonNull
    static List<String> parse(@NonNull String json, @NonNull String author) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        JsonArray matches = root.has("matches") && root.get("matches").isJsonArray()
                ? root.getAsJsonArray("matches") : new JsonArray();
        for (JsonElement el : matches) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject item = el.getAsJsonObject();
            Set<String> names = new LinkedHashSet<>();
            for (String field : new String[] {"rusname", "name", "pseudo_names"}) {
                String value = ReviewTextUtil.optString(item, field);
                for (String name : value == null ? new String[0] : value.split(",")) {
                    if (!name.trim().isEmpty()) {
                        names.add(name.trim());
                    }
                }
            }
            boolean found = false;
            List<String> others = new ArrayList<>();
            for (String name : names) {
                if (BookQueryNormalizer.isFullName(author, name)) {
                    found = true;
                } else {
                    others.add(name);
                }
            }
            if (found) {
                return others;
            }
        }
        return Collections.emptyList();
    }
}
