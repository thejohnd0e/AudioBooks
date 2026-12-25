package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The book page's ⋮ item: what it offers for a book marked, unmarked, or played to its end. */
public class ListenedMarksMenuTest {

    @Test
    public void anUnmarkedBookOffersTheMark() {
        assertEquals(ListenedMarks.MENU_MARK, ListenedMarks.menuItem(false, false));
    }

    @Test
    public void aMarkedBookOffersToTakeItOff() {
        assertEquals(ListenedMarks.MENU_UNMARK, ListenedMarks.menuItem(true, false));
        assertEquals("marked and played to its end: the mark still comes off", ListenedMarks.MENU_UNMARK,
                ListenedMarks.menuItem(true, true));
    }

    @Test
    public void aBookPlayedToItsEndOffersNothing() {
        assertEquals(ListenedMarks.MENU_NONE, ListenedMarks.menuItem(false, true));
    }
}
