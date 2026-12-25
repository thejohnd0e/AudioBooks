package link.intertop.audiobooks.smb;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.IDN;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The address of a server of the home network. With a VPN on, the system asks the VPN for names, and it knows nothing of
 * the home ones, while the server itself is reached past it: such a name is asked of the home router first.
 */
final class LanNames {
    private static final String TAG = "LanNames";
    private static final int TIMEOUT_MS = 2_000;
    private static final int TYPE_A = 1;
    private static final int TYPE_PTR = 12;

    /** The Wi-Fi and cable networks, and whether a VPN is on. */
    private static final class Home {
        boolean vpn;
        final List<LinkProperties> links = new ArrayList<>();
    }

    @SuppressWarnings("deprecation") // the networks are wanted now, not as they come
    private static Home home(Context context) {
        Home home = new Home();
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        if (manager == null) {
            return home;
        }
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities is = manager.getNetworkCapabilities(network);
            LinkProperties link = manager.getLinkProperties(network);
            if (is == null || link == null) {
                continue;
            }
            if (is.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                home.vpn = true;
            } else if (is.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || is.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                home.links.add(link);
            }
        }
        return home;
    }

    /** This device's addresses in the home networks. */
    @NonNull
    static List<Inet4Address> ownAddresses(@NonNull Context context) {
        List<Inet4Address> own = new ArrayList<>();
        for (LinkProperties link : home(context).links) {
            for (LinkAddress address : link.getLinkAddresses()) {
                if (address.getAddress() instanceof Inet4Address) {
                    own.add((Inet4Address) address.getAddress());
                }
            }
        }
        return own;
    }

    /** The short name the home router has for {@code address}; null when it has none. */
    @Nullable
    static String nameOf(@NonNull Context context, @NonNull InetAddress address) {
        byte[] b = address.getAddress();
        String question = (b[3] & 0xff) + "." + (b[2] & 0xff) + "." + (b[1] & 0xff) + "." + (b[0] & 0xff)
                + ".in-addr.arpa";
        for (LinkProperties link : home(context).links) {
            for (InetAddress server : link.getDnsServers()) {
                try {
                    int id = newId();
                    String name = name(id, exchange(server, query(id, question, TYPE_PTR)));
                    if (name != null) {
                        int dot = name.indexOf('.');
                        return dot < 0 ? name : name.substring(0, dot);
                    }
                } catch (IOException | RuntimeException e) {
                    Log.w(TAG, "the router does not answer: " + e.getClass().getSimpleName());
                }
            }
        }
        return null;
    }

    private LanNames() {
    }

    @NonNull
    static InetAddress resolve(@Nullable Context context, @NonNull String host) throws UnknownHostException {
        boolean home = host.indexOf('.') < 0 && host.indexOf(':') < 0
                || host.endsWith(".lan") || host.endsWith(".local") || host.endsWith(".home");
        InetAddress found = home && context != null ? pastVpn(context, host) : null;
        return found != null ? found : InetAddress.getByName(host);
    }

    /** Null without a VPN, or when no router knows the name. */
    @Nullable
    private static InetAddress pastVpn(Context context, String host) {
        Home home = home(context);
        if (!home.vpn) {
            return null;
        }
        Set<InetAddress> servers = new LinkedHashSet<>();
        Set<String> names = new LinkedHashSet<>();
        for (LinkProperties link : home.links) {
            servers.addAll(link.getDnsServers());
            if (link.getDomains() != null && host.indexOf('.') < 0) {
                for (String domain : link.getDomains().split("[ ,]+")) {
                    names.add(domain.isEmpty() ? host : host + "." + domain);
                }
            }
        }
        names.add(host);
        for (InetAddress server : servers) {
            for (String name : names) {
                try {
                    InetAddress found = ask(server, name);
                    if (found != null) {
                        return found;
                    }
                } catch (IOException | RuntimeException e) {
                    Log.w(TAG, "the router does not answer: " + e.getClass().getSimpleName());
                    break; // nor will it about the next name
                }
            }
        }
        return null;
    }

    @Nullable
    private static InetAddress ask(InetAddress server, String name) throws IOException {
        int id = newId();
        byte[] address = address(id, exchange(server, query(id, name)));
        return address == null ? null : InetAddress.getByAddress(name, address);
    }

    private static int newId() {
        return (int) (System.nanoTime() & 0xffff);
    }

    private static byte[] exchange(InetAddress server, byte[] query) throws IOException {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(TIMEOUT_MS);
            socket.connect(server, 53);
            socket.send(new DatagramPacket(query, query.length));
            DatagramPacket answer = new DatagramPacket(new byte[1500], 1500);
            socket.receive(answer);
            return Arrays.copyOf(answer.getData(), answer.getLength());
        }
    }

    /** A DNS question about the IPv4 address of {@code name}. */
    @NonNull
    static byte[] query(int id, @NonNull String name) {
        return query(id, name, TYPE_A);
    }

    private static byte[] query(int id, String name, int type) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] head = {(byte) (id >> 8), (byte) id, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0}; // recursion desired, one question
        out.write(head, 0, head.length);
        for (String label : IDN.toASCII(name, IDN.ALLOW_UNASSIGNED).split("\\.")) {
            byte[] bytes = label.getBytes(StandardCharsets.US_ASCII);
            if (bytes.length == 0 || bytes.length > 63) {
                throw new IllegalArgumentException("not a host name");
            }
            out.write(bytes.length);
            out.write(bytes, 0, bytes.length);
        }
        byte[] tail = {0, 0, (byte) type, 0, 1};
        out.write(tail, 0, tail.length);
        return out.toByteArray();
    }

    /** The first IPv4 address of a DNS answer; null when it has none or is not the answer to {@code id}. */
    @Nullable
    static byte[] address(int id, @NonNull byte[] answer) {
        int at = record(id, answer, TYPE_A);
        return at < 0 || u16(answer, at - 2) != 4 ? null : Arrays.copyOfRange(answer, at, at + 4);
    }

    /** The name a reverse question is answered with. */
    @Nullable
    static String name(int id, @NonNull byte[] answer) {
        int at = record(id, answer, TYPE_PTR);
        StringBuilder name = new StringBuilder();
        for (int steps = 0; at >= 0 && at < answer.length && steps < 64; steps++) {
            int length = answer[at] & 0xff;
            if (length == 0) {
                break;
            }
            if (length >= 0xc0) {
                at = at + 1 < answer.length ? u16(answer, at) & 0x3fff : -1;
                continue;
            }
            if (at + 1 + length > answer.length) {
                return null;
            }
            name.append(name.length() == 0 ? "" : ".")
                    .append(new String(answer, at + 1, length, StandardCharsets.US_ASCII));
            at += length + 1;
        }
        return name.length() == 0 ? null : name.toString();
    }

    /** Where the data of the first record of {@code type} is; -1 without one. */
    private static int record(int id, byte[] answer, int type) {
        if (answer.length < 12 || u16(answer, 0) != id || (answer[3] & 0x0f) != 0) {
            return -1;
        }
        int at = 12;
        for (int i = u16(answer, 4); i > 0; i--) {
            at = afterName(answer, at) + 4;
        }
        for (int i = u16(answer, 6); i > 0; i--) {
            at = afterName(answer, at);
            if (at + 10 > answer.length) {
                return -1;
            }
            int length = u16(answer, at + 8);
            int data = at + 10;
            if (u16(answer, at) == type && data + length <= answer.length) {
                return data;
            }
            at = data + length;
        }
        return -1;
    }

    private static int afterName(byte[] b, int at) {
        while (at < b.length) {
            int length = b[at] & 0xff;
            if (length == 0) {
                return at + 1;
            }
            if (length >= 0xc0) {
                return at + 2; // a pointer to a name told before ends this one
            }
            at += length + 1;
        }
        return at;
    }

    private static int u16(byte[] b, int at) {
        return (b[at] & 0xff) << 8 | b[at + 1] & 0xff;
    }
}
