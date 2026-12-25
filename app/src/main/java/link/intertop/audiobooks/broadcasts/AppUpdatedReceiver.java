package link.intertop.audiobooks.broadcasts;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.util.WatchNext;
import link.intertop.audiobooks.util.WhatsNew;

/**
 * The app was just updated: what it left outside may name screens of the old build. Its start for this message already
 * publishes the shortcuts again (App.onCreate, AppShortcuts); the TV's «Продолжить» row is rewritten here.
 */
public class AppUpdatedReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            WatchNext.sync(context);
            if (WhatsNew.tvIconMoved(context)) { // over the installer: who leaves it without opening the app sees no notes
                Toast.makeText(context, R.string.tv_icon_toast, Toast.LENGTH_LONG).show();
            }
        }
    }
}
