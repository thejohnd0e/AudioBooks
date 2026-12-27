package link.intertop.audiobooks;

import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;

/** The expanded player shows the book's cover above the chapter list. */
public class PlayerCoverLayoutTest {
    @Test public void coverSitsAboveTheChapterList() throws Exception {
        String layout = new String(Files.readAllBytes(Paths.get("src/main/res/layout/player.xml")),
                StandardCharsets.UTF_8);
        int cover = layout.indexOf("android:id=\"@+id/playerCover\"");
        int list = layout.indexOf("@layout/player_chapters_toggle");
        assertTrue("the player has a cover", cover >= 0);
        assertTrue("the cover comes before the chapter list", cover < list);
    }

    @Test public void coverFitsWithoutCropping() throws Exception {
        String layout = new String(Files.readAllBytes(Paths.get("src/main/res/layout/player.xml")),
                StandardCharsets.UTF_8);
        assertTrue(layout.contains("android:scaleType=\"fitCenter\""));
    }

    /** The list lies over the player: opening it moves no row, so a second touch meets the row it met first. */
    @Test public void theChapterListIsNotAmongThePlayersRows() throws Exception {
        String layout = new String(Files.readAllBytes(Paths.get("src/main/res/layout/player.xml")),
                StandardCharsets.UTF_8);
        int rows = layout.indexOf("</link.intertop.audiobooks.PlayerColumn>");
        assertTrue(rows > 0 && layout.indexOf("@layout/player_chapters_panel") > rows);
        String panel = new String(Files.readAllBytes(Paths.get("src/main/res/layout/player_chapters_panel.xml")),
                StandardCharsets.UTF_8);
        for (String id : new String[] {"list", "selectionClose", "radioAll", "dowland", "delete", "chaptersTitle"}) {
            assertTrue(id, panel.contains("\"@+id/" + id + "\""));
        }
    }

    @Test public void theListOpensWhereThereIsRoomForIt() {
        org.junit.Assert.assertEquals(PlayerFrame.UP, PlayerFrame.side(430, 300, 200)); // a phone
        org.junit.Assert.assertEquals(PlayerFrame.DOWN, PlayerFrame.side(160, 238, 200)); // 3.4 inches
        org.junit.Assert.assertEquals(PlayerFrame.WHOLE, PlayerFrame.side(130, 100, 200)); // a phone on its side
        org.junit.Assert.assertEquals("two chapters need less", PlayerFrame.UP, PlayerFrame.side(160, 100, 156));
    }

    /** The TV takes a layout for the land before layout-television, so its page is in both: there «down» from the site's name must not pass the button. */
    @Test public void downFromTheSiteGoesToTheListenButton() throws Exception {
        String layout = new String(Files.readAllBytes(
                Paths.get("src/main/res/layout-land-television/fragment_book_description.xml")), StandardCharsets.UTF_8);
        String site = layout.substring(layout.indexOf("android:id=\"@+id/bookSource\""));
        assertTrue(site.substring(0, site.indexOf("/>")).contains("android:nextFocusDown=\"@id/btnListenBook\""));
    }

    /** The cover takes the top row's place only where it gets large enough to be read; else the row names the book. */
    @Test public void aLargeCoverTakesTheTopRowsPlace() {
        assertTrue(PlayerColumn.rises(430, 114, 1.5f)); // 8 inches, the chapters folded away
        org.junit.Assert.assertFalse(PlayerColumn.rises(168, 114, 1.5f)); // 3.4 inches: 188dp with the row
        org.junit.Assert.assertFalse(PlayerColumn.rises(0, 400, 1.5f)); // no room for a cover at all
        org.junit.Assert.assertFalse(PlayerColumn.rises(900, 0, 1.5f)); // the row is needed
    }

    /** The raised cover stands at the top of its room, with what is left over under it. */
    @Test public void aRaisedCoverIsAsHighAsItsPicture() {
        org.junit.Assert.assertEquals(1000, PlayerCover.height(1000, 1200, 500, 500));
        org.junit.Assert.assertEquals(1200, PlayerCover.height(1000, 1200, 400, 600)); // a book's page: the whole room
        org.junit.Assert.assertEquals(1500, PlayerCover.height(1000, 1500, 1600, 900)); // a low one stays in the middle
        org.junit.Assert.assertEquals(1200, PlayerCover.height(1000, 1200, -1, -1)); // a plain colour has no size
        org.junit.Assert.assertEquals(50, PlayerColumn.gap(200, 3, 2)); // the rest is shared by the rows under it
        org.junit.Assert.assertEquals(80, PlayerColumn.gap(900, 3, 2));
        org.junit.Assert.assertEquals(60, PlayerColumn.gap(180, 2, 2)); // a book of one chapter has no row of it
    }

    /** The name over the cover (a setting) must not reach the play button in the middle of a low one. */
    @Test public void aLowCoverHasOneLineOfTheName() {
        org.junit.Assert.assertEquals(1, CoverName.lines(400, 2));
        org.junit.Assert.assertEquals(2, CoverName.lines(1000, 2));
    }

    @Test public void playerIncludesBookDetailsAndChapterHeading() throws Exception {
        String layout = new String(Files.readAllBytes(Paths.get("src/main/res/layout/player.xml")),
                StandardCharsets.UTF_8);
        assertTrue(layout.contains("@+id/playerBookTitle"));
        assertTrue(layout.contains("@+id/playerBookLine"));
        assertTrue(layout.contains("@layout/player_chapters_toggle"));
    }
}
