package link.intertop.audiobooks.adapter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.presenter.FavoritePeoplePresenter;
import link.intertop.audiobooks.presenter.FavoritePeoplePresenter.Row;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;

/** A person's row says how many new books they have: «· 2 новые», marked by an accent dot. */
@RunWith(AndroidJUnit4.class)
public class FavoritePeopleDescribeTest {

    private final Context context = ApplicationProvider.getApplicationContext();

    private static Row row(int books, int fresh) {
        FavoritePeople.Person person = new FavoritePeople.Person(FavoritePeople.AUTHOR, "Мартынов Георгий",
                Collections.singletonList("https://example.com/p"), 0);
        List<FavoritePeople.Person> people = Collections.singletonList(person);
        ArrayList<Row> rows = FavoritePeoplePresenter.rows(FavoritePeople.AUTHOR, people,
                new ArrayList<>(), new ArrayList<>());
        Row row = rows.get(0);
        row.fresh = fresh;
        return row;
    }

    @Test
    public void withoutNewsTheTextIsAsBefore() {
        assertEquals("нет книг в избранном", FavoritePeopleAdapter.describe(context, row(0, 0)));
        assertEquals("нет книг в избранном", FavoritePeopleAdapter.shown(context, row(0, 0)).toString());
    }

    @Test
    public void theNewsAreCountedInRussian() {
        assertEquals("нет книг в избранном · 1 новая", FavoritePeopleAdapter.describe(context, row(0, 1)));
        assertEquals("нет книг в избранном · 2 новые", FavoritePeopleAdapter.describe(context, row(0, 2)));
        assertEquals("нет книг в избранном · 5 новых", FavoritePeopleAdapter.describe(context, row(0, 5)));
    }

    @Test
    public void theShownTextMarksTheNewsWithAnAccentDot() {
        CharSequence shown = FavoritePeopleAdapter.shown(context, row(0, 2));
        assertEquals("нет книг в избранном · ● 2 новые", shown.toString());
        Spanned spanned = (Spanned) shown;
        ForegroundColorSpan[] spans = spanned.getSpans(0, shown.length(), ForegroundColorSpan.class);
        assertEquals(1, spans.length);
        assertTrue(shown.subSequence(spanned.getSpanStart(spans[0]), spanned.getSpanEnd(spans[0])).toString()
                .equals("● 2 новые"));
    }
}
