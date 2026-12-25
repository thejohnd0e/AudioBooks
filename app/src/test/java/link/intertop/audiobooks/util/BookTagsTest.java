package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class BookTagsTest {

    private static Id3Tag tag(String title, String artist, String albumArtist) {
        Id3Tag tag = new Id3Tag();
        tag.title = title;
        tag.artist = artist;
        tag.albumArtist = albumArtist;
        return tag;
    }

    private static BookTags single(Id3Tag tag) {
        return new BookTags(Collections.singletonList("01"), Collections.singletonList(tag));
    }

    private static byte[] frame(String id, int encoding, byte[] text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(id.getBytes(StandardCharsets.ISO_8859_1), 0, id.length());
        int size = text.length + 1;
        if (id.length() == 4) {
            out.write(size >> 24);
        }
        out.write(size >> 16);
        out.write(size >> 8);
        out.write(size);
        if (id.length() == 4) {
            out.write(0);
            out.write(0);
        }
        out.write(encoding);
        out.write(text, 0, text.length);
        return out.toByteArray();
    }

    private static Id3Tag read(int version, int flags, byte[]... frames) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (byte[] frame : frames) {
            body.write(frame, 0, frame.length);
        }
        body.write(new byte[20], 0, 20);
        int size = body.size();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{'I', 'D', '3', (byte) version, 0, (byte) flags, (byte) (size >> 21),
                (byte) (size >> 14 & 127), (byte) (size >> 7 & 127), (byte) (size & 127)}, 0, 10);
        body.writeTo(out);
        out.write(new byte[]{(byte) 0xff, (byte) 0xfb}, 0, 2);
        return Id3Tag.read(new ByteArrayInputStream(out.toByteArray()));
    }

    @Test
    public void readsTextAfterACover() throws IOException {
        Id3Tag tag = read(3, 0, frame("APIC", 0, new byte[300000]),
                frame("TIT2", 1, "Глава 6. Пути славы".getBytes(StandardCharsets.UTF_16)),
                frame("TPE1", 1, "Джонатан Харрис\0".getBytes(StandardCharsets.UTF_16)));
        assertEquals("Глава 6. Пути славы", tag.title);
        assertEquals("Джонатан Харрис", tag.artist);
        assertEquals("", tag.albumArtist);
    }

    @Test
    public void readsWindows1251MarkedLatin() throws IOException {
        Charset cp1251 = Charset.forName("windows-1251");
        Id3Tag tag = read(3, 0, frame("TIT2", 0, "Дары Волхвов (1)".getBytes(cp1251)),
                frame("TPE1", 0, "О'ГЕНРИ".getBytes(cp1251)),
                frame("TPE2", 0, "Café Müller".getBytes(StandardCharsets.ISO_8859_1)));
        assertEquals("Дары Волхвов (1)", tag.title);
        assertEquals("О'ГЕНРИ", tag.artist);
        assertEquals("Café Müller", tag.albumArtist);
        assertEquals("Глава", read(3, 0, frame("TIT2", 0, "Глава".getBytes(StandardCharsets.UTF_8))).title);
    }

    @Test
    public void readsTheOldestVersionAndUnsynchronisedTags() throws IOException {
        assertEquals("Грин", read(2, 0, frame("TP1", 1, "Грин".getBytes(StandardCharsets.UTF_16))).artist);
        // the byte order mark FF FE is written FF 00 FE
        byte[] frame = {'T', 'I', 'T', '2', 0, 0, 0, 5, 0, 0, 1, (byte) 0xff, 0, (byte) 0xfe, 0x13, 0x04};
        assertEquals("Г", read(3, 0x80, frame).title);
    }

    @Test
    public void noTagIsNoTag() throws IOException {
        assertNull(Id3Tag.read(new ByteArrayInputStream(new byte[]{(byte) 0xff, (byte) 0xfb, 0x50})));
        assertNull(Id3Tag.read(new ByteArrayInputStream(new byte[100])));
    }

    @Test
    public void namesComeFromTagsAndElseFromFiles() {
        BookTags book = new BookTags(Arrays.asList("01", "02", "03"), Arrays.asList(
                tag("Введение", "Джонатан Харрис", "Читает Алексей Комиссаров"), null,
                tag("Глава\n2", "Джонатан Харрис", "Читает Алексей Комиссаров")));
        assertEquals(Arrays.asList("Введение", "02", "Глава 2"), book.chapters);
        assertEquals("Джонатан Харрис", book.author);
        assertEquals("Алексей Комиссаров", book.reader);
    }

    @Test
    public void chapterNamesStayUnique() {
        assertEquals(Arrays.asList("01", "02"), new BookTags(Arrays.asList("01", "02"),
                Arrays.asList(tag("Книга", "", ""), tag("Книга", "", ""))).chapters);
        assertEquals(Arrays.asList("Глава · 01", "Глава · 02", "Конец"), new BookTags(Arrays.asList("01", "02", "03"),
                Arrays.asList(tag("Глава", "", ""), tag("Глава", "", ""), tag("Конец", "", ""))).chapters);
        assertEquals(Collections.singletonList("Книга"), single(tag("Книга", "", "")).chapters);
    }

    @Test
    public void authorAndReaderAreToldApart() {
        assertEquals("", single(tag("", "Грэм Грин", "Грин Грэм")).reader);
        BookTags swapped = single(tag("", "Диктор: Иван", "Алан Гринспен"));
        assertEquals("Алан Гринспен", swapped.author);
        assertEquals("Иван", swapped.reader);
        BookTags stories = new BookTags(Arrays.asList("1", "2", "3"), Arrays.asList(
                tag("", "По", "Булдаков"), tag("", "Уэллс", "Булдаков"), tag("", "Стокер", "Булдаков")));
        assertEquals("", stories.author);
        assertEquals("Булдаков", stories.reader);
    }

    @Test
    public void missingValuesOfOtherFormatsAreEmpty() {
        BookTags book = single(tag(null, null, null));
        assertEquals(Collections.singletonList("01"), book.chapters);
        assertEquals("", book.author);
        assertEquals("", book.reader);
    }
}
