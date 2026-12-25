package link.intertop.audiobooks.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.gson.JsonPrimitive;
import java.util.Arrays;
import link.intertop.audiobooks.net.ScriptPage;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The player's passphrases as a real page tells them: a player like akniga's, which computes and tries them in turn. */
@RunWith(AndroidJUnit4.class)
public class AknigaKeysDeviceTest {

    private static final String HRES = CryptoJs.encrypt(
            new JsonPrimitive("https://r1.akniga.club/b/1/pl.m3u8").toString(), "cba-2027");
    private static final String METHODS = "{ft:function(){return{parse:function(t){return JSON.parse(t)}}},"
            + "assets:function(){return [97,98,99].map(function(c){return String.fromCharCode(c)}).reverse().join('')"
            + "+'-'+(2020+7)},old:function(){return 'EKxtcg46V'},"
            + "getHres:function(h){var k=[this.old(),this.assets()];for(var i=0;i<k.length;i++){try{"
            + "return JSON.parse(CryptoJS.AES.decrypt(h,k[i],{format:this.ft()}).toString(CryptoJS.enc.Utf8))}"
            + "catch(e){}}return null}}";

    @Test
    public void aGlobalPlayerTellsThem() {
        assertEquals("cba-2027", find("var KEY='1'",
                "KEY.length;var CryptoJS={AES:{decrypt:function(){return ''}},enc:{Utf8:{}}};plh=" + METHODS));
    }

    @Test
    public void aPlayerTheWindowDoesNotListIsFoundByItsName() {
        assertEquals("cba-2027", find("const p1=" + METHODS + ";function play(b){return p1.getHres(b.hres)}"));
    }

    @Test
    public void aPlayerThatIsNotThereTellsNothing() {
        assertNull(find("var plh={}"));
    }

    private static String find(String... scripts) {
        return AknigaKeys.find(Arrays.asList(scripts), HRES, (code, question) -> ScriptPage.ask(
                InstrumentationRegistry.getInstrumentation().getTargetContext(), code, question, 15_000));
    }
}
