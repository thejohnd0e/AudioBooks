package link.intertop.audiobooks.policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import link.intertop.audiobooks.policy.AuthorArticles.Author;
import org.junit.BeforeClass;
import org.junit.Test;

/** The real tables of the app: whose article a name leads to. */
public class AuthorArticlesTest {

    private static AuthorFacts sFacts;
    private static AuthorArticles sArticles;

    @BeforeClass
    public static void read() throws IOException {
        try (InputStream facts = new FileInputStream("src/main/assets/people/authors.bin");
             InputStream articles = new FileInputStream("src/main/assets/people/articles.bin")) {
            sFacts = AuthorFacts.of(facts);
            sArticles = AuthorArticles.of(articles);
        }
    }

    private static List<Author> of(String authors) {
        return sArticles.of(sFacts, authors, "");
    }

    private static void page(int page, String years, String... spellings) {
        for (String name : spellings) {
            List<Author> found = of(name);
            assertEquals(name, 1, found.size());
            assertEquals(name, page, found.get(0).page);
            assertEquals(name, years, found.get(0).years());
        }
    }

    @Test
    public void everySpellingLeadsToTheArticle() {
        page(45139, "1860–1904", "Антон Чехов", "Чехов Антон", "Чехов Антон Павлович", "Антон Павлович Чехов");
        assertTrue(of("Антон Чехов").get(0).photo);
        assertEquals(1, of("Стивен Кинг").size());
        assertEquals(1, of("Говард Лавкрафт").size());
        assertEquals(1, of("Эйкман Роберт").size());
        assertEquals("the living", "род. 1955", of("Владимир Сорокин").get(0).years());
    }

    @Test
    public void theAuthorsOfOneBookComeOneByOne() {
        List<Author> both = of("Стругацкий Аркадий, Стругацкий Борис");
        assertEquals(2, both.size());
        assertEquals("1925–1991", both.get(0).years());
        assertEquals("1933–2012", both.get(1).years());
        List<Author> one = of("Аркадий и Борис Стругацкие");
        assertEquals(2, one.size());
        assertEquals(both.get(0).page, one.get(0).page);
        assertEquals(both.get(1).page, one.get(1).page);
        assertEquals(Arrays.asList("Аркадий Стругацкий", "Борис Стругацкий"),
                AuthorArticles.names("Аркадий и Борис Стругацкие"));
        assertEquals(Arrays.asList("Стругацкий Аркадий", "Стругацкий Борис"),
                AuthorArticles.names("Стругацкие Аркадий и Борис"));
        assertEquals(2, of("Стругацкие Аркадий и Борис").size());
        assertEquals("not a surname of two", Arrays.asList("Олие Ольга", "Рина Гиппиус"),
                AuthorArticles.names("Олие Ольга, Рина Гиппиус"));
        assertEquals(Arrays.asList("Ахдие Рене"), AuthorArticles.names("Ахдие Рене"));
    }

    @Test
    public void noArticleNoBlock() {
        for (String name : new String[] {"Веагур Алекс", "", null, "Неизвестен", "Сборник", "Разные авторы",
                "Чехов", "Народное творчество"}) {
            assertTrue(name + "", of(name).isEmpty());
        }
        assertTrue("a collection", of("Антон Чехов, Стивен Кинг, Говард Лавкрафт, Роберт Эйкман, Владимир Сорокин")
                .isEmpty());
        assertFalse(of("Антон Чехов, Веагур Алекс").isEmpty());
    }
}
