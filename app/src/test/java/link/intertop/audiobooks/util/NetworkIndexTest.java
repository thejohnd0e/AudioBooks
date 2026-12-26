package link.intertop.audiobooks.util;

import static link.intertop.audiobooks.smb.SmbEntries.file;
import static link.intertop.audiobooks.smb.SmbEntries.folder;
import static link.intertop.audiobooks.smb.SmbEntries.link;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import link.intertop.audiobooks.search.TextNorm;
import link.intertop.audiobooks.smb.SmbFailure;
import link.intertop.audiobooks.smb.SmbSession;
import link.intertop.audiobooks.util.NetworkIndex.Item;
import org.junit.Test;

public class NetworkIndexTest {
    private final Map<String, List<SmbSession.Entry>> server = new HashMap<>();
    private final List<String> asked = new ArrayList<>();

    private void put(String path, SmbSession.Entry... entries) {
        server.put(path, Arrays.asList(entries));
    }

    private List<Item> walk(String root) throws SmbFailure {
        List<Item> items = new ArrayList<>();
        NetworkIndex.walk(path -> {
            asked.add(path);
            List<SmbSession.Entry> entries = server.get(path);
            if (entries == null) {
                throw new SmbFailure(SmbFailure.Kind.DENIED, null);
            }
            return entries;
        }, root, items);
        return items;
    }

    private static List<String> paths(List<Item> items) {
        List<String> paths = new ArrayList<>();
        for (Item item : items) {
            paths.add(item.file ? item.path : item.path + "/");
        }
        return paths;
    }

    private void library() {
        put("A", folder("Толстой Лев"), folder("Тексты"), folder("Закрыто"), link("Ссылка"), file("readme.txt"));
        put("A/Толстой Лев", folder("Война и мир"), folder("Рассказы"));
        put("A/Толстой Лев/Война и мир", folder("CD10"), folder("CD2"));
        put("A/Толстой Лев/Война и мир/CD10", file("1.mp3"));
        put("A/Толстой Лев/Война и мир/CD2", file("1.mp3"));
        put("A/Толстой Лев/Рассказы", file("Косточка.m4b"), file("Акула.m4b"));
        put("A/Тексты", folder("Глубже"), file("a.pdf"));
        put("A/Тексты/Глубже", file("b.pdf"));
        put("A/Ссылка", folder("A"));
    }

    @Test
    public void onlyWhatLeadsToAudioIsKept() throws Exception {
        library();
        assertEquals(Arrays.asList("A/Толстой Лев/", "A/Толстой Лев/Война и мир/", "A/Толстой Лев/Война и мир/CD2/",
                "A/Толстой Лев/Война и мир/CD10/", "A/Толстой Лев/Рассказы/", "A/Толстой Лев/Рассказы/Акула.m4b",
                "A/Толстой Лев/Рассказы/Косточка.m4b"), paths(walk("A")));
        assertTrue(asked.contains("A/Закрыто")); // refused, and the rest is read all the same
        assertTrue(!asked.contains("A/Ссылка"));
    }

    @Test
    public void aFolderSetUpThatCannotBeReadIsAFailure() {
        assertThrows(SmbFailure.class, () -> walk("A"));
    }

    @Test
    public void foldersInsideThemselvesEnd() throws Exception {
        List<Item> items = new ArrayList<>();
        int[] lists = {0};
        NetworkIndex.walk(path -> {
            lists[0]++;
            return Collections.singletonList(folder("x"));
        }, "", items);
        assertEquals(NetworkIndex.MAX_DEPTH + 1, lists[0]);
        lists[0] = 0;
        NetworkIndex.walk(path -> {
            lists[0]++;
            return Arrays.asList(folder("x"), folder("y"), folder("z"));
        }, "", items);
        assertEquals(NetworkIndex.MAX_FOLDERS, lists[0]);
    }

    private static int rank(String path, boolean file, String query) {
        return NetworkIndex.rank(new Item(path, file, "A"), TextNorm.tokens(query));
    }

    @Test
    public void aWordOfTheNameIsNeededTheOthersMayBeAbove() {
        assertEquals(1, rank("A/Толстой Лев", false, "толст"));
        assertEquals(0, rank("A/Толстой Лев/Война и мир", false, "толстой")); // its author's folder is found instead
        assertEquals(1, rank("A/Толстой Лев/Война и мир", false, "МИР война"));
        assertEquals(2, rank("A/Толстой Лев/Война и мир", false, "толстой война"));
        assertEquals(0, rank("A/Толстой Лев/Война и мир", false, "чехов война"));
        assertEquals(1, rank("A/Щепкин/Все_о_ежах.m4b", true, "ёжах"));
        assertEquals(0, rank("A/Щепкин/Все_о_ежах.m4b", true, "m4b"));
        assertEquals(0, rank("A/Щепкин", false, "A")); // the folder set up itself does not count
    }

    @Test
    public void whatIsKeptIsReadBack() throws Exception {
        library();
        List<Item> items = walk("A");
        List<Item> read = NetworkIndex.parse(NetworkIndex.write(items), "A");
        assertEquals(paths(items), paths(read));
        assertEquals(items.get(1).above, read.get(1).above);
        assertEquals(items.get(1).name, read.get(1).name);
    }
}
