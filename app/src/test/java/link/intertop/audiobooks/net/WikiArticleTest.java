package link.intertop.audiobooks.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.Collections;
import java.util.stream.Collectors;
import org.junit.Test;

/** An article as the card shows it, from the plain text of Wikipedia's API. */
public class WikiArticleTest {

    private static final String LONG = "Предложение, в котором достаточно букв, чтобы раздел стоил того, чтобы его открыть.";

    private static String shape(String text) {
        return new WikiArticle("Т", text).sections.stream().map(s -> s.title + s.lines.stream()
                .map(l -> l.level == 0 ? "." : l.level + l.text).collect(Collectors.joining(" ", "[", "]")))
                .collect(Collectors.joining(" "));
    }

    @Test
    public void theIntroductionThenTheSections() {
        WikiArticle article = new WikiArticle("Чехов", "Анто\u0301н Че\u0301хов — писатель.\n\nВторой абзац.\n\n\n== Биография ==\n"
                + LONG + "\n\n=== Детство ===\n" + LONG + "\n==== Таганрог ====\n" + LONG);
        assertEquals("[Антон Чехов — писатель., Второй абзац.]", article.intro.toString());
        assertEquals("Биография[. 1Детство . 2Таганрог .]", shape("А\n== Биография ==\n" + LONG + "\n=== Детство ===\n" + LONG
                + "\n==== Таганрог ====\n" + LONG));
        assertEquals(1, article.sections.size());
    }

    @Test
    public void sentencesSetTogetherComeApart() {
        assertEquals("[«Умолкнул навсегда»., В 2018 году смерть писателя., Гроб доставили в Москву.]", new WikiArticle("",
                "«Умолкнул навсегда».В 2018 году смерть писателя.Гроб доставили в Москву.").intro.toString());
        String whole = "А.П.Чехов жил на ул.Чехова, д. 6. Там музей им.Чехова. Сайт пример.рф.";
        assertEquals("[" + whole + "]", new WikiArticle("", whole).intro.toString());
    }

    @Test
    public void theEditorsMarksAreNotShown() {
        assertEquals("[Книги переведены на десятки языков., Назван классиком, премии.]", new WikiArticle("",
                "Книги переведены на десятки языков[уточнить].\nНазван [кем?] классиком[что именно?], премии[1][12]"
                        + "[источник не указан 215 дней].").intro.toString());
        String own = "Жизнь [уездных врачей], хотел [бы] он; 17 [29] января 1860; учитель [сёсэи]; [«Как погиб Канг»].";
        assertEquals("the author's own brackets stay", "[" + own + "]", new WikiArticle("", own).intro.toString());
    }

    @Test
    public void whatTheTextLostIsNotShown() {
        assertEquals("only links", "", shape("А\n== Примечания ==\n" + LONG + "\n=== Книги ===\n" + LONG + "\n== Ссылки ==\n"
                + LONG));
        assertEquals("the next section is back", "Семья[.]", shape("А\n== Литература ==\n" + LONG + "\n=== На русском ===\n"
                + LONG + "\n== Семья ==\n" + LONG));
        assertEquals("a part of links in a section", "Память[. 1Музеи .]", shape("А\n== Память ==\n" + LONG
                + "\n=== Ссылки ===\n" + LONG + "\n==== Ещё ====\n" + LONG + "\n=== Музеи ===\n" + LONG));
        assertEquals("tables", "", shape("А\n== Библиография ==\n=== Повести ===\n\n=== Пьесы ===\n==== Поздние ====\n"));
        assertEquals("the empty heading goes, its neighbour stays", "Труды[1Пьесы .]", shape(
                "А\n== Труды ==\n=== Повести ===\n==== Ранние ====\n=== Пьесы ===\n" + LONG));
        assertTrue(new WikiArticle("А", null).isEmpty());
        assertTrue(new WikiArticle("А", "\n\n").isEmpty());
    }

    @Test
    public void theBlockTellsWhoItIsAtOnce() {
        assertEquals("Антон Павлович Чехов — русский писатель (1880-х).", new WikiArticle("", "Антон Павлович Чехов "
                + "(17 [29] января 1860, Таганрог (ныне Ростовская область) — 2 июля 1904, Баденвайлер) — русский писатель "
                + "(1880-х).").teaser());
        assertEquals("Роберт Фордайс Эйкман, — английский писатель", new WikiArticle("",
                "Роберт Фордайс Эйкман (англ. Robert Fordyce Aickman), — английский писатель").teaser());
        assertEquals("no dash after: left as it is", "Группа (рок) играла.", new WikiArticle("", "Группа (рок) играла.").teaser());
        String bracket = String.join("", Collections.nCopies(20000, "а"));
        assertEquals("Имя (" + bracket, new WikiArticle("", "Имя (" + bracket).teaser());
        assertEquals("Имя — поэт", new WikiArticle("", "Имя (" + bracket + ") — поэт").teaser());
        assertEquals("", new WikiArticle("", "== Раздел ==\n" + LONG).teaser());
    }

    /** Folded, the text is to be cut on any screen: a short introduction goes on with the person's story. */
    @Test
    public void aShortBeginningGoesOn() {
        assertEquals("Имя — поэт. Живёт в Москве.", new WikiArticle("", "Имя — поэт.\nЖивёт в Москве.").teaser());
        String story = String.join(" ", Collections.nCopies(12, "Родился в семье врача и много путешествовал по стране."));
        String all = new WikiArticle("", "Имя (род. 1955) — поэт.\n== Библиография ==\n" + LONG + "\n== Биография ==\n"
                + "=== Детство ===\n" + story + "\n" + story + "\n" + story).teaser();
        assertEquals("the lists of works are passed by", "Имя — поэт. " + story + " " + story, all);
    }

    private static String credit(String json) {
        return Wikipedia.credit(JsonParser.parseString(json).getAsJsonObject(), false);
    }

    @Test
    public void onlyAFreePhotoIsShownAndItsAuthorNamed() {
        assertEquals("Сергей Бережной, CC BY-SA 2.5", credit("{\"LicenseShortName\":{\"value\":\"CC BY-SA 2.5\"},"
                + "\"Artist\":{\"value\":\"<a href='x'>Сергей Бережной</a>\"}}"));
        assertEquals("общественное достояние", credit("{\"LicenseShortName\":{\"value\":\"Public domain\"}}"));
        assertNull("not free", credit("{\"LicenseShortName\":{\"value\":\"Fair use\"},\"NonFree\":{\"value\":\"true\"}}"));
        assertNull("no licence told", credit("{\"Artist\":{\"value\":\"Кто-то\"}}"));
        assertNull(Wikipedia.credit(null, false));
        assertEquals("the one the article shows", "добросовестное использование", Wikipedia.credit(JsonParser.parseString(
                "{\"LicenseShortName\":{\"value\":\"Добросовестное использование\"},\"NonFree\":{\"value\":\"true\"},"
                        + "\"Artist\":{\"value\":\"неизвестен\"}}").getAsJsonObject(), true));
    }

    @Test
    public void anAnswerWithoutAPageIsAFailure() throws IOException {
        assertEquals("Т", Wikipedia.page("{\"query\":{\"pages\":[{\"title\":\"Т\"}]}}").get("title").getAsString());
        for (String bad : new String[] {"", "<html>", "{}", "[]", "{\"query\":{\"pages\":[]}}", "{\"error\":{}}"}) {
            assertThrows(bad, IOException.class, () -> Wikipedia.page(bad));
        }
    }
}
