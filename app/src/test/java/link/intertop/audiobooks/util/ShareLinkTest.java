package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.search.Provider;
import java.io.File;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import okio.ByteString;
import org.junit.Test;

public class ShareLinkTest {

    private static String about(String link) {
        String data = link.substring(link.indexOf("_=") + 2);
        return ByteString.decodeBase64(data.substring(1))
                .string(data.charAt(0) == '1' ? Charset.forName("windows-1251") : StandardCharsets.UTF_8)
                .replaceFirst("\n$", "");
    }

    @Test
    public void theLinkCarriesTheBookAndGivesItsAddressBack() {
        String url = "https://knigavuhe.org/book/232-gadkie-lebedi/";
        String link = ShareLink.of(url, "Гадкие  лебеди\n", "Аркадий Стругацкий", null, "https://s5.knigavuhe.org/1.jpg");
        assertTrue(link, link.startsWith("https://abooks.intertop.link/b/knigavuhe.org/book/232-gadkie-lebedi/?_=1"));
        assertEquals("Гадкие лебеди\nАркадий Стругацкий\n\ns5.knigavuhe.org/1.jpg", about(link));
        assertEquals(url, ShareLink.unwrap(link));
    }

    @Test
    public void theBooksOwnQuerySurvives() {
        String url = "https://otrub.in/book.html?id=5&x=%D0%B0";
        assertEquals(url, ShareLink.unwrap(ShareLink.of(url, "a", "b", "c", null)));
    }

    @Test
    public void aCoverOfTheSameSiteIsShortAndAFileIsNotSent() {
        assertEquals("a\n\n\n/c.jpg?v=1",
                about(ShareLink.of("https://akniga.org/b", "a", null, null, "https://akniga.org/c.jpg?v=1")));
        assertEquals("a\n\n\n", about(ShareLink.of("https://akniga.org/b", "a", null, null, "file:///sdcard/c.jpg")));
    }

    @Test
    public void lettersOutsideTheCyrillicCharsetAndLongTextsAreKeptReadable() {
        assertEquals("日本 é\n\n\n", about(ShareLink.of("https://akniga.org/b", "日本 é", null, null, null)));
        String name = about(ShareLink.of("https://akniga.org/b", new String(new char[300]).replace('\0', 'я'), null, null,
                null)).split("\n")[0];
        assertEquals(120, name.length());
        assertTrue(name.endsWith("…"));
    }

    @Test
    public void theLinkNeverEndsWithWhatMessengersCut() {
        for (char c = 'А'; c <= 'я'; c++) {
            for (String name : new String[] {"" + c, "a" + c, "ab" + c}) {
                assertTrue(ShareLink.of("https://akniga.org/b", name, name, name, "https://x.org/" + name)
                        .matches(".*[A-Za-z0-9]"));
            }
        }
    }

    @Test
    public void theLinkOfAQrCodeIsShortAndMarked() {
        String url = "https://otrub.in/book.html?id=5";
        String link = ShareLink.ofQr(url, new String(new char[300]).replace('\0', 'я'), "Автор", null);
        assertEquals(url, ShareLink.unwrap(link));
        String[] lines = about(link).split("\n", -1);
        assertEquals(60, lines[0].length());
        assertEquals("Автор", lines[1]);
        assertEquals("", lines[3]); // no cover
        assertEquals("q", lines[4]);
        assertTrue(link, link.matches(".*[A-Za-z0-9]"));
    }

    @Test
    public void theFirstAddressOfTheSiteIsStillRead() {
        assertEquals("https://akniga.org/kniga?a=1", ShareLink.unwrap("https://abooks.pages.dev/b/akniga.org/kniga?a=1&_=1x"));
    }

    @Test
    public void otherLinksAreLeftAlone() {
        assertEquals("https://akniga.org/b", ShareLink.unwrap("https://akniga.org/b"));
        assertEquals("https://abooks.intertop.link/", ShareLink.unwrap("https://abooks.intertop.link/"));
        assertEquals(null, ShareLink.unwrap(null));
        assertEquals("not a url", ShareLink.unwrap("not a url"));
    }

    /** The site refuses the books of sites it does not know: a new source must be added there too. */
    @Test
    public void theSiteKnowsEverySource() throws Exception {
        String page = new String(Files.readAllBytes(new File("../site/lib/sites.js").toPath()),
                StandardCharsets.UTF_8);
        for (Provider source : Provider.values()) {
            String host = Url.hostOf(source.server);
            assertTrue(host, page.contains("'" + host + "'"));
        }
    }
}
