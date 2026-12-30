package link.intertop.audiobooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The open list of chapters stays where it was scrolled to while the time runs under it. */
@RunWith(AndroidJUnit4.class)
public class PlayerFrameListTest {

    private static final int CHAPTERS = 32;

    private float density;
    private int width, height;
    private PlayerFrame player;
    private RecyclerView list;
    private LinearLayoutManager rows;

    /** Room over the row, room only under it, room for neither: the list has a place of its own in each. */
    @Test
    public void theLastChaptersStayWhileTheTimeRuns() {
        for (int[] dp : new int[][] {{411, 914}, {866, 1300}, {360, 480}, {800, 360}}) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                String size = dp[0] + "x" + dp[1];
                open(dp[0], dp[1]);
                rows.scrollToPosition(CHAPTERS - 1);
                layout();
                assertEquals(size, CHAPTERS - 1, rows.findLastCompletelyVisibleItemPosition());
                int top = top();
                for (String time : new String[] {"0:59", "1:00", "10:00", "1:00:00"}) {
                    ((TextView) player.findViewById(R.id.timeStart)).setText(time);
                    player.requestLayout();
                    layout();
                    assertEquals(size + " at " + time, CHAPTERS - 1, rows.findLastCompletelyVisibleItemPosition());
                    assertEquals(size + " at " + time, top, top());
                }
            });
        }
    }

    /** The list opens at the playing chapter, near its end too, and takes what comes into it while it is open. */
    @Test
    public void opensAtTheChapterAndGrowsWithTheBook() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            open(411, 914);
            rows.scrollToPositionWithOffset(CHAPTERS - 2, 0);
            layout();
            assertTrue(rows.findFirstVisibleItemPosition() <= CHAPTERS - 2);
            assertEquals(CHAPTERS - 1, rows.findLastCompletelyVisibleItemPosition());

            list.setAdapter(new Rows(2));
            layout();
            int two = list.getHeight();
            list.setAdapter(new Rows(CHAPTERS));
            layout();
            assertTrue(two + " " + list.getHeight(), list.getHeight() > two);
            View panel = player.findViewById(R.id.chaptersPanel), row = player.findViewById(R.id.chaptersToggle);
            Rect place = new Rect(0, 0, row.getWidth(), row.getHeight());
            player.offsetDescendantRectToMyCoords(row, place);
            assertTrue("beside its row", panel.getBottom() <= place.top || panel.getTop() >= place.bottom);
        });
    }

    private void open(int widthDp, int heightDp) {
        ContextThemeWrapper context = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
                R.style.AppTheme_SwipeOnClose);
        density = context.getResources().getDisplayMetrics().density;
        width = Math.round(widthDp * density);
        height = Math.round(heightDp * density);
        player = (PlayerFrame) LayoutInflater.from(context).inflate(R.layout.player, null, false);
        list = player.findViewById(R.id.list);
        rows = new LinearLayoutManager(context);
        list.setLayoutManager(rows);
        list.setAdapter(new Rows(CHAPTERS));
        layout();
        player.showChapters(true, false);
        layout();
    }

    private void layout() {
        player.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        player.layout(0, 0, width, height);
    }

    /** Where the first shown chapter stands: the smallest scroll moves it. */
    private int top() {
        return rows.findFirstVisibleItemPosition() * 100_000 + list.getChildAt(0).getTop();
    }

    private final class Rows extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private final int count;

        Rows(int count) {
            this.count = count;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            TextView row = new TextView(parent.getContext());
            row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.round(56 * density)));
            return new RecyclerView.ViewHolder(row) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            ((TextView) holder.itemView).setText(String.valueOf(position + 1));
        }

        @Override
        public int getItemCount() {
            return count;
        }
    }
}
