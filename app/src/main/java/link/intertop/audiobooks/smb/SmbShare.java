package link.intertop.audiobooks.smb;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/** A network folder the user set up: {@code \\host\share\folder} and the login to it. */
public final class SmbShare {

    /**
     * Stands for the server and its share in the addresses of the books, whichever folder of it they are opened from: it
     * outlives a change of the server's name.
     */
    @NonNull
    public final String id;
    @NonNull
    public final String host;
    @NonNull
    public final String share;
    /** Where browsing starts below the share: names joined with '/', or empty. */
    @NonNull
    public final String folder;
    /** Empty for a guest. */
    @NonNull
    public final String user;
    /** Null when the stored one can no longer be read. */
    @Nullable
    public final String password;

    public SmbShare(@NonNull String id, @NonNull String host, @NonNull String share, @NonNull String folder,
            @NonNull String user, @Nullable String password) {
        this.id = id;
        this.host = host;
        this.share = share;
        this.folder = folder;
        this.user = user;
        this.password = password;
    }

    /**
     * The folder of an address as people write it ({@code \\nas\Media\Books}, {@code smb://nas/Media/Books},
     * {@code nas/Media}); null without a server and a share. {@code id}: of the one being edited, else null.
     */
    @Nullable
    public static SmbShare parse(@NonNull String address, @NonNull String user, @NonNull String password,
            @Nullable String id) {
        String path = address.trim().replace('\\', '/');
        if (path.toLowerCase(Locale.ROOT).startsWith("smb:")) {
            path = path.substring(4);
        }
        StringBuilder folder = new StringBuilder();
        String host = null;
        String share = null;
        for (String part : path.split("/")) {
            String name = part.trim();
            if (name.isEmpty()) {
                continue;
            }
            if (name.equals("..") || name.equals(".")) {
                return null;
            }
            if (host == null) {
                host = name;
            } else if (share == null) {
                share = name;
            } else {
                folder.append(folder.length() == 0 ? "" : "/").append(name);
            }
        }
        if (share == null || host.indexOf(' ') >= 0 || host.indexOf('@') >= 0) {
            return null;
        }
        return new SmbShare(id != null ? id : idOf(host, share), host, share, folder.toString(), user.trim(),
                password);
    }

    /** The same on every device that names the server alike, so a synced book finds its folder there. */
    @NonNull
    static String idOf(@NonNull String host, @NonNull String share) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(
                    (host + "/" + share).toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder("s"); // a host name may not be all digits
            for (int i = 0; i < 6; i++) {
                hex.append(String.format(Locale.ROOT, "%02x", hash[i] & 0xff));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Tells apart the folders set up in one share. */
    @NonNull
    public String key() {
        return folder.isEmpty() ? id : id + "/" + folder;
    }

    /** The same login, starting at another folder of the share. */
    @NonNull
    public SmbShare at(@NonNull String folder) {
        return new SmbShare(id, host, share, folder, user, password);
    }

    /** As Windows writes it. */
    @NonNull
    public String address() {
        return "\\\\" + host + "\\" + share + (folder.isEmpty() ? "" : "\\" + folder.replace('/', '\\'));
    }

    /** The last name of the address. */
    @NonNull
    public String title() {
        return folder.isEmpty() ? share : folder.substring(folder.lastIndexOf('/') + 1);
    }
}
