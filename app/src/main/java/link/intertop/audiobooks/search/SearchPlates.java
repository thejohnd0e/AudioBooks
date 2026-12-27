package link.intertop.audiobooks.search;

import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.pojo.SearcheblPOJO;
import link.intertop.audiobooks.pojo.SearchebleArrayPOJO;
import link.intertop.audiobooks.search.SearchGrouper.Offer;
import link.intertop.audiobooks.search.SearchRequest.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The author, reader and series plates above the results: the sites' own lists (Книга в ухе's, ABMP3's authors) and the
 * authors, readers and series of the found cards that hold the whole query by themselves, so that every site's
 * results bring plates, whichever sites are on. A person's plate opens their books on every site. One plate per person however spelled ("Кинг Стивен" is
 * "Стивен Кинг") and per series; the sites' own plate wins, its link lists the most. Under a site's tab only that
 * site's plates. The most found cards first, the sites' own order next.
 */
final class SearchPlates {

    private static final class Plate {
        /** Null until a card brings a usable name and link; the cards count all the same. */
        SearchebleArrayPOJO item;
        /** The site's own series name carries its author after it ("Кингсбридж Кена Фоллетта"). */
        final boolean server;
        int cards;

        Plate(SearchebleArrayPOJO item, boolean server) {
            this.item = item;
            this.server = server;
        }
    }

    private SearchPlates() {
    }

    /** {@code person}: the kind of the person whose books these are, who needs no plate of their own; -1 in a search. */
    static SearcheblPOJO of(List<Offer> offers, SearchRequest request, SearcheblPOJO server, Provider tab, int person) {
        Map<String, Plate> authors = new LinkedHashMap<>();
        Map<String, Plate> readers = new LinkedHashMap<>();
        Map<String, Plate> series = new LinkedHashMap<>();
        if (server != null) {
            people(authors, server.getAutorsList(), request, tab);
            people(readers, server.getReadersList(), request, tab);
            for (SearchebleArrayPOJO p : server.getSeriesList()) {
                if (tab == null || Url.isHost(p.getUrl(), tab.server)) {
                    String key = TextNorm.key(p.getName());
                    if (!key.isEmpty() && !series.containsKey(key)) {
                        series.put(key, new Plate(p, true));
                    }
                }
            }
        }
        for (Offer o : offers) {
            if (tab != null && o.source != tab) {
                continue;
            }
            // a card links one author: a field of several people names none of them alone
            if (o.card.authors.size() == 1 && o.holds(Field.AUTHOR, request)) {
                count(authors, key(o.card.authors.get(0)), o.book.getAutor(), o.book.getUrlAutor(), null);
            }
            for (String name : o.readers(request)) { // opened by name: any of several readers has a plate
                String key = key(TextNorm.person(name));
                Plate plate = readers.get(key);
                if (plate == null) {
                    plate = new Plate(SearchebleArrayPOJO.person(name), false);
                    readers.put(key, plate);
                }
                plate.cards++;
            }
            if (o.holds(Field.SERIES, request)) {
                count(series, TextNorm.key(o.book.getSeries()), o.book.getSeries(), o.book.getUrlSeries(),
                        o.card.authors);
            }
        }
        SearcheblPOJO out = new SearcheblPOJO();
        if (person != FavoritePeople.AUTHOR) {
            out.setAutorsList(sorted(merged(authors)));
        }
        if (person != FavoritePeople.READER) {
            out.setReadersList(sorted(merged(readers)));
        }
        out.setSeriesList(sorted(series));
        return out;
    }

    /**
     * The people a site itself lists for the query, one plate per person; only those whose name holds the whole query:
     * for "Александр Клюквин" Книга в ухе lists every Александр.
     */
    private static void people(Map<String, Plate> plates, List<SearchebleArrayPOJO> listed, SearchRequest request,
            Provider tab) {
        SearchRequest own = new SearchRequest(request.text, EnumSet.of(Field.AUTHOR));
        for (SearchebleArrayPOJO p : listed) {
            if ((tab == null || Url.isHost(p.getUrl(), tab.server))
                    && SearchMatcher.score(new SearchMatcher.Card(null, p.getName(), null, null), own).covered) {
                String key = key(TextNorm.person(p.getName()));
                if (!key.isEmpty() && !plates.containsKey(key)) {
                    plates.put(key, new Plate(p, true));
                }
            }
        }
    }

    /**
     * "А. Клюквин" is the one "Александр Клюквин" of the same plates: his cards count there. With two such people
     * (Александр and Алексей) nobody can tell whose he is, and he keeps a plate.
     */
    private static Map<String, Plate> merged(Map<String, Plate> plates) {
        Map<String, Plate> out = new LinkedHashMap<>(plates);
        for (Map.Entry<String, Plate> e : plates.entrySet()) {
            TextNorm.Person shorter = e.getValue().item == null ? null : TextNorm.person(e.getValue().item.getName());
            if (shorter == null || shorter.initials.isEmpty()) {
                continue;
            }
            Plate whole = null;
            int found = 0;
            for (Plate p : plates.values()) {
                TextNorm.Person full = p.item == null ? null : TextNorm.person(p.item.getName());
                if (full != null && full.words.size() > shorter.words.size() && PersonSearch.matches(shorter, full)) {
                    whole = p;
                    found++;
                }
            }
            if (found == 1) {
                whole.cards += e.getValue().cards;
                out.remove(e.getKey());
            }
        }
        return out;
    }

    /** A person's identity: the words and the initials ("Ли Бо" is not "Ли Юй", "А. Толстой" not "Л. Толстой"). */
    private static String key(TextNorm.Person p) {
        return p.isEmpty() ? "" : p.words + "|" + p.initials;
    }

    /**
     * One more card of the plate {@code key}; a new plate when none is it. A series ({@code seriesAuthors} not null)
     * is also a site's own series named with its author after it: "Кингсбридж" by Кен Фоллетт is "Кингсбридж Кена
     * Фоллетта", but "Тень" is not "Тень империи Иванова".
     */
    private static void count(Map<String, Plate> plates, String key, String name, String url,
            List<TextNorm.Person> seriesAuthors) {
        if (key.isEmpty()) {
            return;
        }
        Plate plate = plates.get(key);
        if (plate == null && seriesAuthors != null) {
            for (Map.Entry<String, Plate> e : plates.entrySet()) {
                if (e.getValue().server && e.getKey().startsWith(key + " ")
                        && namesAuthor(e.getKey().substring(key.length() + 1), seriesAuthors)) {
                    plate = e.getValue();
                    break;
                }
            }
        }
        if (plate == null) {
            plate = new Plate(null, false);
            plates.put(key, plate);
        }
        if (plate.item == null) {
            try {
                plate.item = new SearchebleArrayPOJO(name.trim(), url == null ? "" : url.trim());
            } catch (RuntimeException e) {
                // no name or no link yet: counted, shown once a card brings one
            }
        }
        plate.cards++;
    }

    /**
     * Every word of {@code rest} (of three letters or more) is a form of a word of {@code authors}: they share their
     * first four letters, or the whole shorter word ("Кена Фоллетта" names "Кен Фоллетт").
     */
    private static boolean namesAuthor(String rest, List<TextNorm.Person> authors) {
        boolean any = false;
        for (String r : rest.split(" ")) {
            if (r.length() < 3) {
                continue;
            }
            boolean found = false;
            for (TextNorm.Person p : authors) {
                for (String w : p.words) {
                    int common = 0;
                    while (common < Math.min(r.length(), w.length()) && r.charAt(common) == w.charAt(common)) {
                        common++;
                    }
                    found |= common >= Math.min(4, Math.min(r.length(), w.length()));
                }
            }
            if (!found) {
                return false;
            }
            any = true;
        }
        return any;
    }

    private static ArrayList<SearchebleArrayPOJO> sorted(Map<String, Plate> plates) {
        List<Plate> list = new ArrayList<>(plates.values());
        Collections.sort(list, (a, b) -> Integer.compare(b.cards, a.cards)); // stable: ties keep the sites' order
        ArrayList<SearchebleArrayPOJO> out = new ArrayList<>(list.size());
        for (Plate p : list) {
            if (p.item != null) {
                out.add(p.item);
            }
        }
        return out;
    }
}
