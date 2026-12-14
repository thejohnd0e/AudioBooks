package com.fanok.audiobooks.smb;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;
import com.fanok.audiobooks.App;
import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.msfscc.FileAttributes;
import com.hierynomus.msfscc.fileinformation.FileAllInformation;
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import com.hierynomus.mssmb2.SMB2CreateOptions;
import com.hierynomus.mssmb2.SMB2Dialect;
import com.hierynomus.mssmb2.SMB2ShareAccess;
import com.hierynomus.smbj.SMBClient;
import com.hierynomus.smbj.SmbConfig;
import com.hierynomus.smbj.auth.AuthenticationContext;
import com.hierynomus.smbj.session.Session;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.smbj.share.File;
import com.hierynomus.smbj.share.PipeShare;
import com.hierynomus.smbj.share.Share;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.net.SocketFactory;

/**
 * One connection to a network folder over SMB 2/3, read-only. Every failure is an {@link SmbFailure}. Paths are names
 * joined with '/', from the share's root.
 */
public final class SmbSession implements Closeable {
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    /** A home server's disks asleep answer after more than a minute: a shorter wait would ask them over and over. */
    private static final int ANSWER_TIMEOUT_S = 100;
    /** What is asked for at once: extractors want a few bytes at a time, and each request is a round trip. */
    static final int BLOCK = 256 * 1024;

    public static final class Entry {
        public final String name;
        public final boolean folder;
        public final long modified;

        Entry(String name, boolean folder, long modified) {
            this.name = name;
            this.folder = folder;
            this.modified = modified;
        }
    }

    /** A file open for reading at any place. */
    public static final class Remote implements Closeable {
        private final File file;
        public final long size;
        public final long modified;

        private Remote(File file, long size, long modified) {
            this.file = file;
            this.size = size;
            this.modified = modified;
        }

        /** How many bytes came to {@code offset} of {@code buffer}; 0 or less at the end. */
        public int read(@NonNull byte[] buffer, long position, int offset, int length) throws IOException {
            try {
                return file.read(buffer, position, offset, length);
            } catch (RuntimeException e) {
                throw SmbFailure.of(e);
            }
        }

        /** From the start, a block at a time. */
        @NonNull
        public InputStream stream() {
            return new InputStream() {
                private final byte[] block = new byte[64 * 1024];
                private long next;
                private int at;
                private int end;

                private boolean fill() throws IOException {
                    if (at == end) {
                        at = 0;
                        end = next >= size ? 0 : Math.max(0,
                                Remote.this.read(block, next, 0, (int) Math.min(block.length, size - next)));
                        next += end;
                    }
                    return at < end;
                }

                @Override
                public int read() throws IOException {
                    return fill() ? block[at++] & 0xff : -1;
                }

                @Override
                public int read(@NonNull byte[] buffer, int offset, int length) throws IOException {
                    if (length == 0) {
                        return 0;
                    }
                    if (!fill()) {
                        return -1;
                    }
                    int n = Math.min(length, end - at);
                    System.arraycopy(block, at, buffer, offset, n);
                    at += n;
                    return n;
                }
            };
        }

        @Override
        public void close() {
            try {
                file.close();
            } catch (RuntimeException ignored) {
                // the connection went first
            }
        }
    }

    private final Sockets sockets = new Sockets();
    private SMBClient client;
    private DiskShare disk;

    private SmbSession() {
    }

    @WorkerThread
    @NonNull
    public static SmbSession open(@NonNull SmbShare share) throws SmbFailure {
        if (share.password == null) {
            throw new SmbFailure(SmbFailure.Kind.NOT_SET_UP, null);
        }
        SmbSession session = new SmbSession();
        try {
            Share opened = session.login(share).connectShare(share.share);
            if (!(opened instanceof DiskShare)) {
                throw new SmbFailure(SmbFailure.Kind.MISSING, null); // a printer
            }
            session.disk = (DiskShare) opened;
            return session;
        } catch (IOException | RuntimeException e) {
            session.close();
            throw SmbFailure.of(e);
        }
    }

    /** The names of the folders the server of {@code server} shares; its own share is not looked at. */
    @WorkerThread
    @NonNull
    public static List<String> shares(@NonNull SmbShare server) throws SmbFailure {
        try (SmbSession session = new SmbSession()) {
            Share ipc = session.login(server).connectShare("IPC$");
            if (!(ipc instanceof PipeShare)) {
                throw new SmbFailure(SmbFailure.Kind.MISSING, null);
            }
            return ShareList.of((PipeShare) ipc, server.host);
        } catch (IOException | RuntimeException e) {
            throw SmbFailure.of(e);
        }
    }

    private Session login(SmbShare share) throws IOException {
        client = new SMBClient(SmbConfig.builder()
                .withDialects(SMB2Dialect.SMB_3_1_1, SMB2Dialect.SMB_3_0_2, SMB2Dialect.SMB_3_0,
                        SMB2Dialect.SMB_2_1, SMB2Dialect.SMB_2_0_2)
                .withMultiProtocolNegotiate(false)
                .withSocketFactory(sockets)
                .withTimeout(ANSWER_TIMEOUT_S, TimeUnit.SECONDS)
                .withSoTimeout(0) // silence is normal: with its buffer full the player reads nothing for a minute
                .build());
        return client.connect(share.host).authenticate(credentials(share));
    }

    private static AuthenticationContext credentials(SmbShare share) {
        if (share.user.isEmpty()) {
            return AuthenticationContext.guest();
        }
        int slash = share.user.indexOf('\\');
        return new AuthenticationContext(share.user.substring(slash + 1), share.password.toCharArray(),
                slash < 0 ? null : share.user.substring(0, slash));
    }

    /** What is in {@code folder}, without what the system hides. */
    @WorkerThread
    @NonNull
    public List<Entry> list(@NonNull String folder) throws SmbFailure {
        try {
            List<Entry> entries = new ArrayList<>();
            for (FileIdBothDirectoryInformation info : disk.list(folder.replace('/', '\\'))) {
                String name = info.getFileName();
                long attributes = info.getFileAttributes();
                if (name.startsWith(".") || name.startsWith("$")
                        || has(attributes, FileAttributes.FILE_ATTRIBUTE_HIDDEN)
                        || has(attributes, FileAttributes.FILE_ATTRIBUTE_SYSTEM)) {
                    continue;
                }
                entries.add(new Entry(name, has(attributes, FileAttributes.FILE_ATTRIBUTE_DIRECTORY),
                        info.getLastWriteTime().toEpochMillis()));
            }
            return entries;
        } catch (RuntimeException e) {
            throw SmbFailure.of(e);
        }
    }

    private static boolean has(long attributes, FileAttributes attribute) {
        return (attributes & attribute.getValue()) != 0;
    }

    @WorkerThread
    @NonNull
    public Remote file(@NonNull String path) throws SmbFailure {
        try {
            File file = disk.openFile(path.replace('/', '\\'), EnumSet.of(AccessMask.GENERIC_READ), null,
                    SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN,
                    EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE));
            FileAllInformation info = file.getFileInformation();
            return new Remote(file, info.getStandardInformation().getEndOfFile(),
                    info.getBasicInformation().getLastWriteTime().toEpochMillis());
        } catch (RuntimeException e) {
            throw SmbFailure.of(e);
        }
    }

    /** The socket goes first: a polite goodbye to a server that is gone waits for the timeout. */
    @Override
    public void close() {
        sockets.close();
        if (client != null) {
            try {
                client.close();
            } catch (RuntimeException ignored) {
                // it is gone either way
            }
        }
    }

    /** SMBJ's own factory connects without a timeout. */
    private static final class Sockets extends SocketFactory {
        private final List<Socket> opened = new ArrayList<>();
        private boolean closed;

        synchronized void close() {
            closed = true;
            for (Socket socket : opened) {
                closeQuietly(socket);
            }
        }

        private static void closeQuietly(Socket socket) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // it is gone either way
            }
        }

        private synchronized Socket keep(Socket socket) throws IOException {
            if (closed) {
                closeQuietly(socket);
                throw new IOException("closed");
            }
            opened.add(socket);
            return socket;
        }

        private Socket connect(InetSocketAddress address) throws IOException {
            Socket socket = keep(new Socket());
            try {
                socket.connect(address, CONNECT_TIMEOUT_MS);
                return socket;
            } catch (IOException e) {
                closeQuietly(socket);
                throw e;
            }
        }

        @Override
        public Socket createSocket() throws IOException {
            return keep(new Socket());
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            return connect(new InetSocketAddress(LanNames.resolve(App.getInstance(), host), port));
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress local, int localPort) throws IOException {
            return createSocket(host, port);
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            return connect(new InetSocketAddress(host, port));
        }

        @Override
        public Socket createSocket(InetAddress host, int port, InetAddress local, int localPort) throws IOException {
            return connect(new InetSocketAddress(host, port));
        }
    }
}
