package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.Test;

/** The questions to an AI: the book's details in the text, the app's own beside the user's, their order. */
public class AiQuestionsTest {

    private final Map<String, String[]> defaults = new HashMap<>();
    private final Map<String, String> entries = new HashMap<>();

    public AiQuestionsTest() {
        defaults.put(AiQuestions.ABOUT, new String[] {"О книге", "Расскажи о «{название}»"});
        defaults.put(AiQuestions.SIMILAR, new String[] {"Похожие", "Посоветуй похожее на «{название}»"});
    }

    private String ids() {
        return AiQuestions.questions(entries, defaults).stream().map(q -> q.id).collect(Collectors.joining(" "));
    }

    @Test
    public void theBooksDetailsTakeTheirPlaces() {
        assertEquals("«Дюна», Герберт, читает Иванов, Хроники (1)", AiQuestions.fill(
                "«{название}», {Автор}, читает { чтец }, {серия}", " Дюна ", "Герберт", "Иванов", "Хроники (1)"));
        assertEquals("— и —", AiQuestions.fill("{автор} и {серия}", "Дюна", null, null, "  "));
        assertEquals("a title is not read as a text", "{автор} $1", AiQuestions.fill("{название}", "{автор} $1", "Б",
                null, null));
        assertEquals("100% {год}", AiQuestions.fill("100% {год}", "Дюна", null, null, null));
        assertEquals("", AiQuestions.fill("", "Дюна", null, null, null));
    }

    @Test
    public void aTextWithoutTheTitleIsNoticed() {
        assertTrue(AiQuestions.namesBook("О «{Название}»"));
        assertFalse(AiQuestions.namesBook("Об авторе {автор} и название"));
    }

    @Test
    public void theAppsQuestionsStandFirstUntilMoved() {
        entries.put("x", "100||Свой|Текст|с чертой\nи строкой");
        assertEquals("about similar x", ids());
        AiQuestions.Question own = AiQuestions.questions(entries, defaults).get(2);
        assertEquals("Текст|с чертой\nи строкой", own.text);
        assertFalse(own.builtIn);
    }

    @Test
    public void aChangedQuestionOfTheAppKeepsWhatIsNotChanged() {
        entries.put(AiQuestions.ABOUT, "1|claude||");
        AiQuestions.Question about = AiQuestions.questions(entries, defaults).get(0);
        assertEquals("О книге", about.name);
        assertEquals("Расскажи о «{название}»", about.text);
        assertEquals("claude", about.app);
        assertTrue(about.builtIn && about.changed);
        entries.put(AiQuestions.ABOUT, "1|||"); // set back
        assertFalse(AiQuestions.questions(entries, defaults).get(0).changed);
    }

    @Test
    public void whatCannotBeReadIsLeftOut_theAppsOwnStay() {
        entries.put("x", "сломано");
        entries.put("y", "z||Имя|Текст");
        entries.put("w", "5||Имя|  ");
        entries.put(AiQuestions.SIMILAR, "?");
        assertEquals("about similar", ids());
    }

    @Test
    public void aMoveTradesPlacesWithTheNeighbour() {
        entries.put("x", "100|grok|Икс|Текст");
        entries.put("y", "200||Игрек|Текст");
        entries.putAll(AiQuestions.moved(entries, defaults, "x", -1));
        assertEquals("about x similar y", ids());
        assertEquals("2|grok|Икс|Текст", entries.get("x"));
        assertEquals("the app's own words are not kept", "100|||", entries.get(AiQuestions.SIMILAR));
        assertFalse(AiQuestions.questions(entries, defaults).get(2).changed);
        entries.putAll(AiQuestions.moved(entries, defaults, "x", -1));
        assertEquals("x about similar y", ids());
        assertTrue("at the end of the list", AiQuestions.moved(entries, defaults, "x", -1).isEmpty());
        assertTrue(AiQuestions.moved(entries, defaults, "y", 1).isEmpty());
        assertTrue(AiQuestions.moved(entries, defaults, "gone", 1).isEmpty());
    }

    /** The third question came later than some users' own: it stands before them, and an old order stays. */
    @Test
    public void theQuestionAboutTheAuthorIsTheThird() {
        defaults.put(AiQuestions.AUTHOR_LIFE, new String[] {"Об авторе", "Расскажи о {автор}"});
        entries.put("x", "1700000000000||Свой|Текст");
        assertEquals("about similar author x", ids());
        entries.put(AiQuestions.SIMILAR, "1700000000001|||");
        assertEquals("about author x similar", ids());
    }

    /** Two devices may give one number to two questions: they still trade places. */
    @Test
    public void equalNumbersMoveToo() {
        entries.put("x", "7||Икс|Текст");
        entries.put("y", "7||Игрек|Текст");
        entries.put("z", "7||Зет|Текст");
        entries.putAll(AiQuestions.moved(entries, defaults, "z", -1));
        assertEquals("about similar x z y", ids());
    }

    @Test
    public void theNameIsOneLineWithoutTheSeparator() {
        assertEquals("Кто / где", AiQuestions.cleanName("  Кто |\n где "));
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < AiQuestions.MAX_TEXT + 10; i++) {
            text.append('я');
        }
        assertEquals(AiQuestions.MAX_NAME, AiQuestions.cleanName(text.toString()).length());
        assertEquals(AiQuestions.MAX_TEXT, AiQuestions.cleanText(text.toString()).length());
    }
}
