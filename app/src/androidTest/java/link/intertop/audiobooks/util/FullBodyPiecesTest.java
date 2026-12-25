package link.intertop.audiobooks.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;

/** A server that answers with pieces of what was asked for is read to the end (a DataSpec needs a real Uri). */
@RunWith(AndroidJUnit4.class)
public class FullBodyPiecesTest {

    private static final int PIECE = 10;

    /** {@code whole} by pieces of {@link #PIECE} bytes; the piece that starts at {@code cutPiece} comes 3 bytes short. */
    private static final class Pieces implements DataSource {
        private final byte[] whole;
        private final long cutPiece;
        final List<Long> opened = new ArrayList<>();
        private int at;
        private int end;
        private int told;
        private long start;

        Pieces(byte[] whole, long cutPiece) {
            this.whole = whole;
            this.cutPiece = cutPiece;
        }

        @Override
        public long open(DataSpec spec) {
            opened.add(spec.position);
            start = spec.position;
            at = (int) spec.position;
            told = Math.min(whole.length, at + PIECE);
            end = spec.position == cutPiece ? told - 3 : told;
            return spec.length != C.LENGTH_UNSET ? spec.length : told - at;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) {
            if (at == end) {
                return C.RESULT_END_OF_INPUT;
            }
            int read = Math.min(length, end - at);
            System.arraycopy(whole, at, buffer, offset, read);
            at += read;
            return read;
        }

        @Override
        public Map<String, List<String>> getResponseHeaders() {
            return Collections.singletonMap("Content-Range",
                    Collections.singletonList("bytes " + start + "-" + (told - 1) + "/" + whole.length));
        }

        @Override
        public void addTransferListener(TransferListener transferListener) {
        }

        @Override
        public Uri getUri() {
            return null;
        }

        @Override
        public void close() {
        }
    }

    private static final Uri CHAPTER = Uri.parse("https://example.com/001.mp3");

    private static byte[] whole() {
        byte[] whole = new byte[37];
        for (int i = 0; i < whole.length; i++) {
            whole[i] = (byte) i;
        }
        return whole;
    }

    private static byte[] readToEnd(DataSource source) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4];
        int read;
        while ((read = source.read(buffer, 0, buffer.length)) != C.RESULT_END_OF_INPUT) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    @Test
    public void theRestIsReadPieceByPiece() throws IOException {
        Pieces server = new Pieces(whole(), C.POSITION_UNSET);
        FullBodyDataSource source = new FullBodyDataSource(server);
        assertEquals(32, source.open(new DataSpec(CHAPTER, 5, C.LENGTH_UNSET)));
        assertArrayEquals(Arrays.copyOfRange(whole(), 5, 37), readToEnd(source));
        assertEquals(Arrays.asList(5L, 15L, 25L, 35L), server.opened);
    }

    @Test
    public void aRangeLongerThanAPieceIsReadWhole() throws IOException {
        Pieces server = new Pieces(whole(), C.POSITION_UNSET);
        FullBodyDataSource source = new FullBodyDataSource(server);
        assertEquals(32, source.open(new DataSpec(CHAPTER, 5, 32)));
        assertArrayEquals(Arrays.copyOfRange(whole(), 5, 37), readToEnd(source));
    }

    @Test
    public void aPieceCutShortIsStillANetworkError() throws IOException {
        FullBodyDataSource source = new FullBodyDataSource(new Pieces(whole(), 15));
        source.open(new DataSpec(CHAPTER, 5, C.LENGTH_UNSET));
        try {
            readToEnd(source);
            fail("the cut read as the end");
        } catch (IOException expected) {
            //Media3 asks again from where its extractor stopped
        }
    }
}
