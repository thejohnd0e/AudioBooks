package link.intertop.audiobooks.policy;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import link.intertop.audiobooks.R;
import link.intertop.audiobooks.model.FavoritePeople;

/**
 * Which article of the Russian Wikipedia is about an author: assets/people/articles.bin, made by
 * tools/authors/build_articles.py, where the format is described. The name leads to the person of {@link AuthorFacts}, so
 * the article, the years and the country are of one man; a name that may be a namesake's has no article at all.
 */
public final class AuthorArticles {

    private static final String ASSET = "people/articles.bin";
    private static final int MAGIC = 0x41525432; // ART2
    private static final int PHOTO = 1 << 31;
    /** The article is shown only for a book known as the person's: a namesake writes too, or the person is no writer. */
    private static final int BOOK = 1 << 30;
    /** The author's photo is the one the page shows, though it isn't free. */
    private static final int ANY = 1 << 29;
    /** A book of more authors than that is a collection: nobody's life is told by it. */
    private static final int MOST = 4;

    /** An author with an article. */
    public static final class Author implements Serializable {
        /** As the site writes it. */
        public final String name;
        /** The number of the page. */
        public final int page;
        /** The free picture of the page is the author's photo, not a signature or a grave. */
        public final boolean photo;
        /** The page has only a photo that isn't free: it is shown as the article shows it. */
        public final boolean fair;
        /** The name of the author's picture on Wikimedia Commons when the page has no free one of its own. */
        @Nullable
        public final String picture;
        private final int born, died;
        private final long countries;

        Author(String name, int page, boolean photo, boolean fair, @Nullable String picture,
               @NonNull AuthorFacts.Person person) {
            this.name = name;
            this.page = page;
            this.photo = photo;
            this.fair = fair;
            this.picture = picture;
            born = person.born;
            died = person.died;
            countries = person.countries;
        }

        /** "1860–1904"; "род. 1955" of the living, empty when unknown. */
        @NonNull
        public String years() {
            if (born < 0 || died < 0) {
                return ""; // before our era the article itself tells it better
            }
            return born == 0 ? died == 0 ? "" : "ум. " + died : died == 0 ? "род. " + born : born + "–" + died;
        }

        /** "Россия", "Великобритания, США"; empty when unknown, or when there are too many to tell anything. */
        @NonNull
        public String country(@NonNull Context context) {
            List<String> all = new ArrayList<>();
            for (Country country : Country.values()) {
                // the filter's groups of countries are nobody's own
                if ((countries & country.bit()) != 0 && country != Country.OTHER && country != Country.OLD
                        && country != Country.YU) {
                    all.add(context.getString(country == Country.RU ? R.string.author_country_ru : country.title));
                }
            }
            return all.size() > 2 ? "" : String.join(", ", all);
        }
    }

    private static AuthorArticles sArticles;

    private final ByteBuffer mData;
    private final int mCount;
    /** The pictures' names by the numbers of the pages. */
    private final Map<Integer, String> mPictures = new HashMap<>();

    private AuthorArticles(@NonNull ByteBuffer data) {
        if (data.getInt(0) != MAGIC) {
            throw new IllegalArgumentException("not an ART2 table");
        }
        mData = data;
        mCount = data.getInt(4);
        ByteBuffer rest = data.duplicate();
        rest.position(8 + 8 * mCount);
        for (int left = rest.getInt(); left > 0; left--) {
            int page = rest.getInt();
            byte[] name = new byte[rest.getShort()];
            rest.get(name);
            mPictures.put(page, new String(name, StandardCharsets.UTF_8));
        }
    }

    @VisibleForTesting
    @NonNull
    static AuthorArticles of(@NonNull InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 18);
        byte[] buffer = new byte[1 << 16];
        for (int n; (n = in.read(buffer)) > 0; ) {
            out.write(buffer, 0, n);
        }
        return new AuthorArticles(ByteBuffer.wrap(out.toByteArray()));
    }

    /** The authors of the book who have an article, as the page names them; reads the tables, so off the main thread. */
    @NonNull
    public static List<Author> of(@NonNull Context context, @Nullable String authors, @Nullable String title) {
        AuthorArticles articles;
        synchronized (AuthorArticles.class) {
            if (sArticles == null) {
                try (InputStream in = context.getApplicationContext().getAssets().open(ASSET)) {
                    sArticles = of(in);
                } catch (IOException e) {
                    Log.e("AuthorArticles", "the articles' table is not read", e);
                    return new ArrayList<>();
                }
            }
            articles = sArticles;
        }
        return articles.of(AuthorFacts.get(context), authors, title);
    }

    @VisibleForTesting
    @NonNull
    List<Author> of(@NonNull AuthorFacts facts, @Nullable String authors, @Nullable String title) {
        List<Author> out = new ArrayList<>();
        List<String> names = names(authors);
        if (names.size() > MOST) {
            return out;
        }
        for (String name : names) {
            Integer hash = facts.hashOf(name);
            int found = hash == null ? 0 : find(hash);
            if (found == 0) {
                continue;
            }
            AuthorFacts.Person person = facts.person(name);
            boolean ask = person != null && (person.unsure || (found & BOOK) != 0);
            if (person != null && (!ask || facts.year(name, title) != 0)) {
                int page = found & ~(PHOTO | BOOK | ANY);
                out.add(new Author(name, page, (found & PHOTO) != 0, (found & ANY) != 0,
                        mPictures.get(page), person));
            }
        }
        return out;
    }

    /** The authors one by one; «Аркадий и Борис Стругацкие», «Стругацкие Аркадий и Борис» are two of one surname. */
    @VisibleForTesting
    @NonNull
    static List<String> names(@Nullable String authors) {
        List<String> names = new ArrayList<>(FavoritePeople.split(authors));
        if (names.size() < 2) {
            return names;
        }
        String first = names.get(0), last = names.get(names.size() - 1);
        int space = first.indexOf(' ');
        if (space > 2 && first.startsWith("ие", space - 2) && last.indexOf(' ') < 0) {
            String surname = first.substring(0, space - 1) + "й";
            names.set(0, surname + first.substring(space));
            for (int i = 1; i < names.size(); i++) {
                if (names.get(i).indexOf(' ') < 0) {
                    names.set(i, surname + " " + names.get(i));
                }
            }
            return names;
        }
        space = last.lastIndexOf(' ');
        if (space > 0 && last.endsWith("ие")) {
            String surname = last.substring(space + 1, last.length() - 1) + "й";
            for (int i = 0; i < names.size(); i++) {
                String name = names.get(i);
                if (i == names.size() - 1) {
                    names.set(i, last.substring(0, space + 1) + surname);
                } else if (name.indexOf(' ') < 0) {
                    names.set(i, name + " " + surname);
                }
            }
        }
        return names;
    }

    /** The page's number with {@link #PHOTO}, {@link #BOOK} and {@link #ANY}, or 0. */
    private int find(int hash) {
        int lo = 0;
        int hi = mCount - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int order = Integer.compareUnsigned(mData.getInt(8 + 4 * mid), hash);
            if (order == 0) {
                return mData.getInt(8 + 4 * (mCount + mid));
            }
            if (order < 0) {
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return 0;
    }
}
