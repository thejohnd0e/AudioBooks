package link.intertop.audiobooks.policy;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.search.TextNorm;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The books of a list, by title and author as each site writes them: an entry of {@link HideRules#book} for "Станислав
 * Лем" is found on the card of "С. Лем" and of "Лем Станислав, Стругацкий Аркадий". A card without an author is only
 * an entry without one. Immutable.
 */
final class BookList {

    static final BookList NONE = new BookList(new ArrayList<>());

    private static final class Entry {
        final String text;
        /** {@link PeopleList#key}; null for a book of no named author. */
        @Nullable
        final String author;
        final TextNorm.Person person;

        Entry(@NonNull String text) {
            String name = authorOf(text);
            this.text = text;
            this.author = PeopleList.key(name);
            this.person = PeopleList.person(name);
        }
    }

    /** By title, as {@link #title} writes it. */
    private final Map<String, List<Entry>> mEntries = new HashMap<>();

    BookList(@NonNull List<String> entries) {
        for (String text : entries) {
            String title = title(text.substring(text.indexOf(HideRules.AUTHOR_END) + 1));
            if (title.isEmpty()) {
                continue;
            }
            List<Entry> ofTitle = mEntries.get(title);
            if (ofTitle == null) {
                mEntries.put(title, ofTitle = new ArrayList<>());
            }
            ofTitle.add(new Entry(text));
        }
    }

    boolean isEmpty() {
        return mEntries.isEmpty();
    }

    /** The title without the words of an edition: whatever the recording, it is one book. */
    @NonNull
    static String title(@Nullable String title) {
        return TextNorm.splitEdition(title)[0];
    }

    /** The entry of the book {@code title} of {@code authors}, one of them named there word for word; null for none. */
    @Nullable
    String exact(@NonNull String title, @NonNull List<String> authors) {
        List<Entry> ofTitle = mEntries.get(title);
        if (ofTitle != null) {
            for (Entry entry : ofTitle) {
                if (authors.isEmpty() && entry.author == null) {
                    return entry.text;
                }
                for (String author : authors) {
                    if (Objects.equals(entry.author, PeopleList.key(author))) {
                        return entry.text;
                    }
                }
            }
        }
        return null;
    }

    /** As {@link #exact}, one of the authors in any spelling. */
    @Nullable
    String of(@NonNull String title, @NonNull List<String> authors) {
        List<Entry> ofTitle = mEntries.get(title);
        if (ofTitle != null) {
            for (Entry entry : ofTitle) {
                for (String author : authors) {
                    if (entry.author != null && PeopleList.isOne(entry.person, PeopleList.person(author))) {
                        return entry.text;
                    }
                }
            }
        }
        return null;
    }

    /** Whether the two entries are one book, its author in any spelling. */
    static boolean isOne(@NonNull String a, @NonNull String b) {
        List<String> author = new ArrayList<>();
        if (PeopleList.key(authorOf(b)) != null) {
            author.add(authorOf(b));
        }
        List<String> entry = new ArrayList<>();
        entry.add(a);
        BookList list = new BookList(entry);
        String title = title(b.substring(b.indexOf(HideRules.AUTHOR_END) + 1));
        return list.exact(title, author) != null || list.of(title, author) != null;
    }

    @NonNull
    private static String authorOf(@NonNull String entry) {
        int end = entry.indexOf(HideRules.AUTHOR_END);
        return end < 0 ? "" : entry.substring(0, end);
    }
}
