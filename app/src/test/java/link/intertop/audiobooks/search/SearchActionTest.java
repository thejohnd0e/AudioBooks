package link.intertop.audiobooks.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.search.ProviderPage.Status;
import link.intertop.audiobooks.search.SearchGrouper.Offer;
import org.junit.Before;
import org.junit.Test;

public class SearchActionTest {

    private final SearchUi.Input in = new SearchUi.Input();
    private final Map<String, SearchSession.State> states = new HashMap<>();

    @Before
    public void setUp() {
        in.searched = true;
        in.request = SearchRequest.anywhere("кинжалы");
        in.sources = Arrays.asList(Provider.AKNIGA, Provider.IZIBUK);
        in.states = states;
        BookPOJO b = new BookPOJO();
        b.setName("Кинжалы");
        b.setAutor("Эйкман Роберт");
        b.setUrl(Provider.AKNIGA.server + "/1");
        in.offers = Arrays.asList(new Offer(b, Provider.AKNIGA, 0, 0));
        state(Provider.AKNIGA, false, Status.OK, 1, false);
        state(Provider.IZIBUK, false, Status.EMPTY, 0, false);
    }

    private void state(Provider p, boolean running, Status status, int count, boolean more) {
        states.put(p.name(), new SearchSession.State(p.name(), running, status, count, more));
    }

    private SearchAction action() {
        return SearchAction.of(SearchUi.reduce(in));
    }

    @Test
    public void aSearchWithNothingToTellHasNoButton() {
        assertEquals(SearchAction.NONE, action());
        state(Provider.AKNIGA, false, Status.OK, 1, true);
        assertEquals(SearchAction.MORE, action());
        state(Provider.IZIBUK, true, null, 0, false);
        assertEquals(SearchAction.STOP, action());
    }

    @Test
    public void whatNobodyNeedsAtOnceWaitsUnderDetails() {
        in.restoredAt = 1;
        assertEquals(SearchAction.DETAILS, action());
        in.restoredAt = 0;
        state(Provider.IZIBUK, false, Status.TIMEOUT, 0, false);
        assertEquals("a site that did not answer beside books found", SearchAction.DETAILS, action());
    }

    @Test
    public void withNothingFoundTheButtonHelpsAtOnce() {
        in.offers = Arrays.asList();
        state(Provider.AKNIGA, false, Status.EMPTY, 0, false);
        state(Provider.IZIBUK, false, Status.TIMEOUT, 0, false);
        assertEquals(SearchAction.RETRY, action());
        in.tab = Provider.IZIBUK;
        assertEquals(SearchAction.RETRY_SITE, action());
    }

    @Test
    public void aScopeThatHidesAllIsDroppedByTheButton() {
        in.request = new SearchRequest("кинжалы", EnumSet.of(SearchRequest.Field.AUTHOR));
        SearchUi.State s = SearchUi.reduce(in);
        assertEquals(SearchUi.Empty.SCOPE_HID_ALL, s.empty);
        assertFalse(SearchAction.onlyRulesHide(s));
        assertTrue(SearchAction.hasDetails(s));
        assertEquals(SearchAction.EVERYWHERE, SearchAction.of(s));
    }
}
