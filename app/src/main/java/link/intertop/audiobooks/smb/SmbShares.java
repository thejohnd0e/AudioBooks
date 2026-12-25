package link.intertop.audiobooks.smb;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The network folders of this device, in a file of their own that neither the cloud sync nor a backup takes. The
 * passwords are encrypted with a key that never leaves the device's key store.
 */
public final class SmbShares {
    private static final String TAG = "SmbShares";
    private static final String FILE = "network_folders";
    private static final String KEY = "network_folders";

    private SmbShares() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    @NonNull
    public static List<SmbShare> all(@NonNull Context context) {
        List<SmbShare> shares = new ArrayList<>();
        for (String key : prefs(context).getAll().keySet()) {
            SmbShare share = get(context, key);
            if (share == null) {
                continue;
            }
            if (!share.key().equals(key)) { // kept under the share alone, by a build that had one folder of it
                String json = prefs(context).getString(key, null);
                String place = places(context).getString(key, null);
                remove(context, key);
                if (prefs(context).contains(share.key())) {
                    continue;
                }
                prefs(context).edit().putString(share.key(), json).apply();
                places(context).edit().putString(share.key(), place).apply();
            }
            shares.add(share);
        }
        Collections.sort(shares, (a, b) -> a.address().compareToIgnoreCase(b.address()));
        return shares;
    }

    /** Any of the folders set up in the share that {@code id} stands for: they have one login. */
    @Nullable
    public static SmbShare ofBooks(@NonNull Context context, @Nullable String id) {
        for (SmbShare share : all(context)) {
            if (share.id.equals(id)) {
                return share;
            }
        }
        return null;
    }

    @Nullable
    public static SmbShare get(@NonNull Context context, @Nullable String key) {
        String json = key == null ? null : prefs(context).getString(key, null);
        if (json == null) {
            return null;
        }
        try {
            JSONObject o = new JSONObject(json);
            int slash = key.indexOf('/');
            return new SmbShare(slash < 0 ? key : key.substring(0, slash), o.getString("host"), o.getString("share"), o.getString("folder"),
                    o.getString("user"), decrypt(o.getString("password")));
        } catch (JSONException e) {
            Log.w(TAG, "an unreadable network folder", e);
            return null;
        }
    }

    /** Throws when the device cannot keep the password safe. */
    public static void put(@NonNull Context context, @NonNull SmbShare share) throws GeneralSecurityException {
        try {
            JSONObject o = new JSONObject().put("host", share.host).put("share", share.share).put("user", share.user)
                    .put("password", encrypt(share.password == null ? "" : share.password));
            SharedPreferences.Editor editor = prefs(context).edit();
            for (SmbShare other : all(context)) {
                if (other.id.equals(share.id)) { // one server, one login
                    editor.putString(other.key(), o.put("folder", other.folder).toString());
                }
            }
            editor.putString(share.key(), o.put("folder", share.folder).toString()).apply();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void remove(@NonNull Context context, @NonNull String key) {
        prefs(context).edit().remove(key).apply();
        places(context).edit().remove(key).apply();
    }

    private static SharedPreferences places(Context context) {
        return context.getApplicationContext().getSharedPreferences("network_places", Context.MODE_PRIVATE);
    }

    /** The folder {@code share} was left at: browsing goes on from there. */
    @NonNull
    public static String place(@NonNull Context context, @NonNull SmbShare share) {
        String place = places(context).getString(share.key(), share.folder);
        return place.startsWith(share.folder.isEmpty() ? "" : share.folder + "/") ? place : share.folder;
    }

    public static void setPlace(@NonNull Context context, @NonNull SmbShare share, @NonNull String folder) {
        places(context).edit().putString(share.key(), folder).apply();
    }

    private static String encrypt(String text) throws GeneralSecurityException {
        if (text.isEmpty()) {
            return "";
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        return Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":"
                + Base64.encodeToString(cipher.doFinal(text.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
    }

    @Nullable
    private static String decrypt(String stored) {
        if (stored.isEmpty()) {
            return "";
        }
        try {
            String[] parts = stored.split(":");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(),
                    new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
            return new String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | RuntimeException e) {
            Log.w(TAG, "a stored password cannot be read: " + e.getClass().getSimpleName());
            return null;
        }
    }

    private static synchronized SecretKey key() throws GeneralSecurityException {
        try {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            SecretKey known = (SecretKey) store.getKey(KEY, null);
            if (known != null) {
                return known;
            }
        } catch (IOException e) {
            throw new GeneralSecurityException(e);
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
}
