package link.intertop.audiobooks.view;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PageSlideTest {
    @Test
    public void aShortTextGoesAllItsWay() {
        assertEquals(300, PageSlide.way(300, 900));
    }

    @Test
    public void aLongTextGoesAsFarAsTheScreen() {
        assertEquals(900, PageSlide.way(12_000, 900));
    }

    @Test
    public void nothingMovesUnderTheScreensEnd() {
        assertEquals(0, PageSlide.way(300, -40));
        assertEquals(0, PageSlide.way(-10, 900));
    }
}
