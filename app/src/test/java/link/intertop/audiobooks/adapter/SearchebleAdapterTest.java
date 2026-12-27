package link.intertop.audiobooks.adapter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.pojo.SearchebleArrayPOJO;
import java.util.ArrayList;
import java.util.Arrays;
import org.junit.Test;

public class SearchebleAdapterTest {

    private static ArrayList<SearchebleArrayPOJO> plates(SearchebleArrayPOJO... plates) {
        return new ArrayList<>(Arrays.asList(plates));
    }

    /** Every search update brings the plates again; a person's has no link, and used to stop the search there. */
    @Test
    public void platesWithoutALinkCompare() {
        SearchebleArrayPOJO reader = SearchebleArrayPOJO.person("Александр Клюквин");
        SearchebleArrayPOJO linked = new SearchebleArrayPOJO("Александр Клюквин", "https://akniga.org/performer/1/");
        assertTrue(SearchebleAdapter.same(plates(reader), plates(SearchebleArrayPOJO.person("Александр Клюквин"))));
        assertFalse(SearchebleAdapter.same(plates(reader), plates(linked)));
        assertFalse(SearchebleAdapter.same(plates(linked), plates(reader)));
        assertFalse(SearchebleAdapter.same(plates(reader), plates(reader, linked)));
    }
}
