package link.intertop.audiobooks.smb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.Test;

public class ShareListTest {

    private static void string(ByteBuffer out, String text) {
        byte[] bytes = (text + "\0").getBytes(StandardCharsets.UTF_16LE);
        out.putInt(bytes.length / 2).putInt(0).putInt(bytes.length / 2).put(bytes);
        out.position((out.position() + 3) / 4 * 4);
    }

    private static byte[] answer() {
        String[] names = {"O-4", "print", "Книги", "IPC$", "C$", "a"};
        int[] types = {0, 1, 0, 0x80000003, 0x80000000, 0};
        ByteBuffer out = ByteBuffer.allocate(2048).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(1).putInt(1).putInt(0x20000).putInt(names.length).putInt(0x20004).putInt(names.length);
        for (int i = 0; i < names.length; i++) {
            out.putInt(0x20008 + i).putInt(types[i]).putInt(i == 2 ? 0 : 1); // one has no remark
        }
        for (int i = 0; i < names.length; i++) {
            string(out, names[i]);
            if (i != 2) {
                string(out, "remark" + i);
            }
        }
        out.putInt(names.length).putInt(0).putInt(0);
        return Arrays.copyOf(out.array(), out.position());
    }

    @Test
    public void onlyVisibleFoldersAreListed() throws IOException {
        assertEquals(Arrays.asList("a", "O-4", "Книги"), ShareList.parse(answer()));
    }

    @Test
    public void aRefusalIsNoFoldersAndACutAnswerAnError() throws IOException {
        assertTrue(ShareList.parse(new byte[32]).isEmpty());
        try {
            ShareList.parse(Arrays.copyOf(answer(), 120));
            fail();
        } catch (IOException expected) {
            // as it should
        }
    }

    @Test
    public void theLengthsInTheRequestsAreTheirOwn() {
        for (byte[] pdu : new byte[][]{ShareList.bind(), ShareList.request("nas"), ShareList.request("nas1")}) {
            assertEquals(pdu.length, pdu[8] & 0xff | (pdu[9] & 0xff) << 8);
            assertEquals(0, pdu.length % 4);
        }
    }

    @Test
    public void aComputersOwnNameIsTakenFromItsNames() {
        byte[] answer = new byte[57 + 3 * 18];
        answer[56] = 3;
        String[] names = {"WORKGROUP", "NAS", "NAS"};
        int[] suffixes = {0x00, 0x00, 0x20};
        for (int i = 0; i < 3; i++) {
            byte[] name = String.format("%-15s", names[i]).getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(name, 0, answer, 57 + i * 18, 15);
            answer[57 + i * 18 + 15] = (byte) suffixes[i];
        }
        answer[57 + 16] = (byte) 0x80;
        assertEquals("NAS", SmbServers.netBiosName(answer));
        assertNull(SmbServers.netBiosName(new byte[20]));
    }
}
