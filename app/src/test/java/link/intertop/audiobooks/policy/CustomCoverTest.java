package link.intertop.audiobooks.policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CustomCoverTest {

    @Test
    public void aChoiceIsStoredWithAnyUrlAndWithout() {
        CustomCover.Choice web = CustomCover.Choice.parse(
                new CustomCover.Choice("https://x.org/a|b.jpg?c=1", "cover1.jpg").serialize());
        assertEquals("https://x.org/a|b.jpg?c=1", web.url);
        assertEquals("cover1.jpg", web.file);
        CustomCover.Choice own = CustomCover.Choice.parse(new CustomCover.Choice("", "cover2.jpg").serialize());
        assertEquals("", own.url);
        assertEquals("cover2.jpg", own.file);
        assertEquals("not downloaded yet", "", CustomCover.Choice.parse("|https://x.org/1.jpg").file);
        assertNull(CustomCover.Choice.parse("garbage"));
        assertNull(CustomCover.Choice.parse(null));
    }

    @Test
    public void largePicturesAreDecodedSmallerButNotBelowTheLimit() {
        assertEquals(1, CustomCover.sample(600, 900));
        assertEquals(1, CustomCover.sample(1000, 2047));
        assertEquals(2, CustomCover.sample(1000, 2048));
        assertEquals(4, CustomCover.sample(6000, 4000));
        assertEquals(1, CustomCover.sample(-1, -1));
    }

    @Test
    public void onlyWebPicturesAreTakenFromTheCloud() {
        assertTrue(CustomCover.isWeb("https://x.org/1.jpg"));
        assertFalse(CustomCover.isWeb("file:///data/data/x/1.jpg"));
        assertFalse(CustomCover.isWeb("content://media/1"));
    }
}
