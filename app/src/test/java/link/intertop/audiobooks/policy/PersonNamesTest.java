package link.intertop.audiobooks.policy;

import static org.junit.Assert.assertEquals;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import org.junit.BeforeClass;
import org.junit.Test;

public class PersonNamesTest {

    private static PersonNames sNames;

    @BeforeClass
    public static void read() throws IOException {
        try (InputStream in = new FileInputStream("src/main/assets/people/order.bin")) {
            sNames = PersonNames.of(in);
        }
    }

    /** Both spellings give both orders. */
    private static void person(String name, String surname) {
        String first = name + " " + surname, last = surname + " " + name;
        for (String written : new String[]{first, last}) {
            assertEquals(first, sNames.arrange(written, false));
            assertEquals(last, sNames.arrange(written, true));
        }
    }

    private static void asIs(String field) {
        assertEquals(field, sNames.arrange(field, false));
        assertEquals(field, sNames.arrange(field, true));
    }

    @Test
    public void bothSpellingsOfOnePersonReadTheSame() {
        person("Александр", "Клюквин");
        person("Николай", "Кобзев");
        person("Роберт", "Эйкман");
        person("Владимир", "Сорокин");
        person("Олег", "Булдаков");
        person("Говард", "Лавкрафт");
        person("Стивен", "Кинг");
        person("Алёна", "Ёлкина"); // no list has her: by the first name
    }

    @Test
    public void namesTheRulesAloneGetWrong() {
        person("Фазиль", "Искандер");
        person("Льюис", "Кэрролл");
        person("Агата", "Кристи");
        person("Майн", "Рид");
        person("Ивлин", "Во");
        person("Ли", "Чайлд");
        person("Редьярд", "Киплинг");
        person("Лю", "Цысинь");
    }

    @Test
    public void namesOfSeveralWords() {
        person("Пэлем Грэнвил", "Вудхауз");
        person("Артур Конан", "Дойл");
        person("Эрих Мария", "Ремарк");
        person("Эдгар Аллан", "По");
        person("Урсула", "Ле Гуин");
        person("Лев Николаевич", "Толстой");
        person("Джон Рональд Руэл", "Толкин");
    }

    @Test
    public void initials() {
        person("Джон Р. Р.", "Толкин");
        person("Л. Н.", "Толстой");
        person("Дж. К.", "Роулинг");
        asIs("О. Генри");
        asIs("Александр К.");
    }

    @Test
    public void severalPeople() {
        assertEquals("Роберт Эйкман, Стивен Кинг и др.", sNames.arrange("Эйкман Роберт, Кинг Стивен и др.", false));
        assertEquals("Аркадий Стругацкий, Борис Стругацкий",
                sNames.arrange("Стругацкий Аркадий, Стругацкий Борис", false));
        asIs("Аркадий и Борис Стругацкие");
        asIs("Стругацкие Аркадий и Борис");
    }

    @Test
    public void whatIsAfterTheNameStaysAfterIt() {
        assertEquals("Дмитрий Игнатьев (digig)", sNames.arrange("Игнатьев Дмитрий (digig)", false));
        assertEquals("Дюма Александр (отец)", sNames.arrange("Александр Дюма (отец)", true));
    }

    @Test
    public void whatIsNotAPersonStays() {
        for (String field : new String[]{"", " ", "Клюквин", "Пожилой Ксеноморф", "Терпеливый", "Чтец Книг", "ReadMic",
                "Puffin Cafe", "Русские народные сказки", "Автор неизвестен", "Коллектив авторов", "Adrenalin28",
                "Искусственный голос", "Филин Железяка"}) {
            asIs(field);
        }
    }

    @Test
    public void sortedBySurname() {
        assertEquals("клюквин александр", sNames.key("Александр Клюквин"));
        assertEquals("елкина алена", sNames.key("Алёна Ёлкина"));
        assertEquals("стругацкие аркадий и борис", sNames.key("Аркадий и Борис Стругацкие"));
        assertEquals("эйкман роберт, кинг стивен", sNames.key("Роберт Эйкман, Стивен Кинг"));
        assertEquals("терпеливый", sNames.key("Терпеливый"));
    }

    @Test
    public void nothingIsKnownWithoutTheTable() {
        assertEquals("Клюквин Александр", PersonNames.NONE.arrange("Клюквин Александр", false));
        assertEquals("Михаил Булгаков", PersonNames.NONE.arrange("Михаил Булгаков", true));
    }
}
