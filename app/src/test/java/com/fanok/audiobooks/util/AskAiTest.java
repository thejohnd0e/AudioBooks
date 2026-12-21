package com.fanok.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The question about a book and the choice of the AI app: only the title and the author leave the app. */
public class AskAiTest {

    private static final String TEMPLATE = "О книге «%1$s», автор: %2$s.";

    @Test
    public void theQuestionHoldsTheTitleAndTheAuthor() {
        assertEquals("О книге «Дюна», автор: Герберт.", AskAi.question(TEMPLATE, " Дюна ", "Герберт"));
    }

    @Test
    public void anUnknownAuthorIsADash() {
        assertEquals("О книге «Дюна», автор: —.", AskAi.question(TEMPLATE, "Дюна", null));
        assertEquals("О книге «Дюна», автор: —.", AskAi.question(TEMPLATE, "Дюна", "  "));
    }

    @Test
    public void anUnknownAppIsTheDefault() {
        assertEquals(AskAi.App.CHATGPT, AskAi.App.parse(null));
        assertEquals(AskAi.App.CHATGPT, AskAi.App.parse("bard"));
        for (AskAi.App app : AskAi.App.values()) {
            assertEquals(app, AskAi.App.parse(app.id));
        }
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

    @Test
    public void theLastPickStandsFirstThenTheInstalledApps() {
        java.util.Set<AskAi.App> installed = java.util.EnumSet.of(AskAi.App.GEMINI, AskAi.App.CLAUDE);
        assertEquals(java.util.Arrays.asList(AskAi.App.DEEPSEEK, AskAi.App.CLAUDE, AskAi.App.GEMINI,
                AskAi.App.CHATGPT, AskAi.App.GROK, AskAi.App.PERPLEXITY), AskAi.order("deepseek", installed));
        assertEquals(java.util.Arrays.asList(AskAi.App.values()),
                AskAi.order(null, java.util.EnumSet.noneOf(AskAi.App.class)));
        assertEquals(AskAi.App.values().length, AskAi.order("gemini", installed).size());
    }

    @Test
    public void aSiteThatIgnoresTheQuestionGetsItsPlainAddress() {
        assertEquals("https://gemini.google.com/app", AskAi.webAddress(AskAi.App.GEMINI, "О чём?"));
        assertEquals("https://chat.deepseek.com/", AskAi.webAddress(AskAi.App.DEEPSEEK, "О чём?"));
    }
}
