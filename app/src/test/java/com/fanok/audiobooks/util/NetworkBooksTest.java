package com.fanok.audiobooks.util;

import static com.fanok.audiobooks.smb.SmbEntries.file;
import static com.fanok.audiobooks.smb.SmbEntries.folder;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.fanok.audiobooks.smb.SmbUri.Scope;
import java.util.Arrays;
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
}
