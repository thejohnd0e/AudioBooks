package link.intertop.audiobooks.policy;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;
import link.intertop.audiobooks.model.AudioDBModel;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.model.ListenedMarks;
import link.intertop.audiobooks.model.ListeningProgress;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.BookTitle;
import link.intertop.audiobooks.room.FinishedBookEntity;
import link.intertop.audiobooks.Url;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The books listened to: played to the end or marked so by hand, by address and, on any other site, by title and author.
 * Immutable; {@link #read} makes it anew.
 */
final class ListenedBooks {

    static final ListenedBooks NONE = new ListenedBooks(new HashSet<>(), new ArrayList<>());

    private final Set<String> mUrls = new HashSet<>();
    private final Set<String> mEntries = new HashSet<>();
    private final BookList mBooks;

    /** {@code urls} are the listened copies; {@code titles} name those of them whose titles are known. */
    ListenedBooks(@NonNull Set<String> urls, @NonNull List<BookTitle> titles) {
        for (String url : urls) {
            mUrls.add(Url.canonical(url));
        }
        for (BookTitle title : titles) {
            // of a book without an author only this very copy is known: "Рассказы" of nobody is not every "Рассказы"
            if (title.name != null && !FavoritePeople.split(title.author).isEmpty()) {
                BookPOJO book = new BookPOJO();
                book.setName(title.name);
                book.setAutor(title.author);
                mEntries.add(HideRules.book(book));
            }
        }
        mBooks = new BookList(new ArrayList<>(mEntries));
    }

    boolean isEmpty() {
        return mUrls.isEmpty();
    }

    /** {@code title} and {@code authors} are those of {@code book}, as {@link BookList} takes them. */
    boolean has(@NonNull BookPOJO book, @NonNull String title, @NonNull List<String> authors) {
        return book.getUrl() != null && mUrls.contains(Url.canonical(book.getUrl()))
                || !authors.isEmpty() && (mBooks.exact(title, authors) != null || mBooks.of(title, authors) != null);
    }

    boolean isSame(@NonNull ListenedBooks other) {
        return mUrls.equals(other.mUrls) && mEntries.equals(other.mEntries);
    }

    /** As the lists' rings and the export count them; a mark taken off by hand is stronger than an old finish. */
    @WorkerThread
    @NonNull
    static ListenedBooks read(@NonNull Context context) {
        AppDatabase db = AppDatabase.getDatabase(context);
        Map<String, Long> marks = ListenedMarks.entries(context);
        Set<String> marked = new HashSet<>();
        for (Map.Entry<String, Long> mark : marks.entrySet()) {
            if (mark.getValue() > 0) {
                marked.add(mark.getKey());
            }
        }
        Set<String> urls = new HashSet<>(marked);
        List<BookTitle> titles = new ArrayList<>();
        for (FinishedBookEntity row : db.finishedBookDao().getAll()) {
            Long mark = marks.get(row.urlBook);
            if (mark == null || mark > 0) {
                BookTitle title = new BookTitle();
                title.urlBook = row.urlBook;
                title.name = row.name;
                title.author = row.author;
                urls.add(row.urlBook);
                titles.add(title);
            }
        }
        AudioListDBModel chapters = new AudioListDBModel(context);
        AudioDBModel places = new AudioDBModel(context);
        try {
            for (BookTitle book : db.personBookDao().getOpened()) {
                if (book.urlBook != null && (urls.contains(book.urlBook)
                        || ListeningProgress.of(chapters, places, book.urlBook, marked) >= 100)) {
                    urls.add(book.urlBook);
                    titles.add(book);
                }
            }
        } finally {
            chapters.closeDB();
            places.closeDB();
        }
        return new ListenedBooks(urls, titles);
    }
}
