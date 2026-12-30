package link.intertop.audiobooks.policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.room.BookTitle;
import link.intertop.audiobooks.search.Topic;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class HideRulesTest {

    private static final String MIXED = "Фантастика, фэнтези";

    private final Set<Topic> topics = EnumSet.noneOf(Topic.class);
    private final List<String> authors = new ArrayList<>();
    private final List<String> readers = new ArrayList<>();
    private final List<String> series = new ArrayList<>();
    private final List<String> books = new ArrayList<>();
    private final List<String> words = new ArrayList<>();
    private final List<String> keptAuthors = new ArrayList<>();
    private final List<String> keptBooks = new ArrayList<>();
    private final List<String> favorites = new ArrayList<>();

    private HideRules rules() {
        return new HideRules(topics, authors, readers, series, books, words, keptAuthors, keptBooks, favorites::contains);
    }

    private static BookPOJO book(String author, String title, String genre, String desc) {
        BookPOJO book = new BookPOJO();
        book.setAutor(author);
        book.setName(title);
        book.setGenre(genre);
        book.setDesc(desc);
        return book;
    }

    private static BookPOJO genre(String genre) {
        return book("Иван Петров", "Дорога домой", genre, null);
    }

    private HideRules.Kind kind(BookPOJO book) {
        HideRules.Reason reason = rules().reason(book);
        return reason == null ? null : reason.kind;
    }

    private Topic topic(BookPOJO book) {
        HideRules.Reason reason = rules().reason(book);
        return reason == null ? null : reason.topic;
    }

    @Test
    public void nothingIsHiddenUntilTheListenerChooses() {
        assertTrue(rules().isEmpty());
        assertNull(rules().reason(book("Сергей Лукьяненко", "Попаданец. ЛитРПГ", "Фэнтези", "бояръ-аниме")));
        assertNull(HideRules.NONE.reason(genre(MIXED)));
    }

    @Test
    public void aMixedGenreIsNeitherOfItsParts() {
        topics.add(Topic.FANTASY);
        assertNull(topic(genre(MIXED)));
        assertNull(topic(genre("Фантастика и фэнтези")));
        assertNull(topic(genre("Фэнтези, фантастика")));
        assertNull(topic(genre("Научная фантастика")));
        assertEquals(Topic.FANTASY, topic(genre("Фэнтези")));
        assertEquals(Topic.FANTASY, topic(genre("Героическое фентези")));
        // two genres of one book, not one mixed
        assertEquals(Topic.FANTASY, topic(genre("Фэнтези, Боевая фантастика")));

        topics.clear();
        topics.add(Topic.SF);
        assertNull(topic(genre(MIXED)));
        assertNull(topic(genre("Фэнтези")));
        assertEquals(Topic.SF, topic(genre("Космическая фантастика")));
        assertEquals(Topic.SF, topic(genre("Фантастика")));

        topics.clear();
        topics.add(Topic.SF_FANTASY);
        assertEquals(Topic.SF_FANTASY, topic(genre(MIXED)));
        assertEquals(Topic.SF_FANTASY, topic(genre("Фантастика и фэнтези")));
        assertNull(topic(genre("Фэнтези")));
        assertNull(topic(genre("Фантастика")));
    }

    @Test
    public void spellingsOfOneTopic() {
        topics.add(Topic.POPADANCY);
        topics.add(Topic.LITRPG);
        topics.add(Topic.BOYAR);
        for (String text : new String[] {"Попаданец в СССР", "Попаданка поневоле", "Мир попаданцев", "Исекай по-русски"}) {
            assertEquals(text, Topic.POPADANCY, topic(book("А. Б.", text, null, null)));
            assertEquals(text, Topic.POPADANCY, topic(book("А. Б.", "Книга", MIXED, "Роман. " + text + ".")));
        }
        for (String text : new String[] {"ЛитРПГ", "Лит-РПГ", "LitRPG", "Lit RPG", "РеалРПГ", "RealRPG", "Реал-РПГ"}) {
            assertEquals(text, Topic.LITRPG, topic(book("А. Б.", "Игрок. " + text, null, null)));
        }
        for (String text : new String[] {"Бояръ-аниме", "Боярь-аниме", "бояраниме", "боярка"}) {
            assertEquals(text, Topic.BOYAR, topic(book("А. Б.", "Наследник рода", null, "Жанр: " + text)));
        }
        assertEquals(Topic.BOYAR, topic(genre("Бояръ-Аниме")));
        assertEquals("попаданцев", rules().reason(book("А. Б.", "Мир", null, "про попаданцев")).word);
    }

    @Test
    public void aTopicsWordIsNeverAPartOfAnother() {
        topics.add(Topic.POPADANCY);
        topics.add(Topic.LITRPG);
        topics.add(Topic.BOYAR);
        topics.add(Topic.WUXIA);
        for (String text : new String[] {"Прямое попадание", "Попадание в яблочко", "Боярыня Морозова", "Бояре и холопы",
                "Боярский сын", "Выстрел из РПГ", "Литературные чтения", "Усы и борода", "Культура речи"}) {
            assertNull(text, topic(book("А. Б.", text, "Проза", text)));
        }
    }

    @Test
    public void ownWordsMatchWholeWordsInAnyForm() {
        words.add("маг");
        words.add("попаданец");
        words.add("Игра престолов");
        for (String text : new String[] {"Последний маг", "Школа магов", "Маги и люди", "Попаданцу не повезло",
                "Мир игры престолов"}) {
            assertEquals(text, HideRules.Kind.WORD, kind(book("А. Б.", text, null, null)));
        }
        for (String text : new String[] {"Магазин игрушек", "Магия утра", "Магистраль", "Стоматолог", "Прямое попадание",
                "Игра", "Престолов много, игра одна"}) {
            assertNull(text, kind(book("А. Б.", text, null, null)));
        }
        assertEquals("попаданец", rules().reason(book("А. Б.", "Том 3", null, "Книга о попаданцах")).entry);
        words.clear();
        words.addAll(Arrays.asList("герой", "Тёмная судьба"));
        assertEquals("герой", rules().reason(book("А. Б.", "Семь героев", null, null)).entry);
        assertEquals("Тёмная судьба", rules().reason(book("А. Б.", "Знак темной судьбы", null, null)).entry);
        assertNull(kind(book("А. Б.", "Гера и судьба", null, null)));
    }

    @Test
    public void anAuthorInAnySpelling() {
        authors.add("Сергей Лукьяненко");
        assertEquals(HideRules.Kind.AUTHOR, kind(book("Лукьяненко Сергей", "Черновик", null, null)));
        assertEquals(HideRules.Kind.AUTHOR, kind(book("Сергей Васильевич Лукьяненко", "Черновик", null, null)));
        assertEquals(HideRules.Kind.AUTHOR, kind(book("Ник Перумов, Сергей Лукьяненко", "Не время для драконов", null, null)));
        assertNull(kind(book("Лукьяненко Анна", "Черновик", null, null)));
        assertNull(kind(book("Сергей Лукьянов", "Черновик", null, null)));
    }

    @Test
    public void theUsualSpellingsOfOneName() {
        authors.add("Артур Конан Дойл");
        for (String name : new String[] {"Артур Конан Дойль", "Дойль Артур Конан", "Конан Дойл", "Конан-Дойль Артур",
                "А. Конан Дойль", "Артур Дойл", "Дойл"}) {
            assertEquals(name, HideRules.Kind.AUTHOR, kind(book(name, "Этюд в багровых тонах", null, null)));
        }
        assertEquals("Артур Конан Дойл", rules().reason(book("Конан Дойль", "Этюд", null, null)).entry);
        for (String name : new String[] {"Адриан Конан Дойл", "Артур", "Артур Хейли", "О. Дойл", "Конан Молодой"}) {
            assertNull(name, kind(book(name, "Этюд", null, null)));
        }
    }

    /** What a listener writes by hand is often a surname; a lone first name is a nickname on the sites. */
    @Test
    public void aLoneSurnameMeansAllWhoBearIt() {
        authors.add("Кинг");
        readers.add("Игорь");
        assertEquals(HideRules.Kind.AUTHOR, kind(book("Стивен Кинг", "Оно", null, null)));
        assertEquals(HideRules.Kind.AUTHOR, kind(book("Кинг Оуэн", "Спящие красавицы", null, null)));
        assertNull(kind(book("Кингсли Эмис", "Счастливчик Джим", null, null)));
        assertEquals(HideRules.Kind.READER, kind(read("Иван Петров", "Дорога", "Игорь")));
        assertNull(kind(read("Иван Петров", "Дорога", "Игорь Князев")));
        // and the other way round: "Игорь" is not every reader of that name
        readers.clear();
        readers.add("Игорь Князев");
        assertNull(kind(read("Иван Петров", "Дорога", "Игорь")));
        assertEquals(HideRules.Kind.READER, kind(read("Иван Петров", "Дорога", "Князев")));
    }

    @Test
    public void theCloserSpellingDecides() {
        authors.add("Кинг");
        keptAuthors.add("Оуэн Кинг");
        assertNull(kind(book("Кинг Оуэн", "Мы все в одной лодке", null, null)));
        assertEquals(HideRules.Kind.AUTHOR, kind(book("Стивен Кинг", "Оно", null, null)));
        assertEquals(HideRules.Kind.AUTHOR, kind(book("Кинг", "Оно", null, null)));
        authors.add("Александр Дюма");
        keptAuthors.add("Александр Дюма (сын)");
        assertNull(kind(book("Александр Дюма (сын)", "Дама с камелиями", null, null)));
        assertEquals(HideRules.Kind.AUTHOR, kind(book("Дюма Александр", "Королева Марго", null, null)));
    }

    @Test
    public void aSeriesWithoutItsNumber() {
        series.add("Гарри Поттер");
        BookPOJO book = book("Дж. Роулинг", "Тайная комната", null, null);
        for (String name : new String[] {"Гарри Поттер", "Гарри Поттер (2)", "Гарри Поттер (#2)", "ГАРРИ ПОТТЕР №2"}) {
            book.setSeries(name);
            assertEquals(name, HideRules.Kind.SERIES, kind(book));
        }
        for (String name : new String[] {"Гарри Поттер и методы рационального мышления", "Гарри", null}) {
            book.setSeries(name);
            assertNull(kind(book));
        }
        assertEquals("Метро 2033", HideRules.series("Метро 2033"));
        assertEquals("Дозоры", HideRules.series(" Дозоры  (1) "));
    }

    @Test
    public void aBookInEveryRecording() {
        BookPOJO one = book("Стивен Кинг", "Стивен Кинг - Оно", "Ужасы", null);
        books.add(HideRules.book(one));
        assertEquals("Стивен Кинг — Оно", HideRules.bookTitle(books.get(0)));
        assertEquals(HideRules.Kind.BOOK, kind(book("Кинг Стивен", "Оно (спектакль)", null, null)));
        assertNull(kind(book("Стивен Кинг", "Оно 2", null, null)));
        assertNull(kind(book("Анна Кинг", "Оно", null, null)));
    }

    @Test
    public void theWhiteListIsStrongerThanGenresAndWords() {
        topics.add(Topic.SF_FANTASY);
        topics.add(Topic.SF);
        topics.add(Topic.HORROR);
        words.add("космос");
        BookPOJO lem = book("Станислав Лем", "Непобедимый", MIXED, "Роман про космос");
        BookPOJO lovecraft = book("Лавкрафт Говард", "Зов Ктулху", "Ужасы, мистика", null);
        assertEquals(HideRules.Kind.WORD, kind(lem));
        assertEquals(HideRules.Kind.GENRE, kind(lovecraft));

        keptAuthors.add("Лем Станислав");
        favorites.add("Лавкрафт Говард"); // a favourite author needs no list
        assertNull(kind(lem));
        assertNull(kind(lovecraft));
        assertEquals(HideRules.Kind.GENRE, kind(genre(MIXED)));

        BookPOJO one = book("Георгий Мартынов", "Гианэя", "Фантастика", null);
        assertEquals(HideRules.Kind.GENRE, kind(one));
        keptBooks.add(HideRules.book(one));
        assertNull(kind(one));
        assertEquals(HideRules.Kind.GENRE, kind(book("Георгий Мартынов", "Каллисто", "Фантастика", null)));
    }

    @Test
    public void theNarrowerChoiceWins() {
        keptAuthors.add("Станислав Лем");
        BookPOJO solaris = book("Станислав Лем", "Солярис", "Фантастика", null);
        books.add(HideRules.book(solaris));
        assertEquals(HideRules.Kind.BOOK, kind(solaris));
        BookPOJO tichy = book("Станислав Лем", "Звёздные дневники", "Фантастика", null);
        tichy.setSeries("Ийон Тихий");
        assertNull(kind(tichy));
        series.add("Ийон Тихий");
        assertEquals(HideRules.Kind.SERIES, kind(tichy));
        keptBooks.add(HideRules.book(tichy));
        assertNull(kind(tichy));
        // hidden on purpose beats the star
        authors.add("Анна Старобинец");
        favorites.add("Анна Старобинец");
        assertEquals(HideRules.Kind.AUTHOR, kind(book("Анна Старобинец", "Убежище", null, null)));
    }

    @Test
    public void aPageShowsWhatItWasOpenedFor() {
        topics.add(Topic.SF_FANTASY);
        topics.add(Topic.POPADANCY);
        authors.add("Сергей Лукьяненко");
        series.add("Дозоры");
        BookPOJO dozor = book("Сергей Лукьяненко", "Ночной дозор", MIXED, null);
        dozor.setSeries("Дозоры (1)");
        assertNotNull(rules().reason(dozor));
        assertNull(rules().forListing("Лукьяненко Сергей").reason(book("Сергей Лукьяненко", "Черновик", MIXED, null)));
        assertNull(rules().forListing("Дозоры").reason(dozor));
        assertNull(rules().forListing(MIXED).reason(genre(MIXED)));
        assertNull(rules().forListing("Научная фантастика").reason(genre(MIXED)));
        assertNull("another spelling on the author's page",
                rules().forListing("Лукьяненко").reason(book("Сергей Лукьяненко", "Черновик", MIXED, null)));
        // the other topics stay hidden there
        assertEquals(Topic.POPADANCY, rules().forListing(MIXED).reason(book("А. Б.", "Попаданец", MIXED, null)).topic);
        HideRules rules = rules();
        assertSame(rules, rules.forListing(""));
        assertSame(rules, rules.forListing(null));
        books.add(HideRules.book(dozor));
        assertEquals(HideRules.Kind.BOOK, rules().forListing("Дозоры").reason(dozor).kind);
    }

    @Test
    public void aSearchAsksForWhatItNames() {
        topics.add(Topic.SF_FANTASY);
        authors.add("Артур Конан Дойл");
        series.add("Ийон Тихий");
        words.add("вампир");
        BookPOJO abyss = book("Артур Конан Дойль", "Маракотова бездна", null, null);
        abyss.setSeries("Маракотова бездна");
        assertEquals("the author is not asked for, only a title that is a series on this site too",
                HideRules.Kind.AUTHOR, rules().forSearch("маракотова бездна").reason(abyss).kind);
        assertNull(rules().forListing("Маракотова бездна").reason(abyss));
        assertNull(rules().forSearch("конан дойл").reason(abyss));

        BookPOJO diaries = book("Станислав Лем", "Звёздные дневники", null, null);
        diaries.setSeries("Ийон Тихий (1)");
        assertEquals(HideRules.Kind.SERIES, rules().forSearch("звёздные дневники").reason(diaries).kind);
        assertNull(rules().forSearch("ийон тихий").reason(diaries));
        diaries.setGenre(MIXED);
        assertEquals(HideRules.Kind.GENRE, rules().forSearch("ийон тихий").reason(diaries).kind);
        assertNull("an author asked for by name, whatever the genre", rules().forSearch("сергей лукьяненко")
                .reason(book("Сергей Лукьяненко", "Черновик", MIXED, null)));

        BookPOJO vampires = book("А. Б.", "Вампиры в городе", null, null);
        assertEquals(HideRules.Kind.WORD, kind(vampires));
        assertNull(rules().forSearch("про вампиров").reason(vampires));
        assertNotNull(rules().forSearch("город").reason(vampires));
        HideRules rules = rules();
        assertSame(rules, rules.forSearch(" "));
    }

    @Test
    public void oneSiteTellsTheOthersInASearch() {
        topics.add(Topic.POPADANCY);
        BookPOJO vague = book("Иван Петров", "Назад в СССР", MIXED, null);
        BookPOJO exact = book("Петров Иван", "Назад в СССР", "Попаданцы", null);
        assertNull(rules().reason(vague));
        assertEquals(Topic.POPADANCY, rules().reason(Arrays.asList(vague, exact)).topic);
        keptBooks.add(HideRules.book(vague));
        assertNull(rules().reason(Arrays.asList(vague, exact)));
        assertNull(rules().reason(Collections.singletonList(exact)));
    }

    // ---------------------------------------------------------------- the stored lists

    @Test
    public void listsSurviveAsText() {
        List<String> list = HiddenBooks.with(new ArrayList<>(), HiddenBooks.AUTHORS, " Сергей   Лукьяненко\n");
        list = HiddenBooks.with(list, HiddenBooks.AUTHORS, "Анна Старобинец");
        assertEquals(Arrays.asList("Сергей Лукьяненко", "Анна Старобинец"), HiddenBooks.entries(String.join("\n", list)));
        // the same person once, however spelled; an empty entry never
        assertEquals(Arrays.asList("Анна Старобинец", "Лукьяненко Сергей"),
                HiddenBooks.with(list, HiddenBooks.AUTHORS, "Лукьяненко Сергей"));
        assertEquals(list, HiddenBooks.with(list, HiddenBooks.AUTHORS, " — "));
        assertEquals(Collections.singletonList("Анна Старобинец"),
                HiddenBooks.without(list, HiddenBooks.AUTHORS, "Лукьяненко Сергей"));
        assertTrue(HiddenBooks.entries("").isEmpty());
        List<String> eras = HiddenBooks.with(new ArrayList<>(), HiddenBooks.ERAS, "RU 1991-");
        eras = HiddenBooks.with(eras, HiddenBooks.ERAS, HideRules.UNKNOWN);
        assertEquals("the same rule once", Arrays.asList(HideRules.UNKNOWN, "RU 1991-"),
                HiddenBooks.with(eras, HiddenBooks.ERAS, "RU 1991-"));
        assertEquals("a rule that hides everything is none", eras, HiddenBooks.with(eras, HiddenBooks.ERAS, Era.ANY.key()));
        assertEquals(Collections.singletonList("RU 1991-"),
                HiddenBooks.without(eras, HiddenBooks.ERAS, HideRules.UNKNOWN));

        String entry = HideRules.book(book("Станислав Лем", "Солярис", null, null));
        assertEquals(Collections.singletonList(entry), HiddenBooks.entries(
                String.join("\n", HiddenBooks.with(new ArrayList<>(), HiddenBooks.BOOKS, entry))));
        assertEquals(Collections.singletonList("Дозоры"),
                HiddenBooks.with(new ArrayList<>(), HiddenBooks.SERIES, "Дозоры (2)"));
    }

    @Test
    public void topicsSurviveAsText() {
        Set<Topic> chosen = EnumSet.of(Topic.FANTASY, Topic.POPADANCY, Topic.BOYAR);
        assertEquals(chosen, HiddenBooks.topics(HiddenBooks.join(chosen)));
        assertEquals("FANTASY,POPADANCY,BOYAR", HiddenBooks.join(chosen));
        assertEquals(EnumSet.of(Topic.LITRPG), HiddenBooks.topics("LITRPG,FROM_A_LATER_VERSION"));
        assertTrue(HiddenBooks.topics("").isEmpty());
    }

    private static BookPOJO read(String author, String title, String reader) {
        BookPOJO book = book(author, title, "Детективы", null);
        book.setArtist(reader);
        return book;
    }

    /** A reader hides the recording: however the name is written, any of several voices, even a favourite author's. */
    @Test
    public void aReaderHidesTheRecordingsOfThatVoice() {
        readers.add("Кириллов Игорь");
        assertEquals(HideRules.Kind.READER, kind(read("Иван Петров", "Дорога", "Игорь Кириллов")));
        assertEquals(HideRules.Kind.READER, kind(read("Иван Петров", "Дорога", "Игорь Леонидович Кириллов")));
        assertEquals("Кириллов Игорь", rules().reason(read("Иван Петров", "Дорога", "Игорь Кириллов")).entry);
        assertEquals(HideRules.Kind.READER, kind(read("Иван Петров", "Дорога", "Анна Смирнова, Игорь Кириллов")));
        assertNull(kind(read("Иван Петров", "Дорога", "Олег Кириллов")));
        assertNull("the author of that name is another person", kind(read("Игорь Кириллов", "Воспоминания", "Анна Смирнова")));
        assertNull(kind(read("Иван Петров", "Дорога", null)));

        keptAuthors.add("Иван Петров");
        favorites.add("Станислав Лем");
        assertEquals(HideRules.Kind.READER, kind(read("Иван Петров", "Дорога", "Игорь Кириллов")));
        assertEquals(HideRules.Kind.READER, kind(read("Станислав Лем", "Солярис", "Игорь Кириллов")));
        keptBooks.add(HideRules.book(read("Станислав Лем", "Солярис", null)));
        assertNull("the book is always shown", kind(read("Станислав Лем", "Солярис", "Игорь Кириллов")));
    }

    /** What is wrong with the work itself is told first: another recording of it would be hidden too. */
    @Test
    public void theWorksOwnReasonComesBeforeItsReader() {
        readers.add("Игорь Кириллов");
        topics.add(Topic.DETECTIVE);
        BookPOJO book = read("Иван Петров", "Дорога", "Игорь Кириллов");
        assertEquals(HideRules.Kind.GENRE, kind(book));
        assertTrue(!rules().isMuted(book));
        topics.clear();
        assertTrue(rules().isMuted(book));
    }

    @Test
    public void aReadersOwnPageShowsTheReader() {
        readers.add("Игорь Кириллов");
        BookPOJO book = read("Иван Петров", "Дорога", "Игорь Кириллов");
        assertNull(rules().forListing("Кириллов Игорь").reason(book));
        assertNotNull(rules().forListing("Иван Петров").reason(book));
        assertNotNull(rules().forListing("Детективы").reason(book));
        book.setSeries("Дороги (3)");
        assertNull("a series is shown whole", rules().forListing("Дороги").reason(book));
    }

    /** A work found in several recordings is hidden by a reader only when nobody else reads it. */
    @Test
    public void anotherRecordingKeepsTheWork() {
        readers.add("Игорь Кириллов");
        BookPOJO unwanted = read("Станислав Лем", "Солярис", "Игорь Кириллов");
        BookPOJO other = read("Станислав Лем", "Солярис", "Александр Клюквин");
        assertNull(rules().reason(Arrays.asList(unwanted, other)));
        assertNull(rules().reason(Arrays.asList(other, unwanted)));
        assertEquals(HideRules.Kind.READER, rules().reason(Arrays.asList(unwanted, unwanted)).kind);
        words.add("солярис");
        assertEquals(HideRules.Kind.WORD, rules().reason(Arrays.asList(unwanted, other)).kind);
        keptAuthors.add("Станислав Лем");
        assertNull("kept, in the other voice", rules().reason(Arrays.asList(unwanted, other)));
        assertEquals(HideRules.Kind.READER, rules().reason(Collections.singletonList(unwanted)).kind);
    }

    private static BookPOJO inSeries(String author, String title, String series) {
        BookPOJO book = book(author, title, null, null);
        book.setSeries(series);
        return book;
    }

    private static HideRules.Kind kind(HideRules.Reason reason) {
        return reason == null ? null : reason.kind;
    }

    @Test
    public void aBookIsFoundHoweverItsAuthorIsWritten() {
        books.add(HideRules.book(book("Станислав Лем", "Солярис", null, null)));
        for (String author : new String[] {"Станислав Лем", "Лем Станислав", "С. Лем", "Лем С.", "Лем",
                "Станислав Герман Лем", "Аркадий Стругацкий, Станислав Лем"}) {
            assertEquals(author, HideRules.Kind.BOOK, kind(book(author, "Солярис (радиоспектакль)", null, null)));
        }
        for (String author : new String[] {"Андрей Лем", "А. Лем", "Станислав Лемешев", null, ""}) {
            assertNull(author, kind(book(author, "Солярис", null, null)));
        }
        assertNull(kind(book("Станислав Лем", "Эдем", null, null)));
        books.clear();
        books.add(HideRules.book(book(null, "Репка", null, null)));
        assertEquals(HideRules.Kind.BOOK, kind(book("", "Репка", null, null)));
        assertNull(kind(book("Иван Петров", "Репка", null, null)));
    }

    @Test
    public void theCloserSpellingOfABookDecides() {
        books.add(HideRules.book(book("С. Лем", "Солярис", null, null)));
        keptBooks.add(HideRules.book(book("Станислав Лем", "Солярис", null, null)));
        assertNull(kind(book("Лем Станислав", "Солярис", null, null)));
        assertEquals(HideRules.Kind.BOOK, kind(book("Лем С.", "Солярис", null, null)));
        // the book is always shown from now on: it leaves the other list in any spelling
        assertTrue(HiddenBooks.withoutOpposite(books, HiddenBooks.BOOKS, keptBooks.get(0)).isEmpty());
        assertEquals(books, HiddenBooks.withoutOpposite(books, HiddenBooks.BOOKS,
                HideRules.book(book("Станислав Лем", "Эдем", null, null))));
    }

    /** Only one of the sites names the series, and the author is a favourite: the series is hidden all the same. */
    @Test
    public void aFavouriteAuthorDoesNotBringAHiddenSeriesBack() {
        favorites.add("Станислав Лем");
        series.add("Ийон Тихий");
        BookPOJO named = inSeries("Станислав Лем", "Звёздные дневники", "Ийон Тихий (1)");
        BookPOJO plain = book("Станислав Лем", "Звёздные дневники", null, null);
        assertEquals(HideRules.Kind.SERIES, kind(rules().reason(Arrays.asList(named, plain))));
        assertEquals(HideRules.Kind.SERIES, kind(rules().reason(Arrays.asList(plain, named))));
        topics.add(Topic.SF);
        BookPOJO sf = book("С. Лем", "Эдем", "Фантастика", null);
        assertNull("but a genre is forgiven", rules().reason(Arrays.asList(sf, book("Станислав Лем", "Эдем", null, null))));
        keptBooks.add(HideRules.book(plain));
        assertNull("a book always shown is stronger", rules().reason(Arrays.asList(named, plain)));
    }

    /** Like a favourite author, a favourite reader is stronger than what a book is about, not than what is hidden by name. */
    @Test
    public void aFavouriteReaderPassesTheFilter() {
        List<String> favoriteReaders = new ArrayList<>();
        HideRules.Favorites favourites = new HideRules.Favorites() {
            @Override
            public boolean has(String author) {
                return favorites.contains(author);
            }

            @Override
            public boolean hasReader(String reader) {
                return favoriteReaders.contains(reader);
            }
        };
        topics.add(Topic.SF);
        words.add("маг");
        BookPOJO read = book("Иван Петров", "Маг", "Фантастика", null);
        read.setArtist("Мария Иванова, Олег Кашин");
        BookPOJO another = book("Иван Петров", "Маг", "Фантастика", null);
        another.setArtist("Пётр Сидоров");
        java.util.function.Supplier<HideRules> rules = () -> new HideRules(topics, authors, readers, series, books, words,
                keptAuthors, keptBooks, favourites);
        assertEquals(HideRules.Kind.WORD, kind(rules.get().reason(read)));
        favoriteReaders.add("Олег Кашин");
        assertNull(rules.get().reason(read));
        assertTrue("in his news as well", !rules.get().hidesNews(FavoritePeople.READER, read));
        assertEquals(HideRules.Kind.WORD, kind(rules.get().reason(another)));
        assertNull("one of the recordings is his", rules.get().reason(Arrays.asList(another, read)));
        authors.add("Иван Петров");
        assertEquals(HideRules.Kind.AUTHOR, kind(rules.get().reason(read)));
        assertEquals(HideRules.Kind.AUTHOR, kind(rules.get().reason(Arrays.asList(another, read))));
        authors.clear();
        books.add(HideRules.book(read));
        assertEquals(HideRules.Kind.BOOK, kind(rules.get().reason(read)));
    }

    /** The new books of those followed: what is hidden by name is, the genre and the words are forgiven to an author. */
    @Test
    public void theNewsOfThoseFollowed() {
        int author = FavoritePeople.AUTHOR, reader = FavoritePeople.READER, ofSeries = FavoritePeople.SERIES;
        favorites.add("Станислав Лем");
        BookPOJO tichy = inSeries("Станислав Лем", "Звёздные дневники", "Ийон Тихий (1)");
        tichy.setArtist("Игорь Кириллов");
        for (int kind : FavoritePeople.KINDS) {
            assertTrue(!rules().hidesNews(kind, tichy));
        }
        books.add(HideRules.book(tichy));
        for (int kind : FavoritePeople.KINDS) {
            assertTrue(rules().hidesNews(kind, tichy));
        }
        books.clear();
        series.add("Ийон Тихий");
        assertTrue(rules().hidesNews(author, tichy));
        series.clear();
        readers.add("Игорь Кириллов");
        assertTrue(rules().hidesNews(author, tichy));
        assertTrue(rules().hidesNews(ofSeries, tichy));

        BookPOJO other = inSeries("Иван Петров", "Маг", "Дороги (1)");
        other.setArtist("Игорь Кириллов");
        words.add("маг");
        assertTrue("both the word and the reader", rules().hidesNews(author, other));
        readers.clear();
        assertTrue(!rules().hidesNews(author, other));
        assertTrue(!rules().hidesNews(ofSeries, other));
        assertTrue("a reader reads everything", rules().hidesNews(reader, other));
        authors.add("Иван Петров");
        assertTrue(rules().hidesNews(author, other));
        assertTrue("a co-author of a followed series", !rules().hidesNews(ofSeries, other));
        assertTrue(!rules().hidesByName(other));
    }

    private HideRules listened(BookPOJO... listened) {
        Set<String> urls = new HashSet<>();
        List<BookTitle> titles = new ArrayList<>();
        for (BookPOJO book : listened) {
            BookTitle title = new BookTitle();
            title.urlBook = book.getUrl();
            title.name = book.getName();
            title.author = book.getAutor();
            urls.add(title.urlBook);
            titles.add(title);
        }
        return new HideRules(rules(), new ListenedBooks(urls, titles));
    }

    private static BookPOJO at(String url, BookPOJO book) {
        book.setUrl(url);
        return book;
    }

    @Test
    public void aBookListenedToIsHiddenOnEverySite() {
        BookPOJO solaris = at("https://akniga.org/solaris", inSeries("Станислав Лем", "Солярис", "Планеты (1)"));
        BookPOJO tales = at("https://staroeradio.ru/audio/1", book("", "Сказки", null, null));
        HideRules rules = listened(solaris, tales);
        assertEquals(HideRules.Kind.LISTENED, kind(rules.reason(solaris)));
        BookPOJO copy = at("https://knigavuhe.org/book/solaris/", book("Лем С.", "Солярис (спектакль)", null, null));
        assertEquals(HideRules.Kind.LISTENED, kind(rules.reason(copy)));
        assertEquals(HideRules.Kind.LISTENED, kind(rules.reason(Arrays.asList(copy, at("https://a/1",
                book("Станислав Лем", "Солярис", null, null))))));
        assertNull(kind(rules.reason(at("https://a/2", book("Станислав Лем", "Эдем", null, null)))));
        assertNull("another volume", kind(rules.reason(at("https://a/3", book("Станислав Лем", "Солярис. Том 2", null, null)))));
        assertEquals(HideRules.Kind.LISTENED, kind(rules.reason(tales)));
        assertNull("a title of nobody says nothing", kind(rules.reason(at("https://a/4", book("", "Сказки", null, null)))));

        assertNull("a series is shown whole", kind(rules.forListing("Планеты").reason(solaris)));
        assertEquals(HideRules.Kind.LISTENED, kind(rules.forListing("Станислав Лем").reason(solaris)));
        assertTrue(rules.hidesByName(solaris));
        assertTrue(!rules.isEmpty());

        favorites.add("Станислав Лем");
        assertEquals("whoever wrote it", HideRules.Kind.LISTENED, kind(listened(solaris).reason(solaris)));
        keptBooks.add(HideRules.book(solaris));
        assertNull(kind(listened(solaris).reason(solaris)));
        assertTrue(new HideRules(HideRules.NONE, ListenedBooks.NONE).isEmpty());
    }
}
