package link.intertop.audiobooks.search;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import link.intertop.audiobooks.BookRemovedException;
import link.intertop.audiobooks.BookRestrictedException;
import link.intertop.audiobooks.CookesExeption;
import link.intertop.audiobooks.model.AudioModel;
import link.intertop.audiobooks.net.RateLimitedException;
import link.intertop.audiobooks.source.SourceParser;

import org.jsoup.HttpStatusException;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import io.reactivex.Flowable;
import io.reactivex.Scheduler;
import io.reactivex.schedulers.Schedulers;

/**
 * Whether a found book can be listened to on its site: its page is loaded and its chapters read, as the book's screen
 * does, without playing. Only the site's own takedown notice, or a LitRes trial in place of the book, makes a book
 * {@link State#REMOVED}; a site that did not answer, refused or showed something else leaves it {@link State#UNKNOWN}.
 * What is learnt, here, by a list ({@link PlayableCheck}) or by opening a book, is kept for some days ({@link KnownBooks}),
 * an unknown one not at all.
 */
public final class BookAvailability {

    /** Sites checked at once; the cards of one site one after another. */
    static final int PARALLEL = 4;
    static final long TIMEOUT_SECONDS = 20;
    /** The pause between two cards of one site. */
    static final long SITE_PAUSE_MS = 250;
    /** A site that did not answer this many times is not asked for its other cards. */
    static final int SILENT_LIMIT = 2;

    public enum State { CHECKING, AVAILABLE, REMOVED, UNKNOWN }

    public static final class Result {
        public static final Result CHECKING = new Result(State.CHECKING, 0);
        static final Result REMOVED = new Result(State.REMOVED, 0);
        /** Not played in the listener's country: as good as removed while it lasts. */
        static final Result RESTRICTED = new Result(State.REMOVED, 0);
        static final Result UNKNOWN = new Result(State.UNKNOWN, 0);

        public final State state;
        /** The chapters of an available book; 0 otherwise. */
        public final int chapters;

        Result(State state, int chapters) {
            this.state = state;
            this.chapters = chapters;
        }
    }

    /** The outcome for the card at {@link #url}. */
    public static final class Checked {
        public final String url;
        public final Result result;
        /** How much the failure says of the whole site: 0 nothing, {@link #SILENT_LIMIT} that it refuses the app. */
        final int silence;

        Checked(String url, Result result, int silence) {
            this.url = url;
            this.result = result;
            this.silence = silence;
        }
    }

    /** Reads a book's chapters and tells how many: {@link AudioModel#loadOnce} in production, a fake in tests. */
    interface Loader {
        int chapters(String url) throws Exception;
    }

    private static final String FILE = "books_known.bin";
    private static final long SAVE_DELAY_MS = 3_000;
    private static final KnownBooks KNOWN = new KnownBooks();
    /** The books closed to the listener's country, with when that was seen: another route may open them. */
    private static final Map<String, Long> RESTRICTED = new ConcurrentHashMap<>();
    static final long RESTRICTED_MS = TimeUnit.MINUTES.toMillis(30);
    private static boolean read;
    private static final AtomicBoolean SAVING = new AtomicBoolean();

    private BookAvailability() {
    }

    /** What is known of the book at {@code url} without asking its site; null when nothing. */
    @Nullable
    public static Result known(@NonNull Context context, @NonNull String url) {
        Long restricted = RESTRICTED.get(url);
        if (restricted != null && System.currentTimeMillis() - restricted < RESTRICTED_MS) {
            return Result.RESTRICTED;
        }
        Integer chapters = books(context).get(url, today());
        return chapters == null ? null : chapters == KnownBooks.REMOVED ? Result.REMOVED : loaded(chapters);
    }

    /** Keeps what opening or checking the book at {@code url} showed. */
    public static void learn(@NonNull Context context, @Nullable String url, @NonNull Result result) {
        if (url == null || result.state == State.UNKNOWN || result.state == State.CHECKING) {
            return;
        }
        if (result == Result.RESTRICTED) {
            RESTRICTED.put(url, System.currentTimeMillis());
            return;
        }
        RESTRICTED.remove(url);
        int chapters = result.state == State.REMOVED ? KnownBooks.REMOVED : Math.max(1, result.chapters);
        if (books(context).put(url, chapters, today()) && SAVING.compareAndSet(false, true)) {
            Context app = context.getApplicationContext();
            Schedulers.io().scheduleDirect(() -> {
                SAVING.set(false);
                save(app);
            }, SAVE_DELAY_MS, TimeUnit.MILLISECONDS); // the answers of a list come by the dozen
        }
    }

    private static int today() {
        return (int) TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis());
    }

    private static KnownBooks books(Context context) {
        synchronized (KNOWN) {
            if (!read) {
                read = true;
                File file = new File(context.getFilesDir(), FILE);
                if (file.exists()) {
                    try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
                        KNOWN.read(in, today());
                    } catch (IOException e) {
                        Log.w("BookAvailability", "known books not read", e); // learnt anew
                    }
                }
            }
        }
        return KNOWN;
    }

    private static synchronized void save(Context app) {
        AtomicFile file = new AtomicFile(new File(app.getFilesDir(), FILE));
        FileOutputStream raw = null;
        try {
            raw = file.startWrite();
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(raw));
            KNOWN.write(out, today());
            out.flush();
            file.finishWrite(raw);
        } catch (IOException e) {
            file.failWrite(raw);
            Log.w("BookAvailability", "known books not kept", e);
        }
    }

    /** The outcome of a load that gave {@code chapters}. */
    @NonNull
    public static Result loaded(int chapters) {
        return new Result(State.AVAILABLE, chapters);
    }

    /** The outcome of a load that failed with {@code error}. */
    @NonNull
    public static Result failed(@Nullable Throwable error) {
        return error instanceof BookRestrictedException ? Result.RESTRICTED
                : error instanceof BookRemovedException ? Result.REMOVED : Result.UNKNOWN;
    }

    /** Checks the cards {@code offers} on their sites, the first ones first; each outcome comes as it is ready, off the main thread. */
    @NonNull
    public static Flowable<Checked> check(@NonNull Collection<SearchGrouper.Offer> offers) {
        return check(offers, url -> AudioModel.loadOnce(url).size(), Schedulers.io(), Schedulers.computation());
    }

    @NonNull
    static Flowable<Checked> check(@NonNull Collection<SearchGrouper.Offer> offers, @NonNull Loader loader,
            @NonNull Scheduler io, @NonNull Scheduler clock) {
        return Flowable.defer(() -> {
            Queue queue = new Queue(offers);
            return Flowable.range(0, PARALLEL).flatMap(n -> worker(queue, loader, io, clock), PARALLEL);
        });
    }

    /** Checks card after card; ends when none is left, or only those of sites the other workers are at. */
    private static Flowable<Checked> worker(Queue queue, Loader loader, Scheduler io, Scheduler clock) {
        return Flowable.defer(() -> {
            SearchGrouper.Offer o = queue.next();
            if (o == null) {
                return Flowable.empty();
            }
            Flowable<Checked> one = queue.isSilent(o) ? Flowable.just(new Checked(o.url(), Result.UNKNOWN, 0))
                    : queue.isAsked(o) ? one(o, loader, io, clock).delaySubscription(SITE_PAUSE_MS,
                            TimeUnit.MILLISECONDS, clock)
                    : one(o, loader, io, clock);
            return one.doOnNext(checked -> queue.heard(o, checked)).doOnComplete(() -> queue.done(o))
                    .concatWith(worker(queue, loader, io, clock));
        });
    }

    /** The cards still to check, in the order they are shown; a site has one card out at a time. */
    private static final class Queue {
        private final LinkedList<SearchGrouper.Offer> waiting;
        private final Set<Object> busy = new HashSet<>();
        /** The sites asked so far, with their silences ({@link Checked#silence}) since their last answer. */
        private final Map<Object, Integer> silences = new HashMap<>();

        Queue(Collection<SearchGrouper.Offer> offers) {
            waiting = new LinkedList<>(offers);
        }

        @Nullable
        synchronized SearchGrouper.Offer next() {
            for (Iterator<SearchGrouper.Offer> it = waiting.iterator(); it.hasNext(); ) {
                SearchGrouper.Offer o = it.next();
                if (busy.add(site(o))) {
                    it.remove();
                    return o;
                }
            }
            return null;
        }

        synchronized boolean isAsked(SearchGrouper.Offer o) {
            return silences.containsKey(site(o));
        }

        synchronized boolean isSilent(SearchGrouper.Offer o) {
            Integer silence = silences.get(site(o));
            return silence != null && silence >= SILENT_LIMIT;
        }

        synchronized void heard(SearchGrouper.Offer o, Checked checked) {
            Integer was = silences.get(site(o));
            int before = was == null ? 0 : was;
            silences.put(site(o), before >= SILENT_LIMIT ? before : checked.silence == 0 ? 0
                    : before + checked.silence);
        }

        synchronized void done(SearchGrouper.Offer o) {
            busy.remove(site(o));
        }

        private static Object site(SearchGrouper.Offer o) {
            return o.source == null ? o.url() : o.source;
        }
    }

    private static Flowable<Checked> one(SearchGrouper.Offer o, Loader loader, Scheduler io, Scheduler clock) {
        String url = o.url();
        SourceParser parser = o.source == null ? null : o.source.parser;
        long limit = Math.max(TIMEOUT_SECONDS, parser == null ? 0 : parser.timeoutMs() / 1000 + 5);
        return Flowable.fromCallable(() -> {
            try {
                return new Checked(url, loaded(loader.chapters(url)), 0);
            } catch (Exception e) {
                return new Checked(url, failed(e), silence(e));
            }
        }).subscribeOn(io).timeout(limit, TimeUnit.SECONDS, clock)
                .onErrorReturnItem(new Checked(url, Result.UNKNOWN, 1));
    }

    /** A page's own error (a status, a page without chapters) says nothing of the site's other pages. */
    static int silence(Throwable error) {
        Throwable e = error instanceof UncheckedIOException && error.getCause() != null ? error.getCause() : error;
        if (e instanceof RateLimitedException || e instanceof CookesExeption) {
            return SILENT_LIMIT; // the site asked to wait, or wants its check passed: every page says the same
        }
        return e instanceof IOException && !(e instanceof HttpStatusException) ? 1 : 0;
    }

    /** How many sites (the mirrors of one catalog count once) have the book, lost it, or could not be asked. */
    public static final class Summary {
        public final int sites;
        public final int checking;
        public final int available;
        public final int removed;
        public final int unknown;

        private Summary(int sites, int checking, int available, int removed) {
            this.sites = sites;
            this.checking = checking;
            this.available = available;
            this.removed = removed;
            this.unknown = sites - checking - available - removed;
        }

        /** {@code results}: by URL; a card without one is unknown. */
        @NonNull
        public static Summary of(@NonNull Collection<SearchGrouper.Offer> offers,
                @NonNull Map<String, Result> results) {
            Map<Object, State> sites = new LinkedHashMap<>();
            for (SearchGrouper.Offer o : offers) {
                Object site = o.source == null ? o.url() : o.source;
                Result r = results.get(o.url());
                State now = r == null ? State.UNKNOWN : r.state;
                State was = sites.get(site);
                sites.put(site, was == null || weight(now) > weight(was) ? now : was);
            }
            int[] count = new int[State.values().length];
            for (State s : sites.values()) {
                count[s.ordinal()]++;
            }
            return new Summary(sites.size(), count[State.CHECKING.ordinal()], count[State.AVAILABLE.ordinal()],
                    count[State.REMOVED.ordinal()]);
        }

        /** Of a site's cards the best tells: one that plays, then one still checked, then one not known. */
        private static int weight(State s) {
            switch (s) {
                case AVAILABLE:
                    return 3;
                case CHECKING:
                    return 2;
                case UNKNOWN:
                    return 1;
                default:
                    return 0;
            }
        }
    }
}
