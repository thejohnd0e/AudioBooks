package link.intertop.audiobooks.reviews;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Test;

public class PenNamesTest {

    /** Fantlab's own answer to "Роберт Гэлбрейт" (26.12.2026), shortened. */
    private static final String ROWLING = "{\"matches\":[{\"autor_id\":131,\"rusname\":\"Дж. К. Роулинг\",\"name\":\"J. K. Rowling\","
            + "\"pseudo_names\":\"Роберт Гелбрейт, Robert Galbraith, Роберт Гэлбрейт, Джоан Кэтлин Роулинг\"}]}";

    private final PenNames.Loader mLoader = PenNames.sLoader;
    private final List<String> mAsked = new ArrayList<>();

    @After
    public void restoreLoader() {
        PenNames.sLoader = mLoader;
    }

    @Test
    public void namesOfTheAuthorWhoBearsThisOne() {
        assertEquals(Arrays.asList("Дж. К. Роулинг", "J. K. Rowling", "Роберт Гелбрейт", "Robert Galbraith", "Джоан Кэтлин Роулинг"),
                PenNames.parse(ROWLING, "Гэлбрейт Роберт"));
        assertEquals(Collections.emptyList(), PenNames.parse(ROWLING, "Роберт Эйкман"));
        assertEquals(Collections.emptyList(), PenNames.parse("{\"matches\":[]}", "Роберт Эйкман"));
    }

    /** The book of a pen name is found under the real one, and the other way round; a namesake is not taken. */
    @Test
    public void aBookIsFoundUnderAnyNameOfItsAuthor() {
        PenNames.sLoader = url -> {
            mAsked.add(url);
            if (mAsked.size() == 1) {
                throw new IOException("no network yet");
            }
            return ROWLING;
        };
        String real = "Дж. К. Роулинг";
        assertEquals("Зов кукушки", fantlab("Зов кукушки", real, "Дж. К. Роулинг"));
        assertNull("no such title", fantlab("Солярис", real, "Гэлбрейт Роберт (1)"));
        assertTrue("nobody was asked", mAsked.isEmpty());

        assertNull(fantlab("Зов кукушки", real, "Гэлбрейт Роберт"));
        assertEquals("asked again after a failure", "Зов кукушки", fantlab("Зов кукушки", real, "Гэлбрейт Роберт"));
        assertEquals("Зов кукушки", fantlab("Зов кукушки", real, "Гэлбрейт Роберт"));
        assertEquals("and remembered", 2, mAsked.size());
        assertTrue(mAsked.get(1), mAsked.get(1).startsWith("https://api.fantlab.ru/search-autors?q="));

        assertEquals("Зов кукушки", fantlab("Зов кукушки", "Роберт Гэлбрейт", "Роулинг Джоан"));
        assertEquals("in another alphabet", "Зов кукушки", fantlab("Зов кукушки", "Robert Galbraith", "Роулинг Джоан"));
        assertNull("somebody else's", fantlab("Зов кукушки", "Вальдраут Левин", "Роулинг Джоан"));
        assertNull(fantlab("Зов кукушки", "Alex St", "Роулинг Джоан"));
    }

    /** The title of the only book Fantlab found, {@code owner}'s, when it is the one looked for. */
    private static String fantlab(String title, String owner, String author) {
        String json = "{\"matches\":[{\"work_id\":465043,\"rusname\":\"Зов кукушки\",\"all_autor_rusname\":\"" + owner + "\"}]}";
        FantlabReviewSource.SearchHit hit = PenNames.find(author, name -> FantlabReviewSource.parseSearch(json, title, name));
        return hit == null ? null : hit.title;
    }
}
