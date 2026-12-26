package link.intertop.audiobooks.model;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.BookBaseEntity;
import link.intertop.audiobooks.room.FavoriteEntity;
import link.intertop.audiobooks.room.FinishedBookEntity;
import link.intertop.audiobooks.room.HistoryEntity;
import link.intertop.audiobooks.room.SavedEntity;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Collects listened/history books and formats them as CSV, Markdown, or plain text for manual export and
 * Google Drive auto-export: a diary of what was listened to, with the listener's notes ({@link BookNotes}).
 */
public final class ListenedExport {

    public enum Format {
        CSV("csv", "text/csv", "text/csv; charset=utf-8", "Прослушанные книги.csv"),
        MARKDOWN("md", "text/markdown", "text/markdown; charset=utf-8", "Прослушанные книги.md"),
        TXT("txt", "text/plain", "text/plain; charset=utf-8", "Прослушанные книги.txt");

        public final String key;
        public final String mimeType;
        public final String uploadMimeType;
        public final String defaultFileName;

        Format(String key, String mimeType, String uploadMimeType, String defaultFileName) {
            this.key = key;
            this.mimeType = mimeType;
            this.uploadMimeType = uploadMimeType;
            this.defaultFileName = defaultFileName;
        }

        @NonNull
        public static Format fromKey(@Nullable String key) {
            if (key != null) {
                for (Format f : values()) {
                    if (f.key.equalsIgnoreCase(key)) {
                        return f;
                    }
                }
            }
            return CSV;
        }

        @NonNull
        public String fileName(@NonNull Scope scope) {
            return (scope == Scope.FINISHED ? "Прослушанные книги." : "История книг.") + key;
        }
    }

    public enum Scope {
        FINISHED,
        ALL_HISTORY
    }

    public static final class Entry {
        @NonNull
        public final String urlBook;
        @NonNull
        public final String name;
        @NonNull
        public final String author;
        @NonNull
        public final String artist;
        @NonNull
        public final String series;
        @NonNull
        public final String time;
        public final long dateMs;
        public final boolean finished;
        @Nullable
        public final BookPOJO book;
        /** The listener's note on the book; "" without one. */
        @NonNull
        public final String note;

        public Entry(
                @NonNull String urlBook,
                @Nullable String name,
                @Nullable String author,
                @Nullable String artist,
                @Nullable String series,
                @Nullable String time,
                long dateMs,
                boolean finished,
                @Nullable BookPOJO book,
                @Nullable String note) {
            this.urlBook = urlBook;
            this.name = clean(name);
            this.author = clean(author);
            this.artist = clean(artist);
            this.series = clean(series);
            this.time = clean(time);
            this.dateMs = dateMs;
            this.finished = finished;
            this.book = book;
            this.note = clean(note);
        }
    }

    private ListenedExport() {
    }

    /** Collects books recorded in {@code finished_book}, newest first, enriched with metadata from library tables. */
    @NonNull
    public static List<Entry> collectFinished(@NonNull Context context) {
        AppDatabase db = AppDatabase.getDatabase(context);
        List<FinishedBookEntity> rows = db.finishedBookDao().getAllNewestFirst();
        if (rows.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, BookBaseEntity> lookup = buildBookLookup(db);
        List<Entry> result = new ArrayList<>(rows.size());
        for (FinishedBookEntity row : rows) {
            BookBaseEntity meta = lookup.get(row.urlBook);
            result.add(new Entry(
                    row.urlBook,
                    firstNonBlank(row.name, meta != null ? meta.name : null),
                    firstNonBlank(row.author, meta != null ? meta.author : null),
                    firstNonBlank(row.artist, meta != null ? meta.artist : null),
                    firstNonBlank(row.series, meta != null ? meta.series : null),
                    firstNonBlank(row.time, meta != null ? meta.time : null),
                    row.finishedAt,
                    true,
                    meta != null ? meta.toPojo() : null,
                    BookNotes.of(row.urlBook)));
        }
        return result;
    }

    /**
     * The listening diary: the finished books and those of the history left unfinished with a note («бросил на пятой
     * главе»), newest first.
     */
    @NonNull
    public static List<Entry> collectDiary(@NonNull Context context) {
        return withNoted(collectFinished(context), collectAllHistory(context));
    }

    @NonNull
    static List<Entry> withNoted(@NonNull List<Entry> finished, @NonNull List<Entry> history) {
        List<Entry> diary = new ArrayList<>(finished);
        Set<String> listed = new HashSet<>();
        for (Entry e : finished) {
            listed.add(e.urlBook);
        }
        for (Entry e : history) {
            if (!e.note.isEmpty() && listed.add(e.urlBook)) {
                diary.add(e);
            }
        }
        Collections.sort(diary, (a, b) -> Long.compare(b.dateMs, a.dateMs));
        return diary;
    }

    /** Collects all history and finished books, deduplicated by URL, newest date first. */
    @NonNull
    public static List<Entry> collectAllHistory(@NonNull Context context) {
        AppDatabase db = AppDatabase.getDatabase(context);
        List<HistoryEntity> history = db.historyDao().getAll();
        List<FinishedBookEntity> finishedRows = db.finishedBookDao().getAllNewestFirst();
        Set<String> marked = ListenedMarks.marked(context);
        Map<String, BookBaseEntity> lookup = buildBookLookup(db);

        Map<String, FinishedBookEntity> finishedMap = new HashMap<>(finishedRows.size());
        for (FinishedBookEntity row : finishedRows) {
            finishedMap.put(row.urlBook, row);
        }

        Map<String, Entry> combined = new LinkedHashMap<>();
        // History is oldest first; iterate in reverse so newest comes first before sorting
        for (int i = history.size() - 1; i >= 0; i--) {
            HistoryEntity h = history.get(i);
            FinishedBookEntity fin = finishedMap.get(h.urlBook);
            boolean isFinished = fin != null || marked.contains(h.urlBook);
            long dateMs = fin != null && fin.finishedAt > 0 ? fin.finishedAt : h.openedAt;
            combined.put(h.urlBook, new Entry(
                    h.urlBook,
                    firstNonBlank(h.name, fin != null ? fin.name : null),
                    firstNonBlank(h.author, fin != null ? fin.author : null),
                    firstNonBlank(h.artist, fin != null ? fin.artist : null),
                    firstNonBlank(h.series, fin != null ? fin.series : null),
                    firstNonBlank(h.time, fin != null ? fin.time : null),
                    dateMs,
                    isFinished,
                    h.toPojo(),
                    BookNotes.of(h.urlBook)));
        }
        for (FinishedBookEntity fin : finishedRows) {
            if (combined.containsKey(fin.urlBook)) {
                continue;
            }
            BookBaseEntity meta = lookup.get(fin.urlBook);
            combined.put(fin.urlBook, new Entry(
                    fin.urlBook,
                    firstNonBlank(fin.name, meta != null ? meta.name : null),
                    firstNonBlank(fin.author, meta != null ? meta.author : null),
                    firstNonBlank(fin.artist, meta != null ? meta.artist : null),
                    firstNonBlank(fin.series, meta != null ? meta.series : null),
                    firstNonBlank(fin.time, meta != null ? meta.time : null),
                    fin.finishedAt,
                    true,
                    meta != null ? meta.toPojo() : null,
                    BookNotes.of(fin.urlBook)));
        }

        List<Entry> result = new ArrayList<>(combined.values());
        Collections.sort(result, (a, b) -> Long.compare(b.dateMs, a.dateMs));
        return result;
    }

    @NonNull
    private static Map<String, BookBaseEntity> buildBookLookup(@NonNull AppDatabase db) {
        Map<String, BookBaseEntity> lookup = new HashMap<>();
        for (SavedEntity e : db.savedDao().getAll()) {
            lookup.put(e.urlBook, e);
        }
        for (FavoriteEntity e : db.favoriteDao().getAll()) {
            lookup.put(e.urlBook, e);
        }
        for (HistoryEntity e : db.historyDao().getAll()) {
            lookup.put(e.urlBook, e);
        }
        return lookup;
    }

    @NonNull
    public static String format(
            @NonNull Format format,
            @NonNull List<Entry> entries,
            @NonNull Scope scope,
            @NonNull TimeZone timeZone) {
        switch (format) {
            case MARKDOWN:
                return toMarkdown(entries, scope, timeZone);
            case TXT:
                return toTxt(entries, scope, timeZone);
            case CSV:
            default:
                return toCsv(entries, timeZone);
        }
    }

    @NonNull
    public static String toCsv(@NonNull List<Entry> entries, @NonNull TimeZone timeZone) {
        SimpleDateFormat df = isoDateFormat(timeZone);
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("Дата,Название,Автор,Серия,Чтец,Длительность,Статус,Ссылка,Заметка\r\n");
        for (Entry e : entries) {
            appendCsvField(sb, formatDate(df, e.dateMs));
            sb.append(',');
            appendCsvField(sb, e.name);
            sb.append(',');
            appendCsvField(sb, e.author);
            sb.append(',');
            appendCsvField(sb, e.series);
            sb.append(',');
            appendCsvField(sb, e.artist);
            sb.append(',');
            appendCsvField(sb, e.time);
            sb.append(',');
            appendCsvField(sb, statusText(e.finished));
            sb.append(',');
            appendCsvField(sb, e.urlBook);
            sb.append(',');
            appendCsvField(sb, e.note);
            sb.append("\r\n");
        }
        return sb.toString();
    }

    @NonNull
    public static String toMarkdown(
            @NonNull List<Entry> entries, @NonNull Scope scope, @NonNull TimeZone timeZone) {
        SimpleDateFormat df = isoDateFormat(timeZone);
        StringBuilder sb = new StringBuilder();
        sb.append(scope == Scope.FINISHED ? "# Прослушанные книги\n\n" : "# История книг\n\n");
        if (entries.isEmpty()) {
            sb.append("*Список пока пуст.*\n");
            return sb.toString();
        }
        boolean notes = false; // the column is there once there is something in it
        for (Entry e : entries) {
            notes |= !e.note.isEmpty();
        }
        sb.append("| Дата | Название | Автор | Серия | Чтец | Длительность | Статус |").append(notes ? " Заметка |\n" : "\n");
        sb.append("|---|---|---|---|---|---|---|").append(notes ? "---|\n" : "\n");
        for (Entry e : entries) {
            String title = e.name.isEmpty() ? e.urlBook : e.name;
            String link = e.urlBook.isEmpty()
                    ? escapeMarkdown(title)
                    : "[" + escapeMarkdown(title) + "](" + escapeMarkdownUrl(e.urlBook) + ")";
            sb.append("| ").append(escapeMarkdown(formatDate(df, e.dateMs)))
                    .append(" | ").append(link)
                    .append(" | ").append(escapeMarkdown(e.author))
                    .append(" | ").append(escapeMarkdown(e.series))
                    .append(" | ").append(escapeMarkdown(e.artist))
                    .append(" | ").append(escapeMarkdown(e.time))
                    .append(" | ").append(statusText(e.finished))
                    .append(notes ? " | " + escapeMarkdown(e.note) + " |\n" : " |\n");
        }
        return sb.toString();
    }

    @NonNull
    public static String toTxt(
            @NonNull List<Entry> entries, @NonNull Scope scope, @NonNull TimeZone timeZone) {
        SimpleDateFormat df = isoDateFormat(timeZone);
        StringBuilder sb = new StringBuilder();
        sb.append(scope == Scope.FINISHED ? "Прослушанные книги\n" : "История книг\n");
        if (entries.isEmpty()) {
            sb.append("\nСписок пока пуст.\n");
            return sb.toString();
        }
        sb.append('\n');
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            sb.append(i + 1).append(". ");
            String date = formatDate(df, e.dateMs);
            if (!date.isEmpty()) {
                sb.append('[').append(date).append("] ");
            }
            sb.append(e.name.isEmpty() ? e.urlBook : e.name);
            if (!e.author.isEmpty()) {
                sb.append(" — ").append(e.author);
            }
            if (!e.series.isEmpty()) {
                sb.append(" (").append(e.series).append(')');
            }
            if (!e.artist.isEmpty()) {
                sb.append(" | Чтец: ").append(e.artist);
            }
            if (!e.time.isEmpty()) {
                sb.append(" | ").append(e.time);
            }
            sb.append(" | ").append(statusText(e.finished)).append('\n');
            if (!e.urlBook.isEmpty()) {
                sb.append("   ").append(e.urlBook).append('\n');
            }
            if (!e.note.isEmpty()) {
                sb.append("   Заметка: ").append(e.note.replace("\n", "\n   ")).append('\n');
            }
        }
        return sb.toString();
    }

    private static SimpleDateFormat isoDateFormat(@NonNull TimeZone timeZone) {
        SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        df.setTimeZone(timeZone);
        return df;
    }

    private static String formatDate(@NonNull SimpleDateFormat df, long ms) {
        return ms > 0 ? df.format(new Date(ms)) : "";
    }

    private static String statusText(boolean finished) {
        return finished ? "Прослушана" : "В процессе";
    }

    private static void appendCsvField(@NonNull StringBuilder sb, @NonNull String value) {
        boolean needsQuotes = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == ',' || c == '"' || c == '\n' || c == '\r') {
                needsQuotes = true;
                break;
            }
        }
        if (!needsQuotes) {
            sb.append(value);
            return;
        }
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"') {
                sb.append("\"\"");
            } else {
                sb.append(c);
            }
        }
        sb.append('"');
    }

    private static String escapeMarkdown(@NonNull String value) {
        return value
                .replace("\r\n", " ")
                .replace('\r', ' ')
                .replace('\n', ' ')
                .replace("|", "\\|")
                .replace("[", "\\[")
                .replace("]", "\\]");
    }

    private static String escapeMarkdownUrl(@NonNull String url) {
        return url.replace(" ", "%20").replace(")", "%29");
    }

    @NonNull
    private static String firstNonBlank(@Nullable String primary, @Nullable String fallback) {
        String p = clean(primary);
        if (!p.isEmpty()) {
            return p;
        }
        return clean(fallback);
    }

    @NonNull
    private static String clean(@Nullable String value) {
        return value == null ? "" : value.trim();
    }
}
