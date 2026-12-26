package link.intertop.audiobooks.util;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AtomicFile;
import android.util.Log;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import link.intertop.audiobooks.search.TextNorm;
import link.intertop.audiobooks.smb.SmbFailure;
import link.intertop.audiobooks.smb.SmbSession;
import link.intertop.audiobooks.smb.SmbShare;

/**
 * Where the books of the network folders are, remembered on this device: the search over all of them answers at once,
 * also while the server sleeps. Only the folders with audio in them or below them are kept. A network folder is gone
 * through in the background when "Сетевые папки" is opened, so what was added on the server is found too.
 */
public final class NetworkIndex {
    private static final String TAG = "NetworkIndex";
    private static final String DIR = "network_index";
    /** Not gone through again sooner, however often the section is opened; nor asked again when it did not answer. */
    private static final long FRESH_MS = 10 * 60_000;
    private static final long RETRY_MS = 60_000;
    /** What was found so far is searched while a large folder is still being read. */
    private static final long PUBLISH_MS = 2_000;
    static final int MAX_DEPTH = 12;
    /** A whole server taken for a library stops here. */
    static final int MAX_FOLDERS = 30_000;

    /** A folder with audio in it or below it, or a file that is a book of its own. */
    static final class Item {
        final String path;
        final boolean file;
        /** The search form of its own name and of the folders it is in, below the network folder. */
        final String name;
        final String above;

        Item(String path, boolean file, String root) {
            this.path = path;
            this.file = file;
            int slash = path.lastIndexOf('/');
            String own = path.substring(slash + 1);
            name = TextNorm.key(file && own.lastIndexOf('.') > 0 ? own.substring(0, own.lastIndexOf('.')) : own);
            above = slash <= root.length() ? "" : TextNorm.key(path.substring(root.isEmpty() ? 0 : root.length() + 1,
                    slash));
        }
    }

    /** What the search found. */
    public static final class Found {
        @NonNull
        public final SmbShare share;
        @NonNull
        public final String path;
        /** A file that is a book; else a folder. */
        public final boolean file;

        Found(SmbShare share, String path, boolean file) {
            this.share = share;
            this.path = path;
            this.file = file;
        }
    }

    private static final class State {
        final List<Item> items;
        /** The folder was gone through to the end, now or some day before. */
        final boolean whole;

        State(List<Item> items, boolean whole) {
            this.items = items;
            this.whole = whole;
        }
    }

    interface Lister {
        List<SmbSession.Entry> list(String path) throws SmbFailure;
    }

    /** The folder is no longer set up. */
    private static final class Dropped extends RuntimeException {
    }

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "network-index");
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.setDaemon(true);
        return thread;
    });
    /** By {@link SmbShare#key()}. */
    private static final Map<String, State> INDEX = new ConcurrentHashMap<>();
    /** The folders set up now. */
    private static volatile Set<String> wanted = Collections.emptySet();
    /** Being read, or waiting for it. Main thread. */
    private static final Set<String> BUSY = new HashSet<>();
    /** From when each may be read again, by the clock that never jumps. Main thread. */
    private static final Map<String, Long> NEXT_AT = new HashMap<>();
    @Nullable
    private static Runnable listener;

    private NetworkIndex() {
    }

    /** {@code changed} runs on the main thread whenever a search may find something else than before. */
    @MainThread
    public static void setListener(@Nullable Runnable changed) {
        listener = changed;
    }

    /** {@code shares}: all the folders set up. Each is gone through in the background unless that was done just now. */
    @MainThread
    public static void refresh(@NonNull Context context, @NonNull List<SmbShare> shares) {
        Context app = context.getApplicationContext();
        Set<String> keys = new HashSet<>();
        for (SmbShare share : shares) {
            keys.add(share.key());
        }
        if (!keys.equals(wanted)) {
            wanted = keys;
            INDEX.keySet().retainAll(keys);
            NEXT_AT.keySet().retainAll(keys);
            WORKER.execute(() -> prune(app));
        }
        for (SmbShare share : shares) {
            String key = share.key();
            Long next = NEXT_AT.get(key);
            if ((next == null || SystemClock.elapsedRealtime() >= next) && BUSY.add(key)) {
                WORKER.execute(() -> read(app, share));
            }
        }
    }

    /** Whether a folder is being gone through for the first time: more may be found when that is done. */
    @MainThread
    public static boolean isFirstReading() {
        for (String key : BUSY) {
            State state = INDEX.get(key);
            if (state == null || !state.whole) {
                return true;
            }
        }
        return false;
    }

    /** Whether what is in one of {@code shares} was never seen to the end: its server did not answer. */
    @MainThread
    public static boolean isPartial(@NonNull List<SmbShare> shares) {
        for (SmbShare share : shares) {
            State state = INDEX.get(share.key());
            if (state == null || !state.whole) {
                return true;
            }
        }
        return false;
    }

    @WorkerThread
    private static void read(Context app, SmbShare share) {
        String key = share.key();
        boolean whole = false;
        try {
            if (!INDEX.containsKey(key)) {
                List<Item> kept = load(app, share);
                if (kept != null) {
                    INDEX.put(key, new State(kept, true));
                    onMain(NetworkIndex::changed);
                }
            }
            State before = INDEX.get(key);
            boolean known = before != null && before.whole;
            long[] published = {SystemClock.elapsedRealtime()};
            List<Item> items = new ArrayList<>();
            try (SmbSession session = SmbSession.open(share)) {
                walk(path -> {
                    if (!wanted.contains(key)) {
                        throw new Dropped();
                    }
                    if (!known && SystemClock.elapsedRealtime() - published[0] > PUBLISH_MS) {
                        published[0] = SystemClock.elapsedRealtime();
                        INDEX.put(key, new State(new ArrayList<>(items), false));
                        onMain(NetworkIndex::changed);
                    }
                    return session.list(path);
                }, share.folder, items);
            }
            INDEX.put(key, new State(items, true));
            whole = true;
            save(app, share, items);
        } catch (Dropped e) {
            Log.i(TAG, "no longer set up");
        } catch (SmbFailure | RuntimeException e) {
            Log.w(TAG, "not gone through: " + e);
        } finally {
            boolean done = whole;
            onMain(() -> {
                BUSY.remove(key);
                if (wanted.contains(key)) {
                    NEXT_AT.put(key, SystemClock.elapsedRealtime() + (done ? FRESH_MS : RETRY_MS));
                } else {
                    INDEX.remove(key);
                }
                changed();
            });
        }
    }

    private static void onMain(Runnable action) {
        new Handler(Looper.getMainLooper()).post(action);
    }

    private static void changed() {
        if (listener != null) {
            listener.run();
        }
    }

    /** Adds to {@code out} what is in the folder {@code root}, each folder before what is in it. */
    static void walk(@NonNull Lister lister, @NonNull String root, @NonNull List<Item> out) throws SmbFailure {
        walk(lister, root, root, MAX_DEPTH, new int[]{MAX_FOLDERS}, out);
    }

    private static void walk(Lister lister, String root, String path, int depth, int[] left, List<Item> out)
            throws SmbFailure {
        if (left[0]-- <= 0) {
            return;
        }
        List<SmbSession.Entry> entries;
        try {
            entries = lister.list(path);
        } catch (SmbFailure e) {
            if (!path.equals(root) && (e.kind == SmbFailure.Kind.DENIED || e.kind == SmbFailure.Kind.MISSING)) {
                return; // closed to this login, or just gone: the others are still read
            }
            throw e;
        }
        Set<String> links = new HashSet<>();
        for (SmbSession.Entry entry : entries) {
            if (entry.link) {
                links.add(entry.name); // it may lead back up
            }
        }
        NetworkBooks.Listing listing = NetworkBooks.listing(entries);
        int at = out.size();
        for (String folder : listing.folders) {
            if (depth > 0 && !links.contains(folder)) {
                walk(lister, root, NetworkBooks.join(path, folder), depth - 1, left, out);
            }
        }
        for (String book : listing.books) {
            out.add(new Item(NetworkBooks.join(path, book), true, root));
        }
        if (!path.equals(root) && (listing.tracks > 0 || out.size() > at)) {
            out.add(at, new Item(path, false, root));
        }
    }

    /**
     * The folders and books of {@code shares} that answer {@code query}, those whose own name has all its words first.
     * Every word is somewhere in the path and at least one in the name itself, so "толстой война" finds the book and
     * "толстой" the author's folder, not everything in it.
     */
    @MainThread
    @NonNull
    public static List<Found> search(@NonNull List<SmbShare> shares, @NonNull String query) {
        List<String> words = TextNorm.tokens(query);
        List<Found> first = new ArrayList<>();
        List<Found> then = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (SmbShare share : shares) {
            State state = INDEX.get(share.key());
            if (state == null) {
                continue;
            }
            for (Item item : state.items) {
                int rank = rank(item, words);
                // a folder set up inside another one has the same books
                if (rank > 0 && seen.add(share.id + "/" + item.path)) {
                    (rank == 1 ? first : then).add(new Found(share, item.path, item.file));
                }
            }
        }
        first.addAll(then);
        return first;
    }

    /** 1: all the words are in its name; 2: the rest are in the folders above; 0: it does not answer. */
    static int rank(@NonNull Item item, @NonNull List<String> words) {
        int own = 0;
        for (String word : words) {
            if (item.name.contains(word)) {
                own++;
            } else if (!item.above.contains(word)) {
                return 0;
            }
        }
        return own == 0 ? 0 : own == words.size() ? 1 : 2;
    }

    /** {@code path} of the share {@code id} was deleted from the server. */
    @MainThread
    public static void removed(@NonNull Context context, @NonNull List<SmbShare> shares, @NonNull String id,
            @NonNull String path) {
        Context app = context.getApplicationContext();
        for (SmbShare share : shares) {
            State state = share.id.equals(id) ? INDEX.get(share.key()) : null;
            if (state == null) {
                continue;
            }
            List<Item> left = new ArrayList<>();
            for (Item item : state.items) {
                if (!NetworkBooks.within(item.path, path)) {
                    left.add(item);
                }
            }
            if (left.size() < state.items.size()) {
                INDEX.put(share.key(), new State(left, state.whole));
                if (state.whole) {
                    WORKER.execute(() -> save(app, share, left));
                }
            }
        }
    }

    private static AtomicFile file(Context app, String key) {
        return new AtomicFile(new File(new File(app.getNoBackupFilesDir(), DIR), nameOf(key)));
    }

    private static String nameOf(String key) {
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)) + ".txt";
    }

    /** A path a line; folders end with '/', as {@code ls -p} writes them. */
    @NonNull
    static String write(@NonNull List<Item> items) {
        StringBuilder text = new StringBuilder();
        for (Item item : items) {
            if (item.path.indexOf('\n') < 0) {
                text.append(item.path).append(item.file ? "\n" : "/\n");
            }
        }
        return text.toString();
    }

    @NonNull
    static List<Item> parse(@NonNull String text, @NonNull String root) {
        List<Item> items = new ArrayList<>();
        for (String path : text.split("\n")) {
            if (!path.isEmpty()) {
                boolean folder = path.endsWith("/");
                items.add(new Item(folder ? path.substring(0, path.length() - 1) : path, !folder, root));
            }
        }
        return items;
    }

    @WorkerThread
    private static void save(Context app, SmbShare share, List<Item> items) {
        AtomicFile file = file(app, share.key());
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(write(items).getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (IOException e) {
            Log.w(TAG, "not kept", e);
            if (out != null) {
                file.failWrite(out);
            }
        }
    }

    @WorkerThread
    @Nullable
    private static List<Item> load(Context app, SmbShare share) {
        try {
            return parse(new String(file(app, share.key()).readFully(), StandardCharsets.UTF_8), share.folder);
        } catch (FileNotFoundException e) {
            return null; // not gone through yet
        } catch (IOException e) {
            Log.w(TAG, "unreadable", e);
            return null;
        }
    }

    /** What is known of folders no longer set up is not kept. */
    @WorkerThread
    private static void prune(Context app) {
        File[] files = new File(app.getNoBackupFilesDir(), DIR).listFiles();
        if (files == null) {
            return;
        }
        Set<String> names = new HashSet<>();
        for (String key : wanted) {
            names.add(nameOf(key));
        }
        for (File file : files) {
            if (!names.contains(file.getName()) && !file.delete()) {
                Log.w(TAG, "left behind: " + file.getName());
            }
        }
    }
}
