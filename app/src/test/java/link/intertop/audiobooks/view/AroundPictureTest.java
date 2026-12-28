package link.intertop.audiobooks.view;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AroundPictureTest {

    /** A line that only begins beside the picture is short too; the first one under it is whole. */
    @Test
    public void linesBesideThePicture() {
        assertEquals(5, AroundPicture.lines(100, 20));
        assertEquals(6, AroundPicture.lines(101, 20));
        assertEquals(1, AroundPicture.lines(1, 20));
        assertEquals(0, AroundPicture.lines(0, 20));
        assertEquals("the text is lower than the picture", 0, AroundPicture.lines(-30, 20));
    }
}
