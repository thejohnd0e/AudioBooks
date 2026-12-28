package link.intertop.audiobooks.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.BookFragmentException;
import link.intertop.audiobooks.BookRemovedException;
import link.intertop.audiobooks.BookRestrictedException;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;

/**
 * A book the site only sells through LitRes plays a one-item {@code litres.ru/audiotrial} playlist: it is told
 * as a trial on whatever site it stands, never played as the book (pages saved with «Ночной Дозор»).
 */
public class LitresTrialTest {

    private static Document fixture(String name, String baseUri) throws IOException {
        try (InputStream in = LitresTrialTest.class.getResourceAsStream("/fixtures/" + name)) {
            assertNotNull("missing fixture " + name, in);
            return Jsoup.parse(in, "UTF-8", baseUri);
        }
    }

    @Test
    public void knigobludTrialIsNotTheBook() throws IOException {
        String url = "https://www.knigoblud.club/nochnoy-dozor";
        Document page = fixture("knigoblud/series.html", url);
        assertThrows(BookFragmentException.class, () -> Knigoblud.parseTracks(page, url));
    }

    @Test
    public void otrubTrialIsNotTheBook() throws IOException {
        String url = "https://otrub.in/nochnojj-dozor-2.html";
        Document page = fixture("otrub/series-book.html", url);
        assertThrows(BookFragmentException.class, () -> Otrub.parseTracks(page, url));
    }

    @Test
    public void izibukTrialIsNotTheBook() throws IOException {
        String url = "https://izib.uk/art1439";
        Document page = fixture("izibuk/series.html", url);
        assertThrows(BookFragmentException.class, () -> Izibuk.parseTracks(page, url));
        String several = "https://izib.uk/art20481";
        Document readers = fixture("izibuk/book-several-readers.html", several);
        assertThrows(BookFragmentException.class, () -> Izibuk.parseTracks(readers, several));
    }

    @Test
    public void biblusTrialIsNotTheBook() {
        String url = "https://biblus.org/temnye-proemy-tajjnye-dela.html";
        Document page = Jsoup.parse("<h1>Темные проемы. Тайные дела</h1><script>domReady(function() { var player = new XSPlayer({"
                + "\"mp3_url_prefix\":\"r4.audioknigi.xyz\",\"tracks\":[[1,\"Темные проемы\",980,0,\"https:\\/\\/www.litres.ru\\/audiotrial\\/?art=70971016\"]],\"duration\":62010});"
                + "});</script>", url);
        assertThrows(BookFragmentException.class, () -> Biblus.parseTracks(page, url));
        // a book of which the site never had files (biblus.org/shturm-bazy-1.html)
        String bare = "https://biblus.org/shturm-bazy-1.html";
        Document empty = Jsoup.parse("<h1>Штурм базы</h1><script>domReady(function() { var player = new XSPlayer({\"id\":27295,"
                + "\"blocked\":false,\"mp3_url_prefix\":\"\",\"sign\":\"\",\"tracks\":[[0,\"Штурм базы\",0,1,"
                + "\"https:\\/\\/www.litres.ru\\/audiotrial\\/?art=42672722\"]]});});</script>", bare);
        assertThrows(BookFragmentException.class, () -> Biblus.parseTracks(empty, bare));
    }

    /** Any site: a trial among the chapters is no chapter; alone it makes the book a trial. */
    @Test
    public void theSharedChapterListTakesNoTrial() {
        String url = "https://example.org/book";
        assertThrows(BookFragmentException.class, () -> Players.parsePlayerjsPlaylist(
                "[{\"title\":\"Ознакомительный фрагмент\",\"file\":\"https://partnersdnld.litres.ru/get_mp3_trial/74643496.mp3\"}]",
                url, "x"));
        assertEquals(1, Players.parsePlayerjsPlaylist("[{\"title\":\"1\",\"file\":\"https://a.example.org/1.mp3\"},"
                + "{\"title\":\"Фрагмент\",\"file\":\"https://www.litres.ru/audiotrial/?art=1\"}]", url, "x").size());
        // the narrator's folder is called so, the book is whole (bookish.site)
        assertFalse(Players.isTrial("https://file.bookish.site/audio/150843/litres.ru/01.mp3"));
        assertFalse(Players.isTrial("https://notlitres.ru/01.mp3"));
        assertTrue(Players.isTrial("https://www.litres.ru/audiotrial/?art=70971016"));
    }

    @Test
    public void audioknigiProTrialStandsInThePageItself() {
        String url = "https://audioknigi.pro/audioknigi/73377-demony-dolzhny-umerety.html";
        Document page = Jsoup.parse("<h1>Демоны должны умереть</h1><div class='ak-litres-box'><div id='vk-player-inline' data-ap-id='73377'>"
                + "<script type='application/json'>[{\"title\":\"Ознакомительный фрагмент\",\"file\":"
                + "\"https://partnersdnld.litres.ru/get_mp3_trial/74643496.mp3\"}]</script></div></div>", url);
        assertThrows(BookFragmentException.class, () -> new AudioknigiPro().tracks(page, url));
    }

    /** The bare notice depends on the listener's country, the one with a reason does not. */
    @Test
    public void knigavuheTellsAClosedCountryFromATakedown() {
        String url = "https://knigavuhe.org/book/17-azazel/";
        assertThrows(BookRestrictedException.class, () -> Knigavuhe.parseTracks(
                Jsoup.parse("<div class='book_blocked'>Доступ к аудиокниге ограничен.</div>", url), url));
        BookRemovedException gone = assertThrows(BookRemovedException.class, () -> Knigavuhe.parseTracks(Jsoup.parse(
                "<div class='book_blocked'>Доступ к аудиокниге ограничен по просьбе правообладателя</div>", url), url));
        assertFalse(gone instanceof BookRestrictedException);
    }

    @Test
    public void noticesInOtherWords() {
        assertTrue(BookRemovedException.isNotice("По требованию правоторговца, аудиокнига в данной озвучке заблокирована..."));
        assertTrue(BookRemovedException.isNotice("Аудиокнига удалена по просьбе правообладателя"));
        assertTrue(BookRemovedException.isNotice("По просьбе правообладателя книга удалена"));
        assertFalse(BookRemovedException.isNotice("Раздел для правообладателей. По требованию удаляем за день"));
        assertFalse(BookRemovedException.isNotice("По требованию правообладателя доступ к книгам. Старый файл удален."));
    }
}
