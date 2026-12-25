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
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * azbyka.ru/audio, the audio section of the Orthodox portal «Азбука веры» (probed live, 2026-12-22): WordPress, plain
 * GETs, no cookies, no Referer. Listings are 20 {@code article.article} cards, paged with {@code /page/N}.
 * <ul>
 * <li>categories {@code /audio/1/<path>}; the site has no sorts. A category right under {@link #AUTHOR_PARENTS} is a
 * person ("Льюис Клайв Стейплз"), except the collections ({@link #NOT_PEOPLE}); every other one is a genre. A card
 * names its categories, but the listing of a category leaves that one out: it is taken from the page's {@code h1}.</li>
 * <li>the left menu holds all genres; the authors only on the page of their parent category.</li>
 * <li>search {@code /audio/?s=Q}, {@code /audio/page/N?s=Q}: books only.</li>
 * <li>book {@code /audio/<slug>.html}: chapters are {@code ol.playlist li[data-src]} (several lists for a book in
 * volumes), MP3s with ranges on media.azbyka.ru; the reader is a "Читает:" line of the text.</li>
 * </ul>
 * The rest of azbyka.ru is no audio: only {@code /audio/} links are the app's (AndroidManifest.xml).
 */
public final class Azbyka implements SourceParser {

    public static final String SERVER = "https://azbyka.ru";
    private static final String AUDIO = SERVER + "/audio/";
    private static final String CATEGORY = AUDIO + "1/";
    static final String BOOKS = CATEGORY + "knigi";
    /**
     * The catalog is the category of the books. The fragment tells it from that category as a genre: the index of
     * a source that is switched off opens the current source's catalog instead (BooksPresenter.isInactiveSourceRoot).
     */
    public static final String INDEX = BOOKS + "#new";
    public static final String GENRES = AUDIO;
    /** The page whose menu lists the authors; the fragment only tells the list from {@link #BOOKS}. */
    public static final String AUTHORS = BOOKS + "#people";
    static final String FATHERS = CATEGORY + "zhitiya-i-tvoreniya-svyatyx/tvorenija-svyatyx-otzov";

    private static final String[] AUTHOR_PARENTS = {BOOKS, FATHERS, CATEGORY + "muzyka-i-pesni"};
    private static final String[] PARENT_NAMES = {"Православные аудиокниги", "Творения святых отцов", "Музыка и песни"};
    private static final Pattern NOT_PEOPLE = Pattern.compile("/(prochie_avtory|drugie-avtory|sborniki[^/]*)$");
    private static final Pattern READER = Pattern.compile("^(Чита[её]т|Читают|Чтец|Чтецы|Исполнитель|Исполнители|"
            + "Озвучивает)(\\s+автор)?$");
    /** The years of a reader's life after the name: "Андрей Кабилов (1981–2022)". */
    private static final Pattern YEARS = Pattern.compile("\\s*\\([\\d\\s–—-]+\\)");
    private static final Pattern TITLE_BREAK = Pattern.compile("\\.\\s+|\\s+[—–-]\\s+");
    private static final Pattern LENGTH = Pattern.compile("(?:(\\d{1,3}):)?(\\d{1,3}):(\\d{2})");

    // ---------------------------------------------------------------- SourceParser

    @Override
    public ProviderPage<BookPOJO> listing(Document page, String url, int pageNo) {
        return parseListing(page, url);
    }

    @Override
    public String pageUrl(String url, int page) {
        String listing = url.replaceFirst("#.*$", "");
        return page <= 1 ? listing : listing + "/page/" + page;
    }

    @Override
    public boolean listsDuration(String url) {
        return false;
    }

    @Override
    public ProviderPage<GenrePOJO> genres(Document page, String url, int pageNo) {
        return ProviderPage.of(parseGenres(page), false);
    }

    /** The authors of the books, then the holy fathers: one page, by name. */
    @Override
    public ProviderPage<GenrePOJO> people(Document page, String url, int pageNo, boolean performers)
            throws IOException {
        ArrayList<GenrePOJO> people = parseAuthors(page, BOOKS);
        people.addAll(parseAuthors(fetch(FATHERS), FATHERS));
        Collections.sort(people, (a, b) -> letters(a.getName()).compareTo(letters(b.getName())));
        return ProviderPage.of(people, false);
    }

    @Override
    public String searchUrl(SearchUrls.Category category, String query, int page) {
        if (category != SearchUrls.Category.BOOKS) {
            return null;
        }
        return AUDIO + (page <= 1 ? "" : "page/" + page) + "?s=" + SearchUrls.enc(query);
    }

    @Override
    public DescriptionPOJO description(Document page, String bookUrl) {
        return parseDescription(page);
    }

    /** A link to a category (a shared one) is a list of books. */
    @Override
    public boolean opensAsListing(String url) {
        return url.startsWith(CATEGORY);
    }

    @Override
    public ArrayList<AudioPOJO> tracks(Document page, String base) {
        return parseTracks(page, base);
    }

    // ---------------------------------------------------------------- pure parsers

    /** A category or a search; {@code url} is the listing's, which its cards do not name among their categories. */
    public static ProviderPage<BookPOJO> parseListing(Document doc, String url) {
        Elements cards = doc.select("article.article:has(h2.article-title)");
        String own = url.startsWith(CATEGORY) ? url.replaceFirst("(/page/\\d+)?/?([?#].*)?$", "") : "";
        String ownName = own.isEmpty() ? "" : text(doc, "h1");
        ArrayList<BookPOJO> books = Html.cards(cards, card -> {
            BookPOJO book = new BookPOJO();
            Element title = card.selectFirst("h2.article-title a");
            if (title == null) {
                return null;
            }
            book.setUrl(title.absUrl("href"));
            book.setPhoto(Html.imgSrc(card.selectFirst(".article-image img")));
            Categories categories = new Categories(card);
            categories.add(own, ownName);
            book.setName(withoutAuthor(title.text().trim(), categories.author));
            book.setAutor(categories.author);
            book.setUrlAutor(categories.authorUrl);
            book.setGenre(categories.genre);
            book.setUrlGenre(categories.genreUrl);
            String excerpt = text(card, ".article-excerpt");
            if (!excerpt.isEmpty()) {
                book.setDesc(excerpt);
            }
            return book;
        });
        return ProviderPage.of(books, !doc.select("a.next.page-numbers").isEmpty(), cards.size());
    }

    /** The categories of the menu that are no person's. */
    public static ArrayList<GenrePOJO> parseGenres(Document doc) {
        return menu(doc, false, null);
    }

    /** The people the menu lists under the open category {@code parent}. */
    public static ArrayList<GenrePOJO> parseAuthors(Document doc, String parent) {
        return menu(doc, true, parent);
    }

    private static ArrayList<GenrePOJO> menu(Document doc, boolean people, String parent) {
        return Html.rows(doc.select("#left-navigation a[href^=" + CATEGORY + "]"), a -> {
            String url = a.absUrl("href");
            boolean person = authorParent(url) >= 0;
            if (person != people || (people && !url.startsWith(parent + "/"))) {
                return null;
            }
            return new GenrePOJO(a.text().trim(), url);
        });
    }

    public static DescriptionPOJO parseDescription(Document doc) {
        DescriptionPOJO description = new DescriptionPOJO();
        description.setTitle(text(doc, "article.article-single h1"));
        description.setPoster(Html.imgSrc(doc.selectFirst(".article-single-image img")));
        Element header = doc.selectFirst(".article-single-header");
        if (header != null) {
            Categories categories = new Categories(header);
            description.setTitle(withoutAuthor(description.getTitle(), categories.author));
            description.setAutor(categories.author);
            description.setAutorUrl(categories.authorUrl);
            description.setGenre(categories.genre);
            description.setGenreUrl(categories.genreUrl);
        }
        description.setTime(text(doc, ".playlist-total-time"));

        Element content = doc.selectFirst(".article-single-content");
        if (content == null) {
            return description;
        }
        StringBuilder about = new StringBuilder();
        for (Element block : content.children()) {
            if (block.is(".playlist-total-time, .playlist-player, ol.playlist")) {
                break; // below the player are its controls and the site's notes
            }
            Element label = block.selectFirst("strong");
            boolean facts = false;
            for (Element strong : block.select("strong")) {
                String name = strong.text().trim().replaceFirst("\\s*:$", "");
                String value = valueAfter(strong);
                facts |= strong == label && (strong.text().trim().endsWith(":") || value.startsWith(":"));
                value = value.replaceFirst("^[:\\s]+", "").trim();
                if (READER.matcher(name).matches() && description.getArtist().isEmpty()) {
                    description.setArtist(name.endsWith("автор") && value.isEmpty() ? description.getAutor()
                            : YEARS.matcher(value).replaceAll("").replaceFirst("[.;]$", ""));
                } else if (name.equals("Автор") && description.getAutor().isEmpty()) {
                    description.setAutor(value);
                }
            }
            String paragraph = block.text().trim();
            if (block.is("p, blockquote, ul, ol") && !facts && !paragraph.isEmpty()
                    && !paragraph.equals(text(block, "a.book"))) {
                about.append(about.length() == 0 ? "" : "\n").append(paragraph);
            }
        }
        if (about.length() == 0) { // a page of facts alone still has the site's summary
            Element summary = doc.selectFirst("meta[name=description]");
            about.append(summary == null ? "" : summary.attr("content").trim());
        }
        description.setDescription(about.toString());
        return description;
    }

    /** The text from a label to the end of its line. */
    private static String valueAfter(Element label) {
        StringBuilder value = new StringBuilder();
        for (Node node = label.nextSibling(); node != null; node = node.nextSibling()) {
            if (node instanceof TextNode) {
                value.append(((TextNode) node).text());
            } else if (node instanceof Element) {
                Element element = (Element) node;
                if (element.is("br, strong")) {
                    break;
                }
                value.append(element.text());
            }
        }
        return value.toString().trim();
    }

    public static ArrayList<AudioPOJO> parseTracks(Document doc, String bookUrl) {
        String bookName = text(doc, "article.article-single h1");
        ArrayList<AudioPOJO> tracks = new ArrayList<>();
        for (Element row : doc.select("ol.playlist > li[data-src]")) {
            AudioPOJO audio = new AudioPOJO();
            audio.setBookName(bookName);
            audio.setName(text(row, ".track-title"));
            audio.setUrl(row.absUrl("data-src"));
            audio.setTime(seconds(text(row, ".track-length")));
            if (!audio.getUrl().isEmpty()) {
                tracks.add(audio);
            }
        }
        if (tracks.isEmpty()) {
            throw new IllegalStateException("no player on " + bookUrl);
        }
        return tracks;
    }

    /** "1:02:39" or "02:39"; 0 for anything else. */
    static int seconds(String length) {
        Matcher m = LENGTH.matcher(length);
        if (!m.matches()) {
            return 0;
        }
        int hours = m.group(1) == null ? 0 : Integer.parseInt(m.group(1));
        return (hours * 60 + Integer.parseInt(m.group(2))) * 60 + Integer.parseInt(m.group(3));
    }

    /** The index in {@link #AUTHOR_PARENTS} of the category whose person {@code url} is; -1 for a genre. */
    private static int authorParent(String url) {
        int parent = parentOf(url);
        return parent < 0 || url.equals(AUTHOR_PARENTS[parent]) || NOT_PEOPLE.matcher(url).find() ? -1 : parent;
    }

    private static int parentOf(String url) {
        for (int i = 0; i < AUTHOR_PARENTS.length; i++) {
            if (url.equals(AUTHOR_PARENTS[i]) || url.startsWith(AUTHOR_PARENTS[i] + "/")) {
                return i;
            }
        }
        return -1;
    }

    /**
     * A title without the author the site often repeats at either end of it: "Письма Баламута. Льюис Клайв Стейплз",
     * "Знамения времени — иеромонах Серафим (Роуз)". Only a part with exactly the author's words is dropped.
     */
    static String withoutAuthor(String title, String author) {
        Set<String> name = words(author);
        if (name.size() < 2) {
            return title;
        }
        Matcher m = TITLE_BREAK.matcher(title);
        while (m.find()) {
            String before = title.substring(0, m.start()).trim();
            String after = title.substring(m.end()).trim();
            if (words(before).equals(name) && !after.isEmpty()) {
                return after;
            }
            if (words(after).equals(name) && !before.isEmpty()) {
                return before;
            }
        }
        return title;
    }

    private static Set<String> words(String text) {
        return new HashSet<>(Arrays.asList(letters(text).trim().split("\\s+")));
    }

    /** The name without the brackets of a monk's surname: "(Агриков) Пантелеймон" sorts under А. */
    private static String letters(String name) {
        return name.replaceAll("[^\\p{L}\\s]", "").replace('ё', 'е').toLowerCase();
    }

    /** The author and the genre among the categories of a card or a book. */
    private static final class Categories {
        String author = "";
        String authorUrl = "";
        String genre = "";
        String genreUrl = "";

        Categories(Element scope) {
            for (Element a : scope.select(".article-loop-categories .category a[href]")) {
                add(a.absUrl("href"), a.text().trim());
            }
        }

        /** The first of each kind stays; a person or a collection also stands for the category it is in. */
        void add(String url, String name) {
            if (url.isEmpty() || name.isEmpty()) {
                return;
            }
            int person = authorParent(url);
            if (person >= 0 && author.isEmpty()) {
                author = name;
                authorUrl = url;
            }
            if (genre.isEmpty()) {
                int parent = parentOf(url);
                genre = parent < 0 ? name : PARENT_NAMES[parent];
                genreUrl = parent < 0 ? url : AUTHOR_PARENTS[parent];
            }
        }
    }
}
