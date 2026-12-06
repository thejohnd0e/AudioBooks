package com.fanok.audiobooks.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.fanok.audiobooks.model.AudioListDBModel;
import com.fanok.audiobooks.pojo.AudioPOJO;
import com.fanok.audiobooks.pojo.BookPOJO;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * A book from a site without chapter lengths: the time line takes the lengths the player learned and reads those of
 * the chapters held on the device from their files; a chapter only online stays unknown, nothing is fetched.
 */
@RunWith(AndroidJUnit4.class)
public class ChapterLengthsDeviceTest {

    private static final String URL = "https://example.com/chapter-lengths-test/book";

    private Context context;
    private File file;

    @Before
    public void setUp() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        new AudioListDBModel(context).remove(URL);
        file = new File(context.getCacheDir(), "chapter-lengths-test.wav");
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(wav(5));
        }
    }

    @After
    public void tearDown() {
        new AudioListDBModel(context).remove(URL);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    @Test
    public void learnedAndHeldLengthsAreKnownAnOnlineOneIsNot() {
        List<AudioPOJO> chapters = Arrays.asList(
                chapter("Глава 1", "https://test.invalid/chapter-lengths/1.mp3"), // played: its length was learned
                chapter("Глава 2", file.getAbsolutePath()),                       // held on the device
                chapter("Глава 3", "https://test.invalid/chapter-lengths/3.mp3")); // only online
        BookPOJO book = new BookPOJO();
        book.setUrl(URL);
        book.setName("Книга без длин глав");
        AudioListDBModel model = new AudioListDBModel(context);
        model.syncChapters(book, chapters);
        model.learnTime(URL, 0, "Глава 1", 120);

        assertArrayEquals(new int[] {120, 5, 0}, ChapterLengths.complete(context, URL, chapters, null));
        assertEquals("the measured length is stored: measured once", 5, model.getRows(URL).get(1).time);
    }

    /** The saved copy of a book opened offline: only the held chapters are listed, the line counts all rows. */
    @Test
    public void aHeldSubsetMeasuresIntoTheWholeList() {
        List<AudioPOJO> all = Arrays.asList(
                chapter("Глава 1", "https://test.invalid/chapter-lengths/1.mp3"),
                chapter("Глава 2", file.getAbsolutePath()));
        BookPOJO book = new BookPOJO();
        book.setUrl(URL);
        book.setName("Книга без длин глав");
        new AudioListDBModel(context).syncChapters(book, all);
        List<AudioPOJO> held = new ArrayList<>();
        held.add(chapter("Глава 2", file.getAbsolutePath()));
        assertArrayEquals(new int[] {0, 5}, ChapterLengths.complete(context, URL, held, new int[] {1}));
    }

    private static AudioPOJO chapter(String name, String url) {
        AudioPOJO audio = new AudioPOJO();
        audio.setName(name);
        audio.setUrl(url);
        audio.setBookName("Книга без длин глав");
        return audio;
    }

    private static byte[] wav(int seconds) {
        int rate = 8_000;
        int dataLength = seconds * rate * 2;
        ByteBuffer buffer = ByteBuffer.allocate(44 + dataLength).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + dataLength)
                .put("WAVE".getBytes(StandardCharsets.US_ASCII))
                .put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16)
                .putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2)
                .putShort((short) 2).putShort((short) 16)
                .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(dataLength);
        return buffer.array();
    }
}
