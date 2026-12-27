package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;

import link.intertop.audiobooks.pojo.SearcheblPOJO;
import link.intertop.audiobooks.pojo.SearchebleArrayPOJO;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.jsoup.Jsoup;
import org.junit.Test;

/** The people and series Книга в ухе lists above its search results (its markup of 27.12.2026). */
public class SearchebleModelTest {

    private static String item(String href, String name) {
        return "<div class=\"search_block_item\"><a href=\"" + href + "\">" + name + "</a></div>";
    }

    private static String block(String title, String... inside) {
        return "<div class=\"search_block_wrap\"><div class=\"search_block\"><div class=\"search_block_title\">" + title
                + "</div>" + String.join("", inside) + "</div></div>";
    }

    private static String all(String href) {
        return "<a class=\"search_block_all_results_link\" href=\"" + href + "\">Показать всех</a>";
    }

    private static SearcheblPOJO read(List<String> asked, String page, String... blocks) throws IOException {
        return SearchebleModel.blocks(Jsoup.parse("<div id=\"search_blocks\">" + String.join("", blocks) + "</div>"),
                url -> {
                    asked.add(url);
                    return Jsoup.parse(page);
                });
    }

    private static List<String> names(List<SearchebleArrayPOJO> plates) {
        List<String> out = new ArrayList<>();
        for (SearchebleArrayPOJO p : plates) {
            out.add(p.getName() + " " + p.getUrl());
        }
        return out;
    }

    /** "клюквин": the authors are all of the licensed catalog, whose pages list nothing to listen to. */
    @Test
    public void thePaidCatalogIsLeftOut() throws IOException {
        List<String> asked = new ArrayList<>();
        SearcheblPOJO found = read(asked, "",
                block("4 автора", item("/paid/author/aleksandr-kljukvin/", "Александр Клюквин"),
                        item("/paid/author/roman-kljukvin/", "Роман Клюквин"), all("/paid/authors/?q=1")),
                block("2 исполнителя", item("/reader/kljukvin-aleksandr/", "Александр Клюквин"),
                        all("/paid/readers/?q=1")));
        assertEquals(Collections.emptyList(), names(found.getAutorsList()));
        assertEquals(Arrays.asList("Александр Клюквин https://knigavuhe.org/reader/kljukvin-aleksandr/?page="),
                names(found.getReadersList()));
        assertEquals("the paid list is not asked for", Collections.emptyList(), asked);
    }

    @Test
    public void aFreeListIsReadWhole() throws IOException {
        List<String> asked = new ArrayList<>();
        SearcheblPOJO found = read(asked, "<div class=\"common_list\"><div class=\"common_list_item\">"
                        + "<a class=\"author_item_name\" href=\"/author/stiven-king/\">Стивен Кинг</a></div>"
                        + "<div class=\"common_list_item\"><a class=\"author_item_name\" href=\"/paid/author/x/\">Икс</a>"
                        + "</div></div>",
                block("19 авторов", item("/author/larri-king/", "Ларри Кинг"), all("/search/authors/?q=1")),
                block("2 цикла", item("/series/kingsbridzh/", "Кингсбридж")));
        assertEquals(Arrays.asList("https://knigavuhe.org/search/authors/?q=1"), asked);
        assertEquals(Arrays.asList("Стивен Кинг https://knigavuhe.org/author/stiven-king/?page="),
                names(found.getAutorsList()));
        assertEquals(1, found.getSeriesList().size());
    }
}
