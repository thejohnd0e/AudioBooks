package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The choice of the AI app and the site address with the question. */
public class AskAiTest {

    @Test
    public void anUnknownAppIsTheDefault() {
        assertEquals(AskAi.App.CHATGPT, AskAi.App.parse(null));
        assertEquals(AskAi.App.CHATGPT, AskAi.App.parse("bard"));
        for (AskAi.App app : AskAi.App.values()) {
            assertEquals(app, AskAi.App.parse(app.id));
            assertEquals(app, AskAi.App.of(app.id));
        }
        assertEquals("a question's app gone: the list is shown", null, AskAi.App.of("bard"));
        assertEquals(null, AskAi.App.of(""));
    }

    @Test
    public void everyAppHasDisplayLabelAndPlainSiteUrl() {
        for (AskAi.App app : AskAi.App.values()) {
            assertTrue(app.label != null && !app.label.trim().isEmpty());
            assertTrue(app.siteUrl, app.siteUrl.startsWith("https://"));
            assertTrue(app.siteUrl, !app.siteUrl.contains("?q="));
        }
    }

    @Test
    public void theSiteAddressCarriesTheEncodedQuestion() {
        String address = AskAi.webAddress(AskAi.App.CLAUDE, "О чём? А&Б");
        assertTrue(address, address.startsWith("https://claude.ai/new?q="));
        assertTrue(address, address.endsWith("%D0%9E+%D1%87%D1%91%D0%BC%3F+%D0%90%26%D0%91"));
    }

    /** Servers refuse a long address: the question is then copied, and the plain site opened. */
    @Test
    public void aLongQuestionDoesNotGoIntoTheAddress() {
        StringBuilder question = new StringBuilder();
        for (int i = 0; i < 1100; i++) {
            question.append('я');
        }
        assertEquals("https://claude.ai/new", AskAi.webAddress(AskAi.App.CLAUDE, question.toString()));
        question.setLength(900);
        assertTrue(AskAi.webAddress(AskAi.App.CLAUDE, question.toString()).contains("?q="));
    }

    @Test
    public void theLastPickStandsFirstThenTheInstalledApps() {
        java.util.Set<AskAi.App> installed = java.util.EnumSet.of(AskAi.App.GEMINI, AskAi.App.CLAUDE);
        assertEquals(java.util.Arrays.asList(AskAi.App.DEEPSEEK, AskAi.App.CLAUDE, AskAi.App.GEMINI,
                AskAi.App.CHATGPT, AskAi.App.GROK, AskAi.App.PERPLEXITY, AskAi.App.QWEN, AskAi.App.KIMI),
                AskAi.order("deepseek", installed));
        assertEquals(java.util.Arrays.asList(AskAi.App.values()),
                AskAi.order(null, java.util.EnumSet.noneOf(AskAi.App.class)));
        assertEquals(AskAi.App.values().length, AskAi.order("gemini", installed).size());
    }

    /** Read so by both sites, 27.12.2026; an app the manifest does not name is taken for one not installed. */
    @Test
    public void qwenAndKimiAreOnOffer() throws Exception {
        assertEquals("https://chat.qwen.ai/?text=%D0%90+%D0%91", AskAi.webAddress(AskAi.App.QWEN, "А Б"));
        assertEquals("https://www.kimi.com/_prefill_chat?send_immediately=false&prefill_prompt=%D0%90+%D0%91",
                AskAi.webAddress(AskAi.App.KIMI, "А Б"));
        assertTrue("its apps take no shared text", !AskAi.App.QWEN.takesText() && AskAi.App.KIMI.takesText());
        String manifest = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("src/main/AndroidManifest.xml")), java.nio.charset.StandardCharsets.UTF_8);
        for (AskAi.App app : AskAi.App.values()) {
            for (String pkg : app.packages()) {
                assertTrue(pkg, manifest.contains("<package android:name=\"" + pkg + "\" />"));
            }
        }
    }

    @Test
    public void aSiteThatIgnoresTheQuestionGetsItsPlainAddress() {
        assertEquals("https://gemini.google.com/app", AskAi.webAddress(AskAi.App.GEMINI, "О чём?"));
        assertEquals("https://chat.deepseek.com/", AskAi.webAddress(AskAi.App.DEEPSEEK, "О чём?"));
    }
}
