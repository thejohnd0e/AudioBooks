package link.intertop.audiobooks.source;

import static link.intertop.audiobooks.source.Html.text;

import link.intertop.audiobooks.pojo.AudioPOJO;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.DescriptionPOJO;
import link.intertop.audiobooks.pojo.GenrePOJO;
import link.intertop.audiobooks.search.ProviderPage;
import link.intertop.audiobooks.search.SearchUrls;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * staroeradio.ru, an archive of Soviet and Russian radio (probed live, 2026-12-22): plain GETs, no cookies, no Referer.
 * <ul>
 * <li>{@code /collection/<letter>} lists every recording of a letter on one page (up to 3700, 0.7 MB);
 * {@code /search?q=Q} answers with the bare rows, all of them, those having every word. Neither pages: {@code page} is
 * the app's own, the site ignores it, and a page of the list is cut here.</li>
 * <li>a row is one line of text, all there is about a recording ({@link StaroeRadioEntry}); rows of the sister sites
 * (interviews, reports) have absolute links and are left out, songs and talks too.</li>
 * <li>each part of a play is a recording of its own: the parts make one book here, its URL is that of the first one.
 * The book page finds the others by the search.</li>
 * <li>a recording {@code /audio/<id>}: the same line in {@code h1}, a picture, a text;
 * {@code /ap/get_mp3_radio_128.php?id=<id>} is its MP3, with ranges.</li>
 * </ul>
 */
public final class StaroeRadio implements SourceParser {

    public static final String SERVER = "https://staroeradio.ru";
    private static final String COLLECTION = SERVER + "/collection/";
    private static final String SEARCH = SERVER + "/search?q=";
    private static final String MP3 = SERVER + "/ap/get_mp3_radio_128.php?id=";
    private static final String LETTERS = "АБВГДЕЖЗИКЛМНОПРСТУФХЦЧШЩЭЮЯ";
    /** The whole collection: its first letter, then ({@link #loadListing}) the others. */
    public static final String INDEX = letterUrl(0);
    /** No page of the site: the list is built in. */
    public static final String GENRES = SERVER + "/#genres";
    /** Page N of the authors is the N-th letter. */
    public static final String AUTHORS = SERVER + "/collection#authors";

    static final int PAGE = 50;
    /** What a listing keeps of a search: the rows of one author, or of one genre. */
    private static final String BY_AUTHOR = "&author=1", BY_GENRE = "&genre=1";
    private static final Pattern PAGE_NO = Pattern.compile("[?&]page=\\d+$");
    private static final Pattern ID = Pattern.compile("/audio/(\\d+)");

    /** The books of the letter read last: a scroll through it asks the site once. */
    private String letter = "";
    private List<BookPOJO> letterBooks = Collections.emptyList();
    /** How many books the letters read so far have, by their index. */
    private final Map<Integer, Integer> letterSizes = new HashMap<>();

    // ---------------------------------------------------------------- SourceParser

    /** The live streams' server follows the site's proxy route. */
    @Override
    public java.util.Set<String> hosts() {
        return Collections.singleton(link.intertop.audiobooks.service.RadioStation.HOST);
    }

    @Override
    public ProviderPage<BookPOJO> listing(Document page, String url, int pageNo) {
        return cut(parseListing(page, url), pageNo);
    }

    @Override
    public ProviderPage<BookPOJO> loadListing(String url, int pageNo) throws IOException {
        if (!url.startsWith(COLLECTION)) {
            return listing(fetch(url), url, pageNo);
        }
        int skip = (pageNo - 1) * PAGE;
        String first = PAGE_NO.matcher(url).replaceFirst("");
        int from = 0;
        while (from < LETTERS.length() - 1 && !letterUrl(from).equals(first)) {
            from++;
        }
        for (int i = from; i < LETTERS.length(); i++) {
            Integer size;
            synchronized (this) {
                size = letterSizes.get(i);
            }
            if (size != null && skip >= size) {
                skip -= size;
                continue;
            }
            List<BookPOJO> books = letter(i);
            if (skip < books.size()) {
                int end = Math.min(books.size(), skip + PAGE);
                return ProviderPage.of(new ArrayList<>(books.subList(skip, end)),
                        end < books.size() || i + 1 < LETTERS.length());
            }
            skip -= books.size();
        }
        return ProviderPage.empty();
    }

    private List<BookPOJO> letter(int index) throws IOException {
        String url = letterUrl(index);
        synchronized (this) {
            if (letter.equals(url)) {
                return letterBooks;
            }
        }
        List<BookPOJO> books = parseListing(fetch(url), url);
        synchronized (this) {
            letter = url;
            letterBooks = books;
            letterSizes.put(index, books.size());
        }
        return books;
    }

    @Override
    public String pageUrl(String url, int page) {
        if (url.equals(AUTHORS)) {
            return page > LETTERS.length() ? url : letterUrl(page - 1);
        }
        String listing = PAGE_NO.matcher(url).replaceFirst("");
        return page <= 1 ? listing : listing + (listing.contains("?") ? "&" : "?") + "page=" + page;
    }

    @Override
    public boolean listsDuration(String url) {
        return false;
    }

    @Override
    public ProviderPage<GenrePOJO> loadGenres(String url, int pageNo) {
        return genres(null, url, pageNo);
    }

    @Override
    public ProviderPage<GenrePOJO> genres(Document page, String url, int pageNo) {
        ArrayList<GenrePOJO> genres = new ArrayList<>();
        for (StaroeRadioEntry.Kind kind : StaroeRadioEntry.Kind.values()) {
            if (kind.query != null) {
                genres.add(new GenrePOJO(kind.title, genreUrl(kind)));
            }
        }
        return ProviderPage.of(genres, false);
    }

    @Override
    public ProviderPage<GenrePOJO> people(Document page, String url, int pageNo, boolean performers) {
        return pageNo > LETTERS.length() ? ProviderPage.<GenrePOJO>empty()
                : ProviderPage.of(parseAuthors(page), pageNo < LETTERS.length());
    }

    @Override
    public String searchUrl(SearchUrls.Category category, String query, int page) {
        return category == SearchUrls.Category.BOOKS ? SEARCH + SearchUrls.enc(query) + "&page=" + page : null;
    }

    /** The site wants every word: an author's first name, which it shortens, would find nothing. */
    @Override
    public String otherSourceTerms(BookPOJO book) {
        return words(book.getName());
    }

    /** A shared link to a letter or a search is a list of books. */
    @Override
    public boolean opensAsListing(String url) {
        return url.startsWith(COLLECTION) || url.startsWith(SEARCH);
    }

    @Override
    public DescriptionPOJO description(Document page, String bookUrl) {
        return parseDescription(page);
    }

    @Override
    public ArrayList<AudioPOJO> tracks(Document page, String base) throws IOException {
        StaroeRadioEntry entry = new StaroeRadioEntry(id(base), text(page, "h1"));
        if (!entry.isPart() || entry.title.isEmpty()) {
            return parseTracks(page, base, null);
        }
        return parseTracks(page, base, fetch(SEARCH + SearchUrls.enc(words(entry.surname() + " " + entry.title))));
    }

    // ---------------------------------------------------------------- pure parsers

    /** The books of a letter, a search, an author or a genre, the parts of each put together. */
    static ArrayList<BookPOJO> parseListing(Document doc, String url) {
        boolean byAuthor = url.contains(BY_AUTHOR);
        boolean byGenre = url.contains(BY_GENRE);
        String wanted = byAuthor || byGenre ? query(url) : "";
        LinkedHashMap<String, StaroeRadioEntry> books = new LinkedHashMap<>();
        for (StaroeRadioEntry entry : entries(doc)) {
            if (!entry.isBook() || byAuthor && !words(entry.author).equalsIgnoreCase(wanted)
                    || byGenre && !wanted.equals(entry.kind.query)) {
                continue;
            }
            StaroeRadioEntry first = books.get(entry.key());
            if (first == null || entry.isBefore(first)) {
                books.put(entry.key(), entry); // keeps the place of the row met first
            }
        }
        ArrayList<BookPOJO> result = new ArrayList<>(books.size());
        for (StaroeRadioEntry entry : books.values()) {
            BookPOJO book = new BookPOJO();
            book.setUrl(SERVER + "/audio/" + entry.id);
            book.setName(entry.title);
            if (!entry.author.isEmpty()) {
                book.setAutor(entry.author);
                book.setUrlAutor(authorUrl(entry.author));
            }
            if (!entry.readers().isEmpty()) {
                book.setArtist(entry.readers());
            }
            book.setGenre(entry.kind.title);
            book.setUrlGenre(genreUrl(entry.kind));
            if (!entry.year.isEmpty()) {
                book.setDesc("Запись: " + entry.year);
            }
            if (!book.isNull()) {
                result.add(book);
            }
        }
        return result;
    }

    private static List<StaroeRadioEntry> entries(Document doc) {
        return Html.each(doc.select("a[href^=/audio/]:has(.mp3name)"), a -> {
            int id = id(a.attr("href"));
            return id == 0 ? null : new StaroeRadioEntry(id, text(a, ".mp3name"));
        });
    }

    /** The authors of a letter's books, by name, with how many books each has. */
    static ArrayList<GenrePOJO> parseAuthors(Document doc) {
        TreeMap<String, Integer> authors = new TreeMap<>();
        for (BookPOJO book : parseListing(doc, "")) {
            if (book.getAutor() != null && !book.getAutor().isEmpty()) {
                Integer books = authors.get(book.getAutor());
                authors.put(book.getAutor(), books == null ? 1 : books + 1);
            }
        }
        ArrayList<GenrePOJO> people = new ArrayList<>(authors.size());
        for (Map.Entry<String, Integer> author : authors.entrySet()) {
            GenrePOJO person = new GenrePOJO(author.getKey(), authorUrl(author.getKey()));
            person.setReting(author.getValue());
            people.add(person);
        }
        return people;
    }

    static DescriptionPOJO parseDescription(Document doc) {
        StaroeRadioEntry entry = new StaroeRadioEntry(0, text(doc, "h1"));
        DescriptionPOJO description = new DescriptionPOJO();
        description.setTitle(entry.title);
        if (!entry.author.isEmpty()) {
            description.setAutor(entry.author);
            description.setAutorUrl(authorUrl(entry.author));
        }
        description.setArtist(entry.readers());
        description.setGenre(entry.kind.title);
        description.setGenreUrl(genreUrl(entry.kind));
        Element picture = doc.selectFirst(".audio .images a[href]");
        description.setPoster(picture == null ? "" : picture.absUrl("href"));
        Element about = doc.selectFirst(".audio .grid_6");
        String told = about == null ? "" : about.wholeText().replace('\u00a0', ' ').replaceAll("_{4,}", "")
                .replaceAll("[ \\t]*\\r?\\n[ \\t]*", "\n").replaceAll("\\n{3,}", "\n\n").trim();
        String recorded = entry.year.isEmpty() ? "" : "Запись: " + entry.year;
        description.setDescription(told.isEmpty() ? recorded : recorded.isEmpty() ? told : told + "\n\n" + recorded);
        return description;
    }

    /**
     * The recording of the page or, when it is a part and {@code found} (the search for its book) has the others, all of
     * them in order.
     */
    static ArrayList<AudioPOJO> parseTracks(Document doc, String bookUrl, Document found) {
        StaroeRadioEntry own = new StaroeRadioEntry(id(bookUrl), text(doc, "h1"));
        if (own.id == 0 || doc.selectFirst("audio#radio-player[src]") == null) {
            throw new IllegalStateException("no player on " + bookUrl);
        }
        TreeMap<Integer, StaroeRadioEntry> parts = new TreeMap<>();
        parts.put(own.part, own);
        if (found != null) {
            for (StaroeRadioEntry entry : entries(found)) {
                StaroeRadioEntry same = parts.get(entry.part);
                if (entry.key().equals(own.key()) && (same == null || same != own && entry.id < same.id)) {
                    parts.put(entry.part, entry); // a part uploaded twice plays once
                }
            }
        }
        ArrayList<AudioPOJO> tracks = new ArrayList<>(parts.size());
        for (StaroeRadioEntry entry : parts.values()) {
            AudioPOJO audio = new AudioPOJO();
            audio.setBookName(own.title);
            audio.setName(entry.isPart() ? entry.partName() : own.title);
            audio.setUrl(MP3 + entry.id);
            tracks.add(audio);
        }
        return tracks;
    }

    // ---------------------------------------------------------------- URLs

    private static ProviderPage<BookPOJO> cut(List<BookPOJO> books, int pageNo) {
        int from = Math.min(books.size(), (Math.max(1, pageNo) - 1) * PAGE);
        int to = Math.min(books.size(), from + PAGE);
        return ProviderPage.of(new ArrayList<>(books.subList(from, to)), to < books.size());
    }

    private static String letterUrl(int index) {
        return COLLECTION + SearchUrls.enc(LETTERS.substring(index, index + 1));
    }

    private static String authorUrl(String author) {
        return SEARCH + SearchUrls.enc(words(author)) + BY_AUTHOR;
    }

    /** "" for a kind the site has no word for. */
    private static String genreUrl(StaroeRadioEntry.Kind kind) {
        return kind.query == null ? "" : SEARCH + SearchUrls.enc(kind.query) + BY_GENRE;
    }

    private static String query(String url) {
        int from = url.indexOf("q=") + 2;
        int to = url.indexOf('&', from);
        try {
            return java.net.URLDecoder.decode(url.substring(from, to < 0 ? url.length() : to), "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new AssertionError(e);
        }
    }

    private static int id(String url) {
        Matcher m = ID.matcher(url);
        return m.find() && m.group(1).length() < 10 ? Integer.parseInt(m.group(1)) : 0;
    }

    /** The words of a name, for the search and to compare: "Чехов А." is "Чехов А". */
    private static String words(String name) {
        return name == null ? "" : name.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
}
