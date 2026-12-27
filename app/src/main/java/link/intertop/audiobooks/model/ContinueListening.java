package link.intertop.audiobooks.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.pojo.AudioListPOJO;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.util.BookHeader;
import link.intertop.audiobooks.util.RemainingTime;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The rules of the "Продолжить" screen, apart from the database: which books are to be continued, and how much of one
 * is left. A book is to be continued when something of it was listened to (a chapter is recorded) and it is not
 * listened to the end; a book whose chapters are not stored here has no percent (-1) but is still offered.
 */
public final class ContinueListening {

    /** How many books the screen offers. */
    public static final int LIMIT = 10;

    private ContinueListening() {
    }

    /** One book to continue. */
    public static final class Item {
        @NonNull
        public final BookPOJO book;
        /** {@link ListeningProgress#percent}, or -1 when the book's chapters are not stored here. */
        public final int percent;
        /** The chapter it stands at (its name), never empty. */
        @NonNull
        public final String chapter;
        /** Real seconds left at the playing speed, or -1 when it cannot be told. */
        public final long leftSeconds;

        public Item(@NonNull BookPOJO book, int percent, @NonNull String chapter, long leftSeconds) {
            this.book = book;
            this.percent = percent;
            this.chapter = chapter;
            this.leftSeconds = leftSeconds;
        }

        /** The book's chapters are known, so the player can resume it without its page. */
        public boolean canResume() {
            return percent >= 0;
        }
    }

    /**
     * The chapter as the row names it under the book's title and author: without them at its start ("Владимир Сорокин.
     * «Метель». Часть 1" is "Часть 1"), empty when nothing else is left (a book of one file named as the book).
     */
    @NonNull
    public static String place(@NonNull BookPOJO book, @NonNull String chapter) {
        String name = BookHeader.title(book.getAutor(), chapter);
        String title = BookHeader.title(book.getAutor(), book.getName()).replaceFirst("[!?.…]+$", "");
        if (title.isEmpty()) {
            return name;
        }
        Matcher named = Pattern.compile("^[«\"“„]*" + Pattern.quote(BookHeader.fold(title)) + "[!?.…]*"
                + "(?:[»\"”“]*[-–—:.,\\s]*$" // nothing after it
                + "|[»\"”“]*\\s*[-–—:.,»\"”“][-–—:.,\\s]*" // or a part after a mark
                + "|\\s+(?=\\d|глав|част))").matcher(BookHeader.fold(name));
        return named.find() ? name.substring(named.end()) : name;
    }

    /**
     * Whether a book standing at {@code chapter} with {@code percent} listened is to be continued: it has a recorded
     * place and is not finished. A book not listened to at all has no recorded chapter.
     */
    public static boolean qualifies(@Nullable String chapter, int percent) {
        return chapter != null && !chapter.trim().isEmpty() && percent < 100;
    }

    /**
     * Whether listening began: not so at the very start of the book's first chapter, the place older versions
     * recorded when the book's page was only opened (the player prepared it paused). The player's own place, to the
     * millisecond ({@code placeChapter} its chapter index, -1 when there is none), tells a book played for a moment
     * from one never played; without it the whole {@code seconds} of the stored chapter do. Unknown chapters: begun.
     */
    public static boolean begun(@NonNull List<AudioListPOJO> chapters, @NonNull String chapter, int seconds,
            int placeChapter, long placeMs) {
        if (placeChapter >= 0) {
            return placeChapter > 0 || placeMs > 0;
        }
        return seconds > 0 || chapters.isEmpty() || !chapter.equals(chapters.get(0).getAudioName());
    }

    /**
     * Real seconds left in the book at the chapter named {@code chapter}, {@code seconds} into it, played at
     * {@code speed}; -1 when the chapter is not in the list or a chapter's length is unknown.
     */
    public static long leftSeconds(@NonNull List<AudioListPOJO> chapters, @NonNull String chapter, int seconds,
            float speed) {
        int index = -1;
        int[] lengths = new int[chapters.size()];
        for (int i = 0; i < lengths.length; i++) {
            lengths[i] = chapters.get(i).getTime();
            if (index < 0 && chapter.equals(chapters.get(i).getAudioName())) {
                index = i;
            }
        }
        if (index < 0) {
            return -1;
        }
        RemainingTime.Line line = new RemainingTime(lengths).at(index, seconds * 1000L, speed);
        return line.state == RemainingTime.LEFT ? line.left : -1;
    }
}
