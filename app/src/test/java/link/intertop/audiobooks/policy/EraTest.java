package link.intertop.audiobooks.policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.search.Topic;
import org.junit.BeforeClass;
import org.junit.Test;

/** On the table of the app itself: the names are written as the sites write them. */
public class EraTest {

    private static final Era XIX = new Era(1801, 1900, null);
    private static final Era MODERN_RUSSIAN = new Era(1991, Era.MAX, Country.RU);

    private static AuthorFacts facts;

    @BeforeClass
    public static void load() throws Exception {
        try (InputStream in = new FileInputStream(new File("src/main/assets/people/authors.bin"))) {
            facts = AuthorFacts.of(in);
        }
    }

    private static Era.Answer answer(Era era, String author, String title) {
        return era.of(facts, author, title).answer;
    }

    private static void all(Era era, Era.Answer answer, String... authors) {
        for (String author : authors) {
            assertEquals(author, answer, answer(era, author, null));
        }
    }

    @Test
    public void namesAreFoundAsTheSitesWriteThem() {
        for (String name : new String[] {"Антон Павлович Чехов", "Чехов Антон", "Чехов Антон Павлович", "Антон Чехов"}) {
            AuthorFacts.Person chekhov = facts.person(name);
            assertNotNull(name, chekhov);
            assertEquals(1860, chekhov.born);
            assertEquals(1904, chekhov.died);
            assertEquals(Country.RU.bit(), chekhov.countries);
        }
        assertEquals(1859, facts.person("Артур Конан Дойль").born);
        assertEquals(1859, facts.person("Дойл Артур Конан").born);
        assertEquals(1809, facts.person("Эдгар По").born);
        assertEquals("one of the two brothers", 1933, facts.person("Борис Стругацкие").born);
        assertEquals("told apart by the patronymic only when a site writes it", 1883,
                facts.person("Толстой Алексей Николаевич").born);
        assertEquals(1817, facts.person("Алексей Константинович Толстой").born);
        assertNull(facts.person("Сапфир Олег"));
        assertNull(facts.person("Неизвестен"));
        assertNull(facts.person(""));
        assertNull(facts.person(null));
    }

    @Test
    public void theNineteenthCentury() {
        all(XIX, Era.Answer.YES, "Чехов Антон", "Достоевский Фёдор", "Лев Толстой", "Гоголь Николай", "Чарльз Диккенс",
                "Дюма Александр", "Жюль Верн", "Эдгар По", "Виктор Гюго", "Пушкин Александр Сергеевич");
        all(XIX, Era.Answer.NO, "Булгаков Михаил", "Стивен Кинг", "Агата Кристи", "Вольтер", "Пелевин Виктор", "Бунин Иван");
        all(XIX, Era.Answer.UNKNOWN, "Сапфир Олег", "Неизвестен", "");
    }

    @Test
    public void theYearOfTheBookIsStrongerThanTheAuthorsLife() {
        assertEquals(Era.Answer.NO, answer(XIX, "Артур Конан Дойль", null));
        assertEquals(Era.Answer.YES, answer(XIX, "Артур Конан Дойль", "Этюд в багровых тонах"));
        assertEquals("with the author in the title, as some sites have it", Era.Answer.YES,
                answer(XIX, "Дойль Артур Конан", "Дойль Артур Конан - Этюд в багровых тонах"));
        assertEquals(Era.Answer.NO, answer(XIX, "Артур Конан Дойль", "Собака Баскервилей"));
        assertEquals(1902, XIX.of(facts, "Артур Конан Дойль", "Собака Баскервилей").year);
        assertEquals(Era.Answer.YES, answer(XIX, "Уэллс Герберт", "Машина времени (спектакль)"));
    }

    @Test
    public void russianAuthorsOfOurDays() {
        all(MODERN_RUSSIAN, Era.Answer.YES, "Пелевин Виктор", "Лукьяненко Сергей", "Донцова Дарья", "Борис Акунин");
        all(MODERN_RUSSIAN, Era.Answer.NO, "Стивен Кинг", "Чехов Антон", "Аркадий и Борис Стругацкие", "Булгаков Михаил",
                "Кир Булычев");
        assertEquals("any of the authors", Era.Answer.YES, answer(MODERN_RUSSIAN, "Ник Перумов, Сергей Лукьяненко", null));
    }

    @Test
    public void anUnknownAuthorWithARussianNameIsLikelyOfOurDays() {
        for (String author : new String[] {"Сапфир Олег", "Марина Серова", "Молотов Виктор", "Дем Михайлов", "Карелин Сергей",
                "Пучок Перцепций", "Денис Старый", "Аля Алая", "Влад Лей", "Харитон Мамбурин", "Джурич Моран", "Тайниковский",
                "Токсик Саша, Астахов Евгений"}) {
            assertTrue(author, MODERN_RUSSIAN.isLikely(facts, author));
        }
        for (String author : new String[] {"Холт Кэтрин", "Неизвестен", "Автор неизвестен", "Русские народные сказки",
                "Народная сказка", "Билл Ноутон", "Рэндалл Гаррет", "Дж. Р. Уорд", "Solar Shin", "Наомі Вільямс",
                "Різні автори", "Разные авторы", "", null}) {
            assertFalse(author, MODERN_RUSSIAN.isLikely(facts, author));
        }
        Era modern = new Era(1991, Era.MAX, null);
        assertTrue(modern.isLikely(facts, "Холт Кэтрин"));
        assertFalse(modern.isLikely(facts, "Автор неизвестен"));
        assertFalse("nobody unknown is of the past", XIX.isLikely(facts, "Сапфир Олег"));
        assertFalse(new Era(1991, Era.MAX, Country.US).isLikely(facts, "Холт Кэтрин"));
    }

    @Test
    public void aRussianAuthorUnderAForeignNameIsRussian() {
        all(MODERN_RUSSIAN, Era.Answer.YES, "Серж Винтеркей", "Старр Матильда", "Рокс Лили", "Генри Лайон Олди",
                "Максим Кабир", "Марина Дяченко");
        all(XIX, Era.Answer.NO, "Серж Винтеркей");
    }

    private static void from(Country country, String... authors) {
        all(new Era(Era.MIN, Era.MAX, country), Era.Answer.YES, authors);
    }

    @Test
    public void theCountries() {
        from(Country.CO, "Маркес Габриэль Гарсиа", "Габриель Гарсиа Маркес");
        from(Country.AR, "Хорхе Луис Борхес", "Кортасар Хулио");
        from(Country.CZ, "Чапек Карел", "Гашек Ярослав");
        from(Country.AT, "Цвейг Стефан");
        from(Country.IE, "Уайльд Оскар");
        from(Country.CH, "Гессе Герман");
        from(Country.CA, "Сетон-Томпсон Эрнест");
        from(Country.SE, "Астрид Линдгрен");
        from(Country.KG, "Айтматов Чингиз");
        from(Country.DE, "Гауф Вильгельм", "Гёте Иоганн Вольфганг");
        from(Country.CN, "Конфуций", "Лю Цысинь");
        from(Country.OLD, "Аристотель", "Платон", "Гомер");
        from(Country.OTHER, "Ачебе Чинуа");
        String[] russian = {"Булгаков Михаил", "Есенин Сергей", "Платонов Андрей", "Блок Александр", "Чехов Антон"};
        from(Country.RU, russian);
        for (Country other : new Country[] {Country.OTHER, Country.UA, Country.OLD}) {
            all(new Era(Era.MIN, Era.MAX, other), Era.Answer.NO, russian);
        }
        all(new Era(Era.MIN, Era.MAX, Country.AT), Era.Answer.NO, "Чапек Карел", "Гашек Ярослав");
    }

    @Test
    public void theBuilderHasTheSameCountries() throws IOException {
        String builder = new String(Files.readAllBytes(Paths.get("../tools/authors/build_authors.py")), StandardCharsets.UTF_8);
        String states = builder.substring(builder.indexOf("STATES = {"), builder.indexOf("COUNTRIES = "));
        List<String> codes = new ArrayList<>();
        for (Matcher m = Pattern.compile("'([A-Z]{2,5})':").matcher(states); m.find(); ) {
            codes.add(m.group(1));
        }
        List<String> countries = new ArrayList<>();
        for (Country country : Country.values()) {
            countries.add(country.name());
        }
        assertEquals("the order is the bit", codes, countries);
    }

    @Test
    public void aNamesakeOfThePastIsNotBelieved() {
        all(MODERN_RUSSIAN, Era.Answer.UNKNOWN, "Володин Григорий", "Дмитрий Тихонов", "Гончарова Наталья", "Губарев Алексей");
        all(MODERN_RUSSIAN, Era.Answer.NO, "Лейкин Николай", "Алексей Толстой", "Куприн Александр", "Виктор Конецкий",
                "Аверченко Аркадий", "Станислав Родионов");
        assertEquals("a known one does not speak for a whole collection", Era.Answer.UNKNOWN,
                answer(MODERN_RUSSIAN, "Лев Толстой, Денис Старый, Аля Алая", null));
        assertEquals(Era.Answer.NO, answer(MODERN_RUSSIAN, "Говард Лавкрафт, Огест Дерлет", null));
    }

    @Test
    public void anEraIsKeptAsText() {
        for (Era era : new Era[] {XIX, MODERN_RUSSIAN, new Era(Era.MIN, 1800, null), new Era(Era.MIN, Era.MAX, Country.JP),
                new Era(1951, 1990, Country.SE)}) {
            assertEquals(era.key(), era, Era.of(era.key()));
            assertEquals("the thumbs stand where the era is", era,
                    Era.ofStops(era.fromStop(), era.toStop(), era.country));
        }
        assertEquals("RU 1991-", MODERN_RUSSIAN.key());
        for (String text : new String[] {"", null, "?", "* -", "ATLANTIS 1900-", "RU 19911-", "RU"}) {
            assertTrue(text, Era.of(text).isAny());
        }
        for (Era preset : Era.PRESETS) {
            assertEquals(preset, Era.ofStops(preset.fromStop(), preset.toStop(), null));
        }
    }

    // ---------------------------------------------------------------- the rule of «Не показывать»

    private static HideRules rules(List<String> eras, List<String> keptAuthors, String... favorites) {
        List<String> none = Collections.emptyList();
        return new HideRules(EnumSet.noneOf(Topic.class), none, none, none, none, none, eras, facts, keptAuthors, none,
                Arrays.asList(favorites)::contains);
    }

    private static BookPOJO book(String author, String title) {
        BookPOJO book = new BookPOJO();
        book.setAutor(author);
        book.setName(title);
        return book;
    }

    @Test
    public void aRuleHidesAndSaysWhy() {
        List<String> none = Collections.emptyList();
        HideRules rules = rules(Collections.singletonList("RU 1991-"), none);
        assertFalse(rules.isEmpty());
        HideRules.Reason pelevin = rules.reason(book("Пелевин Виктор", "Generation «П»"));
        assertEquals(HideRules.Kind.ERA, pelevin.kind);
        assertEquals("RU 1991-", pelevin.entry);
        assertEquals(1999, pelevin.verdict.year);
        assertEquals(1962, rules.reason(book("Пелевин Виктор", "Книга, которой нет")).verdict.born);
        assertNull(rules.reason(book("Стивен Кинг", "Оно")));
        assertNull(rules.reason(book("Чехов Антон", "Палата № 6")));
        assertNull("unknown authors only when asked for", rules.reason(book("Сапфир Олег", "Идеальный мир")));

        HideRules strict = rules(Arrays.asList("RU 1991-", HideRules.UNKNOWN), none);
        HideRules.Reason unknown = strict.reason(book("Сапфир Олег", "Идеальный мир"));
        assertEquals(HideRules.Kind.ERA, unknown.kind);
        assertNull(unknown.verdict);
        assertNull(strict.reason(book("Холт Кэтрин", "Дом")));
        assertNotNull(strict.reason(book("Дмитрий Тихонов", "Чёрные легенды")));
        assertNull(strict.reason(book(null, "Рождественские сказки народов мира")));
        BookPOJO classic = book("Сапфир Олег", "Повесть");
        classic.setGenre("Классика");
        assertNull("a classic is not of our days", strict.reason(classic));
        for (Provider site : new Provider[] {Provider.STAROE_RADIO, Provider.FOUR_READ}) {
            BookPOJO old = book("Абдуллин А.", "Тринадцатый председатель");
            old.setUrl(site.server + "/book/1");
            assertNull(site.title, strict.reason(old));
        }
    }

    /** The sites have them a letter apart from Wikidata, tools/authors/spellings.txt: they were taken for Russians of our days. */
    @Test
    public void foreignersInTheSitesSpellingAreKnown() {
        HideRules strict = rules(Arrays.asList("RU 1991-", HideRules.UNKNOWN), Collections.emptyList());
        assertNull(strict.reason(book("Александр Лернет-Холениа", "Марс в созвездии Овна")));
        assertNull(strict.reason(book("Пэлем Грэнвил Вудхаус", "Дживс, вы — гений!")));
        assertNull(strict.reason(book("Кронин Арчибальд", "Цитадель")));
        assertEquals(1897, facts.person("Лернет-Холениа Александр").born);
        assertEquals("another person, not a spelling of Воликов", HideRules.Kind.ERA,
                strict.reason(book("Голиков Сергей", "Повесть")).kind);
    }

    @Test
    public void favouritesAndTheOpenedAuthorStay() {
        List<String> era = Collections.singletonList("RU 1991-");
        assertNull(rules(era, Collections.singletonList("Виктор Пелевин")).reason(book("Пелевин Виктор", "Омон Ра")));
        assertNull(rules(era, new ArrayList<>(), "Пелевин Виктор").reason(book("Пелевин Виктор", "Омон Ра")));
        HideRules rules = rules(era, new ArrayList<>());
        assertNull(rules.forListing("Пелевин Виктор").reason(book("Пелевин Виктор", "Омон Ра")));
        assertNotNull(rules.forListing("Пелевин Виктор").reason(book("Лукьяненко Сергей", "Ночной Дозор")));
        assertNull(rules.forSearch("пелевин").reason(book("Пелевин Виктор", "Омон Ра")));
    }

    @Test
    public void theUnknownMarkAloneHidesNothing() {
        assertTrue(rules(Collections.singletonList(HideRules.UNKNOWN), new ArrayList<>()).isEmpty());
    }
}
