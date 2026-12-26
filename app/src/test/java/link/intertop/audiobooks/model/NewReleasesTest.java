package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.room.BookTitle;
import link.intertop.audiobooks.room.PersonBookEntity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import org.junit.Test;

public class NewReleasesTest {

    private static BookPOJO book(String url, String name) {
        BookPOJO book = new BookPOJO();
        book.setUrl(url);
        book.setName(name);
        return book;
    }

    private static List<String> urls(List<BookPOJO> books) {
        List<String> out = new ArrayList<>();
        for (BookPOJO book : books) {
            out.add(book.getUrl());
        }
        return out;
    }

    @Test
    public void onlyBooksNotKnownAreUnseenAndTheListingsOrderIsKept() {
        List<BookPOJO> listing = Arrays.asList(book("u3", "C"), book("u1", "A"), book("u2", "B"));
        assertEquals(Arrays.asList("u3", "u2"),
                urls(NewReleases.unseen(new HashSet<>(Collections.singletonList("u1")), listing)));
    }

    @Test
    public void nothingIsNewWhenAllAreKnownOrTheListingIsEmpty() {
        List<BookPOJO> listing = Arrays.asList(book("u1", "A"), book("u2", "B"));
        assertTrue(NewReleases.unseen(new HashSet<>(Arrays.asList("u1", "u2", "u9")), listing).isEmpty());
        assertTrue(NewReleases.unseen(new HashSet<>(), new ArrayList<>()).isEmpty());
    }

    @Test
    public void aRepeatedBookCountsOnceAndAnUnshowableOneIsLeftOut() {
        List<BookPOJO> listing = Arrays.asList(book("u1", "A"), book("u1", "A again"), book("", "no url"),
                book("u2", "  "), book("u3", null), book("u4", "D"));
        assertEquals(Arrays.asList("u1", "u4"), urls(NewReleases.unseen(new HashSet<>(), listing)));
    }

    @Test
    public void onlyTheFirstBooksOfALongListingAreLooked_at() {
        List<BookPOJO> listing = new ArrayList<>();
        for (int i = 0; i < NewReleases.PER_LISTING + 20; i++) {
            listing.add(book("u" + i, "B" + i));
        }
        assertEquals(NewReleases.PER_LISTING, NewReleases.unseen(new HashSet<>(), listing).size());
    }

    @Test
    public void theMarkerSeparatesPersonsKindsAndSites() {
        String a = NewReleases.marker(0, "king", "akniga");
        assertNotEquals(a, NewReleases.marker(1, "king", "akniga")); // an author and a reader of one name
        assertNotEquals(a, NewReleases.marker(0, "king", "izibuk"));
        assertNotEquals(a, NewReleases.marker(0, "poe", "akniga"));
        assertEquals(a, NewReleases.marker(0, "king", "akniga"));
    }

    private static PersonBookEntity row(String key, String url, String name) {
        return row(key, url, name, null);
    }

    private static PersonBookEntity row(String key, String url, String name, String author) {
        PersonBookEntity row = new PersonBookEntity();
        row.personKey = key;
        row.urlBook = url;
        row.name = name;
        row.author = author;
        return row;
    }

    private static BookTitle opened(String url, String name, String author) {
        BookTitle book = new BookTitle();
        book.urlBook = url;
        book.name = name;
        book.author = author;
        return book;
    }

    private static List<PersonBookEntity> unopened(List<PersonBookEntity> fresh, NewReleases.Opened opened) {
        return NewReleases.unopened(fresh, opened, row -> true);
    }

    private static NewReleases.Opened none() {
        return new NewReleases.Opened(Collections.<BookTitle>emptyList());
    }

    private static List<String> rowUrls(List<PersonBookEntity> rows) {
        List<String> out = new ArrayList<>();
        for (PersonBookEntity row : rows) {
            out.add(row.urlBook);
        }
        return out;
    }

    /** One book on two sites is one piece of news: the newest copy stands for it. */
    @Test
    public void aBookOnTwoSitesIsOneNews() {
        List<PersonBookEntity> fresh = Arrays.asList(row("p", "akniga/1", "Гость из бездны"),
                row("p", "knigavuhe/1", " гость  из БЕЗДНЫ "), row("p", "akniga/2", "Ёлка"),
                row("p", "knigavuhe/2", "Елка"));
        assertEquals(Arrays.asList("akniga/1", "akniga/2"),
                rowUrls(unopened(fresh, none())));
    }

    /** A copy opened on any site: the book is news no more, its other copy included. */
    @Test
    public void aBookOpenedOnOneSiteIsNewsNoMoreOnTheOther() {
        List<PersonBookEntity> fresh = Arrays.asList(row("p", "akniga/1", "Гость из бездны"),
                row("p", "knigavuhe/1", "Гость из бездны"), row("p", "akniga/2", "Спираль времени"));
        assertEquals(Collections.singletonList("akniga/2"),
                rowUrls(unopened(fresh, new NewReleases.Opened(
                        Collections.singletonList(opened("knigavuhe/1", "Гость из бездны", null))))));
    }

    /** Two different books of one title, by different authors, are two pieces of news. */
    @Test
    public void differentBooksOfOneTitleStayTwo() {
        List<PersonBookEntity> fresh = Arrays.asList(row("r", "akniga/1", "Дракон", "Александр Петров"),
                row("r", "akniga/2", "Дракон", "Александр Сидоров"));
        assertEquals(Arrays.asList("akniga/1", "akniga/2"), rowUrls(unopened(fresh, none())));
    }

    /** Opening one of them leaves the other news. */
    @Test
    public void openingOneBookOfATitleLeavesTheOtherNews() {
        List<PersonBookEntity> fresh = Arrays.asList(row("r", "akniga/1", "Дракон", "Александр Петров"),
                row("r", "akniga/2", "Дракон", "Александр Сидоров"));
        assertEquals(Collections.singletonList("akniga/2"), rowUrls(unopened(fresh,
                new NewReleases.Opened(Collections.singletonList(opened("akniga/1", "Дракон", "Петров А."))))));
    }

    /** Sites spell one author differently: the book is still one. */
    @Test
    public void oneAuthorSpelledDifferentlyIsOneBook() {
        List<PersonBookEntity> fresh = Arrays.asList(
                row("p", "akniga/1", "Пикник на обочине", "Аркадий и Борис Стругацкие"),
                row("p", "izibuk/1", "Пикник на обочине", "Стругацкий Аркадий, Стругацкий Борис"),
                row("p", "akniga/2", "Сияние", "Стивен Кинг"),
                row("p", "izibuk/2", "Сияние", "Кинг Стивен"),
                row("p", "knigavuhe/2", "Сияние", "С. Кинг"),
                row("p", "uknig/2", "Сияние", null));
        assertEquals(Arrays.asList("akniga/1", "akniga/2"), rowUrls(unopened(fresh, none())));
    }

    /**
     * A copy opened on a site the person's listing never showed (found by a search), or long before: the book is
     * not news.
     */
    @Test
    public void aCopyOpenedAnywhereMakesTheBookSeen() {
        List<PersonBookEntity> fresh = Arrays.asList(row("p", "akniga/1", "Сияние", "Стивен Кинг"),
                row("p", "akniga/2", "Мизери", "Стивен Кинг"));
        assertEquals(Collections.singletonList("akniga/2"), rowUrls(unopened(fresh,
                new NewReleases.Opened(Collections.singletonList(opened("biblus/9", "Сияние", "Кинг С."))))));
    }

    @Test
    public void rowsAreGroupedByPersonInTheirOrder() {
        List<PersonBookEntity> rows = Arrays.asList(row("a", "1", "X"), row("b", "2", "Y"), row("a", "3", "Z"));
        assertEquals(Arrays.asList("1", "3"), rowUrls(NewReleases.byPerson(rows).get("a")));
        assertEquals(Collections.singletonList("2"), rowUrls(NewReleases.byPerson(rows).get("b")));
    }

    /** The newest recording is one not to be shown (a hidden reader's): the book is news by another of its copies. */
    @Test
    public void anotherCopyStandsForTheOneNotShown() {
        List<PersonBookEntity> fresh = Arrays.asList(row("p", "akniga/1", "Солярис", "Станислав Лем"),
                row("p", "knigavuhe/1", "Солярис", "Лем Станислав"), row("p", "akniga/2", "Эдем", "Станислав Лем"));
        assertEquals(Arrays.asList("knigavuhe/1", "akniga/2"),
                rowUrls(NewReleases.unopened(fresh, none(), row -> !row.urlBook.equals("akniga/1"))));
        assertEquals(Collections.singletonList("akniga/2"),
                rowUrls(NewReleases.unopened(fresh, none(), row -> row.name.equals("Эдем"))));
        assertEquals("opened by the copy not shown", Collections.singletonList("akniga/2"), rowUrls(NewReleases.unopened(
                fresh, new NewReleases.Opened(Collections.singletonList(opened("akniga/1", "Солярис", "Станислав Лем"))),
                row -> !row.urlBook.equals("akniga/1"))));
    }
}
