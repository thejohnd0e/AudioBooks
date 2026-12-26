package link.intertop.audiobooks.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * akniga's {@code hres}: the player script's {@code getHres} tries three passphrases in turn (its {@code assets3},
 * {@code assets} and the legacy {@code assets2}), and the site moved to the first one on 2026-11-26. The blob below is
 * a live {@code /ajax/b/114409} answer.
 */
public class AknigaTracksTest {

    @Test
    public void decryptsTheCurrentHresBlob() {
        String hres = "{\"ct\":\"oXXt4IrCEQOhU0xGux2Xt9IeZmRCMztSiJpH9tXeiG4F36w1l5CASJGRqGBcFkboO26MZkJ4lyYS"
                + "9OxkeG5fsgmu+zm5ZO5AvFAX5j/0r1dhNbCOxpStf8RDNXYwxQkj\",\"iv\":\"b7b66271d1ec99dd07573b4ac9681b87\","
                + "\"s\":\"ad4d599c00adede8\"}";
        String hls = Akniga.decryptHres(hres);
        assertTrue(hls, hls.startsWith("https://r1.akniga.club/b/114409/pl.m3u8"));
    }

    @Test
    public void stillDecryptsTheLegacyPassphrase() {
        String hres = CryptoJs.encrypt(new com.google.gson.JsonPrimitive("https://r1.akniga.club/b/1/pl.m3u8")
                .toString(), "EKxtcg46V");
        assertEquals("https://r1.akniga.club/b/1/pl.m3u8", Akniga.decryptHres(hres));
    }

    /** A live answer of 2026-12-26 for /ajax/b/82329: its page is there, the site's own player gets the same. */
    @Test
    public void aBookTheSiteGivesNoSoundForIsNoChangedPage() {
        org.jsoup.nodes.Document page = org.jsoup.Jsoup.parse("<article class='book--page' data-bid='82329'></article>");
        assertThrows(SoundRefusedException.class, () -> Akniga.parseTracks(page,
                "{\"error\":true,\"sMsgTitle\":\"\",\"sMsg\":\"\",\"bStateError\":false}", "https://akniga.org/kniga"));
        IllegalStateException token = assertThrows(IllegalStateException.class, () -> Akniga.parseTracks(page,
                "{\"error\":true,\"error_reason\":\"token\"}", "https://akniga.org/kniga"));
        assertEquals("a token refused is another matter", IllegalStateException.class, token.getClass());
    }

    /** A live answer of 2026-12-26 for /ajax/b/47913: a book sold on LitRes, whose trial alone is given. */
    @Test
    public void aBookOfWhichOnlyATrialIsLeftIsToldAsSuch() {
        org.jsoup.nodes.Document page = org.jsoup.Jsoup.parse("<article class='book--page' data-bid='47913'></article>");
        link.intertop.audiobooks.BookFragmentException trial = assertThrows(
                link.intertop.audiobooks.BookFragmentException.class, () -> Akniga.parseTracks(page,
                        "{\"preview_url\":\"https:\\/\\/www.litres.ru\\/get_mp3_trial\\/64898947.mp3?lfrom=196543628\","
                                + "\"sTextAuthor\":\"\"}", "https://akniga.org/sorokin-vladimir-metel"));
        assertEquals("https://akniga.org/sorokin-vladimir-metel", trial.getMessage());
        assertEquals("other sites are offered, as for a book taken down", true,
                trial instanceof link.intertop.audiobooks.BookRemovedException);
    }

    /** A wrong passphrase leaves a valid padding by chance, one time in 256: its noise is no link. */
    @Test
    public void theNoiseOfAWrongPassphraseIsNotALink() {
        String link = "https://r1.akniga.club/b/1/pl.m3u8";
        int noisy = 0;
        for (int i = 0; i < 20_000 && noisy < 5; i++) {
            String hres = CryptoJs.encrypt(new com.google.gson.JsonPrimitive(link).toString(), "EKxtcg46V");
            try {
                CryptoJs.decrypt(hres, "5Z7EGM9MaLvAlAWi69U4fzW4");
            } catch (RuntimeException padding) {
                continue;
            }
            noisy++;
            assertEquals(link, Akniga.decryptHres(hres));
        }
        assertEquals(5, noisy);
    }
}
