package link.intertop.audiobooks.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import org.jsoup.Jsoup;
import org.junit.Test;

/** A passphrase the app does not know is taken from the site's own player, only when it opens the address. */
public class AknigaKeysTest {

    private static final String LINK = "https://r1.akniga.club/b/1/pl.m3u8";
    private static final String HRES = CryptoJs.encrypt(new JsonPrimitive(LINK).toString(), "a new one");

    @Test
    public void theOneThatFitsIsTaken() {
        assertEquals("", Akniga.decryptHres(HRES));
        assertEquals("a new one", AknigaKeys.find(Collections.singletonList("plh={}; plh.getHres(x)"), HRES, (scripts, question) -> {
            assertTrue(question, question.contains("p.push(plh)"));
            return "[\"5Z7EGM9MaLvAlAWi69U4fzW4\",\"a new one\",\"EKxtcg46V\"]";
        }));
        assertEquals(LINK, Akniga.decryptHres(HRES, Collections.singletonList("a new one")));
    }

    @Test
    public void anAnswerThatDoesNotOpenItIsNoPassphrase() {
        for (String answer : new String[]{null, "null", "", "{}", "[]", "[1,null,[\"a new one\"]]", "[\"other\"]", "[\"\"]",
                "not json ["}) {
            assertNull(answer, AknigaKeys.find(Collections.emptyList(), HRES, (scripts, question) -> answer));
        }
    }

    @Test
    public void thePlayerIsKnownByTheNamesItIsCalledBy() {
        assertEquals(new HashSet<>(Arrays.asList("plh", "$p")),
                AknigaKeys.playerNames(Arrays.asList("var a=plh.getHres(b.hres);this.getHres(1)", "$p . getHres (q)")));
    }

    @Test
    public void theSitesOwnScriptsRunInThePagesOrder() throws IOException {
        assertEquals(Arrays.asList("var KEY='1';", "read https://akniga.org/application/ak/1.js?v=664", "var a"),
                AknigaKeys.scripts(Jsoup.parse("<script src='https://yandex.ru/ads/context.js'></script>"
                        + "<script type='application/ld+json'>{}</script><script type='text/javascript'>var KEY='1';</script>"
                        + "<script src='/application/ak/1.js?v=664'></script><script>var a</script><script> </script>"
                        + "<script src='/application/ak/1.js?v=664'></script>", "https://akniga.org/book"),
                        url -> "read " + url));
    }
}
