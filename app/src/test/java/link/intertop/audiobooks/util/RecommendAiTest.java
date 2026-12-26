package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.search.Topic;
import link.intertop.audiobooks.util.RecommendAi.InputBook;
import link.intertop.audiobooks.util.RecommendAi.Item;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import org.junit.Test;

public class RecommendAiTest {

    @Test
    public void mergeDeduplicatesByUrlMirrorAndNormalizedTitleAuthor() {
        List<InputBook> favs = Arrays.asList(
                new InputBook("https://baza-knig.ink/fant/1-dyuna.html", "Герберт Фрэнк — Дюна", "Герберт Фрэнк"),
                new InputBook("https://akniga.org/book/2-solyaris", "Солярис", "Станислав Лем")
        );
        List<InputBook> fins = Arrays.asList(
                // same book on canonical host -> merged into favs[0]
                new InputBook("https://baza-knig.top/fant/1-dyuna.html", "Дюна", "Герберт Фрэнк"),
                // same book on another site (yo vs e, spacing) -> merged into favs[1]
                new InputBook("https://knigavuhe.org/book/99-solyaris/", "Солярис", "  Станислав   Лем "),
                // distinct finished book
                new InputBook("https://akniga.org/book/3-piknik", "Пикник на обочине", "Стругацкие")
        );

        List<Item> merged = RecommendAi.merge(favs, fins);
        assertEquals(3, merged.size());

        Item dune = merged.get(0);
        assertEquals("Дюна", dune.title);
        assertEquals("Герберт Фрэнк", dune.author);
        assertTrue(dune.inFavorite);
        assertTrue(dune.inFinished);

        Item solaris = merged.get(1);
        assertEquals("Солярис", solaris.title);
        assertTrue(solaris.inFavorite);
        assertTrue(solaris.inFinished);

        Item picnic = merged.get(2);
        assertFalse(picnic.inFavorite);
        assertTrue(picnic.inFinished);
    }

    @Test
    public void defaultSourcesPreferFavoritesAndFallbackToFinished() {
        List<Item> favOnly = Collections.singletonList(new Item("1", "Дюна", "Герберт", true, false));
        assertEquals(true, RecommendAi.defaultSources(favOnly)[0]);
        assertEquals(false, RecommendAi.defaultSources(favOnly)[1]);

        List<Item> finOnly = Collections.singletonList(new Item("2", "Пикник", "Стругацкие", false, true));
        assertEquals(false, RecommendAi.defaultSources(finOnly)[0]);
        assertEquals(true, RecommendAi.defaultSources(finOnly)[1]);

        List<Item> empty = Collections.emptyList();
        assertEquals(false, RecommendAi.defaultSources(empty)[0]);
        assertEquals(false, RecommendAi.defaultSources(empty)[1]);
    }

    @Test
    public void visibleReturnsEachMatchingBookOnce() {
        List<Item> merged = RecommendAi.merge(
                Collections.singletonList(new InputBook("https://akniga.org/1", "Дюна", "Герберт")),
                Arrays.asList(
                        new InputBook("https://akniga.org/1", "Дюна", "Герберт"),
                        new InputBook("https://akniga.org/2", "Пикник", "Стругацкие")
                ));
        assertEquals(1, RecommendAi.visible(merged, true, false).size());
        assertEquals(2, RecommendAi.visible(merged, false, true).size());
        assertEquals(2, RecommendAi.visible(merged, true, true).size());
    }

    @Test
    public void buildPromptFormatsOnlySelectedSourcesAndOmitsMetadata() {
        List<Item> items = Arrays.asList(
                new Item("1", "Дюна", "Фрэнк Герберт", true, true),
                new Item("2", "Безымянный рассказ", "", false, true)
        );

        String favPrompt = RecommendAi.buildPrompt(items, true, false);
        assertTrue(favPrompt.contains("В избранное я добавил: Фрэнк Герберт — «Дюна»."));
        assertFalse(favPrompt.contains("До конца я дослушал:"));

        String finPrompt = RecommendAi.buildPrompt(items, false, true);
        assertFalse(finPrompt.contains("В избранное я добавил:"));
        assertTrue(finPrompt.contains("До конца я дослушал: Фрэнк Герберт — «Дюна»; «Безымянный рассказ»."));

        String bothPrompt = RecommendAi.buildPrompt(items, true, true);
        assertTrue(bothPrompt.startsWith("Что ещё мне послушать или почитать?\n"));
        assertTrue(bothPrompt.contains("В избранное я добавил: Фрэнк Герберт — «Дюна»."));
        assertTrue(bothPrompt.contains("До конца я дослушал: Фрэнк Герберт — «Дюна»; «Безымянный рассказ»."));
        assertTrue(bothPrompt.contains("Посоветуй шесть других книг, которые могут меня заинтересовать."));
        assertTrue(bothPrompt.contains("Без спойлеров."));
        assertFalse(bothPrompt.contains("http"));

        assertEquals("", RecommendAi.buildPrompt(Collections.emptyList(), true, true));
        assertEquals("", RecommendAi.buildPrompt(items, false, false));
    }

    @Test
    public void theShelfPromptNamesTheShelfAndItsBooks() {
        List<Item> items = Arrays.asList(new Item("https://a", "Дюна", "Фрэнк Герберт", true, false),
                new Item("https://b", "Безымянный рассказ", "", true, false));
        String prompt = RecommendAi.buildShelfPrompt("Фантастика", items);
        assertTrue(prompt.startsWith("Что ещё добавить на мою полку «Фантастика»?\n"));
        assertTrue(prompt.contains("Сейчас на ней: Фрэнк Герберт — «Дюна»; «Безымянный рассказ».\n"));
        assertTrue(prompt.contains("посоветуй шесть других"));
        assertTrue(prompt.contains("Книги из этого списка не предлагай."));
        assertTrue(prompt.endsWith("Без спойлеров."));
        assertFalse(prompt.contains("http"));
        assertEquals("", RecommendAi.buildShelfPrompt("Фантастика", Collections.emptyList()));
    }

    @Test
    public void theQuestionNamesWhatNotToAdvise() {
        List<String> none = Collections.emptyList();
        assertEquals("", RecommendAi.avoid(none, none, none, none, none));
        assertEquals("\nНе предлагай жанры: фэнтези, попаданцы; авторов: Иван Петров; книги на темы: сталин; "
                        + "книги этих стран и лет: Россия и СССР, с 1991 года.",
                RecommendAi.avoid(Arrays.asList("фэнтези", "попаданцы"), Collections.singletonList("Иван Петров"), none,
                        Collections.singletonList("сталин"), Collections.singletonList("Россия и СССР, с 1991 года")));
        List<String> many = new java.util.ArrayList<>();
        for (int i = 1; i <= 50; i++) {
            many.add("автор" + i);
        }
        String text = RecommendAi.avoid(none, many, none, none, none);
        assertTrue("the latest", text.contains("автор50"));
        assertFalse(text.contains("автор30,"));
    }

    /** "Фантастика и фэнтези" is for the sites that mix them: said to an AI, it would forbid the one left visible. */
    @Test
    public void anAiIsNotToldTheMixedGenreNextToItsParts() {
        assertEquals(EnumSet.of(Topic.FANTASY, Topic.POPADANCY),
                RecommendAi.named(EnumSet.of(Topic.FANTASY, Topic.SF_FANTASY, Topic.POPADANCY)));
        assertEquals(EnumSet.of(Topic.SF_FANTASY), RecommendAi.named(EnumSet.of(Topic.SF_FANTASY)));
        assertTrue(RecommendAi.named(EnumSet.noneOf(Topic.class)).isEmpty());
    }
}
