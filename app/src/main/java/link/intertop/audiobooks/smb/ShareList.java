package link.intertop.audiobooks.smb;

import androidx.annotation.NonNull;
import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import com.hierynomus.mssmb2.SMB2ImpersonationLevel;
import com.hierynomus.mssmb2.SMB2ShareAccess;
import com.hierynomus.smbj.share.NamedPipe;
import com.hierynomus.smbj.share.PipeShare;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

/**
 * The shared folders of a server, asked as Windows does: NetrShareEnum of the server service (MS-SRVS), DCE/RPC over the
 * pipe {@code srvsvc}. SMBJ itself has no such call.
 */
final class ShareList {
    private static final int HEADER = 24;
    private static final int LAST_FRAGMENT = 2;
    private static final int TYPE_RESPONSE = 2;
    private static final int TYPE_BIND_ACK = 12;

    private ShareList() {
    }

    @NonNull
    static List<String> of(@NonNull PipeShare ipc, @NonNull String host) throws IOException {
        NamedPipe pipe = ipc.open("srvsvc", SMB2ImpersonationLevel.Impersonation,
                EnumSet.of(AccessMask.GENERIC_READ, AccessMask.GENERIC_WRITE), null, SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN, null);
        try {
            pipe.write(bind());
            receive(pipe, TYPE_BIND_ACK);
            pipe.write(request(host));
            return parse(receive(pipe, TYPE_RESPONSE));
        } finally {
            pipe.close();
        }
    }

    /** The bodies of the answer's fragments, together. */
    private static byte[] receive(NamedPipe pipe, int type) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        byte[] pending = new byte[0];
        byte[] buffer = new byte[8192];
        while (true) {
            while (pending.length < HEADER || pending.length < length(pending)) {
                int read = pipe.read(buffer);
                if (read <= 0) {
                    throw new IOException("the answer is cut");
                }
                int had = pending.length;
                pending = Arrays.copyOf(pending, had + read);
                System.arraycopy(buffer, 0, pending, had, read);
            }
            int length = length(pending);
            if (pending[2] != type || length < HEADER) {
                throw new IOException("the server does not tell its folders");
            }
            body.write(pending, HEADER, length - HEADER);
            if ((pending[3] & LAST_FRAGMENT) != 0) {
                return body.toByteArray();
            }
            pending = Arrays.copyOfRange(pending, length, pending.length);
        }
    }

    private static int length(byte[] pdu) {
        return pdu[8] & 0xff | (pdu[9] & 0xff) << 8;
    }

    private static ByteBuffer pdu(int type, int length, int call) {
        ByteBuffer out = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN);
        out.put((byte) 5).put((byte) 0).put((byte) type).put((byte) 3); // the first and the last fragment
        out.putInt(0x10).putShort((short) length).putShort((short) 0).putInt(call);
        return out;
    }

    static byte[] bind() {
        ByteBuffer out = pdu(11, 72, 1);
        out.putShort((short) 4280).putShort((short) 4280).putInt(0);
        out.putInt(1).putShort((short) 0).putShort((short) 1);
        // srvsvc 3.0
        out.putInt(0x4b324fc8).putShort((short) 0x1670).putShort((short) 0x01d3)
                .put(new byte[]{0x12, 0x78, 0x5a, 0x47, (byte) 0xbf, 0x6e, (byte) 0xe1, (byte) 0x88}).putInt(3);
        // NDR 2.0
        out.putInt(0x8a885d04).putShort((short) 0x1ceb).putShort((short) 0x11c9)
                .put(new byte[]{(byte) 0x9f, (byte) 0xe8, 0x08, 0x00, 0x2b, 0x10, 0x48, 0x60}).putInt(2);
        return out.array();
    }

    static byte[] request(String host) {
        byte[] name = ("\\\\" + host + "\0").getBytes(StandardCharsets.UTF_16LE);
        int padded = (name.length + 3) / 4 * 4;
        ByteBuffer out = pdu(0, HEADER + 16 + padded + 28, 2);
        out.putInt(16 + padded + 28).putShort((short) 0).putShort((short) 15);
        out.putInt(0x20000).putInt(name.length / 2).putInt(0).putInt(name.length / 2);
        out.put(name).position(HEADER + 16 + padded);
        out.putInt(1).putInt(1).putInt(0x20004).putInt(0).putInt(0); // level 1, an empty container
        out.putInt(-1).putInt(0); // however long, from the start
        return out.array();
    }

    /** The folders among the shares, without printers and what is hidden ({@code C$}). */
    @NonNull
    static List<String> parse(@NonNull byte[] body) throws IOException {
        try {
            ByteBuffer in = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN);
            in.position(8);
            List<String> folders = new ArrayList<>();
            if (in.getInt() == 0 || in.getInt() == 0 || in.getInt() == 0) {
                return folders; // refused, or no shares
            }
            int count = in.getInt();
            if (count < 0 || count > in.remaining() / 12) {
                throw new IOException("a broken answer");
            }
            int[][] entries = new int[count][3]; // whether it has a name, its type, whether it has a remark
            for (int[] entry : entries) {
                for (int i = 0; i < 3; i++) {
                    entry[i] = in.getInt();
                }
            }
            for (int[] entry : entries) {
                String name = entry[0] == 0 ? "" : string(in);
                if (entry[2] != 0) {
                    string(in);
                }
                if ((entry[1] & 0x8fffffff) == 0 && !name.isEmpty() && !name.endsWith("$")) {
                    folders.add(name);
                }
            }
            Collections.sort(folders, String::compareToIgnoreCase);
            return folders;
        } catch (BufferUnderflowException | IllegalArgumentException e) {
            throw new IOException("a broken answer", e);
        }
    }

    private static String string(ByteBuffer in) {
        in.getInt();
        in.getInt();
        int length = in.getInt();
        if (length < 0 || length > in.remaining() / 2) {
            throw new BufferUnderflowException();
        }
        byte[] text = new byte[length * 2];
        in.get(text);
        in.position(Math.min(in.limit(), (in.position() + 3) / 4 * 4));
        String value = new String(text, StandardCharsets.UTF_16LE);
        int end = value.indexOf('\0');
        return end < 0 ? value : value.substring(0, end);
    }
}
