package link.intertop.audiobooks.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * The title, artist and album artist of an MP3's ID3v2 tag. Read here and not by MediaMetadataRetriever: Russian files
 * often hold windows-1251 under the mark of Latin-1, which the system guesses at, and covers are skipped unread.
 */
final class Id3Tag {
    private static final Charset CP1251 = Charset.forName("windows-1251");
    /** A longer text frame is no title or name. */
    private static final int MAX_TEXT = 64 * 1024;

    String title = "";
    String artist = "";
    String albumArtist = "";

    /** The tag at the start of {@code stream}; null when there is none. */
    @Nullable
    static Id3Tag read(@NonNull InputStream stream) throws IOException {
        InputStream in = new BufferedInputStream(stream);
        byte[] head = new byte[10];
        if (!fill(in, head) || head[0] != 'I' || head[1] != 'D' || head[2] != '3') {
            return null;
        }
        int version = head[3];
        if (version < 2 || version > 4) {
            return null;
        }
        long left = size(head, 6, 4, true);
        boolean unsynchronised = (head[5] & 0x80) != 0;
        if (unsynchronised && version < 4) {
            in = new Resynchronised(in);
        }
        Id3Tag tag = new Id3Tag();
        try {
            if ((head[5] & 0x40) != 0 && version > 2) { // an extended header: its size counts itself only in 2.4
                byte[] length = new byte[4];
                if (!fill(in, length)) {
                    return tag;
                }
                long extended = size(length, 0, 4, version == 4) - (version == 4 ? 4 : 0);
                skip(in, extended);
                left -= 4 + extended;
            }
            byte[] frame = new byte[version == 2 ? 6 : 10];
            int idLength = version == 2 ? 3 : 4;
            while (left > frame.length && fill(in, frame) && frame[0] != 0) {
                long length = size(frame, idLength, idLength, version == 4);
                left -= frame.length + length;
                if (length <= 0 || left < 0) {
                    break;
                }
                String id = new String(frame, 0, idLength, StandardCharsets.ISO_8859_1);
                boolean title = id.equals("TIT2") || id.equals("TT2");
                boolean artist = id.equals("TPE1") || id.equals("TP1");
                boolean albumArtist = id.equals("TPE2") || id.equals("TP2");
                // compressed and encrypted frames are left alone
                boolean plain = version == 2 || (frame[9] & (version == 4 ? 0x0c : 0xc0)) == 0;
                if (!(title || artist || albumArtist) || !plain || length > MAX_TEXT) {
                    skip(in, length);
                    continue;
                }
                byte[] data = new byte[(int) length];
                if (!fill(in, data)) {
                    break;
                }
                int from = 0;
                if (version == 4) {
                    from = (frame[9] & 0x01) != 0 ? 4 : 0; // a data length comes first
                    if ((frame[9] & 0x02) != 0 || unsynchronised) {
                        data = resynchronised(data);
                    }
                }
                String text = text(data, from);
                if (title) {
                    tag.title = text;
                } else if (artist) {
                    tag.artist = text;
                } else {
                    tag.albumArtist = text;
                }
            }
        } catch (EOFException e) {
            return tag; // a broken size: what was read before it stands
        }
        return tag;
    }

    /** The frame's text from its encoding byte at {@code from}; several values of one frame are joined by commas. */
    @NonNull
    private static String text(@NonNull byte[] data, int from) {
        if (data.length <= from + 1) {
            return "";
        }
        int length = data.length - from - 1;
        String text;
        switch (data[from]) {
            case 1:
                text = new String(data, from + 1, length, StandardCharsets.UTF_16);
                break;
            case 2:
                text = new String(data, from + 1, length, StandardCharsets.UTF_16BE);
                break;
            case 3:
                text = new String(data, from + 1, length, StandardCharsets.UTF_8);
                break;
            default:
                text = eightBit(data, from + 1, length);
        }
        StringBuilder joined = new StringBuilder();
        for (String value : text.split("\0")) {
            String trimmed = value.replace("\uFEFF", "").trim();
            if (!trimmed.isEmpty()) {
                joined.append(joined.length() == 0 ? "" : ", ").append(trimmed);
            }
        }
        return joined.toString();
    }

    /** Marked Latin-1: UTF-8 or windows-1251 when it reads as that, as most taggers of Russian files left it. */
    private static String eightBit(byte[] data, int from, int length) {
        int cyrillic = 0;
        int latin = 0;
        for (int i = from; i < from + length; i++) {
            int c = data[i] & 0xff;
            if (c >= 0xc0 || c == 0xa8 || c == 0xb8) {
                cyrillic++;
            } else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                latin++;
            }
        }
        if (cyrillic > 0) {
            try {
                return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data, from, length)).toString();
            } catch (CharacterCodingException e) {
                // not UTF-8
            }
        }
        return new String(data, from, length, cyrillic > latin ? CP1251 : StandardCharsets.ISO_8859_1);
    }

    private static long size(byte[] data, int from, int count, boolean sevenBits) {
        long size = 0;
        for (int i = from; i < from + count; i++) {
            size = sevenBits ? size << 7 | (data[i] & 0x7f) : size << 8 | (data[i] & 0xff);
        }
        return size;
    }

    private static boolean fill(InputStream in, byte[] data) throws IOException {
        int at = 0;
        while (at < data.length) {
            int n = in.read(data, at, data.length - at);
            if (n < 0) {
                return false;
            }
            at += n;
        }
        return true;
    }

    private static void skip(InputStream in, long count) throws IOException {
        while (count > 0) {
            long n = in.skip(count);
            if (n <= 0) {
                if (in.read() < 0) {
                    throw new EOFException();
                }
                n = 1;
            }
            count -= n;
        }
    }

    private static byte[] resynchronised(byte[] data) {
        byte[] out = new byte[data.length];
        int length = 0;
        for (int i = 0; i < data.length; i++) {
            out[length++] = data[i];
            if ((data[i] & 0xff) == 0xff && i + 1 < data.length && data[i + 1] == 0) {
                i++;
            }
        }
        return java.util.Arrays.copyOf(out, length);
    }

    /** Drops the zero byte an unsynchronised tag has after every 0xFF. */
    private static final class Resynchronised extends FilterInputStream {
        private boolean afterFf;

        Resynchronised(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            int c = in.read();
            if (afterFf && c == 0) {
                c = in.read();
            }
            afterFf = c == 0xff;
            return c;
        }

        @Override
        public int read(@NonNull byte[] data, int from, int length) throws IOException {
            int n = 0;
            while (n < length) {
                int c = read();
                if (c < 0) {
                    return n == 0 ? -1 : n;
                }
                data[from + n++] = (byte) c;
            }
            return n;
        }

        @Override
        public long skip(long count) throws IOException {
            long n = 0;
            while (n < count && read() >= 0) {
                n++;
            }
            return n;
        }
    }
}
