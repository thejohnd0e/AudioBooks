package link.intertop.audiobooks.smb;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

import java.io.ByteArrayOutputStream;
import org.junit.Test;

public class LanNamesTest {

    private static byte[] bytes(int... values) {
        byte[] out = new byte[values.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) values[i];
        }
        return out;
    }

    /** The question of {@code nas.lan} answered: an alias first, then the address. */
    private static byte[] answer() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] query = LanNames.query(0x1234, "nas.lan");
        query[2] = (byte) 0x81;
        query[3] = (byte) 0x80;
        query[7] = 2;
        out.write(query, 0, query.length);
        byte[] alias = bytes(0xc0, 12, 0, 5, 0, 1, 0, 0, 0, 9, 0, 2, 0xc0, 12);
        out.write(alias, 0, alias.length);
        byte[] address = bytes(0xc0, 12, 0, 1, 0, 1, 0, 0, 0, 9, 0, 4, 192, 168, 0, 10);
        out.write(address, 0, address.length);
        return out.toByteArray();
    }

    @Test
    public void theQuestionIsAsDnsWantsIt() {
        assertArrayEquals(bytes(0x12, 0x34, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0, 3, 'n', 'a', 's', 3, 'l', 'a', 'n', 0, 0, 1,
                0, 1), LanNames.query(0x1234, "nas.lan"));
    }

    @Test
    public void theAddressIsFoundPastAnAlias() {
        assertArrayEquals(bytes(192, 168, 0, 10), LanNames.address(0x1234, answer()));
    }

    @Test
    public void anotherOrRefusedOrCutAnswerGivesNone() {
        assertNull(LanNames.address(0x1235, answer()));
        byte[] refused = answer();
        refused[3] = (byte) 0x83; // no such name
        assertNull(LanNames.address(0x1234, refused));
        for (int length = 0; length < answer().length; length++) {
            assertNull(LanNames.address(0x1234, java.util.Arrays.copyOf(answer(), length)));
        }
    }
}
