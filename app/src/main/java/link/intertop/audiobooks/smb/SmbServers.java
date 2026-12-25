package link.intertop.audiobooks.smb;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** The computers of the home network that share folders: every address of it is tried, so nobody has to know theirs. */
public final class SmbServers {
    private static final int PORT = 445;
    private static final int CONNECT_MS = 700;
    private static final int NAME_MS = 700;
    private static final int PARALLEL = 64;

    public static final class Server {
        /** What to connect to: its name where the network knows it (an address may change), else the address. */
        @NonNull
        public final String host;
        @NonNull
        public final String address;

        Server(String host, String address) {
            this.host = host;
            this.address = address;
        }
    }

    private SmbServers() {
    }

    /** A few seconds. */
    @WorkerThread
    @NonNull
    public static List<Server> find(@NonNull Context context) {
        ExecutorService pool = Executors.newFixedThreadPool(PARALLEL);
        try {
            List<Future<Server>> asked = new ArrayList<>();
            for (Inet4Address own : LanNames.ownAddresses(context)) {
                byte[] address = own.getAddress();
                for (int last = 1; last < 255; last++) {
                    if (last == (address[3] & 0xff)) {
                        continue;
                    }
                    byte[] other = address.clone();
                    other[3] = (byte) last;
                    asked.add(pool.submit(() -> ask(context, InetAddress.getByAddress(other))));
                }
            }
            List<Server> found = new ArrayList<>();
            for (Future<Server> answer : asked) {
                try {
                    Server server = answer.get();
                    if (server != null) {
                        found.add(server);
                    }
                } catch (ExecutionException ignored) {
                    // one address less
                }
            }
            Collections.sort(found, (a, b) -> a.host.compareToIgnoreCase(b.host));
            return found;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ArrayList<>();
        } finally {
            pool.shutdownNow();
        }
    }

    @Nullable
    private static Server ask(Context context, InetAddress address) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(address, PORT), CONNECT_MS);
        } catch (IOException e) {
            return null;
        }
        String ip = address.getHostAddress();
        for (String name : new String[]{LanNames.nameOf(context, address), netBiosName(address)}) {
            if (name == null || name.isEmpty()) {
                continue;
            }
            try {
                if (LanNames.resolve(context, name).equals(address)) {
                    return new Server(name, ip);
                }
            } catch (IOException ignored) {
                // a name nobody finds the server by is no use
            }
        }
        return new Server(ip, ip);
    }

    /** What a Windows computer or Samba calls itself. */
    @Nullable
    private static String netBiosName(InetAddress address) {
        byte[] query = new byte[50];
        query[1] = 1;
        query[5] = 1;
        query[12] = 32;
        query[13] = 'C'; // "*", as NetBIOS writes names
        query[14] = 'K';
        Arrays.fill(query, 15, 45, (byte) 'A');
        query[47] = 0x21; // node status
        query[49] = 1;
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(NAME_MS);
            socket.connect(address, 137);
            socket.send(new DatagramPacket(query, query.length));
            DatagramPacket answer = new DatagramPacket(new byte[1500], 1500);
            socket.receive(answer);
            return netBiosName(Arrays.copyOf(answer.getData(), answer.getLength()));
        } catch (IOException e) {
            return null;
        }
    }

    /** The computer's own name in a node status answer: 18 bytes a name from byte 57 on. */
    @Nullable
    static String netBiosName(@NonNull byte[] answer) {
        if (answer.length < 57) {
            return null;
        }
        int count = answer[56] & 0xff;
        for (int i = 0, at = 57; i < count && at + 18 <= answer.length; i++, at += 18) {
            boolean group = (answer[at + 16] & 0x80) != 0;
            if (answer[at + 15] == 0x20 && !group) { // the file server's name
                return new String(answer, at, 15, Charset.forName("US-ASCII")).trim();
            }
        }
        return null;
    }
}
