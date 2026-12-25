package link.intertop.audiobooks.util;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.os.Build;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.LoadBook;
import link.intertop.audiobooks.activity.MainActivity;
import java.util.ArrayList;
import java.util.List;

/**
 * The shortcuts of a long press on the app's icon: the Continue screen, the history and the downloaded books. They are
 * made here, not in a shortcuts.xml, since the package of the app differs between its builds and a shortcut's intent
 * names it. Published once per version of this list; the launcher keeps them.
 */
public final class AppShortcuts {

    /** Raised when the list below changes: the shortcuts are then published again. */
    static final int VERSION = 3; // 2: the screens moved to another package; 3: a pinned book used to replace the list
    private static final String PREF = "app_shortcuts_version";
    private static final String TAG = "AppShortcuts";

    private AppShortcuts() {
    }

    /** Publishes the shortcuts if this version of them is not published yet; never fails. */
    public static void install(@NonNull Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(app);
        if (prefs.getInt(PREF, 0) >= VERSION) {
            return;
        }
        try {
            List<ShortcutInfoCompat> shortcuts = new ArrayList<>();
            shortcuts.add(shortcut(app, "continue", R.string.menu_home, R.string.home_continue, Consts.FRAGMENT_HOME));
            shortcuts.add(shortcut(app, "history", R.string.menu_history, R.string.menu_history,
                    Consts.FRAGMENT_HISTORY));
            shortcuts.add(shortcut(app, "saved", R.string.menu_saved, R.string.menu_saved, Consts.FRAGMENT_SAVED));
            boolean published = ShortcutManagerCompat.setDynamicShortcuts(app, shortcuts);
            if (repointBooks(app) && published) {
                prefs.edit().putInt(PREF, VERSION).apply();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "cannot publish the shortcuts", e);
        }
    }

    /** What a book's shortcut on the home screen opens; the shortcut's id is the book's URL. */
    @NonNull
    public static Intent bookIntent(@NonNull Context context, @NonNull String url) {
        return new Intent(context, LoadBook.class)
                .setAction(Intent.ACTION_VIEW)
                .putExtra("url", url)
                .putExtra("notificationClick", true);
    }

    /**
     * The books' shortcuts on the home screen name the screen they open by its class: once that moved, Android disables
     * them or they open nothing. Those the launcher still holds get the present one, under the same ids; Pixel's
     * launcher removes them itself during the update, and they cannot be put back without the user.
     */
    private static boolean repointBooks(@NonNull Context app) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) {
            return true; // no shortcuts yet
        }
        ShortcutManager manager = app.getSystemService(ShortcutManager.class);
        if (manager == null) {
            return true;
        }
        List<ShortcutInfo> books = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (ShortcutInfo pinned : manager.getPinnedShortcuts()) {
            String url = pinned.getId();
            if (url.contains("://")) { // the others are the app's own, published above
                ids.add(url);
                books.add(new ShortcutInfo.Builder(app, url)
                        .setActivity(new ComponentName(app, MainActivity.class))
                        .setIntent(bookIntent(app, url))
                        .build());
            }
        }
        if (books.isEmpty()) {
            return true;
        }
        manager.enableShortcuts(ids);
        return manager.updateShortcuts(books);
    }

    @NonNull
    private static ShortcutInfoCompat shortcut(Context app, String id, int shortLabel, int longLabel, int section) {
        Intent intent = MainActivity.sectionIntent(app, section);
        return new ShortcutInfoCompat.Builder(app, id)
                .setShortLabel(app.getString(shortLabel))
                .setLongLabel(app.getString(longLabel))
                .setIcon(IconCompat.createWithResource(app, R.mipmap.ic_launcher))
                .setIntent(intent)
                .build();
    }
}
