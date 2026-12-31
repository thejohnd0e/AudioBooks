package link.intertop.audiobooks.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.BookmarkPOJO;
import link.intertop.audiobooks.room.BookmarkEntity;
import link.intertop.audiobooks.pojo.FavoritePersonPOJO;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class SnapshotTest {

    private static final String A = "https://akniga.org/a", B = "https://akniga.org/b", C = "https://akniga.org/c";

    private static Snapshot fav(String... urls) {
        Snapshot s = new Snapshot();
        for (String url : urls) {
            s.fav.put(url, 0L);
            BookPOJO book = new BookPOJO();
            book.setUrl(url);
            book.setName("Книга " + url);
            s.books.put(url, book);
        }
        return s;
    }

    @Test
    public void oneSidedChanges_spreadIncludingDeletions() {
        Snapshot base = fav(A, B);
        Snapshot merged = Snapshot.merge(base, fav(A, B, C), fav(B));
        // C added here, A removed in the cloud
        assertEquals(Arrays.asList(B, C), new java.util.ArrayList<>(merged.fav.keySet()));
        assertEquals("Книга " + C, merged.books.get(C).getName());
        assertNull(merged.books.get(A));
    }

    private static BookmarkPOJO mark(String url, String chapter, long ms, String note) {
        BookmarkEntity e = new BookmarkEntity();
        e.urlBook = url;
        e.chapterName = chapter;
        e.positionMs = ms;
        e.note = note;
        e.createdAt = 1;
        return BookmarkPOJO.of(e);
    }

    private static String key(String url, String chapter, long ms) {
        return url + "|" + chapter + "|" + ms;
    }

    @Test
    public void bookmarks_unionDeletionsAndNotes() {
        Snapshot base = new Snapshot(), mine = new Snapshot(), theirs = new Snapshot();
        String kept = key(A, "Глава 1", 1000), gone = key(A, "Глава 2", 2000), added = key(B, "Глава 3", 3000);
        String noted = key(C, "Глава 4", 4000);
        for (Snapshot s : new Snapshot[] {base, mine, theirs}) {
            s.bookmarks.put(kept, mark(A, "Глава 1", 1000, null));
            s.bookmarks.put(gone, mark(A, "Глава 2", 2000, null));
            s.bookmarks.put(noted, mark(C, "Глава 4", 4000, null));
        }
        theirs.bookmarks.remove(gone); // deleted on the other device
        mine.bookmarks.put(added, mark(B, "Глава 3", 3000, "тут"));
        theirs.bookmarks.put(noted, mark(C, "Глава 4", 4000, "заметка там"));

        Snapshot merged = Snapshot.merge(base, mine, theirs);
        assertTrue(merged.bookmarks.containsKey(kept));
        assertFalse(merged.bookmarks.containsKey(gone));
        assertEquals("тут", merged.bookmarks.get(added).getNote());
        assertEquals("заметка там", merged.bookmarks.get(noted).getNote());
    }

    @Test
    public void bookmarks_unknownBaseIsAUnionAndSameDataSeesNotes() {
        Snapshot mine = new Snapshot(), theirs = new Snapshot();
        mine.bookmarks.put(key(A, "a", 1), mark(A, "a", 1, null));
        theirs.bookmarks.put(key(B, "b", 2), mark(B, "b", 2, null));
        assertEquals(2, Snapshot.merge(new Snapshot(), mine, theirs).bookmarks.size());

        Snapshot one = new Snapshot(), other = new Snapshot();
        one.bookmarks.put(key(A, "a", 1), mark(A, "a", 1, "x"));
        other.bookmarks.put(key(A, "a", 1), mark(A, "a", 1, "y"));
        assertFalse(one.sameData(other));
        assertTrue(one.sameData(one.copy()));
    }

    @Test
    public void bookmarks_roundTripAndAFileWithoutThemIsStillReadable() throws Exception {
        Snapshot s = fav(A);
        s.bookmarks.put(key(A, "Глава 1", 1000), mark(A, "Глава 1", 1000, "заметка"));
        Snapshot back = Snapshot.parse(s.toBytes());
        assertTrue(s.sameData(back));
        assertEquals("заметка", back.bookmarks.get(key(A, "Глава 1", 1000)).getNote());
        assertEquals(1000, back.bookmarks.get(key(A, "Глава 1", 1000)).getPositionMs());

        String json = "{\"v\":1,\"seq\":{},\"books\":{},\"fav\":{},\"hist\":{},\"people\":{},\"pos\":{},\"prefs\":{}}";
        Snapshot old = Snapshot.parse(json.getBytes(StandardCharsets.UTF_8));
        assertTrue(old.bookmarks.isEmpty());
        assertEquals(0, old.rest.size());
    }

    @Test
    public void listened_aOneSidedChangeWinsAndOnBothSidesTheLaterOne() {
        Snapshot base = new Snapshot(), mine = new Snapshot(), theirs = new Snapshot();
        base.listened.put(A, 100L);
        mine.listened.put(A, 100L);
        theirs.listened.put(A, -200L); // taken off on the other device, later
        mine.listened.put(B, 300L); // marked here, after it was taken off there
        theirs.listened.put(B, -250L);
        theirs.listened.put(C, 400L); // a book only the other device has
        Snapshot merged = Snapshot.merge(base, mine, theirs);
        assertEquals(Long.valueOf(-200), merged.listened.get(A));
        assertEquals(Long.valueOf(300), merged.listened.get(B));
        assertEquals(Long.valueOf(400), merged.listened.get(C));

        // clocks differ: the TV, 10 minutes fast, marked at its 1000; the phone took the mark off later, at its 900
        Snapshot was = new Snapshot(), phone = new Snapshot(), tv = new Snapshot();
        was.listened.put(A, 1000L);
        tv.listened.put(A, 1000L);
        phone.listened.put(A, -900L);
        assertEquals("changed on one side only: that change, whatever the clocks", Long.valueOf(-900),
                Snapshot.merge(was, phone, tv).listened.get(A));
        assertEquals(Long.valueOf(-900), Snapshot.merge(was, tv, phone).listened.get(A));
    }

    @Test
    public void covers_aChoiceAndItsReturnSpreadAndRoundTrip() throws Exception {
        Snapshot base = fav(A), mine = fav(A), theirs = fav(A);
        base.covers.put(A, "https://x.org/1.jpg");
        theirs.covers.put(A, "https://x.org/1.jpg"); // taken back here: gone for both
        mine.covers.put(B, "https://x.org/2.jpg");
        Snapshot merged = Snapshot.merge(base, mine, theirs);
        assertFalse(merged.covers.containsKey(A));
        assertEquals("https://x.org/2.jpg", merged.covers.get(B));
        assertFalse("a cover is data to upload", merged.sameData(theirs));
        assertTrue(merged.copy().sameData(merged));
        Snapshot back = Snapshot.parse(merged.toBytes());
        assertEquals(merged.covers, back.covers);
        assertEquals(0, back.rest.size());
    }

    @Test
    public void listened_sameDataCopyAndRoundTripAndAFileWithoutThem() throws Exception {
        Snapshot one = fav(A), other = fav(A);
        one.listened.put(A, 5L);
        assertFalse("a mark is data to upload", one.sameData(other));
        other.listened.put(A, 5L);
        assertTrue(one.sameData(other));
        assertTrue(one.copy().sameData(one));
        one.listened.put(B, -7L);
        Snapshot back = Snapshot.parse(one.toBytes());
        assertTrue(one.sameData(back));
        assertEquals(Long.valueOf(-7), back.listened.get(B));
        assertEquals("not kept twice as a newer version's member", 0, back.rest.size());

        String json = "{\"v\":1,\"seq\":{},\"books\":{},\"fav\":{},\"hist\":{},\"people\":{},\"pos\":{},\"prefs\":{}}";
        Snapshot old = Snapshot.parse(json.getBytes(StandardCharsets.UTF_8));
        assertTrue(old.listened.isEmpty());
    }

    /** Chapter lengths one device learned fill the other's gaps; a known length is never lost. */
    @Test
    public void lengths_eachSideFillsTheOthersGaps() {
        Snapshot base = fav(A), mine = fav(A), theirs = fav(A);
        base.lengths.put(A, "0,0,0");
        mine.lengths.put(A, "120,0,0");
        theirs.lengths.put(A, "0,300,0");
        assertEquals("120,300,0", Snapshot.merge(base, mine, theirs).lengths.get(A));
        assertEquals("120,300,0", Snapshot.merge(new Snapshot(), mine, theirs).lengths.get(A));
        assertEquals("a list of another length (the site changed it): the cloud's", "5,5",
                Snapshot.fillLengths("1,2,3", "5,5"));
    }

    @Test
    public void lengths_sameDataCopyAndRoundTrip() throws Exception {
        Snapshot one = fav(A), other = fav(A);
        one.lengths.put(A, "120,0");
        assertFalse("lengths are data to upload", one.sameData(other));
        other.lengths.put(A, "120,0");
        assertTrue(one.sameData(other));
        assertTrue(one.copy().sameData(one));
        Snapshot back = Snapshot.parse(one.toBytes());
        assertEquals("120,0", back.lengths.get(A));
        assertEquals(0, back.rest.size());
    }

    @Test
    public void unknownBase_isAUnion() {
        Snapshot merged = Snapshot.merge(new Snapshot(), fav(A), fav(B));
        assertEquals(2, merged.fav.size());
    }

    @Test
    public void conflicts_takeTheLaterOpeningAndPlaceTheCloudSettingAndTheEdit() {
        Snapshot base = new Snapshot(), mine = new Snapshot(), theirs = new Snapshot();
        base.hist.put(A, 1L);
        mine.hist.put(A, 5L);
        theirs.hist.put(A, 3L);
        base.pos.put(A, new Snapshot.Pos(1, 0, 1, null));
        mine.pos.put(A, new Snapshot.Pos(2, 10, 20, "Глава 2"));
        theirs.pos.put(A, new Snapshot.Pos(4, 50, 30, "Глава 4"));
        base.prefs.put("pref_theme", "dark");
        mine.prefs.put("pref_theme", "light");
        theirs.prefs.put("pref_theme", "black");
        base.hist.put(B, 1L);
        theirs.hist.put(B, 7L); // reopened there, removed here: the opening wins

        Snapshot merged = Snapshot.merge(base, mine, theirs);
        assertEquals(Long.valueOf(5), merged.hist.get(A));
        assertEquals(4, merged.pos.get(A).c);
        assertEquals("black", merged.prefs.get("pref_theme"));
        assertEquals(Long.valueOf(7), merged.hist.get(B));
    }

    @Test
    public void conflicts_aBookOnlyOpenedLosesToThePlaceReachedElsewhere() {
        Snapshot mine = new Snapshot(), theirs = new Snapshot();
        mine.pos.put(A, new Snapshot.Pos(0, 0, 99, null)); // a new device opened it a minute ago
        theirs.pos.put(A, new Snapshot.Pos(4, 50, 30, "Глава 4"));
        assertEquals(4, Snapshot.merge(new Snapshot(), mine, theirs).pos.get(A).c);
        assertEquals(4, Snapshot.merge(new Snapshot(), theirs, mine).pos.get(A).c);

        Snapshot base = new Snapshot();
        base.pos.put(A, new Snapshot.Pos(4, 50, 30, null));
        Snapshot restarted = new Snapshot();
        restarted.pos.put(A, new Snapshot.Pos(0, 0, 99, null));
        assertTrue("a start changed on one side only still spreads",
                Snapshot.merge(base, restarted, base).pos.get(A).start());
    }

    @Test
    public void people_areTheSameWhateverTheirPages() {
        Snapshot base = new Snapshot(), mine = new Snapshot(), theirs = new Snapshot();
        String key = Snapshot.person(0, "кинг|с"), gone = Snapshot.person(1, "чтец|ч");
        base.people.put(key, new FavoritePersonPOJO(0, "Стивен Кинг", Collections.emptyList(), 9));
        mine.people.put(key, new FavoritePersonPOJO(0, "Стивен Кинг", Collections.singletonList(A), 9));
        theirs.people.put(key, new FavoritePersonPOJO(0, "Кинг Стивен", Collections.singletonList(B), 4));
        base.people.put(gone, new FavoritePersonPOJO(1, "Чтец", null, 1));
        mine.people.put(gone, base.people.get(gone));
        Snapshot merged = Snapshot.merge(base, mine, theirs);
        assertEquals(Collections.singletonList(A), merged.people.get(key).getUrls());
        assertFalse(merged.people.containsKey(gone));
        assertTrue(merged.sameData(theirs)); // pages alone are nothing to upload
    }

    @Test
    public void sameData_ignoresOrderAndWhenAPlaceWasReached() {
        Snapshot one = fav(A, B), two = fav(B, A);
        one.pos.put(A, new Snapshot.Pos(1, 100, 5, null));
        two.pos.put(A, new Snapshot.Pos(1, 100, 9, "Глава"));
        assertTrue(one.sameData(two));
        two.pos.put(A, new Snapshot.Pos(1, 101, 9, null));
        assertFalse(one.sameData(two));
    }

    @Test
    public void descends_onlyFromACopyThatSawEveryWriteOfTheBase() {
        Snapshot base = new Snapshot();
        base.count("phone");
        base.count("phone"); // phone:2
        Snapshot later = new Snapshot();
        later.count("tablet", base); // phone:2, tablet:1
        assertTrue(later.descends(base));

        Snapshot stale = new Snapshot();
        stale.count("tablet"); // overwrote phone's second write without seeing it
        stale.seq.put("phone", 1);
        assertFalse(stale.descends(base));
        assertFalse(new Snapshot().descends(base)); // deleted, recreated, another account
    }

    @Test
    public void tornClock_isNoAncestry() throws Exception {
        String json = "{\"v\":1,\"seq\":{\"phone\":\"x\",\"tablet\":3},\"books\":{},\"fav\":{},\"hist\":{},"
                + "\"people\":{},\"pos\":{},\"prefs\":{}}";
        Snapshot torn = Snapshot.parse(json.getBytes(StandardCharsets.UTF_8));
        assertTrue(torn.torn);
        assertFalse(torn.descends(new Snapshot()));
    }

    @Test
    public void bytes_roundTripAndKeepWhatANewerVersionAdded() throws Exception {
        Snapshot s = fav(A);
        s.hist.put(B, 42L);
        s.pos.put(A, new Snapshot.Pos(3, 1234, 99, "Глава 3"));
        s.prefs.put("seek_step", "30");
        s.sound.put(A, "1.25|-1");
        s.skips.put(A, "6|0");
        s.shelves.put("s:1", "5|Стихи");
        s.questions.put("q1", "5|claude|Имя|Две\nстроки");
        s.notes.put(A, "Бросил\nна пятой главе");
        s.count("phone");
        Snapshot back = Snapshot.parse(s.toBytes());
        assertTrue(s.sameData(back));
        assertTrue(s.copy().sameData(back));
        assertEquals(Integer.valueOf(1), back.seq.get("phone"));
        assertEquals("Глава 3", back.pos.get(A).n);
        assertEquals(99, back.pos.get(A).t);
        assertEquals("1.25|-1", back.sound.get(A));
        assertEquals("6|0", back.skips.get(A));
        assertEquals("5|Стихи", back.shelves.get("s:1"));
        assertEquals("5|claude|Имя|Две\nстроки", back.questions.get("q1"));
        assertEquals("Бросил\nна пятой главе", back.notes.get(A));

        String json = "{\"v\":1,\"seq\":{},\"books\":{},\"fav\":{\"" + A + "\":0,\"" + B + "\":null},"
                + "\"hist\":{\"" + A + "\":\"bad\",\"" + B + "\":7},\"people\":{},"
                + "\"pos\":{\"" + A + "\":{\"c\":\"x\"},\"" + B + "\":{\"c\":2,\"ms\":5}},\"prefs\":{},\"marks\":{\"x\":1}}";
        Snapshot plain = Snapshot.parse(json.getBytes(StandardCharsets.UTF_8));
        assertEquals(Collections.singleton(A), plain.fav.keySet());
        assertEquals(Collections.singleton(B), plain.hist.keySet()); // a bad entry goes alone
        assertEquals(Collections.singleton(B), plain.pos.keySet());
        Snapshot again = Snapshot.parse(plain.toBytes());
        assertEquals(1, again.rest.getAsJsonObject("marks").get("x").getAsInt());
    }

    @Test
    public void parse_refusesWhatItCannotTakeForAWholeDocument() throws Exception {
        assertNull(Snapshot.parse("not json".getBytes(StandardCharsets.UTF_8)));
        assertNull(Snapshot.parse("{\"v\":1,\"seq\":{},\"books\":{},\"fav\":{}}".getBytes(StandardCharsets.UTF_8)));
        assertNull(Snapshot.parse(new byte[]{0x1f, (byte) 0x8b, 1, 2}));
        try {
            Snapshot.parse("{\"v\":2}".getBytes(StandardCharsets.UTF_8));
            fail("a newer format must not be overwritten");
        } catch (Snapshot.NewerException expected) {
        }
    }

    /** A book's sound changed on one device only spreads; set back to the defaults (no entry) it is dropped. */
    @Test
    public void sound_mergedPerBook() {
        Snapshot base = new Snapshot();
        base.sound.put(A, "1.2|0");
        base.sound.put(B, "1.5|0");
        Snapshot mine = base.copy();
        mine.sound.put(A, "1.3|0");
        Snapshot theirs = base.copy();
        theirs.sound.remove(B);
        theirs.sound.put(C, "0.9|1");
        Snapshot out = Snapshot.merge(base, mine, theirs);
        assertEquals("1.3|0", out.sound.get(A));
        assertFalse(out.sound.containsKey(B));
        assertEquals("0.9|1", out.sound.get(C));
    }

    /** The seconds a book skips travel as its sound does; a base of a version without them agrees on none. */
    @Test
    public void skips_mergedPerBook() {
        Snapshot base = new Snapshot();
        base.skips.put(A, "6|0");
        base.skips.put(B, "12|5");
        Snapshot mine = base.copy();
        mine.skips.put(A, "7|0");
        Snapshot theirs = base.copy();
        theirs.skips.remove(B);
        theirs.skips.put(C, "0|9");
        Snapshot out = Snapshot.merge(base, mine, theirs);
        assertEquals("7|0", out.skips.get(A));
        assertFalse(out.skips.containsKey(B));
        assertEquals("0|9", out.skips.get(C));
        base.dropUnknownTo("bookmarks,listened,lengths,covers,sound,shelves,questions,notes");
        assertTrue(base.skips.isEmpty());
        assertFalse(mine.sameData(theirs));
    }

    /** A device's own book leaves every section; the other books stay. */
    @Test
    public void dropBooks_leavesNothingOfTheBook() {
        String own = "https://akniga.org/imported/1a2b3c4d/SoundSleep/x";
        Snapshot s = fav(A);
        s.fav.put(own, 0L);
        s.hist.put(own, 5L);
        s.pos.put(own, new Snapshot.Pos(1, 2, 3, "c"));
        s.listened.put(own, 1L);
        s.lengths.put(own, "1,2");
        s.covers.put(own, "https://x/c.jpg");
        s.sound.put(own, "1.1|0");
        s.skips.put(own, "6|0");
        s.notes.put(own, "Мой файл");
        s.shelves.put("s:1", "5|Стихи");
        s.shelves.put("b:1|" + own, "6");
        s.shelves.put("b:1|" + A, "6");
        s.dropBooks(url -> url.contains("/imported/"));
        assertTrue(s.fav.containsKey(A));
        assertFalse(s.fav.containsKey(own));
        assertFalse(s.shelves.containsKey("b:1|" + own));
        assertEquals(2, s.shelves.size());
        assertTrue(s.hist.isEmpty() && s.pos.isEmpty() && s.listened.isEmpty() && s.lengths.isEmpty()
                && s.covers.isEmpty() && s.sound.isEmpty() && s.notes.isEmpty() && s.skips.isEmpty());
    }

    /** A renamed shelf, a book put on it elsewhere and a deleted shelf all travel; a book no favourite leaves. */
    @Test
    public void shelves_mergedEntryByEntry() {
        Snapshot base = fav(A, B);
        base.shelves.put("s:1", "5|Стихи");
        base.shelves.put("s:2", "6|Классика");
        base.shelves.put("b:1|" + A, "7");
        base.shelves.put("b:2|" + A, "7");
        Snapshot mine = base.copy();
        mine.shelves.put("s:1", "5|Поэзия");
        mine.shelves.keySet().removeIf(key -> key.startsWith("s:2") || key.startsWith("b:2"));
        Snapshot theirs = base.copy();
        theirs.shelves.put("b:1|" + B, "8");
        theirs.shelves.put("b:2|" + B, "8"); // on the shelf deleted here
        Snapshot out = Snapshot.merge(base, mine, theirs);
        assertEquals("5|Поэзия", out.shelves.get("s:1"));
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList("s:1", "b:1|" + A, "b:1|" + B)),
                out.shelves.keySet());

        Snapshot unstarred = base.copy();
        unstarred.fav.remove(A); // by a version without shelves, which leaves their entries
        out = Snapshot.merge(base, base.copy(), unstarred);
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList("s:1", "s:2")), out.shelves.keySet());
    }

    /**
     * The version without shelves keeps them in its base unread. Updated, the device has none yet: they must come to
     * it, not be deleted from the cloud as if the user had removed them here.
     */
    @Test
    public void shelves_surviveTheUpdateOfAnotherDevice() {
        Snapshot cloud = fav(A);
        cloud.shelves.put("s:1", "5|Стихи");
        cloud.shelves.put("b:1|" + A, "7");
        Snapshot base = cloud.copy(); // what the old version kept
        Snapshot mine = fav(A);
        assertTrue("the danger is real", Snapshot.merge(base, mine, cloud).shelves.isEmpty());
        base.dropUnknownTo(Snapshot.FIRST_SECTIONS);
        assertEquals(cloud.shelves, Snapshot.merge(base, mine, cloud).shelves);

        base = cloud.copy();
        base.dropUnknownTo(Snapshot.sections()); // kept by this version: a deletion here is one
        assertTrue(Snapshot.merge(base, mine, cloud).shelves.isEmpty());
    }

    /** Notes go book by book; one written on two devices keeps both texts; a version without them deletes none. */
    @Test
    public void notes_mergedPerBook_andSurviveTheUpdateOfAnotherDevice() {
        Snapshot base = new Snapshot();
        base.notes.put(A, "Старая");
        base.notes.put(B, "Удалят");
        Snapshot mine = base.copy();
        mine.notes.put(A, "Здесь");
        mine.notes.remove(B);
        mine.notes.put(C, "Новая");
        Snapshot theirs = base.copy();
        theirs.notes.put(A, "Там");
        Snapshot out = Snapshot.merge(base, mine, theirs);
        assertEquals("Там\nЗдесь", out.notes.get(A));
        assertFalse(out.notes.containsKey(B));
        assertEquals("Новая", out.notes.get(C));
        assertFalse(out.sameData(theirs));

        Snapshot kept = theirs.copy(); // by the version before the notes, unread
        kept.dropUnknownTo(Snapshot.sections().replace("notes", ""));
        assertEquals(theirs.notes, Snapshot.merge(kept, new Snapshot(), theirs).notes);
    }

    /** The questions to an AI go one by one; a version that knew the shelves but not them deletes none. */
    @Test
    public void questions_mergedEntryByEntry_andSurviveTheUpdateOfAnotherDevice() {
        Snapshot base = new Snapshot();
        base.questions.put("a", "5||А|Текст");
        base.questions.put("b", "6||Б|Текст");
        Snapshot mine = base.copy();
        mine.questions.remove("a");
        mine.questions.put("c", "7||В|Текст");
        Snapshot theirs = base.copy();
        theirs.questions.put("b", "6|grok|Б|Другой");
        assertFalse(theirs.sameData(base));
        Snapshot out = Snapshot.merge(base, mine, theirs);
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList("b", "c")), out.questions.keySet());
        assertEquals("6|grok|Б|Другой", out.questions.get("b"));

        Snapshot kept = theirs.copy(); // by the version before the questions, unread
        kept.dropUnknownTo(Snapshot.FIRST_SECTIONS + ",shelves");
        assertEquals(theirs.questions, Snapshot.merge(kept, new Snapshot(), theirs).questions);
    }

    /** «Не показывать» filled on two devices between two syncs: nothing of either is lost. */
    @Test
    public void listsOfHiddenBooksMergeByEntries() {
        Snapshot base = new Snapshot(), mine = new Snapshot(), theirs = new Snapshot();
        base.prefs.put("hide_authors", "А");
        mine.prefs.put("hide_authors", "А\nБорис Белов");
        theirs.prefs.put("hide_authors", "А\nВера Ветрова");
        mine.prefs.put("hide_words", "маг");
        Snapshot merged = Snapshot.merge(base, mine, theirs);
        assertEquals("А\nВера Ветрова\nБорис Белов", merged.prefs.get("hide_authors"));
        assertEquals("маг", merged.prefs.get("hide_words"));
    }
}
