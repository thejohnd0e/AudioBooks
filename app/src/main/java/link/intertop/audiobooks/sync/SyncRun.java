package link.intertop.audiobooks.sync;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.AtomicFile;
import android.util.Log;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Objects;
import java.util.UUID;

/**
 * One sync of this device with a {@link Cloud}: reads the cloud copy, merges it with this device's state against
 * the base (the state this device last agreed on with the cloud), applies the difference here, uploads the result
 * when the cloud lacks something and keeps the new base. Blocking: the sync's thread only.
 */
final class SyncRun {

    /** This installation's name in {@link Snapshot#seq}; out of backups, as all of the sync's preferences. */
    private static final String PREF_DEVICE = CloudSync.PREF_PREFIX + "device";
    /** The {@link Snapshot#sections} known to the version that kept the base. */
    private static final String PREF_SECTIONS = CloudSync.PREF_PREFIX + "base_sections";
    private static final String TAG = "CloudSync";

    private SyncRun() {
    }

    static void run(Context app, Cloud cloud) throws Exception {
        AtomicFile file = baseFile(app);
        Snapshot base = load(file);
        if (base != null) {
            base.dropBooks(DeviceState::deviceOnly);
            base.dropUnknownTo(PreferenceManager.getDefaultSharedPreferences(app)
                    .getString(PREF_SECTIONS, Snapshot.FIRST_SECTIONS));
        }
        for (int attempt = 0; ; attempt++) {
            long t0 = SystemClock.elapsedRealtime();
            Cloud.Remote remote = cloud.read();
            long t1 = SystemClock.elapsedRealtime();
            // an unreadable cloud file is overwritten: what it held is lost anyway
            Snapshot theirs = remote == null ? null : Snapshot.parse(remote.data);
            // what the cloud holds of the device-only books (written before they were left out) goes from it
            Snapshot cloudAsIs = theirs == null ? null : theirs.copy();
            if (theirs != null) {
                theirs.dropBooks(DeviceState::deviceOnly);
            }
            long t1b = SystemClock.elapsedRealtime();
            Snapshot mine = DeviceState.read(app);
            Log.i(TAG, "read cloud " + (t1 - t0) + " ms (" + (remote == null ? 0 : remote.data.length)
                    + " bytes), parse " + (t1b - t1) + " ms, read device " + (SystemClock.elapsedRealtime() - t1b)
                    + " ms");
            Snapshot merged = Snapshot.merge(theirs != null && base != null && theirs.descends(base) ? base
                    : new Snapshot(), mine, theirs != null ? theirs : new Snapshot());
            // a torn clock is written anew, from what this device and the file saw
            boolean upload = theirs == null || theirs.torn || !merged.sameData(cloudAsIs);
            long t2 = SystemClock.elapsedRealtime();
            boolean changed = upload && !Objects.equals(remote == null ? null : remote.tag, cloud.tag());
            if (upload) {
                Log.i(TAG, "check cloud tag " + (SystemClock.elapsedRealtime() - t2) + " ms");
            }
            if (changed) {
                if (attempt == 2) {
                    throw new IOException("Sync file keeps changing: another device is syncing");
                }
                continue; // another device wrote meanwhile: merge that instead of overwriting it
            }
            logPlaces(base, mine, theirs, merged);
            Snapshot kept = DeviceState.apply(app, mine, merged);
            if (upload) {
                merged.count(device(app), theirs, base);
                merged.at = System.currentTimeMillis();
                long t3 = SystemClock.elapsedRealtime();
                cloud.write(merged.toBytes());
                Log.i(TAG, "uploaded in " + (SystemClock.elapsedRealtime() - t3) + " ms");
                kept.seq = merged.seq;
            } else {
                kept.seq = theirs.seq;
            }
            save(file, kept);
            PreferenceManager.getDefaultSharedPreferences(app).edit()
                    .putString(PREF_SECTIONS, Snapshot.sections()).apply();
            return;
        }
    }

    /** The places of this device that differ from the cloud's, for the log: what the merge chose and from what. */
    private static void logPlaces(@Nullable Snapshot base, Snapshot mine, @Nullable Snapshot theirs, Snapshot merged) {
        for (java.util.Map.Entry<String, Snapshot.Pos> e : merged.pos.entrySet()) {
            String url = e.getKey();
            Snapshot.Pos m = mine.pos.get(url), t = theirs == null ? null : theirs.pos.get(url);
            Snapshot.Pos b = base == null ? null : base.pos.get(url);
            if (m != null && (!Objects.equals(m, t) || !Objects.equals(m, e.getValue()))) {
                Log.i(TAG, "place " + url + " base=" + b + " mine=" + m + " cloud=" + t + " merged=" + e.getValue());
            }
        }
    }

    /** Forgets the base: the next sync, with whatever cloud, starts from a union, as the first one of a device. */
    static void forget(Context app) {
        baseFile(app).delete();
    }

    private static String device(Context app) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(app);
        String device = prefs.getString(PREF_DEVICE, null);
        if (device == null) {
            device = UUID.randomUUID().toString().substring(0, 8);
            prefs.edit().putString(PREF_DEVICE, device).apply();
        }
        return device;
    }

    /** Kept out of backups: a restored app must not take it for its own. */
    private static AtomicFile baseFile(Context app) {
        return new AtomicFile(new File(app.getNoBackupFilesDir(), "sync-base.json.gz"));
    }

    @Nullable
    private static Snapshot load(AtomicFile file) {
        try {
            return Snapshot.parse(file.readFully());
        } catch (IOException | Snapshot.NewerException e) {
            return null;
        }
    }

    private static void save(AtomicFile file, Snapshot snapshot) throws IOException {
        FileOutputStream out = file.startWrite();
        try {
            out.write(snapshot.toBytes());
            file.finishWrite(out);
        } catch (IOException e) {
            file.failWrite(out);
            throw e;
        }
    }
}
