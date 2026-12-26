package link.intertop.audiobooks.search;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which books their sites play: by URL (its 64-bit hash), the chapters of one that plays, {@link #REMOVED} for one taken
 * down or kept only as a trial. Each is believed for some days; past {@link #MAX} the ones not asked for longest go.
 */
final class KnownBooks {

    static final int REMOVED = 0;
    static final int REMOVED_DAYS = 14;
    static final int AVAILABLE_DAYS = 7;
    static final int MAX = 6000;
    private static final int FORMAT = 1;

    private static final class Known {
        final int day;
        final int chapters;

        Known(int day, int chapters) {
            this.day = day;
            this.chapters = chapters;
        }
    }

    private final Map<Long, Known> entries = new LinkedHashMap<Long, Known>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Known> eldest) {
            return size() > MAX;
        }
    };

    /** The chapters of the book at {@code url}, {@link #REMOVED}, or null when nothing (or nothing fresh) is known. */
    @Nullable
    synchronized Integer get(@NonNull String url, int today) {
        Known e = entries.get(hash(url));
        if (e == null || !isFresh(e, today)) {
            return null;
        }
        return e.chapters;
    }

    /** Whether this tells anything new, that is, is worth writing down. */
    synchronized boolean put(@NonNull String url, int chapters, int today) {
        Known old = entries.put(hash(url), new Known(today, Math.max(chapters, REMOVED)));
        return old == null || old.chapters != chapters || old.day != today;
    }

    private static boolean isFresh(Known e, int today) {
        int age = today - e.day;
        return age >= 0 && age < (e.chapters == REMOVED ? REMOVED_DAYS : AVAILABLE_DAYS);
    }

    synchronized void read(@NonNull DataInputStream in, int today) throws IOException {
        if (in.readInt() != FORMAT) {
            return;
        }
        for (int left = Math.min(in.readInt(), MAX); left > 0; left--) {
            long hash = in.readLong();
            Known e = new Known(in.readInt(), in.readInt());
            if (isFresh(e, today) && !entries.containsKey(hash)) {
                entries.put(hash, e);
            }
        }
    }

    void write(@NonNull DataOutputStream out, int today) throws IOException {
        List<Map.Entry<Long, Known>> fresh = new ArrayList<>();
        synchronized (this) {
            for (Map.Entry<Long, Known> e : entries.entrySet()) {
                if (isFresh(e.getValue(), today)) {
                    fresh.add(e);
                }
            }
        }
        out.writeInt(FORMAT);
        out.writeInt(fresh.size());
        for (Map.Entry<Long, Known> e : fresh) {
            out.writeLong(e.getKey());
            out.writeInt(e.getValue().day);
            out.writeInt(e.getValue().chapters);
        }
    }

    /** FNV-1a. */
    static long hash(@NonNull String url) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < url.length(); i++) {
            h = (h ^ url.charAt(i)) * 0x100000001b3L;
        }
        return h;
    }
}
