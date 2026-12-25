package link.intertop.audiobooks.util;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.model.AudioDBModel;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.model.ListenedExport;
import link.intertop.audiobooks.model.ListenedMarks;
import link.intertop.audiobooks.model.ListeningProgress;
import link.intertop.audiobooks.model.Shelves;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.FavoriteEntity;
import link.intertop.audiobooks.room.HistoryEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * «Что ещё послушать или почитать?»: collects books from Favorites and Finished lists, deduplicates them, and formats
 * a clean recommendation prompt containing only titles, authors, and list membership (no dates, progress, or URLs).
 * «AI: что ещё добавить на полку» does the same with the books of one shelf and its name.
 */
public final class RecommendAi {

    /** What every question asks for besides its own words. */
    private static final String LISTEN_FIRST =
            "В первую очередь предложи, что послушать, но если книга хорошо подходит для чтения — тоже включи её. "
                    + "Если не уверен, что есть аудиоверсия, не утверждай, что она есть. Без спойлеров.";

    /** Raw book entry from Favorites or Finished before deduplication. */
    public static final class InputBook {
        @Nullable
        public final String url;
        @Nullable
        public final String title;
        @Nullable
        public final String author;

        public InputBook(@Nullable String url, @Nullable String title, @Nullable String author) {
            this.url = url;
            this.title = title;
            this.author = author;
        }
    }

    /** Deduplicated selectable book entry shown in the recommendation dialog. */
    public static final class Item {
        @NonNull
        public final String key;
        @NonNull
        public final String title;
        @NonNull
        public final String author;
        public final boolean inFavorite;
        public final boolean inFinished;

        public Item(@NonNull String key, @NonNull String title, @NonNull String author,
                boolean inFavorite, boolean inFinished) {
            this.key = key;
            this.title = title;
            this.author = author;
            this.inFavorite = inFavorite;
            this.inFinished = inFinished;
        }

        @NonNull
        public String formatForPrompt() {
            return author.isEmpty() ? "«" + title + "»" : author + " — «" + title + "»";
        }
    }

    private static final class MutableItem {
        final String key;
        final String title;
        String author;
        boolean inFavorite;
        boolean inFinished;

        MutableItem(String key, String title, String author, boolean inFavorite, boolean inFinished) {
            this.key = key;
            this.title = title;
            this.author = author;
            this.inFavorite = inFavorite;
            this.inFinished = inFinished;
        }
    }

    private RecommendAi() {
    }

    /** Merges favorites and finished books into a deduplicated list, preserving order (favorites first). */
    @NonNull
    public static List<Item> merge(@NonNull List<InputBook> favorites, @NonNull List<InputBook> finished) {
        List<MutableItem> ordered = new ArrayList<>();
        Map<String, MutableItem> byUrl = new HashMap<>();
        Map<String, MutableItem> byText = new HashMap<>();

        addAll(favorites, true, false, ordered, byUrl, byText);
        addAll(finished, false, true, ordered, byUrl, byText);

        List<Item> result = new ArrayList<>(ordered.size());
        for (MutableItem m : ordered) {
            result.add(new Item(m.key, m.title, m.author, m.inFavorite, m.inFinished));
        }
        return result;
    }

    private static void addAll(
            @NonNull List<InputBook> source,
            boolean fav,
            boolean fin,
            @NonNull List<MutableItem> ordered,
            @NonNull Map<String, MutableItem> byUrl,
            @NonNull Map<String, MutableItem> byText) {
        for (InputBook raw : source) {
            String author = trim(raw.author);
            String title = BookHeader.title(author, raw.title).trim();
            if (title.isEmpty()) {
                continue;
            }
            String urlKey = raw.url != null && !raw.url.trim().isEmpty() ? Url.canonical(raw.url.trim()) : "";
            String textKey = normalize(title) + '\u0000' + normalize(author);

            MutableItem existing = !urlKey.isEmpty() ? byUrl.get(urlKey) : null;
            if (existing == null) {
                existing = byText.get(textKey);
            }
            if (existing != null) {
                existing.inFavorite |= fav;
                existing.inFinished |= fin;
                if (existing.author.isEmpty() && !author.isEmpty()) {
                    existing.author = author;
                }
                if (!urlKey.isEmpty()) {
                    byUrl.put(urlKey, existing);
                }
                byText.put(textKey, existing);
            } else {
                String key = !urlKey.isEmpty() ? urlKey : textKey;
                MutableItem created = new MutableItem(key, title, author, fav, fin);
                ordered.add(created);
                if (!urlKey.isEmpty()) {
                    byUrl.put(urlKey, created);
                }
                byText.put(textKey, created);
            }
        }
    }

    /**
     * Default source switches {@code [useFavorites, useFinished]}: Favorites when non-empty, else Finished when
     * non-empty, else both false.
     */
    @NonNull
    public static boolean[] defaultSources(@NonNull List<Item> items) {
        boolean hasFav = false;
        boolean hasFin = false;
        for (Item item : items) {
            if (item.inFavorite) {
                hasFav = true;
            }
            if (item.inFinished) {
                hasFin = true;
            }
        }
        if (hasFav) {
            return new boolean[]{true, false};
        }
        if (hasFin) {
            return new boolean[]{false, true};
        }
        return new boolean[]{false, false};
    }

    /** Items matching the selected source filters, each appearing at most once. */
    @NonNull
    public static List<Item> visible(@NonNull List<Item> items, boolean useFavorites, boolean useFinished) {
        List<Item> out = new ArrayList<>();
        for (Item item : items) {
            if ((useFavorites && item.inFavorite) || (useFinished && item.inFinished)) {
                out.add(item);
            }
        }
        return out;
    }

    /** Formats the AI prompt from selected items and active source toggles; empty string when nothing is selected. */
    @NonNull
    public static String buildPrompt(@NonNull List<Item> selectedItems, boolean useFavorites, boolean useFinished) {
        List<String> favNames = new ArrayList<>();
        List<String> finNames = new ArrayList<>();
        for (Item item : selectedItems) {
            if (useFavorites && item.inFavorite) {
                favNames.add(item.formatForPrompt());
            }
            if (useFinished && item.inFinished) {
                finNames.add(item.formatForPrompt());
            }
        }
        if (favNames.isEmpty() && finNames.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Что ещё мне послушать или почитать?\n");
        if (!favNames.isEmpty()) {
            sb.append("В избранное я добавил: ").append(join(favNames)).append(".\n");
        }
        if (!finNames.isEmpty()) {
            sb.append("До конца я дослушал: ").append(join(finNames)).append(".\n");
        }
        sb.append("Посоветуй шесть других книг, которые могут меня заинтересовать. ")
                .append("Для каждой укажи автора и название и коротко объясни, почему ты её выбрал. ")
                .append(LISTEN_FIRST);
        return sb.toString();
    }

    /** The question what else to put on the shelf named so, with these of its books; empty without any. */
    @NonNull
    public static String buildShelfPrompt(@NonNull String shelf, @NonNull List<Item> selectedItems) {
        if (selectedItems.isEmpty()) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (Item item : selectedItems) {
            names.add(item.formatForPrompt());
        }
        return "Что ещё добавить на мою полку «" + shelf + "»?\n"
                + "Сейчас на ней: " + join(names) + ".\n"
                + "Определи, что объединяет эти книги, и посоветуй шесть других в том же духе. "
                + "Книги из этого списка не предлагай. "
                + "Для каждой укажи автора и название и коротко объясни, почему она подходит к этой полке. "
                + LISTEN_FIRST;
    }

    /** The books of the shelf {@code id}, newest favourites first, deduplicated. Call off the main thread. */
    @NonNull
    public static List<Item> loadFromShelf(@NonNull Context context, @NonNull String id) {
        List<InputBook> books = new ArrayList<>();
        for (BookPOJO book : Shelves.only(new BooksDBModel(context).getAllFavorite(), id)) {
            books.add(new InputBook(book.getUrl(), book.getName(), book.getAutor()));
        }
        return merge(books, new ArrayList<>());
    }

    /** Loads Favorites and Finished books from local storage (newest first), deduplicated. Call off the main thread. */
    @NonNull
    public static List<Item> loadFromLibrary(@NonNull Context context) {
        AppDatabase db = AppDatabase.getDatabase(context);
        List<FavoriteEntity> favEntities = db.favoriteDao().getAll();
        List<InputBook> favs = new ArrayList<>(favEntities.size());
        for (int i = favEntities.size() - 1; i >= 0; i--) {
            FavoriteEntity e = favEntities.get(i);
            favs.add(new InputBook(e.urlBook, e.name, e.author));
        }

        List<ListenedExport.Entry> finishedEntries = ListenedExport.collectFinished(context);
        List<InputBook> fins = new ArrayList<>(finishedEntries.size());
        for (ListenedExport.Entry e : finishedEntries) {
            fins.add(new InputBook(e.urlBook, e.name, e.author));
        }

        List<HistoryEntity> history = db.historyDao().getAll();
        if (!history.isEmpty()) {
            Set<String> marked = ListenedMarks.marked(context);
            AudioListDBModel audioListDB = new AudioListDBModel(context);
            AudioDBModel audioDB = new AudioDBModel(context);
            try {
                for (int i = history.size() - 1; i >= 0; i--) {
                    HistoryEntity h = history.get(i);
                    if (ListeningProgress.of(audioListDB, audioDB, h.urlBook, marked) >= 100) {
                        fins.add(new InputBook(h.urlBook, h.name, h.author));
                    }
                }
            } finally {
                audioListDB.closeDB();
                audioDB.closeDB();
            }
        }
        return merge(favs, fins);
    }

    @NonNull
    private static String join(@NonNull List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                sb.append("; ");
            }
            sb.append(items.get(i));
        }
        return sb.toString();
    }

    @NonNull
    private static String trim(@Nullable String value) {
        return value == null ? "" : value.trim();
    }

    @NonNull
    private static String normalize(@NonNull String value) {
        return value.toLowerCase(Locale.ROOT)
                .replace('ё', 'е')
                .replaceAll("\\s+", " ")
                .trim();
    }
}
