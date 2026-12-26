package link.intertop.audiobooks.search;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import link.intertop.audiobooks.model.AudioModel;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.search.BookAvailability.Result;
import link.intertop.audiobooks.search.BookAvailability.State;

import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import io.reactivex.Observable;
import io.reactivex.subjects.PublishSubject;
import io.reactivex.subjects.Subject;

/**
 * Keeps out of the lists and the search what cannot be listened to: a book taken down, or one a site keeps only a LitRes
 * trial of. The lists of {@link #MIXED} sites do not tell such books from the others (26.12.2026: 12 of 12 in the ratings
 * of Книгоблуд), so before a page of theirs is shown, the pages of its books not known yet ({@link BookAvailability})
 * are opened, a few at a time, for {@link #WAIT_MS} at most. A book not answered by then is shown; what is learnt after
 * it is told by {@link #late}. The listener's own lists (favourites, history, downloads) are never checked.
 */
public final class PlayableCheck {

    /** The sites whose lists mix in books they do not play; the others mark theirs in the list, or have none. */
    static final Set<Provider> MIXED = Collections.unmodifiableSet(EnumSet.of(Provider.KNIGAVUHE, Provider.KNIGOBLUD,
            Provider.OTRUB, Provider.POLEKNIG, Provider.UKNIG, Provider.AUDIOKNIGI_FUN, Provider.AKNIG_XYZ,
            Provider.AUDIOKNIGA_LIFE, Provider.LIS10BOOK, Provider.AUDIOKNIGA_ONE, Provider.BIBLUS,
            Provider.AUDIOKNIGA_ONLINE, Provider.AUDIOKNIGI_PRO, Provider.BOOKISH, Provider.GOLOSKNIG,
            Provider.GOLOSOM));

    /** How long a page of a list waits for the answers. */
    static final long WAIT_MS = 3_000;
    /** Books of one site opened at once, and of all sites together (a search asks them side by side). */
    static final int PER_SITE = 4;
    private static final int THREADS = 12;
    /**
     * Books of one site a search checks on a network that counts its megabytes: many sites answer at once, 10–20 KB a
     * book. A list, one site's, is checked whole.
     */
    private static final int METERED_BOOKS = 10;
    /** A site that refused (a rate limit, its check) or did not answer is left alone for this long. */
    static final long PAUSE_MS = TimeUnit.MINUTES.toMillis(10);

    /** Reads a book's chapters and tells how many. */
    interface Loader {
        int chapters(String url) throws Exception;
    }

    /** What is known of a book, and keeps what is learnt. */
    interface Memory {
        @Nullable
        Result known(String url);

        void learn(String url, Result result);
    }

    /** Tells which books are worth a request. */
    public interface Worth {
        boolean check(BookPOJO book);
    }

    private static final Map<Provider, Long> PAUSED = new ConcurrentHashMap<>();
    private static final Subject<Boolean> LATE = PublishSubject.<Boolean>create().toSerialized();
    private static final Executor POOL = pool();

    private PlayableCheck() {
    }

    private static Executor pool() {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(THREADS, THREADS, 10, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(), work -> {
            Thread t = new Thread(work, "playable-check");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY + 1);
            return t;
        });
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    /** Books were found not to play after their page had been shown: the lists on screen may leave them out. */
    @NonNull
    public static Observable<Boolean> late() {
        return LATE;
    }

    /** The books of a list's {@code page} that can be listened to, as far as could be learnt in time. Off the main thread. */
    @NonNull
    public static ProviderPage<BookPOJO> keep(@Nullable Context context, @NonNull Provider provider,
            @NonNull ProviderPage<BookPOJO> page) throws InterruptedIOException {
        return keep(context, provider, page, book -> true, Integer.MAX_VALUE);
    }

    /** As {@link #keep(Context, Provider, ProviderPage)} for what a search found: only the {@code worth} ones are opened. */
    @NonNull
    public static ProviderPage<BookPOJO> keepFound(@Nullable Context context, @NonNull Provider provider,
            @NonNull ProviderPage<BookPOJO> page, @NonNull Worth worth) throws InterruptedIOException {
        return keep(context, provider, page, worth,
                context == null || SourceHealth.unmetered(context) ? Integer.MAX_VALUE : METERED_BOOKS);
    }

    /** The addresses of {@code urls}, books of one site, that can be listened to, as far as could be learnt in time. */
    @NonNull
    public static Set<String> keepUrls(@Nullable Context context, @NonNull Provider provider,
            @NonNull Collection<String> urls) throws InterruptedIOException {
        List<BookPOJO> books = new ArrayList<>();
        for (String url : urls) {
            BookPOJO book = new BookPOJO();
            book.setUrl(url);
            books.add(book);
        }
        Set<String> kept = new HashSet<>();
        for (BookPOJO book : keep(context, provider, ProviderPage.of(books, false)).items) {
            kept.add(book.getUrl());
        }
        return kept;
    }

    private static ProviderPage<BookPOJO> keep(Context context, Provider provider, ProviderPage<BookPOJO> page,
            Worth worth, int most) throws InterruptedIOException {
        if (context == null || page.items.isEmpty()) {
            return page;
        }
        Memory memory = new Memory() {
            @Override
            public Result known(String url) {
                return BookAvailability.known(context, url);
            }

            @Override
            public void learn(String url, Result result) {
                BookAvailability.learn(context, url, result);
            }
        };
        return keep(provider, page, worth, most, memory, AudioModel::count, POOL, WAIT_MS);
    }

    static ProviderPage<BookPOJO> keep(Provider provider, ProviderPage<BookPOJO> page, Worth worth, int most,
            Memory memory, Loader loader, Executor pool, long waitMs) throws InterruptedIOException {
        if (MIXED.contains(provider) && !isPaused(provider)) {
            Queue<String> asked = new ConcurrentLinkedQueue<>();
            int count = 0;
            for (BookPOJO book : page.items) {
                String url = book.getUrl();
                if (count < most && url != null && memory.known(url) == null && worth.check(book)
                        && !provider.parser.opensAsListing(url)) {
                    asked.add(url);
                    count++;
                }
            }
            if (count > 0) {
                ask(provider, asked, count, memory, loader, pool, waitMs);
            }
        }
        List<BookPOJO> kept = new ArrayList<>();
        for (BookPOJO book : page.items) {
            if (!isGone(memory.known(String.valueOf(book.getUrl())))) {
                kept.add(book);
            }
        }
        return kept.size() == page.items.size() ? page : ProviderPage.of(kept, page.hasMore, page.items.size());
    }

    private static void ask(Provider provider, Queue<String> asked, int count, Memory memory, Loader loader,
            Executor pool, long waitMs) throws InterruptedIOException {
        CountDownLatch left = new CountDownLatch(count);
        AtomicBoolean shown = new AtomicBoolean();
        AtomicBoolean news = new AtomicBoolean();
        AtomicBoolean silent = new AtomicBoolean();
        for (int i = Math.min(PER_SITE, count); i > 0; i--) {
            pool.execute(() -> {
                for (String url = asked.poll(); url != null; url = asked.poll()) {
                    try {
                        Result result = check(provider, url, asked, left, silent, loader);
                        memory.learn(url, result);
                        if (shown.get() && isGone(result)) {
                            news.set(true);
                        }
                    } finally {
                        left.countDown();
                        if (left.getCount() == 0 && news.getAndSet(false)) {
                            LATE.onNext(true); // once, after the last of them
                        }
                    }
                }
            });
        }
        try {
            if (!left.await(waitMs, TimeUnit.MILLISECONDS)) {
                shown.set(true);
            }
        } catch (InterruptedException e) {
            drop(asked, left); // the list was left
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("left while checking " + provider.title);
        }
    }

    private static Result check(Provider provider, String url, Queue<String> asked, CountDownLatch left,
            AtomicBoolean silent, Loader loader) {
        try {
            return BookAvailability.loaded(loader.chapters(url));
        } catch (Exception e) {
            int silence = BookAvailability.silence(e);
            if (silence >= BookAvailability.SILENT_LIMIT || silence > 0 && silent.getAndSet(true)) {
                PAUSED.put(provider, System.nanoTime());
                drop(asked, left);
            }
            return BookAvailability.failed(e);
        }
    }

    private static void drop(Queue<String> asked, CountDownLatch left) {
        while (asked.poll() != null) {
            left.countDown();
        }
    }

    private static boolean isPaused(Provider provider) {
        Long since = PAUSED.get(provider);
        return since != null && System.nanoTime() - since < TimeUnit.MILLISECONDS.toNanos(PAUSE_MS);
    }

    static void resume() {
        PAUSED.clear();
    }

    /** Known not to play: a book no list needs to show. Costs no request; true only for what was learnt before. */
    public static boolean isGone(@Nullable Context context, @Nullable String url) {
        return context != null && url != null && isGone(BookAvailability.known(context, url));
    }

    private static boolean isGone(@Nullable Result result) {
        return result != null && result.state == State.REMOVED;
    }
}
