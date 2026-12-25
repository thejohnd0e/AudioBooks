package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** «Что нового»: which builds' notes are shown, in which order, and when nothing is. */
public class WhatsNewTest {

    private static final String SOURCE = "[146] 8.6.12\nТретье.\n\n[145] 8.6.11\nВторое.\nЕщё второе.\n\n"
            + "[144] 8.6.10\n• Первое.\n";

    @Test public void newerBuildsComeNewestFirst() {
        String text = WhatsNew.notes(SOURCE, 143, 146);
        assertEquals("Версия 8.6.12\n• Третье.\n\nВерсия 8.6.11\n• Второе.\n• Ещё второе.\n\nВерсия 8.6.10\n• Первое.",
                text);
    }

    @Test public void onlyWhatIsNewerThanSeenAndNotNewerThanCurrentIsShown() {
        assertEquals("Версия 8.6.11\n• Второе.\n• Ещё второе.", WhatsNew.notes(SOURCE, 144, 145));
        assertEquals("", WhatsNew.notes(SOURCE, 146, 146));
        assertEquals("", WhatsNew.notes(SOURCE, 100, 99));
    }

    @Test public void aHeadingWithoutAVersionNamesTheBuild() {
        assertEquals("Сборка 7\n• Что-то.", WhatsNew.notes("[7]\nЧто-то.\n", 0, 7));
    }

    @Test public void noMoreThanTheLastFewBuildsAreShown() {
        StringBuilder source = new StringBuilder();
        for (int build = 10; build >= 1; build--) {
            source.append('[').append(build).append("] v").append(build).append("\nИзменение ").append(build).append('\n');
        }
        String text = WhatsNew.notes(source.toString(), 0, 10);
        assertTrue(text.contains("Версия v10"));
        assertTrue(text.contains("Версия v6"));
        assertFalse(text.contains("Версия v5"));
    }

    @Test public void aNewInstallSeesNothingAndAnUpdateSeesWhatIsNewerThanTheBaseline() {
        assertEquals(150, WhatsNew.seenBuild(-1, 150, true));
        assertEquals(WhatsNew.BASELINE, WhatsNew.seenBuild(-1, 150, false));
        assertEquals(148, WhatsNew.seenBuild(148, 150, true));
        assertEquals(148, WhatsNew.seenBuild(148, 150, false));
    }

    @Test public void onlyATvUpdatedFromTheOldPackageIsToldOfItsIcon() {
        assertTrue(WhatsNew.tellsOfTheTvIcon(263, true));
        assertTrue(WhatsNew.tellsOfTheTvIcon(278, true));
        assertFalse(WhatsNew.tellsOfTheTvIcon(279, true));
        assertFalse(WhatsNew.tellsOfTheTvIcon(263, false));
    }

    /** The shipped builds keep their notes; the current build's are checked by {@link #theCurrentBuildHasItsNotes}. */
    @Test public void theBundledNotesKeepTheShippedVersions() throws Exception {
        java.nio.file.Path asset = java.nio.file.Paths.get("src/main/assets/whats_new.txt");
        String text = new String(java.nio.file.Files.readAllBytes(asset), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(WhatsNew.notes(text, WhatsNew.BASELINE - 1, WhatsNew.BASELINE).contains("Версия 8.6.9"));
        assertTrue(WhatsNew.notes(text, WhatsNew.BASELINE, WhatsNew.BASELINE + 1).contains("Версия 8.6.10"));
        assertTrue(WhatsNew.notes(text, WhatsNew.BASELINE + 1, WhatsNew.BASELINE + 2).contains("Версия 8.6.11"));
    }

    /** A release without its notes would show no window after the update: the build fails instead (docs/howto.md). */
    @Test public void theCurrentBuildHasItsNotes() throws Exception {
        String gradle = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("build.gradle")),
                java.nio.charset.StandardCharsets.UTF_8);
        java.util.regex.Matcher code = java.util.regex.Pattern.compile("versionCode\\s+(\\d+)").matcher(gradle);
        java.util.regex.Matcher name = java.util.regex.Pattern.compile("versionName\\s+\"([^\"]+)\"").matcher(gradle);
        assertTrue(code.find() && name.find());
        String text = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/assets/whats_new.txt")),
                java.nio.charset.StandardCharsets.UTF_8);
        String notes = WhatsNew.notes(text, Integer.parseInt(code.group(1)) - 1, Integer.parseInt(code.group(1)));
        assertTrue("whats_new.txt has no entry [" + code.group(1) + "] " + name.group(1), !notes.isEmpty());
        assertTrue("the entry of build " + code.group(1) + " names another version than " + name.group(1),
                notes.startsWith("Версия " + name.group(1) + "\n"));
    }
}
