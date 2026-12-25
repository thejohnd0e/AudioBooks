package link.intertop.audiobooks.net;

import static org.junit.Assert.assertEquals;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;

/** A site's script computes in a page of its own and reaches nothing. */
@RunWith(AndroidJUnit4.class)
public class ScriptPageTest {

    @Test
    public void theQuestionIsAnsweredEvenAfterAScriptThatFailed() {
        assertEquals("[\"ab\",3,1]", ScriptPage.ask(InstrumentationRegistry.getInstrumentation().getTargetContext(),
                Arrays.asList("function f(){return 'ab'}; var n=3; missing.call(); n=4", "var after=1"), "[f(),n,after]",
                15_000));
        assertEquals("null", ask("", "missing.more")); // a question that failed is answered too
    }

    @Test
    public void nothingIsReachedFromIt() {
        assertEquals("\"null\"", ask("", "String(location.origin)"));
        assertEquals("\"blocked\"", ask("var s='open'; try{localStorage.getItem('a')}catch(e){s='blocked'}", "s"));
        // a request the policy lets through would throw nothing here
        assertEquals("\"blocked\"", ask("var x=new XMLHttpRequest(),r='open';"
                + "try{x.open('GET','https://akniga.org/',false);x.send()}catch(e){r='blocked'}", "r"));
    }

    private static String ask(String script, String question) {
        return ScriptPage.ask(InstrumentationRegistry.getInstrumentation().getTargetContext(),
                Collections.singletonList(script), question, 15_000);
    }
}
