package link.intertop.audiobooks.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The chapter list inside an MP4 file (.m4b, .m4a, .mp4), which the player itself does not read: the text track its
 * audio track names as its chapters (QuickTime, Apple's books), else the "chpl" box (Nero). Only the boxes on the way
 * are read, and a few bytes for each title, so a book of a gigabyte in a network folder is a matter of moments.
 */
final class Mp4Chapters {
    /** The file, read at any place. */
    interface Source {
        long size() throws IOException;

        /** How many bytes came to {@code offset} of {@code buffer}; 0 or less at the end. */
        int read(long position, byte[] buffer, int offset, int length) throws IOException;
    }

    static final class Chapter {
        final long startMs;
        /** Empty when the file names none. */
        final String title;

        Chapter(long startMs, String title) {
            this.startMs = startMs;
            this.title = title;
        }
    }

    /** In the file's order; empty when it lists none. */
    final List<Chapter> chapters;
    /** The file's length, 0 when unknown. */
    final long durationMs;

    Mp4Chapters(@NonNull List<Chapter> chapters, long durationMs) {
        this.chapters = chapters;
        this.durationMs = durationMs;
    }

    /** A longer list is no list of chapters. */
    private static final int MAX_CHAPTERS = 5000;
    private static final int MAX_BOXES = 10_000;
    private static final int MAX_TITLE_BYTES = 1000;
    private static final int BLOCK = 64 * 1024;
    /** A title is alone among the audio: no more than it is read with it. */
    private static final int SMALL_BLOCK = 2 * 1024;

    /** @throws IOException the file cannot be read; one that is no MP4 or is broken just has no chapters */
    @NonNull
    static Mp4Chapters read(@NonNull Source source) throws IOException {
        File file = new File(source);
        try {
            return file.read();
        } catch (EOFException | Broken e) {
            return new Mp4Chapters(Collections.<Chapter>emptyList(), 0);
        }
    }

    private static final class Broken extends IOException {
        Broken(String what) {
            super(what);
        }
    }

    private static final class Box {
        final int type;
        /** Of its content. */
        final long start;
        final long end;

        Box(int type, long start, long end) {
            this.type = type;
            this.start = start;
            this.end = end;
        }
    }

    private static final class Track {
        long id;
        int handler;
        long timescale;
        long duration;
        final List<Long> chapterTracks = new ArrayList<>();
        Box times;
        Box sizes;
        Box chunks;
        Box offsets;
    }

    private static int type(String name) {
        return name.charAt(0) << 24 | name.charAt(1) << 16 | name.charAt(2) << 8 | name.charAt(3);
    }

    private static final int MOOV = type("moov");
    private static final int MVHD = type("mvhd");
    private static final int UDTA = type("udta");
    private static final int CHPL = type("chpl");
    private static final int TRAK = type("trak");
    private static final int TKHD = type("tkhd");
    private static final int TREF = type("tref");
    private static final int CHAP = type("chap");
    private static final int MDIA = type("mdia");
    private static final int MDHD = type("mdhd");
    private static final int HDLR = type("hdlr");
    private static final int MINF = type("minf");
    private static final int STBL = type("stbl");
    private static final int STTS = type("stts");
    private static final int STSZ = type("stsz");
    private static final int STSC = type("stsc");
    private static final int STCO = type("stco");
    private static final int CO64 = type("co64");
    private static final int SOUND = type("soun");
    private static final int TEXT = type("text");
    private static final int SUBTITLES = type("sbtl");

    /** One reading of a file. */
    private static final class File {
        private final Source source;
        private final long size;
        private byte[] block = new byte[0];
        private long blockStart;
        private int boxes;

        private long durationMs;
        private final List<Track> tracks = new ArrayList<>();
        private List<Chapter> nero = Collections.emptyList();

        File(Source source) throws IOException {
            this.source = source;
            this.size = source.size();
        }

        Mp4Chapters read() throws IOException {
            for (long at = 0; at + 8 <= size; ) {
                Box box = box(at, size);
                if (box.type == MOOV) {
                    movie(box);
                    break;
                }
                at = box.end;
            }
            List<Chapter> chapters = nero;
            for (Track sound : tracks) {
                if (sound.handler != SOUND) {
                    continue;
                }
                if (durationMs == 0 && sound.timescale > 0) {
                    durationMs = sound.duration * 1000 / sound.timescale;
                }
                for (Track track : tracks) {
                    if ((track.handler == TEXT || track.handler == SUBTITLES)
                            && sound.chapterTracks.contains(track.id)) {
                        List<Chapter> texts = Collections.emptyList();
                        try {
                            texts = texts(track);
                        } catch (EOFException | Broken e) {
                            // the other list, if there is one
                        }
                        if (texts.size() >= chapters.size()) { // the other one holds 255 with some writers
                            chapters = texts;
                        }
                    }
                }
            }
            return new Mp4Chapters(chapters, durationMs);
        }

        private void movie(Box moov) throws IOException {
            for (long at = moov.start; at + 8 <= moov.end; ) {
                Box box = box(at, moov.end);
                if (box.type == MVHD) {
                    long[] time = time(box);
                    durationMs = time[0] > 0 ? time[1] * 1000 / time[0] : 0;
                } else if (box.type == TRAK) {
                    Track track = new Track();
                    track(box, track);
                    tracks.add(track);
                } else if (box.type == UDTA) {
                    for (long in = box.start; in + 8 <= box.end; ) {
                        Box data = box(in, box.end);
                        if (data.type == CHPL) {
                            try {
                                nero = nero(data);
                            } catch (EOFException | Broken e) {
                                // the track, if there is one
                            }
                        }
                        in = data.end;
                    }
                }
                at = box.end;
            }
        }

        private void track(Box parent, Track track) throws IOException {
            for (long at = parent.start; at + 8 <= parent.end; ) {
                Box box = box(at, parent.end);
                if (box.type == MDIA || box.type == MINF || box.type == STBL) {
                    track(box, track);
                } else if (box.type == TKHD) {
                    track.id = u32(box.start + (u8(box.start) == 1 ? 20 : 12));
                } else if (box.type == TREF) {
                    for (long in = box.start; in + 8 <= box.end; ) {
                        Box list = box(in, box.end);
                        for (long id = list.start; list.type == CHAP && id + 4 <= list.end; id += 4) {
                            track.chapterTracks.add(u32(id));
                        }
                        in = list.end;
                    }
                } else if (box.type == MDHD) {
                    long[] time = time(box);
                    track.timescale = time[0];
                    track.duration = time[1];
                } else if (box.type == HDLR && track.handler == 0) { // QuickTime has a second one in minf
                    track.handler = (int) u32(box.start + 8);
                } else if (box.type == STTS) {
                    track.times = box;
                } else if (box.type == STSZ) {
                    track.sizes = box;
                } else if (box.type == STSC) {
                    track.chunks = box;
                } else if (box.type == STCO || box.type == CO64) {
                    track.offsets = box;
                }
                at = box.end;
            }
        }

        /** The timescale and the duration of a "mvhd" or an "mdhd"; an unknown duration is 0. */
        private long[] time(Box box) throws IOException {
            boolean wide = u8(box.start) == 1;
            long scale = u32(box.start + (wide ? 20 : 12));
            long duration = wide ? u64(box.start + 24) : u32(box.start + 16);
            boolean unknown = duration < 0 || duration == (wide ? Long.MAX_VALUE : 0xffffffffL)
                    || duration > Long.MAX_VALUE / 1000;
            return new long[] {scale, unknown ? 0 : duration};
        }

        private List<Chapter> nero(Box box) throws IOException {
            boolean old = u8(box.start) == 0;
            long at = box.start + 4;
            // version 1: a reserved byte, then the count, of which some write only the lowest byte
            long count = old ? u8(at) : u32(at + 1);
            at += old ? 1 : 5;
            if (count > MAX_CHAPTERS) {
                throw new Broken("chapters " + count);
            }
            List<Chapter> chapters = new ArrayList<>();
            for (long i = 0; i < count && at + 9 <= box.end; i++) {
                long start = u64(at) / 10_000; // of 100 ns
                int length = u8(at + 8);
                at += 9;
                if (start < 0 || at + length > box.end) {
                    throw new Broken("chapter " + i);
                }
                chapters.add(new Chapter(start, text(bytes(at, length, BLOCK))));
                at += length;
            }
            return chapters;
        }

        /** The samples of a chapter track: each is a title, and starts where its chapter does. */
        private List<Chapter> texts(Track track) throws IOException {
            if (track.times == null || track.sizes == null || track.chunks == null || track.offsets == null
                    || track.timescale <= 0) {
                throw new Broken("a track without its tables");
            }
            long one = u32(track.sizes.start + 4);
            int count = count(track.sizes.start + 8);
            int runs = count(track.chunks.start + 4);
            int chunks = count(track.offsets.start + 4);
            boolean wide = track.offsets.type == CO64;
            long[] starts = starts(track, count);
            // the tables first: each title is elsewhere in the file, and going back for the next line costs a read
            long[] places = new long[count];
            long[] lengths = new long[count];
            int sample = 0;
            for (int run = 0; run < runs && sample < count; run++) {
                long entry = track.chunks.start + 8 + run * 12L;
                long first = u32(entry);
                long perChunk = u32(entry + 4);
                long next = run + 1 < runs ? u32(entry + 12) : chunks + 1L;
                if (first < 1 || next > chunks + 1L) {
                    throw new Broken("chunks");
                }
                for (long chunk = first; chunk < next && sample < count; chunk++) {
                    long at = wide ? u64(track.offsets.start + 8 + (chunk - 1) * 8)
                            : u32(track.offsets.start + 8 + (chunk - 1) * 4);
                    for (long i = 0; i < perChunk && sample < count; i++, sample++) {
                        places[sample] = at;
                        lengths[sample] = one > 0 ? one : u32(track.sizes.start + 12 + sample * 4L);
                        at += lengths[sample];
                    }
                }
            }
            List<Chapter> chapters = new ArrayList<>(sample);
            for (int i = 0; i < sample; i++) {
                chapters.add(new Chapter(starts[i] * 1000 / track.timescale, title(places[i], lengths[i])));
            }
            return chapters;
        }

        private long[] starts(Track track, int samples) throws IOException {
            long[] starts = new long[samples];
            int entries = count(track.times.start + 4);
            long time = 0;
            int sample = 0;
            for (int i = 0; i < entries && sample < samples; i++) {
                long same = u32(track.times.start + 8 + i * 8L);
                long delta = u32(track.times.start + 12 + i * 8L);
                for (long k = 0; k < same && sample < samples; k++) {
                    starts[sample++] = time;
                    time += delta;
                }
            }
            if (sample < samples) {
                throw new Broken("times");
            }
            return starts;
        }

        /** A text sample: its length in two bytes, the text, then boxes of its look. */
        private String title(long at, long sampleLength) throws IOException {
            if (sampleLength < 2) {
                return "";
            }
            byte[] head = bytes(at, 2, SMALL_BLOCK);
            int length = (head[0] & 0xff) << 8 | head[1] & 0xff;
            return text(bytes(at + 2, (int) Math.min(Math.min(length, sampleLength - 2), MAX_TITLE_BYTES),
                    SMALL_BLOCK));
        }

        private int count(long at) throws IOException {
            long count = u32(at);
            if (count > MAX_CHAPTERS) {
                throw new Broken("count " + count);
            }
            return (int) count;
        }

        private Box box(long at, long parentEnd) throws IOException {
            if (++boxes > MAX_BOXES) {
                throw new Broken("boxes");
            }
            long length = u32(at);
            int type = (int) u32(at + 4);
            int head = 8;
            if (length == 1) {
                length = u64(at + 8);
                head = 16;
            } else if (length == 0) {
                length = parentEnd - at; // the last one
            }
            if (length < head || length > parentEnd - at) {
                throw new Broken("a box of " + length);
            }
            return new Box(type, at + head, at + length);
        }

        private int u8(long at) throws IOException {
            need(at, 1, BLOCK);
            return block[(int) (at - blockStart)] & 0xff;
        }

        private long u32(long at) throws IOException {
            need(at, 4, BLOCK);
            int i = (int) (at - blockStart);
            return (block[i] & 0xffL) << 24 | (block[i + 1] & 0xff) << 16 | (block[i + 2] & 0xff) << 8
                    | block[i + 3] & 0xff;
        }

        private long u64(long at) throws IOException {
            return u32(at) << 32 | u32(at + 4);
        }

        private byte[] bytes(long at, int length, int read) throws IOException {
            need(at, length, read);
            byte[] bytes = new byte[length];
            System.arraycopy(block, (int) (at - blockStart), bytes, 0, length);
            return bytes;
        }

        /** Has {@code length} bytes from {@code at} in the block, reading {@code read} from there if they are not. */
        private void need(long at, int length, int read) throws IOException {
            if (at >= blockStart && at + length <= blockStart + block.length) {
                return;
            }
            if (at < 0 || at + length > size) {
                throw new EOFException();
            }
            byte[] bytes = new byte[(int) Math.min(Math.max(length, read), size - at)];
            int got = 0;
            while (got < length) {
                int n = source.read(at + got, bytes, got, bytes.length - got);
                if (n <= 0) {
                    throw new EOFException();
                }
                got += n;
            }
            block = got == bytes.length ? bytes : java.util.Arrays.copyOf(bytes, got);
            blockStart = at;
        }
    }

    /** UTF-8, or UTF-16 under its mark; what is neither was written by an old Windows program. */
    @NonNull
    private static String text(@NonNull byte[] bytes) {
        String text;
        if (bytes.length >= 2 && ((bytes[0] == (byte) 0xfe && bytes[1] == (byte) 0xff)
                || (bytes[0] == (byte) 0xff && bytes[1] == (byte) 0xfe))) {
            text = new String(bytes, StandardCharsets.UTF_16);
        } else {
            text = utf8(bytes);
            if (text == null) {
                text = new String(bytes, Charset.forName("windows-1251"));
            }
        }
        return text.replaceAll("[\\s\\p{Cntrl}\uFEFF]+", " ").trim();
    }

    /** Null when it is not that; the last character may be cut: a title of 255 bytes is cut anywhere. */
    @Nullable
    private static String utf8(byte[] bytes) {
        for (int cut = 0; cut < 4 && cut <= bytes.length; cut++) {
            try {
                return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, 0, bytes.length - cut))
                        .toString();
            } catch (CharacterCodingException e) {
                if (bytes.length < 250) {
                    return null;
                }
            }
        }
        return null;
    }
}
