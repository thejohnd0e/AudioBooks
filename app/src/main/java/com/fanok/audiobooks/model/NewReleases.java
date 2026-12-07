package com.fanok.audiobooks.model;

import androidx.annotation.NonNull;
import com.fanok.audiobooks.pojo.BookPOJO;
import com.fanok.audiobooks.room.PersonBookEntity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * What is new on the listing of a favourite author or reader, apart from the sites and the database: the books the
 * person's listing shows that were not seen before. The comparison is by the set of book URLs, never by place in the
 * list: a site may order its listing as it likes. Pure.
 */
public final class NewReleases {

    /** A book found longer ago than this is no longer news. */
    public static final long FRESH_MS = TimeUnit.DAYS.toMillis(30);

    /** Books taken from one listing: the first page of a site at most, so a check is one request. */
    public static final int PER_LISTING = 30;

    private NewReleases() {
    }

    /**
     * The books of {@code current} (a listing's first page) whose URL is not in {@code known}, in the listing's order
     * and without repeats. A book without a URL or a name cannot be shown and is left out.
     */
    @NonNull
    public static List<BookPOJO> unseen(@NonNull Set<String> known, @NonNull List<BookPOJO> current) {
        List<BookPOJO> out = new ArrayList<>();
        Set<String> taken = new HashSet<>();
        for (BookPOJO book : current.subList(0, Math.min(current.size(), PER_LISTING))) {
            String url = book.getUrl();
            if (url == null || url.isEmpty() || book.getName() == null || book.getName().trim().isEmpty()
                    || known.contains(url) || !taken.add(url)) {
                continue;
            }
            out.add(book);
        }
        return out;
    }

    /**
     * The key of a person on a site in the set of those already looked at once: the first look makes every book on
     * the listing known (nothing is news yet), only books found after it are.
     */
    @NonNull
    public static String marker(int kind, @NonNull String personKey, @NonNull String site) {
        return kind + "|" + personKey + "|" + site;
    }

    /**
     * The news of {@code fresh} (rows found within {@link #FRESH_MS}, newest first): one row per title, the newest,
     * so a book on two sites is one; none for a title of which a copy was opened ({@code openedUrls}, in the history).
     * «Продолжить» and the marks in Избранное → Авторы / Чтецы both count by it.
     */
    @NonNull
    public static List<PersonBookEntity> unopened(@NonNull List<PersonBookEntity> fresh,
            @NonNull Set<String> openedUrls) {
        Map<String, PersonBookEntity> first = new LinkedHashMap<>();
        Set<String> opened = new HashSet<>();
        for (PersonBookEntity row : fresh) {
            String title = titleKey(row.name);
            if (!first.containsKey(title)) {
                first.put(title, row);
            }
            if (openedUrls.contains(row.urlBook)) {
                opened.add(title);
            }
        }
        List<PersonBookEntity> out = new ArrayList<>();
        for (Map.Entry<String, PersonBookEntity> entry : first.entrySet()) {
            if (!opened.contains(entry.getKey())) {
                out.add(entry.getValue());
            }
        }
        return out;
    }

    /** The rows of each person, by {@code personKey}, in their order. */
    @NonNull
    public static Map<String, List<PersonBookEntity>> byPerson(@NonNull List<PersonBookEntity> rows) {
        Map<String, List<PersonBookEntity>> out = new LinkedHashMap<>();
        for (PersonBookEntity row : rows) {
            List<PersonBookEntity> of = out.get(row.personKey);
            if (of == null) {
                out.put(row.personKey, of = new ArrayList<>());
            }
            of.add(row);
        }
        return out;
    }

    /** A title as two sites may spell it: case, «ё» and spaces aside. */
    @NonNull
    static String titleKey(@NonNull String name) {
        return name.trim().toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("\\s+", " ");
    }
}
