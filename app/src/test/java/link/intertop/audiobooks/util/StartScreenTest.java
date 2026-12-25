package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import link.intertop.audiobooks.Consts;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

public class StartScreenTest {

    private static List<String> items(String xml, String array) {
        Matcher block = Pattern.compile("<string-array name=\"" + array + "\">(.*?)</string-array>", Pattern.DOTALL)
                .matcher(xml);
        List<String> out = new ArrayList<>();
        if (block.find()) {
            Matcher item = Pattern.compile("<item>\\s*(.*?)\\s*</item>").matcher(block.group(1));
            while (item.find()) {
                out.add(item.group(1));
            }
        }
        return out;
    }

    @Test
    public void savedOpensSavedAndNoChoiceOpensSettings() throws Exception {
        String xml = new String(Files.readAllBytes(Paths.get("src/main/res/values/arrays.xml")),
                StandardCharsets.UTF_8);
        List<String> titles = items(xml, "settings_start_screen_titles");
        List<String> values = items(xml, "settings_start_screen_values");
        assertEquals(titles.size(), values.size());
        int saved = titles.indexOf("@string/menu_saved");
        assertEquals(String.valueOf(Consts.FRAGMENT_SAVED), values.get(saved));
        assertFalse(values.contains(String.valueOf(Consts.FRAGMENT_SETTINGS)));
    }

    @Test
    public void anOldSavedChoiceIsReadAsSaved() {
        assertEquals(String.valueOf(Consts.FRAGMENT_SAVED),
                StartScreen.migrate(String.valueOf(Consts.FRAGMENT_SETTINGS)));
        assertEquals("9", StartScreen.migrate("9"));
        assertEquals("0", StartScreen.migrate("0"));
    }
}
