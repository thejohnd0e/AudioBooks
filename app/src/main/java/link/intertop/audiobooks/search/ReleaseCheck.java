package link.intertop.audiobooks.search;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.model.NewReleases;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.SeriesPOJO;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.PersonBookDao;
import link.intertop.audiobooks.room.PersonBookEntity;
import io.reactivex.Flowable;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.schedulers.Schedulers;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * New books of the favourite authors and readers: once a day, some time after the app starts and only on an unmetered
 * network, the first page of each person's listing on each active site is looked at, and the books not seen before
 * are kept (model.NewReleases, the table person_book) for the Continue screen. Gentle with the sites: at most two sites
 * at once, one request per person and site, a pause between the requests to one site, and a site that answers "too
 * many requests" or refuses is left alone until tomorrow. It never fails the app.
 */
public final class ReleaseCheck {

    /** The setting: on by default. */
    public static final String PREF_ENABLED = "pref_check_releases";
    static final String PREF_CHECKED_AT = "release_check_at";
    /** Persons already looked at once on a site ({@link NewReleases#marker}): the first look makes nothing news. */
    static final String PREF_BASELINED = "release_baselined";
    /** The check waits this long after the start: the user's own pages and the sources' check come first. */
    static final long START_DELAY_SECONDS = 90;
    /** Sites asked at once. */
    static final int PARALLEL = 2;
    /** Between two requests to one site. */
    static final long PAUSE_MS = 2_000;

    private ReleaseCheck() {
    }

    /** One listing to look at. */
    static final class Job {
        final int kind;
        final String key;
        final String url;

        Job(int kind, String key, String url) {
            this.kind = kind;
            this.key = key;
            this.url = url;
        }
    }

    /** Starts the check when it is on, a day has passed and the network is unmetered; never fails. */
    @SuppressLint("CheckResult") // process-wide and short: it ends by itself, nothing to dispose
    public static void checkIfDue(@NonNull Context context) {
        final Context app = context.getApplicationContext();
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(app);
        if (!prefs.getBoolean(PREF_ENABLED, true)
                || !SourceHealth.due(prefs.getLong(PREF_CHECKED_AT, 0), System.currentTimeMillis())
                || !SourceHealth.unmetered(app)) {
            return;
        }
        Flowable.timer(START_DELAY_SECONDS, TimeUnit.SECONDS, Schedulers.io())
                .flatMap(tick -> SourceHealth.unmetered(app) && prefs.getBoolean(PREF_ENABLED, true)
                        ? run(app, prefs) : Flowable.<Integer>empty())
                .subscribe(done -> { }, e -> Log.w("ReleaseCheck", "The release check failed", e),
                        () -> { });
    }

    /**
     * The same check at once, for the «Проверить сейчас» button: no wait for the day, the start delay or the Wi-Fi
     * (the user asked). {@code done} runs on the main thread whatever the result.
     */
    @SuppressLint("CheckResult") // short: it ends by itself, nothing to dispose
    public static void checkNow(@NonNull Context context, @NonNull Runnable done) {
        final Context app = context.getApplicationContext();
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(app);
        run(app, prefs)
                .ignoreElements()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(done::run, e -> {
                    Log.w("ReleaseCheck", "The release check failed", e);
                    done.run();
                });
    }

    /** The sites' jobs: {@code people}' listing on each active site that has one; a person has one per site at most. */
    @NonNull
    static Map<Provider, List<Job>> plan(@NonNull List<FavoritePeople.Person> people,
            @NonNull List<Provider> active) {
        Map<Provider, List<Job>> jobs = new EnumMap<>(Provider.class);
        for (FavoritePeople.Person person : people) {
            if (person.key == null) {
                continue;
            }
            for (Provider provider : active) {
                String url = person.urlFor(provider);
                if (url != null) {
                    List<Job> list = jobs.get(provider);
                    if (list == null) {
                        list = new ArrayList<>();
                        jobs.put(provider, list);
                    }
                    list.add(new Job(person.kind, person.key, url));
                }
            }
        }
        return jobs;
    }

    private static Flowable<Integer> run(Context app, SharedPreferences prefs) {
        FavoritePeople favorites = FavoritePeople.get(app);
        List<FavoritePeople.Person> people = new ArrayList<>();
        for (int kind : FavoritePeople.KINDS) {
            people.addAll(favorites.all(kind));
        }
        forgetRemoved(app, prefs, people);
        Map<Provider, List<Job>> jobs = plan(people, Sources.active());
        return Flowable.fromIterable(jobs.entrySet())
                .flatMap(e -> Flowable.fromCallable(() -> {
                    lookAt(app, prefs, e.getKey(), e.getValue());
                    return 1;
                }).subscribeOn(Schedulers.io()), PARALLEL)
                .doOnComplete(() -> {
                    AppDatabase.getDatabase(app).personBookDao()
                            .expireNew(System.currentTimeMillis() - NewReleases.FRESH_MS);
                    prefs.edit().putLong(PREF_CHECKED_AT, System.currentTimeMillis()).apply();
                });
    }

    /**
     * What was kept of persons no longer favourite goes: their books are no news to anyone, and the first look at
     * them is forgotten too, so one favoured again later only learns what is there (not all of it news).
     */
    private static void forgetRemoved(Context app, SharedPreferences prefs, List<FavoritePeople.Person> people) {
        Set<String> looked = prefs.getStringSet(PREF_BASELINED, new HashSet<String>());
        Set<String> still = stillLooked(looked, people);
        if (still.size() != looked.size()) {
            prefs.edit().putStringSet(PREF_BASELINED, still).apply();
        }
        PersonBookDao dao = AppDatabase.getDatabase(app).personBookDao();
        for (int kind : FavoritePeople.KINDS) {
            Set<String> keep = new HashSet<>();
            for (FavoritePeople.Person person : people) {
                if (person.kind == kind) {
                    keep.add(person.key);
                }
            }
            for (String key : dao.getPersonKeys(kind)) {
                if (!keep.contains(key)) {
                    dao.deletePerson(kind, key);
                }
            }
        }
    }

    /**
     * The new books that can be listened to: nobody needs news of a trial. One left out is not kept as seen, so it is
     * news on the day its site has it. The first look, which only learns what is there, asks nothing.
     */
    private static List<BookPOJO> playable(Context app, Provider provider, List<BookPOJO> unseen, boolean asks) {
        if (!asks || unseen.isEmpty()) {
            return unseen;
        }
        try {
            return PlayableCheck.keep(app, provider, ProviderPage.of(unseen, false)).items;
        } catch (java.io.InterruptedIOException left) {
            return java.util.Collections.emptyList(); // looked at the next time
        }
    }

    /** The {@link NewReleases#marker}s of {@code looked} that are of one of {@code people}. */
    @NonNull
    static Set<String> stillLooked(@NonNull Set<String> looked, @NonNull List<FavoritePeople.Person> people) {
        Set<String> keep = new HashSet<>();
        for (FavoritePeople.Person person : people) {
            if (person.key != null) {
                keep.add(person.kind + "|" + person.key);
            }
        }
        Set<String> out = new HashSet<>();
        for (String marker : looked) {
            int site = marker.lastIndexOf('|');
            if (site > 0 && keep.contains(marker.substring(0, site))) {
                out.add(marker);
            }
        }
        return out;
    }

    /** One site's listings, one after another with a pause; stops at the first sign that the site wants peace. */
    private static void lookAt(Context app, SharedPreferences prefs, Provider provider, List<Job> jobs) {
        for (Job job : jobs) {
            if (!SourceHealth.unmetered(app)) {
                return; // the network changed meanwhile
            }
            ProviderPage<BookPOJO> page;
            try {
                page = job.kind == FavoritePeople.SERIES ? seriesPage(provider, job.url)
                        : provider.parser.loadListing(job.url, 1);
            } catch (IOException | RuntimeException e) {
                Log.w("ReleaseCheck", provider.prefValue + ": " + job.url, e);
                page = null;
            }
            if (page != null && (page.status == ProviderPage.Status.RATE_LIMITED
                    || page.status == ProviderPage.Status.BLOCKED || page.challenge)) {
                return;
            }
            if (page != null && !page.isFailure()) {
                keep(app, prefs, provider, job, page.items);
            }
            try {
                Thread.sleep(PAUSE_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /**
     * The card of {@code listed} from its own page (cover, people, genre, time), after the pause a site is owed;
     * {@code listed} itself when the page does not answer.
     */
    @NonNull
    private static BookPOJO card(Provider provider, BookPOJO listed) {
        try {
            Thread.sleep(PAUSE_MS);
            String url = listed.getUrl();
            link.intertop.audiobooks.pojo.DescriptionPOJO d = provider.parser.description(
                    link.intertop.audiobooks.model.BookPages.get(url, provider.parser::fetch), url);
            if (d == null) {
                return listed;
            }
            BookPOJO book = BookPOJO.of(d, url);
            if (book.getName() == null || book.getName().trim().isEmpty()) {
                book.setName(listed.getName());
            }
            if (book.getPhoto() == null || book.getPhoto().isEmpty()) {
                book.setPhoto(listed.getPhoto());
            }
            return book;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return listed;
        } catch (IOException | RuntimeException e) {
            Log.w("ReleaseCheck", provider.prefValue + ": " + listed.getUrl(), e);
            return listed;
        }
    }

    /**
     * The series of the book at {@code bookUrl} as a listing's first page; none is no answer (null), not an empty
     * series: a page that failed to show its series must not make the next look's books all news.
     */
    @androidx.annotation.Nullable
    private static ProviderPage<BookPOJO> seriesPage(Provider provider, String bookUrl) throws IOException {
        List<BookPOJO> books = seriesBooks(provider.parser.loadSeries(bookUrl));
        return books.isEmpty() ? null : ProviderPage.of(books, false);
    }

    /**
     * The books a series page lists, as a listing's: a row without a link (the page's own book on some sites) is
     * left out, the page it is on is known already.
     */
    @NonNull
    static List<BookPOJO> seriesBooks(@NonNull List<SeriesPOJO> series) {
        List<BookPOJO> books = new ArrayList<>();
        for (SeriesPOJO item : series) {
            String url = item.getUrl();
            if (url == null || url.trim().isEmpty() || item.getName() == null || item.getName().trim().isEmpty()) {
                continue;
            }
            BookPOJO book = new BookPOJO();
            book.setUrl(url.trim());
            book.setName(item.getName().trim());
            book.setPhoto(item.getPhoto());
            books.add(book);
        }
        return books;
    }

    static void keep(Context app, SharedPreferences prefs, Provider provider, Job job,
            List<BookPOJO> items) {
        PersonBookDao dao = AppDatabase.getDatabase(app).personBookDao();
        String marker = NewReleases.marker(job.kind, job.key, provider.prefValue);
        Set<String> looked = new HashSet<>(prefs.getStringSet(PREF_BASELINED, new HashSet<String>()));
        boolean baselined = looked.contains(marker);
        Set<String> known = new HashSet<>(dao.getKnownUrls(job.kind, job.key));
        long now = System.currentTimeMillis();
        for (BookPOJO book : items) {
            String genre = book.getGenre();
            if (book.getUrl() != null && known.contains(book.getUrl()) && genre != null && !genre.isEmpty()) {
                dao.fillGenre(job.kind, job.key, book.getUrl(), genre);
            }
        }
        for (BookPOJO listed : playable(app, provider, NewReleases.unseen(known, items), baselined)) {
            // a series page lists names only: a new book of it is read from its own page (one request, news only)
            BookPOJO book = baselined && job.kind == FavoritePeople.SERIES ? card(provider, listed) : listed;
            PersonBookEntity row = new PersonBookEntity();
            row.kind = job.kind;
            row.personKey = job.key;
            row.urlBook = book.getUrl();
            row.name = book.getName();
            row.photo = book.getPhoto();
            row.author = book.getAutor();
            row.artist = book.getArtist();
            row.time = book.getTime();
            row.genre = book.getGenre();
            row.foundAt = now;
            row.isNew = baselined; // the first look only learns what is there
            dao.insert(row);
        }
        if (!baselined) {
            looked.add(marker);
            prefs.edit().putStringSet(PREF_BASELINED, looked).apply();
        }
    }
}
