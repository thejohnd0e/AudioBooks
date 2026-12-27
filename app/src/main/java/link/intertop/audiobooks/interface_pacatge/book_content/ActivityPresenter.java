package link.intertop.audiobooks.interface_pacatge.book_content;

import android.content.Context;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import androidx.annotation.NonNull;
import java.util.HashSet;

public interface ActivityPresenter {

    void onStop();

    void onDestroy();

    void onCreateOptionsMenu(Menu menu);

    void onOptionsMenuItemSelected(MenuItem item);

    void onPlayerActionSelected(int itemId);

    void onItemSelected(View view, int position);

    void getAudio();

    void buttomPlayClick(View view);

    boolean canSwitchToThisBook();

    void switchToThisBook();

    void playThisBook();

    void buttomPreviousClick(View view);

    void buttomNextClick(View view);

    void buttomRewindClick(View view);

    void buttomForwardClick(View view);

    /** Seeks by {@code ms}, back when negative, whatever the seek step is. */
    void seekBy(long ms);

    void seekChange(int progress);

    /** {@code over}: the window grows from {@code view}, the player's button; else it is in the middle of the screen. */
    void buttonSpeedClick(View view, boolean over);

    void setImageDrawable(int id);

    void updateTime(int timeCurrent, int timeEnd, int buffered);

    void setSelected(int pos, @NonNull String name);

    void showTitle(String title);

    void stateCollapsed();

    void stateExpanded();

    void stateElse();

    void dowland(HashSet<String> data);

    void delete(HashSet<String> data);

    void onCreate(Context context);


}
