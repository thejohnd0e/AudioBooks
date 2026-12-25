package link.intertop.audiobooks.download;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.PowerManager;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.scheduler.Requirements;

/**
 * Keeps the processor and Wi-Fi on while something downloads: the foreground service alone does not, and with the
 * screen off the transfers stood until the device woke. Held through the retries of a chapter and from one chapter to
 * the next; let go when all is done, paused, or waits for the network. Main thread only, like the manager.
 */
@OptIn(markerClass = UnstableApi.class)
public final class DownloadAwake implements DownloadManager.Listener {

    private static final String TAG = "DownloadAwake";

    @Nullable
    private final PowerManager.WakeLock cpu;
    @Nullable
    private final WifiManager.WifiLock wifi;

    @SuppressWarnings("deprecation") // the mode that keeps Wi-Fi at full speed with the screen off, as ExoPlayer's
    public DownloadAwake(@NonNull Context context) {
        Context app = context.getApplicationContext();
        PowerManager power = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
        cpu = power == null ? null : power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "audiobooks:download");
        if (cpu != null) cpu.setReferenceCounted(false);
        WifiManager manager = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
        wifi = manager == null ? null
                : manager.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "audiobooks:download");
        if (wifi != null) wifi.setReferenceCounted(false);
    }

    /** Whether the manager has a transfer running, or one about to start. */
    private static boolean busy(@NonNull DownloadManager manager) {
        boolean goes = !manager.getDownloadsPaused() && manager.getNotMetRequirements() == 0;
        for (Download d : manager.getCurrentDownloads()) {
            if (d.state == Download.STATE_DOWNLOADING || d.state == Download.STATE_RESTARTING
                    || goes && d.state == Download.STATE_QUEUED) {
                return true;
            }
        }
        return false;
    }

    // no timeout: a chapter may take any time, and a dead connection ends it by its own timeouts and retries
    @SuppressLint("WakelockTimeout")
    private void update(@NonNull DownloadManager manager) {
        boolean busy = busy(manager);
        try {
            if (cpu != null && cpu.isHeld() != busy) {
                if (busy) cpu.acquire(); else cpu.release();
            }
            if (wifi != null && wifi.isHeld() != busy) {
                if (busy) wifi.acquire(); else wifi.release();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "cannot change the locks", e);
        }
    }

    @Override
    public void onInitialized(@NonNull DownloadManager manager) {
        update(manager);
    }

    @Override
    public void onDownloadChanged(@NonNull DownloadManager manager, @NonNull Download download,
                                  @Nullable Exception finalException) {
        update(manager);
    }

    @Override
    public void onDownloadRemoved(@NonNull DownloadManager manager, @NonNull Download download) {
        update(manager);
    }

    @Override
    public void onDownloadsPausedChanged(@NonNull DownloadManager manager, boolean downloadsPaused) {
        update(manager);
    }

    @Override
    public void onRequirementsStateChanged(@NonNull DownloadManager manager, @NonNull Requirements requirements,
                                           int notMetRequirements) {
        update(manager);
    }

    @Override
    public void onIdle(@NonNull DownloadManager manager) {
        update(manager);
    }
}
