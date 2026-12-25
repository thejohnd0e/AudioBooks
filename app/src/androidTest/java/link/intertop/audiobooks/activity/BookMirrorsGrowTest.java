package link.intertop.audiobooks.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.viewpager2.widget.ViewPager2;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.fragment.OtherSourceFragment;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.OtherArtistPOJO;
import com.google.gson.GsonBuilder;
import org.junit.Test;
import org.junit.runner.RunWith;

/** «Зеркала» opens with the first site that has the book; the next sites come below, and the open list stays as it is. */
@RunWith(AndroidJUnit4.class)
public class BookMirrorsGrowTest {

    private static OtherArtistPOJO site(String name) {
        OtherArtistPOJO site = new OtherArtistPOJO();
        site.setName(name);
        site.setUrl("https://" + name.toLowerCase() + ".example.com/book");
        return site;
    }

    private static void answer(BookActivity activity, String name) {
        activity.mPresenter.getOtherArtistPOJOS().add(site(name));
        activity.showOtherSource();
    }

    private static OtherSourceFragment tab(BookActivity activity) {
        for (Fragment fragment : activity.getSupportFragmentManager().getFragments()) {
            if (fragment instanceof OtherSourceFragment) {
                return (OtherSourceFragment) fragment;
            }
        }
        return null;
    }

    private static RecyclerView list(BookActivity activity) {
        return tab(activity).requireView().findViewById(R.id.list);
    }

    private static void settle() throws InterruptedException {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        Thread.sleep(1200); // the pager's scroll and the rows' animation
    }

    @Test
    public void aSiteThatAnswersLaterIsAddedToTheOpenList() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        BookPOJO book = new BookPOJO();
        book.setUrl("https://example.com/mirrors-test/book");
        book.setName("Щъыэ мирроротест");
        Intent intent = new Intent(context, BookActivity.class)
                .putExtra("arg_book", new GsonBuilder().serializeNulls().create().toJson(book));
        try (ActivityScenario<BookActivity> scenario = ActivityScenario.launch(intent)) {
            scenario.onActivity(activity -> answer(activity, "First"));
            settle();
            scenario.onActivity(activity -> {
                ViewPager2 pager = activity.findViewById(R.id.view_pager);
                pager.setCurrentItem(pager.getAdapter().getItemCount() - 2, false); // before the star
            });
            settle();
            OtherSourceFragment[] shown = new OtherSourceFragment[1];
            View[] row = new View[1];
            scenario.onActivity(activity -> {
                shown[0] = tab(activity);
                assertNotNull(shown[0]);
                assertEquals(1, list(activity).getAdapter().getItemCount());
                row[0] = list(activity).getChildAt(0);
                row[0].setFocusableInTouchMode(true);
                assertTrue(row[0].requestFocus());
                answer(activity, "Second");
            });
            settle();
            scenario.onActivity(activity -> {
                assertSame(shown[0], tab(activity));
                assertEquals(2, list(activity).getAdapter().getItemCount());
                assertSame(row[0], list(activity).getChildAt(0));
                assertTrue(row[0].isFocused());
            });
            scenario.recreate();
            settle();
            scenario.onActivity(activity -> answer(activity, "Third"));
            settle();
            scenario.onActivity(activity -> {
                ViewPager2 pager = activity.findViewById(R.id.view_pager);
                pager.setCurrentItem(pager.getAdapter().getItemCount() - 2, false);
            });
            settle();
            scenario.onActivity(activity -> assertEquals(3, list(activity).getAdapter().getItemCount()));
        }
    }
}
