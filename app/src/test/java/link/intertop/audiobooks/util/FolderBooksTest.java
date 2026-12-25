package link.intertop.audiobooks.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class FolderBooksTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private void file(String path) throws IOException {
        File file = new File(tmp.getRoot(), path);
        file.getParentFile().mkdirs();
        file.createNewFile();
    }

    private List<String> titles(List<FolderBooks.Folder> folders) {
        List<String> titles = new ArrayList<>();
        for (FolderBooks.Folder folder : folders) {
            titles.add(new File(folder.path).getName() + ":" + folder.tracks.size());
        }
        return titles;
    }

    @Test
    public void everyFolderWithAudioIsOneBook() throws IOException {
        file("Акунин/Анонимус/01.mp3");
        file("Акунин/Собачья смерть/01.mp3");
        file("Акунин/Собачья смерть/02.MP3");
        file("Рассказы/Tom1/01.mp3");
        file("Рассказы/Tom2/01.m4b");
        file("Рассказы/Tom3/01.opus");
        file("Рассказы/Tom3/02.mka");
        file("Пустая/readme.txt");
        file(".voice/01.mp3");

        assertEquals(Arrays.asList("Анонимус:1", "Собачья смерть:2", "Tom1:1", "Tom2:1", "Tom3:2"),
                titles(FolderBooks.ofFiles(tmp.getRoot())));
    }

    @Test
    public void chaptersGoInNaturalOrderWithoutHiddenFiles() throws IOException {
        file("Книга/10.mp3");
        file("Книга/2.mp3");
        file("Книга/._2.mp3");
        file("Книга/1.mp3");

        List<String> names = new ArrayList<>();
        for (FolderBooks.Track track : FolderBooks.ofFiles(tmp.getRoot()).get(0).tracks) {
            names.add(track.name);
        }
        assertEquals(Arrays.asList("1.mp3", "2.mp3", "10.mp3"), names);
    }

    @Test
    public void thePictureNamedCoverIsTheCover() throws IOException {
        file("Книга/01.mp3");
        file("Книга/a.jpg");
        file("Книга/Cover.PNG");
        file("Книга/z.jpg");

        assertEquals("Cover.PNG", new File(FolderBooks.ofFiles(tmp.getRoot()).get(0).cover).getName());
    }

    @Test
    public void theTitleIsTheNameOfTheFolder() {
        assertArrayEquals(new String[]{"ABooks", "Ирвин Шоу — Вершина холма [Максим Суслов]", "Основной"},
                FolderBooks.names("/storage/09C8-6FC3/Audiobooks/ABooks/Ирвин Шоу — Вершина холма [Максим Суслов]"));
        assertArrayEquals(new String[]{"Локально", "Книга", "Основной"},
                FolderBooks.names("/storage/emulated/0/Download/Книга"));
        assertArrayEquals(new String[]{"Книги", "Солярис", "Озвучка 2"},
                FolderBooks.names("/storage/emulated/0/Книги/Солярис/Озвучка 2"));
    }

    @Test
    public void aFolderWithACopyOfASiteBookIsNotTheUsersOwn() throws IOException {
        file("Сайт/01.mp3");
        file("Сайт/02.mp3");
        FolderBooks.Folder folder = FolderBooks.ofFiles(tmp.getRoot()).get(0);

        assertTrue(DownloadStorageHelper.isExported(folder, Collections.singleton(folder.path)));
        assertTrue(DownloadStorageHelper.isExported(folder, Collections.singleton(folder.tracks.get(1).path)));
        assertFalse(DownloadStorageHelper.isExported(folder, Collections.singleton(folder.path + "/03.mp3")));
    }
}
