package link.intertop.audiobooks.adapter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.List;
import link.intertop.audiobooks.model.FavoritePeople;
import org.junit.Test;

public class LikedNamesTest {

    private static final LikedNames.Liked BULDAKOV =
            name -> FavoritePeople.key("Олег Булдаков").equals(FavoritePeople.key(name));

    private static List<String> marked(String field, String shown) {
        List<String> names = new ArrayList<>();
        for (int[] place : LikedNames.places(LikedNames.flags(field, BULDAKOV), shown)) {
            names.add(shown.substring(place[0], place[1]));
        }
        return names;
    }

    @Test public void theNameIsFoundInEitherOrder() {
        assertEquals("[Булдаков Олег]", marked("Булдаков Олег", "Булдаков Олег").toString());
        assertEquals("[Олег Булдаков]", marked(" Олег Булдаков\u2003", " Олег Булдаков\u2003").toString());
        assertEquals("[]", marked("Серов Егор", "Серов Егор").toString());
        assertNull(LikedNames.flags("Серов Егор", BULDAKOV));
        assertNull(LikedNames.flags(null, BULDAKOV));
    }

    @Test public void onlyTheFavouriteOfTwoIsMarked() {
        String two = "Серов Егор, Булдаков Олег";
        assertEquals("[Булдаков Олег]", marked(two, two).toString());
        assertEquals(two, LikedNames.arrange(two, BULDAKOV));
    }

    /** The card writes a long name shorter: the mark goes with the person, not with the letters. */
    @Test public void aShorterSpellingKeepsTheMark() {
        assertEquals("[Булдаков О.]", marked("Серов Егор и Булдаков Олег", "Серов Е., Булдаков О.").toString());
        assertEquals("[Булд..]", marked("Серов Егор, Булдаков Олег", "Серов Егор, Булд..").toString());
    }

    @Test public void aFavouriteOfManyComesFirst() {
        assertEquals("Булдаков Олег, Серов Егор, Панков Роман и др.",
                LikedNames.arrange("Серов Егор, Панков Роман, Булдаков Олег и др.", BULDAKOV));
        String without = "Серов Егор, Панков Роман, Удачин Виктор";
        assertEquals(without, LikedNames.arrange(without, BULDAKOV));
        String first = "Булдаков Олег; Серов Егор; Панков Роман";
        assertEquals(first, LikedNames.arrange(first, BULDAKOV));
        assertEquals("[Булдаков Олег]", marked("Булдаков Олег, Серов Егор, Панков Роман", "Булдаков Олег и др.").toString());
        assertNull(LikedNames.arrange(null, BULDAKOV));
    }
}
