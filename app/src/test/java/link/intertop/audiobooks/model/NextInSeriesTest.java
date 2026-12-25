package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import link.intertop.audiobooks.pojo.SeriesPOJO;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class NextInSeriesTest {

    private static final String SITE = "https://knigavuhe.org/book/";
    private static final String OPEN = SITE + "b2/";

    /** A book of the site; an empty {@code slug} is the open book without a link. */
    private static SeriesPOJO book(String number, String slug) {
        SeriesPOJO entry = new SeriesPOJO();
        entry.setName("Книга " + number);
        entry.setNumber(number);
        if (!slug.isEmpty()) {
            entry.setUrl(slug.startsWith("http") ? slug : SITE + slug + "/");
        }
        return entry;
    }

    private static List<String> next(List<String> listened, SeriesPOJO... series) {
        List<String> urls = new ArrayList<>();
        for (SeriesPOJO found : NextInSeries.find(OPEN, Arrays.asList(series), listened::contains)) {
            urls.add(found.getUrl());
        }
        return urls;
    }

    private static List<String> next(SeriesPOJO... series) {
        return next(Collections.emptyList(), series);
    }

    private static List<String> urls(String... slugs) {
        List<String> urls = new ArrayList<>();
        for (String slug : slugs) {
            urls.add(SITE + slug + "/");
        }
        return urls;
    }

    @Test
    public void theNextNumberWhateverTheOrderOfTheList() {
        assertEquals(urls("b3"), next(book("1", "b1"), book("2", "b2"), book("3", "b3"), book("4", "b4")));
        assertEquals(urls("b3"), next(book("4", "b4"), book("3", "b3"), book("2", "b2"), book("1", "b1")));
    }

    @Test
    public void theOpenBookMayHaveNoLink() {
        assertEquals(urls("b3"), next(book("1", "b1"), book("2", ""), book("3", "b3")));
    }

    @Test
    public void aStoryBetweenTwoBooksComesFirst() {
        assertEquals(urls("b25"), next(book("2", "b2"), book("3", "b3"), book("2.5", "b25")));
    }

    @Test
    public void numbersAreComparedAsNumbers() {
        assertEquals(urls("b3"), next(book("10", "b10"), book("2.", "b2"), book("3.", "b3")));
    }

    @Test
    public void theLastBookHasNoNext() {
        assertEquals(urls(), next(book("1", "b1"), book("2", "b2")));
    }

    @Test
    public void withoutNumbersNothingIsGuessed() {
        assertEquals(urls(), next(book("", "b1"), book("", "b2"), book("", "b3")));
        assertEquals(urls(), next(book("", "b2"), book("3", "b3")));
        assertEquals(urls(), next(book("2", "b2"), book("", "b3")));
    }

    @Test
    public void aBookOutsideTheListHasNoNext() {
        assertEquals(urls(), next(book("1", "b1"), book("3", "b3")));
    }

    @Test
    public void aCollectionIsPassedOver() {
        assertEquals(urls("b3"), next(book("2", "b2"), book("1-3", "all"), book("3", "b3")));
    }

    @Test
    public void everyRecordingOfTheNextBookOnce() {
        assertEquals(urls("b3", "b3-drugoj"), next(book("2", "b2"), book("3", "b3"), book("3", "b3-drugoj"),
                book("3", "b3"), book("4", "b4")));
    }

    @Test
    public void aListenedBookIsPassedOverInEveryRecording() {
        assertEquals(urls("b4"), next(urls("b3"), book("2", "b2"), book("3", "b3"), book("3", "b3-drugoj"),
                book("4", "b4")));
    }

    @Test
    public void anotherRecordingOfTheOpenBookIsNotNext() {
        assertEquals(urls("b3"), next(book("2", "b2"), book("2", "b2-drugoj"), book("3", "b3")));
    }

    @Test
    public void aLinkTheAppCannotOpenIsDropped() {
        assertEquals(urls("b4"), next(book("2", "b2"), book("3", "https://example.com/b3"), book("4", "b4")));
    }

    @Test
    public void numbers() {
        assertEquals(4.0, NextInSeries.number(" №4. "), 0);
        assertEquals(1.5, NextInSeries.number("1,5"), 0);
        assertNull(NextInSeries.number("1-3"));
        assertNull(NextInSeries.number("Книга"));
        assertNull(NextInSeries.number(null));
    }
}
