package link.intertop.audiobooks.sync;

import android.content.Context;
import android.content.Intent;
import android.util.Log;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.fragment.app.Fragment;
import link.intertop.audiobooks.R;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.CommonStatusCodes;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * {@link Cloud} in the visible {@code AudioBooks/} folder on Google Drive using {@code drive.file}
 * (access limited to the folder and files created by this app). Supports Play Services on phones/tablets
 * (including one-time migration from legacy {@code appDataFolder}) and OAuth Device Flow on Android TV.
 */
final class GoogleDrive implements Cloud {

    static final String SCOPE = GoogleDriveAuth.SCOPE_FILE;
    static final String FOLDER_NAME = DriveListExport.FOLDER_NAME;

    private static final String DEFAULT_API = "https://www.googleapis.com/drive/v3/";
    private static final String DEFAULT_UPLOAD = "https://www.googleapis.com/upload/drive/v3/files";
    private static final MediaType GZIP = MediaType.get("application/gzip");
    private static final MediaType JSON = MediaType.get("application/json; charset=UTF-8");
    private static final String TAG = "GoogleDrive";

    @Nullable
    private final Context app;
    private final OkHttpClient http;
    private final GoogleDriveAuth.Session session;
    private final String apiBase;
    private final String uploadUrl;
    @Nullable
    private final LegacyReader legacyReader;

    @Nullable
    private String folderId;
    /**
     * The account's {@code AudioBooks/} folder found by an earlier sync of this process, by account: each sync opens
     * a new instance, and finding the folder again costs a round trip before every read.
     */
    private static final java.util.Map<String, String> FOLDERS = new java.util.concurrent.ConcurrentHashMap<>();
    /** The key of {@link #FOLDERS}; null: not kept (an instance of the tests). */
    @Nullable
    private final String account;
    /** The sync file, kept after a write: a list right after a create may not show the new file yet. */
    @Nullable
    private String id;
    @Nullable
    private String lastVersion;

    @FunctionalInterface
    interface LegacyReader {
        @Nullable
        byte[] readLegacy() throws IOException;
    }

    GoogleDrive(@NonNull Context context, @Nullable String email, @Nullable String refreshToken,
            @NonNull OkHttpClient http) {
        this.app = context.getApplicationContext();
        this.http = http;
        this.session = new GoogleDriveAuth.Session(this.app, email, refreshToken, http);
        this.account = email;
        this.folderId = email == null ? null : FOLDERS.get(email);
        this.apiBase = DEFAULT_API;
        this.uploadUrl = DEFAULT_UPLOAD;
        this.legacyReader = (!GoogleDriveAuth.isTelevision(this.app) && GoogleDriveAuth.hasPlayServices(this.app))
                ? this::readLegacyAppData : null;
    }

    @VisibleForTesting
    GoogleDrive(
            @NonNull OkHttpClient http,
            @NonNull GoogleDriveAuth.Session session,
            @NonNull String apiBase,
            @NonNull String uploadUrl,
            @Nullable LegacyReader legacyReader) {
        this.app = null;
        this.account = null;
        this.http = http;
        this.session = session;
        this.apiBase = apiBase;
        this.uploadUrl = uploadUrl;
        this.legacyReader = legacyReader;
    }

    /** Google Drive for sync: native Play Services on phones/tablets, Device Flow on TV or without Play Services. */
    static final class Service implements CloudService {

        @NonNull
        @Override
        public String id() {
            return "google";
        }

        @Override
        public int title() {
            return R.string.sync_google;
        }

        @Override
        public boolean available(@NonNull Context context) {
            return GoogleDriveAuth.isAvailable(context);
        }

        @NonNull
        @Override
        public Runnable signIn(@NonNull Fragment host, @NonNull Consumer<Callable<CloudAccount>> finish) {
            ActivityResultLauncher<IntentSenderRequest> consent = host.registerForActivityResult(
                    new ActivityResultContracts.StartIntentSenderForResult(), result -> {
                        Intent data = result.getData();
                        if (data != null) { // none: closed without an answer
                            Context app = host.requireContext().getApplicationContext();
                            finish.accept(() -> granted(app, data));
                        }
                    });
            return () -> {
                Context context = host.requireContext();
                if (GoogleDriveAuth.shouldUseDeviceFlow(context)) {
                    GoogleDriveAuth.startDeviceFlowSignIn(host, CloudSync.http(), finish);
                    return;
                }
                Context app = context.getApplicationContext();
                GoogleDriveAuth.authorizePlayServices(context, null, SCOPE)
                        .addOnSuccessListener(result -> {
                            if (!result.hasResolution() || result.getPendingIntent() == null) {
                                finish.accept(() -> account(result)); // granted before
                            } else if (host.isAdded()) {
                                consent.launch(new IntentSenderRequest.Builder(result.getPendingIntent()).build());
                            }
                        })
                        .addOnFailureListener(e -> finish.accept(() -> {
                            throw e instanceof ApiException ? refusal(app, (ApiException) e) : e;
                        }));
            };
        }

        /**
         * The account the consent screen granted, or null when the user closed it. A refusal comes back as a
         * cancelled result too, with its reason in {@code data}: an app Google does not know is no cancel.
         */
        @Nullable
        private static CloudAccount granted(Context app, Intent data) throws IOException {
            try {
                return account(Identity.getAuthorizationClient(app).getAuthorizationResultFromIntent(data));
            } catch (ApiException e) {
                if (e.getStatusCode() == CommonStatusCodes.CANCELED) {
                    return null;
                }
                throw refusal(app, e);
            }
        }

        /** Why Google refused, in words: an unregistered app (10) is the developer's setup, not the user's. */
        static IOException refusal(Context app, ApiException e) {
            int code = e.getStatusCode();
            return new IOException(code == CommonStatusCodes.DEVELOPER_ERROR
                    ? app.getString(R.string.sync_google_unregistered)
                    : code == CommonStatusCodes.NETWORK_ERROR ? app.getString(R.string.sync_offline)
                    : "Google " + code + ": " + CommonStatusCodes.getStatusCodeString(code), e);
        }

        @NonNull
        @Override
        public Cloud open(@NonNull Context app, @NonNull CloudAccount account, @NonNull OkHttpClient http) {
            return new GoogleDrive(app, account.name, account.token, http);
        }

        /** The account of a grant: the grant does not name it, the Drive does. */
        private static CloudAccount account(AuthorizationResult result) throws IOException {
            String token = result.getAccessToken();
            if (token == null) {
                throw new IOException("No access granted");
            }
            return new CloudAccount(email(CloudSync.http(), token), null);
        }
    }

    /** The account the token belongs to: the authorization result does not name it. */
    static String email(@NonNull OkHttpClient http, @NonNull String token) throws IOException {
        Request request = new Request.Builder().url(DEFAULT_API + "about?fields=user(emailAddress)")
                .header("Authorization", "Bearer " + token).build();
        try (Response response = check(Cloud.send(http, request))) {
            return json(response).getAsJsonObject("user").get("emailAddress").getAsString();
        }
    }

    @Nullable
    @Override
    public Remote read() throws IOException {
        String tag = list();
        if (tag != null) {
            try (Response response = session.call(new Request.Builder().url(apiBase + "files/" + id + "?alt=media"))) {
                return response.code() == 404 ? null : new Remote(Cloud.bytes(check(response)), tag);
            }
        }
        if (legacyReader != null) {
            byte[] legacy = readLegacySafe();
            if (legacy != null) {
                write(legacy);
                if (id != null && lastVersion != null) {
                    return new Remote(legacy, id + "/" + lastVersion);
                }
                String createdTag = tag();
                if (createdTag != null) {
                    return new Remote(legacy, createdTag);
                }
            }
        }
        return null;
    }

    @Nullable
    @Override
    public String tag() throws IOException {
        String tag = list();
        if (tag != null) {
            return tag;
        }
        if (id != null) {
            Request.Builder meta = new Request.Builder().url(apiBase + "files/" + id + "?fields=id,version,trashed");
            try (Response response = session.call(meta)) {
                if (response.code() == 200) {
                    JsonObject file = json(response);
                    boolean trashed = file.has("trashed") && !file.get("trashed").isJsonNull()
                            && file.get("trashed").getAsBoolean();
                    if (!trashed && file.has("version") && !file.get("version").isJsonNull()) {
                        lastVersion = file.get("version").getAsString();
                        return id + "/" + lastVersion;
                    }
                }
            }
            id = null;
            lastVersion = null;
        }
        return null;
    }

    @Override
    public void write(@NonNull byte[] data) throws IOException {
        if (id == null) {
            list();
        }
        if (id != null) {
            Request.Builder update = new Request.Builder()
                    .url(uploadUrl + "/" + id + "?uploadType=media&fields=id,version")
                    .patch(RequestBody.create(data, GZIP));
            try (Response response = session.call(update)) {
                if (response.code() != 404) {
                    check(response);
                    JsonObject file = json(response);
                    if (file.has("version") && !file.get("version").isJsonNull()) {
                        lastVersion = file.get("version").getAsString();
                    }
                    return;
                }
            }
            id = null;
            lastVersion = null;
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            String parent = ensureFolder();
            JsonObject meta = new JsonObject();
            meta.addProperty("name", FILE);
            JsonArray parents = new JsonArray();
            parents.add(parent);
            meta.add("parents", parents);
            MultipartBody body = new MultipartBody.Builder().setType(MediaType.get("multipart/related"))
                    .addPart(RequestBody.create(meta.toString(), JSON))
                    .addPart(RequestBody.create(data, GZIP)).build();
            Request.Builder create = new Request.Builder()
                    .url(uploadUrl + "?uploadType=multipart&fields=id,version")
                    .post(body);
            try (Response response = session.call(create)) {
                if (response.code() == 404 && attempt == 0) {
                    setFolder(null); // folder was deleted meanwhile
                    continue;
                }
                check(response);
                JsonObject file = json(response);
                id = file.get("id").getAsString();
                lastVersion = file.has("version") && !file.get("version").isJsonNull()
                        ? file.get("version").getAsString() : "1";
                return;
            }
        }
    }

    private void setFolder(@Nullable String id) {
        folderId = id;
        if (account != null) {
            if (id != null) {
                FOLDERS.put(account, id);
            } else {
                FOLDERS.remove(account);
            }
        }
    }

    @Nullable
    private String findFolder() throws IOException {
        if (folderId != null) {
            return folderId;
        }
        HttpUrl url = HttpUrl.get(apiBase + "files").newBuilder()
                .addQueryParameter("q", "name = '" + escapeQuery(FOLDER_NAME)
                        + "' and mimeType = 'application/vnd.google-apps.folder' and 'root' in parents and trashed = false")
                .addQueryParameter("orderBy", "createdTime")
                .addQueryParameter("pageSize", "1")
                .addQueryParameter("fields", "files(id)").build();
        try (Response response = check(session.call(new Request.Builder().url(url)))) {
            JsonArray files = json(response).getAsJsonArray("files");
            if (files != null && files.size() > 0) {
                setFolder(files.get(0).getAsJsonObject().get("id").getAsString());
                return folderId;
            }
            return null;
        }
    }

    @NonNull
    private String ensureFolder() throws IOException {
        String existing = findFolder();
        if (existing != null) {
            return existing;
        }
        JsonObject meta = new JsonObject();
        meta.addProperty("name", FOLDER_NAME);
        meta.addProperty("mimeType", "application/vnd.google-apps.folder");
        Request.Builder create = new Request.Builder()
                .url(apiBase + "files?fields=id")
                .post(RequestBody.create(meta.toString(), JSON));
        try (Response response = check(session.call(create))) {
            setFolder(json(response).get("id").getAsString());
            return folderId;
        }
    }

    /**
     * The tag of the sync file inside {@code AudioBooks/}, or null when there is none.
     * Always the oldest file: two devices creating it at once converge on the same one.
     */
    @Nullable
    private String list() throws IOException {
        for (int attempt = 0; attempt < 2; attempt++) {
            String parent = findFolder();
            if (parent == null) {
                id = null;
                lastVersion = null;
                return null;
            }
            HttpUrl url = HttpUrl.get(apiBase + "files").newBuilder()
                    .addQueryParameter("q", "name = '" + escapeQuery(FILE) + "' and '"
                            + escapeQuery(parent) + "' in parents and trashed = false")
                    .addQueryParameter("orderBy", "createdTime")
                    .addQueryParameter("pageSize", "10")
                    .addQueryParameter("fields", "files(id,version)").build();
            try (Response response = session.call(new Request.Builder().url(url))) {
                if (response.code() == 404 && attempt == 0) {
                    setFolder(null);
                    continue;
                }
                check(response);
                JsonArray files = json(response).getAsJsonArray("files");
                if (files == null || files.size() == 0) {
                    return null;
                }
                JsonObject file = files.get(0).getAsJsonObject();
                id = file.get("id").getAsString();
                lastVersion = file.get("version").getAsString();
                return id + "/" + lastVersion;
            }
        }
        return null;
    }

    @Nullable
    private byte[] readLegacySafe() {
        try {
            return legacyReader != null ? legacyReader.readLegacy() : null;
        } catch (Exception e) {
            Log.w(TAG, "Legacy appDataFolder migration skipped", e);
            return null;
        }
    }

    @Nullable
    private byte[] readLegacyAppData() throws IOException {
        if (app == null) {
            return null;
        }
        String legacyToken = GoogleDriveAuth.silentLegacyAppDataToken(app, session.email());
        if (legacyToken == null) {
            return null;
        }
        HttpUrl url = HttpUrl.get(apiBase + "files").newBuilder()
                .addQueryParameter("spaces", "appDataFolder")
                .addQueryParameter("q", "name = '" + escapeQuery(FILE) + "' and trashed = false")
                .addQueryParameter("orderBy", "createdTime")
                .addQueryParameter("pageSize", "10")
                .addQueryParameter("fields", "files(id)").build();
        Request listRequest = new Request.Builder().url(url)
                .header("Authorization", "Bearer " + legacyToken).build();
        String legacyId;
        try (Response response = check(Cloud.send(http, listRequest))) {
            JsonArray files = json(response).getAsJsonArray("files");
            if (files == null || files.size() == 0) {
                return null;
            }
            legacyId = files.get(0).getAsJsonObject().get("id").getAsString();
        }
        Request getRequest = new Request.Builder().url(apiBase + "files/" + legacyId + "?alt=media")
                .header("Authorization", "Bearer " + legacyToken).build();
        try (Response response = Cloud.send(http, getRequest)) {
            return response.code() == 404 ? null : Cloud.bytes(check(response));
        }
    }

    @NonNull
    private static String escapeQuery(@NonNull String value) {
        return value.replace("\\", "\\\\").replace("'", "\\'");
    }

    /** The response if it succeeded; otherwise closes it and throws with the code and the server's message. */
    private static Response check(Response response) throws IOException {
        if (response.isSuccessful()) {
            return response;
        }
        int code = response.code();
        String message = "";
        String reason = "";
        try {
            JsonObject error = JsonParser.parseString(response.peekBody(4096).string()).getAsJsonObject()
                    .getAsJsonObject("error");
            message = error.get("message").getAsString();
            reason = error.getAsJsonArray("errors").get(0).getAsJsonObject().get("reason").getAsString();
        } catch (IOException | RuntimeException ignored) {
            // not Drive's error JSON (a gateway page, an empty body): the code alone
        }
        response.close(); // callers wrap check(...) in try-with-resources, which never sees a thrown response
        if (code == 401) {
            throw new AuthException("Google Drive HTTP 401: connect again");
        }
        if (code == 403 && "storageQuotaExceeded".equals(reason)) {
            throw new IOException("Google Drive is full: free some space");
        }
        throw new IOException("Google Drive HTTP " + code + (message.isEmpty() ? "" : ": " + message));
    }

    private static JsonObject json(Response response) throws IOException {
        return JsonParser.parseString(response.body().string()).getAsJsonObject();
    }
}
