package link.intertop.audiobooks.fragment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.PersonBookDao;
import link.intertop.audiobooks.room.PersonBookEntity;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The mark of a favourite person with new books counts what «Продолжить» shows of them. */
@RunWith(AndroidJUnit4.class)
public class FavoritePeopleFreshTest {

    private static final String KEY = "fresh-mark-test-person";
    private static final String OTHER = "fresh-mark-test-other";
    private static final int KIND = FavoritePeople.AUTHOR;
    private static final String OPENED = "https://example.com/fresh-mark/opened";

    private Context context;
    private PersonBookDao dao;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        dao = AppDatabase.getDatabase(context).personBookDao();
        clean();
    }

    @After
    public void clean() {
        dao.deletePerson(KIND, KEY);
        dao.deletePerson(KIND, OTHER);
        dao.deletePerson(FavoritePeople.READER, KEY);
        BookPOJO opened = new BookPOJO();
        opened.setUrl(OPENED);
        new BooksDBModel(context).removeHistory(opened);
    }

    private void put(int kind, String key, String url, String name, long daysAgo, boolean isNew) {
        PersonBookEntity row = new PersonBookEntity();
        row.kind = kind;
        row.personKey = key;
        row.urlBook = url;
        row.name = name;
        row.foundAt = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(daysAgo);
        row.isNew = isNew;
        dao.insert(row);
    }

    @Test
    public void onlyNewUnopenedFreshBooksOfThePersonCountAndABookOnTwoSitesOnce() {
        put(KIND, KEY, "https://example.com/fresh-mark/a1", "Новая книга", 1, true);
        put(KIND, KEY, "https://example.org/fresh-mark/a2", "Новая  КНИГА", 1, true); // the same on another site
        put(KIND, KEY, "https://example.com/fresh-mark/b", "Вторая новая", 2, true);
        put(KIND, KEY, OPENED, "Открытая", 1, true);
        put(KIND, KEY, "https://example.org/fresh-mark/opened2", "Открытая", 1, true); // its copy elsewhere
        put(KIND, KEY, "https://example.com/fresh-mark/old", "Старая", 31, true);
        put(KIND, KEY, "https://example.com/fresh-mark/known", "Известная", 1, false);
        put(KIND, OTHER, "https://example.com/fresh-mark/other", "Чужая", 1, true);
        put(FavoritePeople.READER, KEY, "https://example.com/fresh-mark/read", "Прочитанная им", 1, true);
        BookPOJO opened = new BookPOJO();
        opened.setUrl(OPENED);
        opened.setName("Открытая");
        new BooksDBModel(context).addHistory(opened, System.currentTimeMillis());

        assertEquals(Integer.valueOf(2), FavoritePeopleFragment.freshOf(context, KIND).get(KEY));
        assertEquals(Integer.valueOf(1), FavoritePeopleFragment.freshOf(context, KIND).get(OTHER));
        assertEquals("the reader of the same name is another list", Integer.valueOf(1),
                FavoritePeopleFragment.freshOf(context, FavoritePeople.READER).get(KEY));
    }

    @Test
    public void aPersonWithoutNewsHasNoMark() {
        put(KIND, KEY, "https://example.com/fresh-mark/known", "Известная", 1, false);
        assertNull(FavoritePeopleFragment.freshOf(context, KIND).get(KEY));
    }
}
