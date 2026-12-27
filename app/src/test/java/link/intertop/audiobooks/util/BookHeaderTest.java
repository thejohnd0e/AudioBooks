package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BookHeaderTest {

    @Test
    public void aLeadingAuthorAndItsSeparatorAreDropped() {
        assertEquals("Гарри Поттер", BookHeader.title("Роулинг Джоан", "Роулинг Джоан - Гарри Поттер"));
        assertEquals("Оно", BookHeader.title("Кинг Стивен", "кинг стивен — Оно"));
        assertEquals("Ёлка и свадьба", BookHeader.title("Федор Достоевский", "Фёдор Достоевский. Ёлка и свадьба"));
        assertEquals("Оно", BookHeader.title(" Кинг Стивен ", "Кинг Стивен. Оно"));
    }

    @Test
    public void anyOtherTitleIsKept() {
        assertEquals("Кингсли - Оно", BookHeader.title("Кинг", "Кингсли - Оно"));
        assertEquals("Гарри Поттер", BookHeader.title("Роулинг Джоан", " Гарри Поттер "));
        assertEquals("Роулинг Джоан", BookHeader.title("Роулинг Джоан", "Роулинг Джоан"));
        assertEquals("Роулинг Джоан -", BookHeader.title("Роулинг Джоан", "Роулинг Джоан - "));
        assertEquals("Гарри Поттер", BookHeader.title("", "Гарри Поттер"));
        assertEquals("Гарри Поттер", BookHeader.title(null, "Гарри Поттер"));
        assertEquals("", BookHeader.title("Роулинг Джоан", null));
    }

    @Test
    public void theAuthorIsDroppedWhicheverNameComesFirst() {
        assertEquals("Византия [Комиссаров Алексей]",
                BookHeader.title("Джонатан Харрис", "Харрис Джонатан - Византия [Комиссаров Алексей]"));
        assertEquals("Метель", BookHeader.title("Сорокин Владимир", "Владимир Сорокин. Метель"));
        assertEquals("Семь дел", BookHeader.title("Артур Б. Рив", "Рив Артур Б. Семь дел"));
        assertEquals("Харрис и Джонатан", BookHeader.title("Джонатан Харрис", "Харрис и Джонатан"));
        assertEquals("Харрис Джонатан", BookHeader.title("Джонатан Харрис", "Харрис Джонатан"));
    }
}
