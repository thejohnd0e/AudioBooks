package link.intertop.audiobooks.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LongWordsTest {

    @Test public void onlyABreakBetweenTwoLettersTearsAWord() {
        String name = "Александр Большешальский";
        assertTrue(LongWords.inWord(name, 13)); // «Бол|ьшешальский»
        assertFalse(LongWords.inWord(name, 10)); // after the space
        assertFalse(LongWords.inWord("Римский-Корсаков", 8)); // after the name's own hyphen
        assertFalse(LongWords.inWord(name, 0));
        assertFalse(LongWords.inWord(name, name.length()));
    }
}
