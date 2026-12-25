package link.intertop.audiobooks.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** chapters.m4b is ffmpeg's: 8 seconds, its list both as a "chpl" box and as a text track. */
public class Mp4ChaptersTest {
    private int reads;

    private static byte[] file() throws IOException {
        try (InputStream in = Mp4ChaptersTest.class.getResourceAsStream("/fixtures/chapters.m4b")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n = in.read(buffer); n > 0; n = in.read(buffer)) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    private Mp4Chapters read(byte[] file) throws IOException {
        reads = 0;
        return Mp4Chapters.read(new Mp4Chapters.Source() {
            @Override
            public long size() {
                return file.length;
            }

            @Override
            public int read(long position, byte[] buffer, int offset, int length) {
                reads++;
                int n = (int) Math.min(Math.min(length, 3000), file.length - position); // a network gives less at a time
                System.arraycopy(file, (int) position, buffer, offset, n);
                return n;
            }
        });
    }

    private static byte[] without(byte[] file, String box) {
        byte[] name = box.getBytes(StandardCharsets.US_ASCII);
        byte[] other = file.clone();
        int found = 0;
        for (int i = 0; i + 4 <= other.length; i++) {
            if (other[i] == name[0] && other[i + 1] == name[1] && other[i + 2] == name[2] && other[i + 3] == name[3]) {
                other[i] = 'x';
                found++;
            }
        }
        assertTrue(box, found > 0);
        return other;
    }

    private static void assertChapters(Mp4Chapters list, Object... startsAndTitles) {
        List<Object> got = new ArrayList<>();
        for (Mp4Chapters.Chapter chapter : list.chapters) {
            got.add(chapter.startMs);
            got.add(chapter.title);
        }
        assertArrayEquals(got.toString(), startsAndTitles, got.toArray());
    }

    @Test
    public void bothListsOfARealFileAreRead() throws IOException {
        Object[] expected = {0L, "Пролог", 2500L, "Глава 1. Начало", 4200L, "Эпилог"};
        Mp4Chapters list = read(file());
        assertChapters(list, expected);
        assertEquals(8, list.durationMs / 1000);
        assertChapters(read(without(file(), "chpl")), expected);
        assertChapters(read(without(file(), "chap")), expected);
        assertChapters(read(without(without(file(), "chap"), "chpl")));
    }

    @Test
    public void whatIsNoBookHasNoChapters() throws IOException {
        assertChapters(read(new byte[0]));
        assertChapters(read("ID3 this is no MP4 at all, and yet it is read".getBytes(StandardCharsets.US_ASCII)));
        byte[] file = file();
        for (int length = 1; length < file.length; length += 97) { // a file cut short anywhere
            read(java.util.Arrays.copyOf(file, length));
        }
        for (int i = 0; i < file.length; i += 13) { // or with a wrong byte
            byte[] broken = file.clone();
            broken[i] ^= (byte) 0xff;
            read(broken);
        }
    }

    @Test
    public void aFileThatCannotBeReadIsNotOneWithoutChapters() {
        try {
            Mp4Chapters.read(new Mp4Chapters.Source() {
                @Override
                public long size() {
                    return 1000;
                }

                @Override
                public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                    throw new IOException("the network is gone");
                }
            });
            fail();
        } catch (IOException e) {
            assertEquals("the network is gone", e.getMessage());
        }
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.write(part, 0, part.length);
        }
        return out.toByteArray();
    }

    private static byte[] number(long value, int bytes) {
        byte[] out = new byte[bytes];
        for (int i = 0; i < bytes; i++) {
            out[bytes - 1 - i] = (byte) (value >> 8 * i);
        }
        return out;
    }

    private static byte[] box(String type, byte[]... content) {
        byte[] body = join(content);
        return join(number(8 + body.length, 4), type.getBytes(StandardCharsets.US_ASCII), body);
    }

    private static byte[] nero(int version, long count, byte[]... titles) {
        byte[] list = join(number(version, 1), number(0, 3), version == 0 ? number(count, 1) : number(count, 5));
        for (int i = 0; i < titles.length; i++) {
            list = join(list, number(i * 600_000_000L, 8), number(titles[i].length, 1), titles[i]);
        }
        byte[] times = join(number(0, 12), number(1000, 4), number(7_200_000, 4), number(0, 80));
        return join(box("ftyp", number(0, 8)), box("mdat", new byte[200_000]),
                box("moov", box("mvhd", times), box("udta", box("chpl", list))));
    }

    @Test
    public void theBoxOfOtherWriters() throws IOException {
        byte[] one = "One".getBytes(StandardCharsets.UTF_8);
        assertChapters(read(nero(0, 2, one, one)), 0L, "One", 60_000L, "One");
        byte[] windows = "Глава вторая".getBytes(Charset.forName("windows-1251"));
        Mp4Chapters list = read(nero(1, 3, one, windows, new byte[0]));
        assertChapters(list, 0L, "One", 60_000L, "Глава вторая", 120_000L, "");
        assertEquals(7_200_000, list.durationMs);

        byte[][] many = new byte[300][];
        java.util.Arrays.fill(many, one);
        assertEquals(300, read(nero(1, 300, many)).chapters.size());
        assertTrue(read(nero(1, 1_000_000_000L, one)).chapters.isEmpty());

        StringBuilder title = new StringBuilder("я");
        while (title.length() < 127) {
            title.append('ю');
        }
        byte[] cut = java.util.Arrays.copyOf((title + "юю").getBytes(StandardCharsets.UTF_8), 255); // in mid-letter
        assertEquals(title.toString(), read(nero(1, 2, cut, one)).chapters.get(0).title);
    }

    @Test
    public void theAudioIsNotRead() throws IOException {
        read(nero(1, 2, new byte[1], new byte[1]));
        assertTrue("reads " + reads, reads < 60); // of 3000 bytes here: three blocks, not the 200 KB between them
    }
}
