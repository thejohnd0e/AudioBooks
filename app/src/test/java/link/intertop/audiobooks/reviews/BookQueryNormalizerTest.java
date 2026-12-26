package link.intertop.audiobooks.reviews;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BookQueryNormalizerTest {

    @Test
    public void cleanTitleStripsAudiobookNoiseAndTrailingVolumes() {
        assertEquals("Пикник на обочине",
                BookQueryNormalizer.cleanTitle("Пикник на обочине (читает Николай Савицкий)"));
        assertEquals("Ведьмак",
                BookQueryNormalizer.cleanTitle("Ведьмак [Аудиокнига, MP3]"));
        assertEquals("Хроники Черного Отряда",
                BookQueryNormalizer.cleanTitle("Хроники Черного Отряда. Книга 1"));
        assertEquals("Дюна",
                BookQueryNormalizer.cleanTitle("Дюна — Том II"));
        assertEquals("1984",
                BookQueryNormalizer.cleanTitle("1984"));
    }

    @Test
    public void cleanAuthorStripsEtAl() {
        assertEquals("Аркадий Стругацкий",
                BookQueryNormalizer.cleanAuthor("Аркадий Стругацкий и др."));
        assertEquals("Иван Иванов",
                BookQueryNormalizer.cleanAuthor("Иван Иванов, et al."));
    }

    @Test
    public void buildQueryCombinesCleanedFields() {
        assertEquals("Пикник на обочине Стругацкие",
                BookQueryNormalizer.buildQuery("Пикник на обочине (читает Иванов)", "Стругацкие"));
        assertEquals("Пикник на обочине",
                BookQueryNormalizer.buildQuery("Пикник на обочине", ""));
    }

    @Test
    public void scoreMatchDistinguishesExactMatchFromUnrelated() {
        double good = BookQueryNormalizer.scoreMatch(
                "Пикник на обочине (Аудиокнига)",
                "Аркадий и Борис Стругацкие",
                "Пикник на обочине",
                "Аркадий и Борис Стругацкие");
        double yoVariant = BookQueryNormalizer.scoreMatch(
                "Чёрный отряд",
                "Глен Кук",
                "Черный отряд",
                "Глен Кук");
        double wrong = BookQueryNormalizer.scoreMatch(
                "Пикник на обочине",
                "Стругацкие",
                "Война и мир",
                "Лев Толстой");

        assertTrue("Expected high score, got " + good, good > 0.9);
        assertTrue("Expected yo/ye match, got " + yoVariant, yoVariant > 0.9);
        assertEquals(0.0, wrong, 0.0001);
    }

    @Test
    public void aBookOfAnotherAuthorIsNoMatchHoweverItsTitleReads() {
        String title = "Внутренняя комната";
        assertEquals(0.0, BookQueryNormalizer.scoreMatch(title, "Эйкман Роберт", title, "Дж. С. Флетчер"), 0.0001);
        assertTrue(BookQueryNormalizer.scoreMatch(title, "Эйкман Роберт", title, "Роберт Эйкман") > 0.9);
        assertTrue("another spelling", BookQueryNormalizer.scoreMatch(title, "Р. Айкман", title, "Роберт Эйкман") > 0.6);
        assertTrue("nobody is named", BookQueryNormalizer.scoreMatch("Русские сказки", "Народное творчество",
                "Русские сказки", "Афанасьев Александр") > 0.6);
        assertTrue(BookQueryNormalizer.scoreMatch("Гуси-лебеди", "Народное творчество", "Гуси-лебеди", "") > 0.9);
        assertEquals("a film or an article", 0.0, BookQueryNormalizer.scoreMatch(title, "Эйкман Роберт", title, ""), 0.0001);
        assertTrue(BookQueryNormalizer.scoreMatch("Русские сказки", "", "Русские сказки", "Афанасьев Александр") > 0.9);
    }
}
