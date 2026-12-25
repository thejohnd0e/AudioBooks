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
}
