package link.intertop.audiobooks.search;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import link.intertop.audiobooks.download.BookDownloads;
import link.intertop.audiobooks.model.BookPlace;
import link.intertop.audiobooks.search.BookAvailability.Result;
import link.intertop.audiobooks.search.BookAvailability.State;
import link.intertop.audiobooks.search.SearchGrouper.Narration;
import link.intertop.audiobooks.search.SearchGrouper.Offer;

/**
 * The site a recording opens from when the listener names none. Every site keeps its own place in a book, so the one
 * where it was started comes first, then the one it was downloaded from; else the first in the listener's order of
 * sites that answers.
 */
public final class NarrationChoice {

    private final Map<String, Result> results;
    private final Map<String, BookPlace> places;

    /** Both by URL, and read anew at each question: the sites' answers come one by one. */
    public NarrationChoice(@NonNull Map<String, Result> results, @NonNull Map<String, BookPlace> places) {
        this.results = results;
        this.places = places;
    }

    @NonNull
    public BookPlace place(@NonNull Offer o) {
        BookPlace place = places.get(o.url());
        return place == null ? BookPlace.NONE : place;
    }

    /** The site no longer plays it. A book downloaded whole plays all the same. */
    public boolean gone(@NonNull Offer o) {
        Result r = results.get(o.url());
        return r != null && r.state == State.REMOVED && !place(o).downloaded();
    }

    /** {@code offers} without those that are {@link #gone}. */
    @NonNull
    public List<Offer> playable(@NonNull List<Offer> offers) {
        List<Offer> out = new ArrayList<>();
        for (Offer o : offers) {
            if (!gone(o)) {
                out.add(o);
            }
        }
        return out;
    }

    /** The card to open among {@code offers}, which stand in the listener's order of sites; null when all are gone. */
    @Nullable
    public Offer of(@NonNull List<Offer> offers) {
        Offer best = null;
        for (Offer o : playable(offers)) {
            if (best == null || rank(o) < rank(best)
                    || rank(o) == rank(best) && place(o).percent > place(best).percent) {
                best = o;
            }
        }
        return best;
    }

    private int rank(Offer o) {
        BookPlace place = place(o);
        if (place.begun) {
            return 0;
        }
        if (place.downloaded()) {
            return 1;
        }
        if (place.listened()) {
            return 2;
        }
        if (place.downloads == BookDownloads.PART) {
            return 3;
        }
        Result r = results.get(o.url());
        return r != null && r.state == State.UNKNOWN ? 5 : 4; // a site that is silent now would only show an error
    }

    /** The recordings some site still plays: the started one first, then the downloaded one, the rest as they stood. */
    @NonNull
    public List<Narration> order(@NonNull List<Narration> narrations) {
        List<Narration> out = new ArrayList<>();
        for (Narration n : narrations) {
            if (of(n.offers) != null) {
                out.add(n);
            }
        }
        Collections.sort(out, (a, b) -> Integer.compare(Math.min(2, rank(of(a.offers))), Math.min(2, rank(of(b.offers)))));
        return out;
    }
}
