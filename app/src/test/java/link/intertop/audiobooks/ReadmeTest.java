package link.intertop.audiobooks;

import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.search.Provider;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

/** The READMEs on GitHub keep up with the app: a release cannot be built while they are behind (docs/howto.md). */
public class ReadmeTest {

    private static final String[] READMES = {"../readme.md", "../readme.ru.md"};

    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }

    @Test public void everyCatalogIsNamedAndCounted() throws Exception {
        int total = Provider.values().length;
        for (String path : READMES) {
            String text = read(path);
            for (Provider provider : Provider.values()) {
                assertTrue(path + " does not name " + provider.title, text.contains("**" + provider.title + "**"));
            }
            assertTrue(path + ": the badge does not say " + total, text.contains("-" + total + "%20"));
            assertTrue(path + ": the text does not say " + total,
                    Pattern.compile("\\*\\*(Explore )?" + total + " (audiobook catalogs|каталог)").matcher(text).find());
        }
    }

    /** Pre-releases (a hyphen in the name) may run ahead of the READMEs. */
    @Test public void theFeaturesWereCheckedForThisRelease() throws Exception {
        Matcher name = Pattern.compile("versionName\\s+\"([^\"]+)\"").matcher(read("build.gradle"));
        assertTrue(name.find());
        String version = name.group(1);
        if (version.contains("-")) {
            return;
        }
        for (String path : READMES) {
            assertTrue(path + ": compare the features with whats_new.txt, then write \"Checked against ABooks++ "
                    + version + "\"", read(path).contains("<!-- Checked against ABooks++ " + version + " -->"));
        }
    }
}
