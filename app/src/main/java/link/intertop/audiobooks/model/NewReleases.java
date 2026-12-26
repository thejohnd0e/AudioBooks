package link.intertop.audiobooks.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.room.BookTitle;
import link.intertop.audiobooks.room.PersonBookEntity;
import java.util.ArrayList;
import java.util.HashMap;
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
     * The news of {@code fresh} (rows found within {@link #FRESH_MS}, newest first): one row per book, the newest, so a
     * book on two sites is one; none for a book of which a copy was opened ({@code opened}: the whole history, a copy
     * opened on a site the person's listing never showed included). One book is the same title by the same authors
     * ({@link #sameBook}): two different books of one title stay two. «Продолжить» and the marks in Избранное →
     * Авторы / Чтецы both count by it. Of a book's copies only those {@code shown} accepts may stand for it: it stays
     * while there is one, whatever the newest is.
     */
    @NonNull
    public static List<PersonBookEntity> unopened(@NonNull List<PersonBookEntity> fresh, @NonNull Opened opened,
            @NonNull Shown shown) {
        Map<String, List<PersonBookEntity>> heads = new HashMap<>();
        Map<PersonBookEntity, Boolean> openedHeads = new LinkedHashMap<>();
        Map<PersonBookEntity, List<PersonBookEntity>> copies = new HashMap<>();
        for (PersonBookEntity row : fresh) {
            String title = titleKey(row.name);
            List<PersonBookEntity> ofTitle = heads.get(title);
            if (ofTitle == null) {
                heads.put(title, ofTitle = new ArrayList<>());
            }
            PersonBookEntity head = null;
            for (PersonBookEntity other : ofTitle) {
                if (sameAuthors(other.author, row.author)) {
                    head = other;
                    break;
                }
            }
            if (head == null) {
                ofTitle.add(head = row);
                openedHeads.put(head, false);
                copies.put(head, new ArrayList<>());
            }
            copies.get(head).add(row);
            if (opened.has(row.urlBook, row.name, row.author)) {
                openedHeads.put(head, true);
            }
        }
        List<PersonBookEntity> out = new ArrayList<>();
        for (Map.Entry<PersonBookEntity, Boolean> entry : openedHeads.entrySet()) {
            if (entry.getValue()) {
                continue;
            }
            for (PersonBookEntity row : copies.get(entry.getKey())) {
                if (shown.test(row)) {
                    out.add(row);
                    break;
                }
            }
        }
        return out;
    }

    /** Whether a new book may be shown. */
    public interface Shown {
        boolean test(@NonNull PersonBookEntity row);
    }

    /** The books opened (the history), to tell which news was seen. */
    public static final class Opened {
        private final Set<String> urls = new HashSet<>();
        private final Map<String, List<String>> authorsByTitle = new HashMap<>();

        public Opened(@NonNull List<BookTitle> history) {
            for (BookTitle book : history) {
                if (book.urlBook != null) {
                    urls.add(book.urlBook);
                }
                if (book.name != null && !book.name.trim().isEmpty()) {
                    String title = titleKey(book.name);
                    List<String> authors = authorsByTitle.get(title);
                    if (authors == null) {
                        authorsByTitle.put(title, authors = new ArrayList<>());
                    }
                    authors.add(book.author);
                }
            }
        }

        /** Whether this copy, or the same book on any site, was opened. */
        boolean has(@NonNull String url, @NonNull String name, @Nullable String author) {
            if (urls.contains(url)) {
                return true;
            }
            List<String> authors = authorsByTitle.get(titleKey(name));
            if (authors != null) {
                for (String other : authors) {
                    if (sameAuthors(other, author)) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    /**
     * Whether two sites name the same authors, as they spell them: «Стивен Кинг», «Кинг Стивен», «С. Кинг»; «Аркадий
     * и Борис Стругацкие», «Стругацкий Аркадий, Стругацкий Борис». Every word of the shorter name must be in the
     * other, by its start (case endings differ), initials and «и» aside. A site that names no author cannot tell two
     * books apart: then the title alone decides.
     */
    static boolean sameAuthors(@Nullable String a, @Nullable String b) {
        Set<String> wordsA = authorWords(a);
        Set<String> wordsB = authorWords(b);
        if (wordsA.isEmpty() || wordsB.isEmpty()) {
            return true;
        }
        Set<String> shorter = wordsA.size() <= wordsB.size() ? wordsA : wordsB;
        Set<String> longer = shorter == wordsA ? wordsB : wordsA;
        return longer.containsAll(shorter);
    }

    /** The words of an author's name cut to their start, so «Стругацкий» and «Стругацкие» are one word. */
    @NonNull
    private static Set<String> authorWords(@Nullable String author) {
        Set<String> out = new HashSet<>();
        if (author == null) {
            return out;
        }
        for (String word : author.toLowerCase(Locale.ROOT).replace('ё', 'е').split("[^\\p{L}]+")) {
            if (word.length() >= AUTHOR_WORD_MIN) {
                out.add(word.substring(0, Math.min(word.length(), AUTHOR_WORD_STEM)));
            }
        }
        return out;
    }

    /** Shorter words are initials and «и». */
    private static final int AUTHOR_WORD_MIN = 3;

    /** The start of a word compared, past which Russian case endings begin. */
    private static final int AUTHOR_WORD_STEM = 5;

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
