package link.intertop.audiobooks.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;
import android.content.Intent;
import android.widget.ImageView;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.service.MediaPlayerService;
import com.google.gson.GsonBuilder;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * The sleep timer stopped the book while the screen was off: the player is gone and told nobody, since the screen
 * listens only while visible. Back on, the player's button shows play, as the book page's «Продолжить» does.
 */
@RunWith(AndroidJUnit4.class)
public class BookActivityPlayIconTest {

    @Test
    public void aBookStoppedWhileTheScreenWasOffShowsPlayWhenItIsBack() {
        Context context = ApplicationProvider.getApplicationContext();
        BookPOJO book = new BookPOJO();
        book.setUrl("https://example.com/play-icon-test/book");
        book.setName("Книга таймера");
        Intent intent = new Intent(context, BookActivity.class)
                .putExtra("arg_book", new GsonBuilder().serializeNulls().create().toJson(book));
        try (ActivityScenario<BookActivity> scenario = ActivityScenario.launch(intent)) {
            // playing when the screen went off
            scenario.onActivity(activity -> activity.setImageDrawable(R.drawable.ic_pause));
            scenario.moveToState(Lifecycle.State.CREATED);
            // meanwhile the timer stopped it: no player, nothing playing
            assertFalse(MediaPlayerService.isPlay());
            scenario.moveToState(Lifecycle.State.RESUMED);
            scenario.onActivity(activity -> assertEquals(context.getString(R.string.play),
                    ((ImageView) activity.findViewById(R.id.playBottom)).getContentDescription()));
        }
    }
}
