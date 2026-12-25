package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Of two devices' values of a book, the later change wins, whether a mark or a taken-off mark. */
public class ListenedMarksLaterTest {

    @Test
    public void aLaterMarkWinsOverAnEarlierUnmark() {
        assertEquals(200, ListenedMarks.later(-100, 200));
    }

    @Test
    public void aLaterUnmarkWinsOverAnEarlierMark() {
        assertEquals(-200, ListenedMarks.later(100, -200));
    }

    @Test
    public void anEarlierValueDoesNotReplaceALaterOne() {
        assertEquals(300, ListenedMarks.later(300, -200));
        assertEquals(-300, ListenedMarks.later(-300, 200));
    }

    @Test
    public void anyValueWinsOverNone() {
        assertEquals(5, ListenedMarks.later(0, 5));
        assertEquals(-5, ListenedMarks.later(0, -5));
        assertEquals(7, ListenedMarks.later(7, 0));
    }

    @Test
    public void aTieKeepsMine() {
        assertEquals(-100, ListenedMarks.later(-100, 100));
    }
}
