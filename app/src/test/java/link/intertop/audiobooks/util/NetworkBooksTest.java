package link.intertop.audiobooks.util;

import static link.intertop.audiobooks.smb.SmbEntries.file;
import static link.intertop.audiobooks.smb.SmbEntries.folder;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.smb.SmbShare;
import link.intertop.audiobooks.smb.SmbUri;
import link.intertop.audiobooks.smb.SmbUri.Scope;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class NetworkBooksTest {

    private static void names(String path, String start, Scope scope, String... expected) {
        assertArrayEquals(path, expected, NetworkBooks.names(path, start, scope));
    }

    @Test
    public void namesComeFromTheFolders() {
        names("A/Булгаков Михаил/Бег {Иван Литвинов}", "A", Scope.ONE, "Бег", "Булгаков Михаил", "Иван Литвинов");
        names("A/Бег_и_др [Чтец]", "A", Scope.ONE, "Бег и др", "", "Чтец");
        names("A/_Сборники/Рассказы", "A", Scope.ALL, "Рассказы", "", "");
        names("Бег", "", Scope.ONE, "Бег", "", "");
        names("A/Автор/Книга 1.5 {X}.m4b", "A", Scope.FILE, "Книга 1.5", "", "X");
    }

    @Test
    public void aFolderIsListedInNaturalOrder() {
        NetworkBooks.Listing listing = NetworkBooks.listing(Arrays.asList(folder("CD10"), folder("CD2"),
                file("10.mp3"), file("2.mp3"), file("cover.jpg"), file("a.txt")));
        assertEquals(Arrays.asList("CD2", "CD10"), listing.folders);
        assertEquals(2, listing.tracks);
        assertTrue(listing.books.isEmpty());
    }

    @Test
    public void severalM4bAreBooksOneIsTheFolders() {
        assertTrue(NetworkBooks.listing(Arrays.asList(file("a.m4b"))).books.isEmpty());
        assertEquals(Arrays.asList("a.m4b", "b.M4B"),
                NetworkBooks.listing(Arrays.asList(file("b.M4B"), file("a.m4b"))).books);
    }

    private static SmbShare share(String folder) {
        return SmbShare.parse("nas/Media" + (folder.isEmpty() ? "" : "/" + folder), "", "", null);
    }

    @Test
    public void onlyWhatIsBelowTheFoldersSetUpIsDeleted() {
        SmbShare books = share("Books");
        List<SmbShare> all = Arrays.asList(books, share(""), share("Films/Audio"));
        assertTrue(NetworkBooks.deletable(books, "Books/A", all));
        assertFalse(NetworkBooks.deletable(books, "Books", all));
        assertFalse(NetworkBooks.deletable(books, "", all));
        assertFalse(NetworkBooks.deletable(books, "Other", all)); // above or beside it
        assertFalse(NetworkBooks.deletable(books, "Books2", all));
        assertFalse(NetworkBooks.deletable(share(""), "Books", all)); // set up by itself
        assertFalse(NetworkBooks.deletable(share(""), "films", all)); // one set up is inside
        assertTrue(NetworkBooks.deletable(share(""), "Music", all));
    }

    @Test
    public void thePlayingBookIsTouchedWhenItLosesFiles() {
        String one = SmbUri.book("s1", "A/B", Scope.ONE);
        assertTrue(NetworkBooks.touches(one, "s1", "A"));
        assertTrue(NetworkBooks.touches(one, "s1", "A/B"));
        assertTrue(NetworkBooks.touches(one, "s1", "A/B/1.m4b"));
        assertFalse(NetworkBooks.touches(one, "s1", "A/B/CD2"));
        assertFalse(NetworkBooks.touches(one, "s1", "A/B2"));
        assertFalse(NetworkBooks.touches(one, "s2", "A"));
        assertFalse(NetworkBooks.touches(null, "s1", "A"));
        assertTrue(NetworkBooks.touches(SmbUri.book("s1", "A/B", Scope.ALL), "s1", "A/B/CD2"));
        assertFalse(NetworkBooks.touches(SmbUri.book("s1", "A/1.m4b", Scope.FILE), "s1", "A/2.m4b"));
    }
}
