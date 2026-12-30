package link.intertop.audiobooks.policy;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.download.SeriesShelf;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.search.TextNorm;
import link.intertop.audiobooks.search.Topic;
import link.intertop.audiobooks.util.BookHeader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Which books the listener does not want to see, as decided once in Настройки → «Не показывать» or by a long press on a
 * book. Immutable and pure; {@link HiddenBooks} keeps the lists. The narrower choice wins: a book, then its series, then
 * its author (one always shown, or a favourite, is stronger than any word or genre), then a favourite reader, stronger
 * than what the book is about as well, then words, then genres, then the years and the country of the work ({@link Era}). A book listened to is hidden whoever wrote it, if the listener
 * wants that. A reader is another matter: not the work is unwanted but this voice, so only a book always shown is
 * stronger, and the same work read by somebody else stays.
 */
public final class HideRules {

    /** Why a book is hidden, from the narrowest reason to the widest; last what hides one recording, not the work. */
    public enum Kind { BOOK, SERIES, LISTENED, AUTHOR, WORD, GENRE, ERA, READER }

    public static final class Reason {
        public final Kind kind;
        /** The entry of the listener's own list that hides the book, as written there; "" for {@link Kind#GENRE} and LISTENED. */
        @NonNull
        public final String entry;
        /** The genre for {@link Kind#GENRE}, else null. */
        @Nullable
        public final Topic topic;
        /** The word of the title or description that gave the genre away; null when the site's genre name did. */
        @Nullable
        public final String word;
        /** For {@link Kind#ERA}: how the book is known to be of it; null when only its unknown author suggests that. */
        @Nullable
        public final Era.Verdict verdict;

        Reason(@NonNull Kind kind, @NonNull String entry, @Nullable Topic topic, @Nullable String word) {
            this(kind, entry, topic, word, null);
        }

        Reason(@NonNull Kind kind, @NonNull String entry, @Nullable Topic topic, @Nullable String word,
                @Nullable Era.Verdict verdict) {
            this.verdict = verdict;
            this.kind = kind;
            this.entry = entry;
            this.topic = topic;
            this.word = word;
        }
    }

    /** Whether somebody is one of the favourites, whose books are shown whatever their genre. */
    public interface Favorites {
        boolean has(@NonNull String author);

        default boolean hasReader(@NonNull String reader) {
            return false;
        }
    }

    /** The entry of the list of eras that takes the authors nobody has heard of along. */
    public static final String UNKNOWN = "?";
    /** Between the author and the title of a book's entry. */
    static final char AUTHOR_END = '\t';

    public static final HideRules NONE = new HideRules(EnumSet.noneOf(Topic.class), new ArrayList<>(), new ArrayList<>(),
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), author -> false);

    private final Set<Topic> mTopics;
    private final PeopleList mAuthors;
    private final PeopleList mReaders;
    /** Entries by their identity. */
    private final Map<String, String> mSeries;
    private final BookList mBooks;
    /** The words and phrases, each word in all its forms. */
    private final Map<String, List<Set<String>>> mWords = new LinkedHashMap<>();
    /** The eras, and whether the books of authors nobody has heard of go with them ({@link #UNKNOWN}). */
    private final List<Era> mEras;
    private final boolean mUnknown;
    private final AuthorFacts mFacts;
    private final PeopleList mKeptAuthors;
    private final BookList mKeptBooks;
    private final Favorites mFavorites;
    private final ListenedBooks mListened;

    /** Books are entries of {@link #book}; words may be phrases. */
    public HideRules(@NonNull Set<Topic> topics, @NonNull List<String> authors, @NonNull List<String> readers,
            @NonNull List<String> series, @NonNull List<String> books, @NonNull List<String> words,
            @NonNull List<String> keptAuthors, @NonNull List<String> keptBooks, @NonNull Favorites favorites) {
        this(topics, authors, readers, series, books, words, new ArrayList<>(), AuthorFacts.NONE, keptAuthors, keptBooks,
                favorites);
    }

    /** {@code eras} are {@link Era#key}s and {@link #UNKNOWN}; {@code facts} tell the years and the countries. */
    public HideRules(@NonNull Set<Topic> topics, @NonNull List<String> authors, @NonNull List<String> readers,
            @NonNull List<String> series, @NonNull List<String> books, @NonNull List<String> words,
            @NonNull List<String> eras, @NonNull AuthorFacts facts, @NonNull List<String> keptAuthors,
            @NonNull List<String> keptBooks, @NonNull Favorites favorites) {
        mEras = new ArrayList<>();
        for (String entry : eras) {
            Era era = Era.of(entry);
            if (!era.isAny()) {
                mEras.add(era);
            }
        }
        mUnknown = eras.contains(UNKNOWN);
        mFacts = facts;
        mTopics = topics.isEmpty() ? EnumSet.noneOf(Topic.class) : EnumSet.copyOf(topics);
        mAuthors = new PeopleList(authors);
        mReaders = new PeopleList(readers);
        mSeries = keyed(series, HideRules::seriesKey);
        mBooks = new BookList(books);
        for (String entry : words) {
            List<Set<String>> phrase = new ArrayList<>();
            for (String word : TextNorm.tokens(entry)) {
                phrase.add(WordForms.of(word));
            }
            if (!phrase.isEmpty()) {
                mWords.put(entry, phrase);
            }
        }
        mKeptAuthors = new PeopleList(keptAuthors);
        mKeptBooks = new BookList(keptBooks);
        mFavorites = favorites;
        mListened = ListenedBooks.NONE;
    }

    /** {@code rules} that hide {@code listened} too. */
    HideRules(@NonNull HideRules rules, @NonNull ListenedBooks listened) {
        mTopics = rules.mTopics;
        mAuthors = rules.mAuthors;
        mReaders = rules.mReaders;
        mSeries = rules.mSeries;
        mBooks = rules.mBooks;
        mWords.putAll(rules.mWords);
        mEras = rules.mEras;
        mUnknown = rules.mUnknown;
        mFacts = rules.mFacts;
        mKeptAuthors = rules.mKeptAuthors;
        mKeptBooks = rules.mKeptBooks;
        mFavorites = rules.mFavorites;
        mListened = listened;
    }

    private HideRules(@NonNull HideRules rules, @NonNull String listing, boolean page) {
        mTopics = EnumSet.copyOf(rules.mTopics);
        Set<Topic> opened = Topic.ofGenre(listing);
        mTopics.removeAll(opened);
        if (opened.contains(Topic.SF) || opened.contains(Topic.FANTASY)) {
            mTopics.remove(Topic.SF_FANTASY); // the site may label its cards so on that very page
        }
        mEras = rules.mEras; // an author whose page it is is kept, see below
        mUnknown = rules.mUnknown;
        mFacts = rules.mFacts;
        mAuthors = rules.mAuthors.without(listing);
        mReaders = rules.mReaders.without(listing);
        mKeptAuthors = rules.mKeptAuthors.with(listing);
        mSeries = new LinkedHashMap<>(rules.mSeries);
        mBooks = rules.mBooks;
        mListened = rules.mListened;
        List<String> named = TextNorm.tokens(listing);
        for (Map.Entry<String, List<Set<String>>> word : rules.mWords.entrySet()) {
            if (!contains(named, word.getValue())) {
                mWords.put(word.getKey(), word.getValue());
            }
        }
        mKeptBooks = rules.mKeptBooks;
        mFavorites = rules.mFavorites;
        String series = seriesKey(listing);
        if (series != null && page) {
            mSeries.put(series, ""); // the series this page is of: shown whole (see reason)
        } else if (series != null) {
            mSeries.remove(series);
        }
    }

    /** Nothing to hide: every book passes. */
    public boolean isEmpty() {
        return mTopics.isEmpty() && mAuthors.isEmpty() && mReaders.isEmpty() && mSeries.isEmpty() && mBooks.isEmpty()
                && mWords.isEmpty() && mEras.isEmpty() && mListened.isEmpty();
    }

    /**
     * These rules on a listing the listener opened by its name: a page of an author, a reader, a series or a genre does
     * not hide the very thing it was opened for. A book hidden by itself stays hidden.
     */
    @NonNull
    public HideRules forListing(@Nullable String name) {
        return isEmpty() || name == null || name.trim().isEmpty() ? this : new HideRules(this, name, true);
    }

    /**
     * These rules on a search: the author, the reader, the genre, the series or the word that {@code text} names is
     * asked for, so nothing is hidden because of it. Unlike on a series' own page its books may be hidden for another
     * reason: a title often is the name of the series too, and only some of the sites say so.
     */
    @NonNull
    public HideRules forSearch(@Nullable String text) {
        return isEmpty() || text == null || text.trim().isEmpty() ? this : new HideRules(this, text, false);
    }

    /** Why {@code book} is hidden, or null when it is shown. */
    @Nullable
    public Reason reason(@NonNull BookPOJO book) {
        if (isEmpty()) {
            return null;
        }
        List<String> authors = FavoritePeople.split(book.getAutor());
        String title = BookList.title(BookHeader.title(book.getAutor(), book.getName()));
        String hidden = hiddenEntry(title, authors);
        if (hidden != null) {
            return hidden.isEmpty() ? null : new Reason(Kind.BOOK, hidden, null, null);
        }
        String seriesKey = seriesKey(book.getSeries());
        String series = seriesKey == null ? null : mSeries.get(seriesKey);
        if (series != null) {
            return series.isEmpty() ? null : new Reason(Kind.SERIES, series, null, null);
        }
        if (mListened.has(book, title, authors)) {
            return new Reason(Kind.LISTENED, "", null, null);
        }
        Reason ofWork = byAuthor(book, authors);
        return ofWork != null ? ofWork : byReader(book);
    }

    /** The entry that hides this very book, "" when it is always shown, null when no list names it; the closer spelling wins. */
    @Nullable
    private String hiddenEntry(@NonNull String title, @NonNull List<String> authors) {
        if (title.isEmpty() || mBooks.isEmpty() && mKeptBooks.isEmpty()) {
            return null;
        }
        if (mKeptBooks.exact(title, authors) != null) {
            return "";
        }
        String exact = mBooks.exact(title, authors);
        return exact != null ? exact : mKeptBooks.of(title, authors) != null ? "" : mBooks.of(title, authors);
    }

    /**
     * Whether a new book is left out of the news of somebody or something followed ({@code kind}: one of
     * {@link FavoritePeople#KINDS}). Any reason left counts for a reader, whom {@link #reason} knows as a favourite
     * already. A followed author's or
     * series' book is asked for whatever its genre, years or words, but not when it, its series, its author or its reader
     * is hidden by name.
     */
    public boolean hidesNews(int kind, @NonNull BookPOJO book) {
        Reason reason = reason(book);
        if (reason == null) {
            return false;
        }
        return kind == FavoritePeople.READER || kind == FavoritePeople.AUTHOR && reason.kind == Kind.AUTHOR
                || isNamed(book, reason);
    }

    /** Whether {@code book} is hidden by itself, by its series or its reader or as listened to: not by what it is about. */
    public boolean hidesByName(@NonNull BookPOJO book) {
        Reason reason = reason(book);
        return reason != null && isNamed(book, reason);
    }

    private boolean isNamed(@NonNull BookPOJO book, @NonNull Reason reason) {
        return reason.kind.compareTo(Kind.LISTENED) <= 0 || reason.kind == Kind.READER || byReader(book) != null;
    }

    /** By the author, unless always shown; then, unless a favourite reads it, by the words, the genre and the era. */
    @Nullable
    private Reason byAuthor(@NonNull BookPOJO book, @NonNull List<String> authors) {
        for (String author : authors) {
            if (isKept(author)) {
                return null;
            }
        }
        for (String author : authors) {
            String entry = mAuthors.of(author);
            if (entry != null) {
                return new Reason(Kind.AUTHOR, entry, null, null);
            }
        }
        if (isReadByFavorite(book)) {
            return null;
        }
        Reason text = byText(book);
        return text != null ? text : byEra(book);
    }

    /** By the years and the country, as far as they are known; the guess comes last. */
    @Nullable
    private Reason byEra(@NonNull BookPOJO book) {
        Era likely = null;
        for (Era era : mEras) {
            Era.Verdict verdict = era.of(mFacts, book.getAutor(), book.getName());
            if (verdict.answer == Era.Answer.YES) {
                return new Reason(Kind.ERA, era.key(), null, null, verdict);
            }
            if (verdict.answer == Era.Answer.UNKNOWN && mUnknown && likely == null
                    && era.isLikely(mFacts, book.getAutor()) && isOfOurDays(book)) {
                likely = era;
            }
        }
        return likely == null ? null : new Reason(Kind.ERA, likely.key(), null, null);
    }

    /** Whether an author nobody has heard of may be taken for one of our days, in Russian. */
    private static boolean isOfOurDays(@NonNull BookPOJO book) {
        Provider site = Provider.ofUrl(book.getUrl());
        return site != Provider.STAROE_RADIO // the archive of the Soviet radio
                && site != Provider.FOUR_READ // in Ukrainian
                && !Topic.ofGenre(book.getGenre()).contains(Topic.CLASSIC);
    }

    /** Always shown, by the listener's list or as a favourite; the closer spelling decides when one is hidden too. */
    private boolean isKept(@NonNull String author) {
        return mKeptAuthors.has(author)
                || !mAuthors.has(author) && (mKeptAuthors.of(author) != null || mFavorites.has(author));
    }

    private boolean isReadByFavorite(@NonNull BookPOJO book) {
        for (String reader : FavoritePeople.split(book.getArtist())) {
            if (mFavorites.hasReader(reader)) {
                return true;
            }
        }
        return false;
    }

    /** Any of the voices is enough. */
    @Nullable
    private Reason byReader(@NonNull BookPOJO book) {
        if (!mReaders.isEmpty()) {
            for (String reader : FavoritePeople.split(book.getArtist())) {
                String entry = mReaders.of(reader);
                if (entry != null) {
                    return new Reason(Kind.READER, entry, null, null);
                }
            }
        }
        return null;
    }

    @Nullable
    private Reason byText(@NonNull BookPOJO book) {
        if (mWords.isEmpty() && mTopics.isEmpty()) {
            return null;
        }
        if (!mWords.isEmpty()) {
            for (String text : new String[] {book.getName(), book.getSeries(), book.getGenre(), book.getDesc()}) {
                List<String> tokens = TextNorm.tokens(text);
                for (Map.Entry<String, List<Set<String>>> word : mWords.entrySet()) {
                    if (contains(tokens, word.getValue())) {
                        return new Reason(Kind.WORD, word.getKey(), null, null);
                    }
                }
            }
        }
        for (Topic topic : Topic.ofGenre(book.getGenre())) {
            if (mTopics.contains(topic)) {
                return new Reason(Kind.GENRE, "", topic, null);
            }
        }
        for (String text : new String[] {book.getName(), book.getSeries(), book.getDesc()}) {
            List<String> tokens = TextNorm.tokens(text);
            for (Topic topic : mTopics) {
                String word = topic.word(tokens);
                if (word != null) {
                    return new Reason(Kind.GENRE, "", topic, word);
                }
            }
        }
        return null;
    }

    /** Whether the words of {@code phrase} stand in {@code tokens} one after another, each in any of its forms. */
    private static boolean contains(@NonNull List<String> tokens, @NonNull List<Set<String>> phrase) {
        for (int from = 0; from + phrase.size() <= tokens.size(); from++) {
            int n = 0;
            while (n < phrase.size() && phrase.get(n).contains(tokens.get(from + n))) {
                n++;
            }
            if (n == phrase.size()) {
                return true;
            }
        }
        return false;
    }

    /** Whether what hides {@code book} is its reader: other recordings of the work are not hidden by that. */
    public boolean isMuted(@NonNull BookPOJO book) {
        Reason reason = mReaders.isEmpty() ? null : reason(book);
        return reason != null && reason.kind == Kind.READER;
    }

    /**
     * Why a work found on several sites is hidden: any of its cards may give it away, and one that is always shown saves
     * them all. An author always shown saves it only from what the book is about: its series is hidden by name, though
     * not every site names it. A favourite reader of any of the recordings saves it the same way, but not from its
     * author, hidden by name. A reader hides the work only when every card is a recording not to be heard. Null when it
     * is shown.
     */
    @Nullable
    public Reason reason(@NonNull Collection<BookPOJO> cards) {
        Reason found = null;
        Reason muted = null;
        boolean keptBook = false;
        boolean keptAuthor = false;
        boolean keptReader = false;
        boolean heard = false;
        for (BookPOJO card : cards) {
            Reason reason = reason(card);
            if (reason == null || reason.kind == Kind.READER) {
                keptBook |= isKeptBook(card);
                keptAuthor |= isOfKeptAuthor(card);
                keptReader |= isReadByFavorite(card);
            }
            if (reason != null && reason.kind == Kind.READER) {
                muted = reason;
                continue;
            }
            heard = true;
            if (reason != null && (found == null || reason.kind.compareTo(found.kind) < 0)) {
                found = reason;
            }
        }
        boolean saved = keptBook || found != null && (keptAuthor && found.kind.compareTo(Kind.LISTENED) > 0
                || keptReader && found.kind.compareTo(Kind.AUTHOR) > 0);
        return found != null && !saved ? found : heard ? null : muted;
    }

    private boolean isKeptBook(@NonNull BookPOJO book) {
        return "".equals(hiddenEntry(BookList.title(BookHeader.title(book.getAutor(), book.getName())),
                FavoritePeople.split(book.getAutor())));
    }

    private boolean isOfKeptAuthor(@NonNull BookPOJO book) {
        for (String author : FavoritePeople.split(book.getAutor())) {
            if (isKept(author)) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- identities

    /** The entry of {@code book} in the lists of books: its first author and its title, whatever the recording. */
    @NonNull
    public static String book(@NonNull BookPOJO book) {
        List<String> authors = FavoritePeople.split(book.getAutor());
        String title = BookHeader.title(book.getAutor(), book.getName());
        return clean(authors.isEmpty() ? "" : authors.get(0)) + AUTHOR_END + clean(title);
    }

    /** "Автор — Название" of an entry of {@link #book}. */
    @NonNull
    public static String bookTitle(@NonNull String entry) {
        int end = entry.indexOf(AUTHOR_END);
        String author = end < 0 ? "" : entry.substring(0, end);
        String title = entry.substring(end + 1);
        return author.isEmpty() ? title : author + " — " + title;
    }

    /** One line without tabs: entries are kept one to a line. */
    @NonNull
    static String clean(@Nullable String text) {
        return text == null ? "" : text.replaceAll("\\s+", " ").trim();
    }

    @Nullable
    static String entryKey(@NonNull String entry) {
        int end = entry.indexOf(AUTHOR_END);
        String title = TextNorm.splitEdition(entry.substring(end + 1))[0];
        String author = end < 0 ? null : personKey(entry.substring(0, end));
        return title.isEmpty() ? null : (author == null ? "" : author) + AUTHOR_END + title;
    }

    /** The identity of a person in the lists: {@link PeopleList#key}. */
    @Nullable
    static String personKey(@Nullable String name) {
        return PeopleList.key(name);
    }

    /** Whether the two are one name, its words in any order. */
    public static boolean isOneName(@NonNull String a, @NonNull String b) {
        return Objects.equals(personKey(a), personKey(b));
    }

    /** A series without the number of the book in it: "Гарри Поттер (1)" is "Гарри Поттер", "Метро 2033" stays. */
    @NonNull
    public static String series(@Nullable String name) {
        String clean = clean(name);
        String bare = SeriesShelf.nameOf(clean);
        return bare == null ? clean : bare;
    }

    @Nullable
    static String seriesKey(@Nullable String name) {
        return FavoritePeople.key(FavoritePeople.SERIES, name);
    }

    private interface Key {
        @Nullable
        String of(@NonNull String entry);
    }

    @NonNull
    private static Map<String, String> keyed(@NonNull List<String> entries, @NonNull Key key) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String entry : entries) {
            String k = key.of(entry);
            if (k != null) {
                out.put(k, entry);
            }
        }
        return out;
    }
}
