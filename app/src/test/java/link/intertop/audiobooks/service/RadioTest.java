package link.intertop.audiobooks.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.Test;

/** The live radio: the titles its streams send, the site's playlists, the one address allowed without HTTPS. */
public class RadioTest {

    @Test
    public void aTitleIsSplitIntoTheNameAndTheDetails() {
        RadioProgramme p = RadioProgramme.parse("Метерлинк М. - Синяя птица - (сказка), (исп.: А.Степанова, М.Прудкин, "
                + "и др.), (полн. верс.), (Зап.: 1977г.)");
        assertEquals("Метерлинк М. — Синяя птица", p.name);
        assertEquals("сказка · исп.: А.Степанова, М.Прудкин, и др. · полн. верс. · зап.: 1977г.", p.details);
    }

    @Test
    public void aTitleWithoutDetailsIsAllName() {
        RadioProgramme p = RadioProgramme.parse(" Чехов А.  - Каштанка ");
        assertEquals("Чехов А. — Каштанка", p.name);
        assertEquals("", p.details);
    }

    @Test
    public void aTrackNumberIsNoTitle() {
        assertNull(RadioProgramme.parse("00825")); // the music stream sends these
        assertNull(RadioProgramme.parse(""));
        assertNull(RadioProgramme.parse(null));
    }

    @Test
    public void theAddressIsTakenFromThePlaylist() {
        assertEquals("http://195.91.237.50:8000/ices128", RadioStation.addressIn("http://195.91.237.50:8000/ices128\r\n"));
        assertEquals("https://radio.example/a", RadioStation.addressIn("#EXTM3U\n#EXTINF:-1,Радио\nhttps://radio.example/a\n"));
        assertNull(RadioStation.addressIn("<html>404</html>"));
        assertNull(RadioStation.addressIn(null));
    }

    @Test
    public void onlyTheStreamsServerIsAllowedWithoutHttps() throws Exception {
        String config = new String(Files.readAllBytes(Paths.get("src/main/res/xml/network_security_config.xml")),
                StandardCharsets.UTF_8);
        assertTrue(config.contains("<base-config cleartextTrafficPermitted=\"false\">"));
        assertEquals(1, config.split("cleartextTrafficPermitted=\"true\"", -1).length - 1);
        assertEquals(1, config.split("<domain ", -1).length - 1);
        assertTrue(config.contains("<domain includeSubdomains=\"false\">" + RadioStation.HOST + "</domain>"));
        for (RadioStation station : RadioStation.values()) {
            assertTrue(station.streamUrl().startsWith("http://" + RadioStation.HOST + ":"));
        }
    }
}
