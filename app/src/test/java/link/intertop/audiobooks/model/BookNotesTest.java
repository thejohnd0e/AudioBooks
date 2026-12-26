package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The text of a note on a book: how it is kept, shown in a row, found and joined with another device's. */
public class BookNotesTest {

    @Test
    public void clean_dropsBlankEdges_andABlankNoteIsNone() {
        assertEquals("Бросил на пятой главе", BookNotes.clean("  Бросил на пятой главе \n"));
        assertEquals("Первая\nвторая", BookNotes.clean("Первая\r\nвторая"));
        assertNull(BookNotes.clean(" \n\t "));
        assertNull(BookNotes.clean(null));
    }

    @Test
    public void clean_keepsNoMoreThanTheLimit() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < BookNotes.MAX_LENGTH + 50; i++) {
            text.append('я');
        }
        assertEquals(BookNotes.MAX_LENGTH, BookNotes.clean(text.toString()).length());
    }

    @Test
    public void line_isOneLine() {
        assertEquals("Посоветовал друг. Начать со второй", BookNotes.line("Посоветовал друг.\n\n  Начать со второй"));
    }

    @Test
    public void has_findsWhateverTheCase_andAcrossLines() {
        assertTrue(BookNotes.has("Посоветовал Друг", "друг"));
        assertTrue(BookNotes.has("бросил на\nпятой главе", "НА ПЯТОЙ"));
        assertFalse(BookNotes.has("бросил", "дослушал"));
        assertFalse(BookNotes.has(null, "а"));
    }

    @Test
    public void merged_losesNeitherText() {
        assertEquals("там\nздесь", BookNotes.merged("здесь", "там"));
        assertEquals("здесь и там", BookNotes.merged("здесь", "здесь и там")); // the other went on writing
        assertEquals("здесь и там", BookNotes.merged("здесь и там", "здесь"));
    }
}
