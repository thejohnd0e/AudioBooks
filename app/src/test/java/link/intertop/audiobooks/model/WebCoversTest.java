package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class WebCoversTest {

    @Test
    public void query_isAuthorAndTitle() {
        assertEquals("Ирвин Шоу Молодые львы обложка книги", WebCovers.query("Ирвин Шоу", " Молодые львы "));
        assertEquals("Молодые львы обложка книги", WebCovers.query(null, "Молодые львы"));
        assertEquals("https://yandex.ru/images/search?text=a+%26+b", WebCovers.Engine.YANDEX.url("a & b"));
    }

    @Test
    public void candidates_originalFirst_thenTheCopyShown() {
        String copy = "https://avatars.mds.yandex.net/i?id=1&n=13";
        assertEquals(Arrays.asList("https://site.ru/a b.jpg", copy), WebCovers.candidates(
                "https://yandex.ru/images/search?text=x&img_url=https%3A%2F%2Fsite.ru%2Fa%20b.jpg&pos=2",
                "//avatars.mds.yandex.net/i?id=1&n=13"));
        assertEquals(Collections.singletonList("https://site.ru/c.jpg"), WebCovers.candidates(
                "https://www.google.com/imgres?imgurl=https%3A%2F%2Fsite.ru%2Fc.jpg&h=1", "data:image/jpeg;base64,AA"));
        assertEquals(Collections.singletonList(copy), WebCovers.candidates("https://yandex.ru/", copy));
        assertEquals(Collections.emptyList(), WebCovers.candidates(null, "data:image/gif;base64,AA"));
    }
}
