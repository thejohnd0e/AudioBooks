package com.fanok.audiobooks.sync;

import android.accounts.Account;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateUtils;
import android.util.Log;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;
import com.fanok.audiobooks.R;
import com.fanok.audiobooks.model.ListenedExport;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.ClearTokenRequest;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.CommonStatusCodes;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Maintains a user-visible exported list of finished books inside {@code AudioBooks/} on Google Drive using the
 * non-sensitive {@code drive.file} scope (access only to folders/files created by this app).
 */
final class DriveListExport {

    static final String SCOPE = "https://www.googleapis.com/auth/drive.file";
    static final String FOLDER_NAME = "AudioBooks";

    static final String PREF_ENABLED = CloudSync.PREF_PREFIX + "drive_export_enabled";
    static final String PREF_FORMAT = CloudSync.PREF_PREFIX + "drive_export_format";
    private static final String PREF_ACCOUNT = CloudSync.PREF_PREFIX + "drive_export_account";
    private static final String PREF_FOLDER_ID = CloudSync.PREF_PREFIX + "drive_export_folder_id";
    private static final String PREF_FILE_ID = CloudSync.PREF_PREFIX + "drive_export_file_id";
    private static final String PREF_FILE_FORMAT = CloudSync.PREF_PREFIX + "drive_export_file_format";
    private static final String PREF_AT = CloudSync.PREF_PREFIX + "drive_export_at";
    private static final String PREF_ERROR = CloudSync.PREF_PREFIX + "drive_export_error";
    private static final String PREF_DIRTY = CloudSync.PREF_PREFIX + "drive_export_dirty";

    private static final String API = "https://www.googleapis.com/drive/v3/";
    private static final String UPLOAD = "https://www.googleapis.com/upload/drive/v3/files";
    private static final MediaType JSON = MediaType.get("application/json; charset=UTF-8");
    private static final String TAG = "DriveListExport";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private DriveListExport() {
    }

    static boolean isEnabled(@NonNull Context context) {
        return prefs(context).getBoolean(PREF_ENABLED, false);
    }

    @NonNull
    static ListenedExport.Format format(@NonNull Context context) {
        return ListenedExport.Format.fromKey(prefs(context).getString(PREF_FORMAT, ListenedExport.Format.CSV.key));
    }

    static void setFormat(@NonNull Context context, @NonNull String formatKey) {
        Context app = context.getApplicationContext();
        ListenedExport.Format chosen = ListenedExport.Format.fromKey(formatKey);
        SharedPreferences p = prefs(app);
        String previous = p.getString(PREF_FORMAT, ListenedExport.Format.CSV.key);
        SharedPreferences.Editor edit = p.edit().putString(PREF_FORMAT, chosen.key);
        if (!chosen.key.equals(previous)) {
            edit.remove(PREF_FILE_ID).remove(PREF_FILE_FORMAT);
        }
        edit.apply();
        if (isEnabled(app)) {
            schedule(app);
        }
    }

    static void disable(@NonNull Context context) {
        prefs(context).edit()
                .putBoolean(PREF_ENABLED, false)
                .remove(PREF_ERROR)
                .putBoolean(PREF_DIRTY, false)
                .apply();
    }

    /** Called when a book is newly recorded as finished; uploads if auto-export is enabled. */
    static void onFinishedChanged(@NonNull Context context) {
        Context app = context.getApplicationContext();
        if (!isEnabled(app)) {
            return;
        }
        schedule(app);
    }

    /** Marks the Drive export dirty and schedules an upload on the sync worker. */
    static void schedule(@NonNull Context context) {
        Context app = context.getApplicationContext();
        prefs(app).edit().putBoolean(PREF_DIRTY, true).apply();
        CloudSync.execute(() -> uploadIfEnabled(app));
    }

    /** Retries pending export if a previous run failed or happened offline. */
    static void flushIfDirty(@NonNull Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences p = prefs(app);
        if (p.getBoolean(PREF_ENABLED, false) && p.getBoolean(PREF_DIRTY, false)) {
            CloudSync.execute(() -> uploadIfEnabled(app));
        }
    }

    @NonNull
    static Runnable signIn(@NonNull Fragment host) {
        Context app = host.requireContext().getApplicationContext();
        Consumer<Callable<String>> finish = finisher(app);
        ActivityResultLauncher<IntentSenderRequest> consent = host.registerForActivityResult(
                new ActivityResultContracts.StartIntentSenderForResult(), result -> {
                    Intent data = result.getData();
                    if (data != null) {
                        finish.accept(() -> grantedAccount(app, data));
                    }
                });
        return () -> {
            String hint = preferredEmail(app);
            authorize(host.requireContext(), hint)
                    .addOnSuccessListener(result -> {
                        if (!result.hasResolution() || result.getPendingIntent() == null) {
                            finish.accept(() -> resolveAccount(app, result, hint));
                        } else if (host.isAdded()) {
                            consent.launch(new IntentSenderRequest.Builder(result.getPendingIntent()).build());
                        }
                    })
                    .addOnFailureListener(e -> finish.accept(() -> {
                        throw e instanceof ApiException ? GoogleDrive.Service.refusal(app, (ApiException) e) : e;
                    }));
        };
    }

    @NonNull
    private static Consumer<Callable<String>> finisher(@NonNull Context app) {
        return last -> CloudSync.execute(() -> {
            try {
                String account = last.call();
                if (account == null) {
                    return; // consent dismissed
                }
                prefs(app).edit()
                        .putBoolean(PREF_ENABLED, true)
                        .putString(PREF_ACCOUNT, account)
                        .putString(PREF_ERROR, "")
                        .putBoolean(PREF_DIRTY, true)
                        .apply();
                uploadIfEnabled(app);
            } catch (Exception e) {
                Log.w(TAG, "Drive export sign-in failed", e);
                String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                prefs(app).edit()
                        .putBoolean(PREF_ENABLED, false)
                        .putString(PREF_ERROR, reason)
                        .apply();
                MAIN.post(() -> Toast.makeText(app, app.getString(R.string.sync_drive_export_failed, reason),
                        Toast.LENGTH_LONG).show());
            }
        });
    }

    @Nullable
    static String status(@NonNull Context context) {
        SharedPreferences p = prefs(context);
        String error = p.getString(PREF_ERROR, "");
        if (!p.getBoolean(PREF_ENABLED, false)) {
            return error.isEmpty() ? null : context.getString(R.string.sync_drive_export_failed, error);
        }
        if (!error.isEmpty()) {
            return context.getString(R.string.sync_drive_export_failed, error);
        }
        long at = p.getLong(PREF_AT, 0);
        String file = FOLDER_NAME + "/" + format(context).defaultFileName;
        if (at == 0) {
            return context.getString(R.string.sync_drive_export_pending, file);
        }
        String when = DateUtils.formatDateTime(context, at,
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME);
        return context.getString(R.string.sync_drive_export_status, file, when);
    }

    private static void uploadIfEnabled(@NonNull Context app) {
        SharedPreferences p = prefs(app);
        if (!p.getBoolean(PREF_ENABLED, false)) {
            return;
        }
        ConnectivityManager network = app.getSystemService(ConnectivityManager.class);
        if (network == null || network.getActiveNetwork() == null) {
            p.edit().putBoolean(PREF_DIRTY, true).apply();
            return;
        }
        try {
            ListenedExport.Format fmt = format(app);
            List<ListenedExport.Entry> entries = ListenedExport.collectFinished(app);
            byte[] data = ListenedExport.format(fmt, entries, ListenedExport.Scope.FINISHED, TimeZone.getDefault())
                    .getBytes(StandardCharsets.UTF_8);

            String email = nonEmpty(p.getString(PREF_ACCOUNT, null));
            TokenSession session = new TokenSession(app, email, CloudSync.http());
            String folderId = ensureFolder(app, session);
            try {
                upsertFile(app, session, folderId, fmt, data);
            } catch (FolderNotFoundException e) {
                p.edit().remove(PREF_FOLDER_ID).remove(PREF_FILE_ID).remove(PREF_FILE_FORMAT).apply();
                folderId = ensureFolder(app, session);
                upsertFile(app, session, folderId, fmt, data);
            }
            p.edit()
                    .putLong(PREF_AT, System.currentTimeMillis())
                    .putString(PREF_ERROR, "")
                    .putBoolean(PREF_DIRTY, false)
                    .apply();
        } catch (Cloud.AuthException e) {
            Log.w(TAG, "Drive export auth lost", e);
            p.edit()
                    .putString(PREF_ERROR, app.getString(R.string.sync_drive_export_reauth))
                    .putBoolean(PREF_DIRTY, true)
                    .apply();
        } catch (Exception e) {
            Log.w(TAG, "Drive export upload failed", e);
            String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            p.edit()
                    .putString(PREF_ERROR, reason)
                    .putBoolean(PREF_DIRTY, true)
                    .apply();
        }
    }

    @NonNull
    private static String ensureFolder(@NonNull Context app, @NonNull TokenSession session) throws IOException {
        SharedPreferences p = prefs(app);
        String cached = p.getString(PREF_FOLDER_ID, null);
        if (cached != null && !cached.isEmpty()) {
            return cached;
        }
        HttpUrl url = HttpUrl.get(API + "files").newBuilder()
                .addQueryParameter("q", "name = '" + escapeQuery(FOLDER_NAME)
                        + "' and mimeType = 'application/vnd.google-apps.folder' and 'root' in parents and trashed = false")
                .addQueryParameter("orderBy", "createdTime")
                .addQueryParameter("pageSize", "1")
                .addQueryParameter("fields", "files(id)")
                .build();
        try (Response response = check(session.call(new Request.Builder().url(url)))) {
            JsonArray files = json(response).getAsJsonArray("files");
            if (files != null && files.size() > 0) {
                String id = files.get(0).getAsJsonObject().get("id").getAsString();
                p.edit().putString(PREF_FOLDER_ID, id).apply();
                return id;
            }
        }
        JsonObject meta = new JsonObject();
        meta.addProperty("name", FOLDER_NAME);
        meta.addProperty("mimeType", "application/vnd.google-apps.folder");
        Request.Builder create = new Request.Builder()
                .url(API + "files?fields=id")
                .post(RequestBody.create(meta.toString(), JSON));
        try (Response response = check(session.call(create))) {
            String id = json(response).get("id").getAsString();
            p.edit().putString(PREF_FOLDER_ID, id).apply();
            return id;
        }
    }

    private static void upsertFile(
            @NonNull Context app,
            @NonNull TokenSession session,
            @NonNull String folderId,
            @NonNull ListenedExport.Format fmt,
            @NonNull byte[] data) throws IOException, FolderNotFoundException {
        SharedPreferences p = prefs(app);
        String cachedFormat = p.getString(PREF_FILE_FORMAT, null);
        String fileId = fmt.key.equals(cachedFormat) ? p.getString(PREF_FILE_ID, null) : null;
        if (fileId == null || fileId.isEmpty()) {
            fileId = findFileInFolder(session, folderId, fmt.defaultFileName);
        }
        MediaType mediaType = MediaType.get(fmt.uploadMimeType);
        if (fileId != null) {
            Request.Builder update = new Request.Builder()
                    .url(UPLOAD + "/" + fileId + "?uploadType=media&fields=id")
                    .patch(RequestBody.create(data, mediaType));
            try (Response response = session.call(update)) {
                if (response.code() != 404) {
                    check(response);
                    p.edit().putString(PREF_FILE_ID, fileId).putString(PREF_FILE_FORMAT, fmt.key).apply();
                    return;
                }
            }
            p.edit().remove(PREF_FILE_ID).remove(PREF_FILE_FORMAT).apply();
        }
        JsonObject meta = new JsonObject();
        meta.addProperty("name", fmt.defaultFileName);
        JsonArray parents = new JsonArray();
        parents.add(folderId);
        meta.add("parents", parents);
        MultipartBody body = new MultipartBody.Builder()
                .setType(MediaType.get("multipart/related"))
                .addPart(RequestBody.create(meta.toString(), JSON))
                .addPart(RequestBody.create(data, mediaType))
                .build();
        try (Response response = session.call(new Request.Builder()
                .url(UPLOAD + "?uploadType=multipart&fields=id")
                .post(body))) {
            if (response.code() == 404) {
                throw new FolderNotFoundException();
            }
            check(response);
            String createdId = json(response).get("id").getAsString();
            p.edit().putString(PREF_FILE_ID, createdId).putString(PREF_FILE_FORMAT, fmt.key).apply();
        }
    }

    @Nullable
    private static String findFileInFolder(
            @NonNull TokenSession session,
            @NonNull String folderId,
            @NonNull String fileName) throws IOException, FolderNotFoundException {
        HttpUrl url = HttpUrl.get(API + "files").newBuilder()
                .addQueryParameter("q", "name = '" + escapeQuery(fileName) + "' and '"
                        + escapeQuery(folderId) + "' in parents and trashed = false")
                .addQueryParameter("orderBy", "createdTime")
                .addQueryParameter("pageSize", "1")
                .addQueryParameter("fields", "files(id)")
                .build();
        try (Response response = session.call(new Request.Builder().url(url))) {
            if (response.code() == 404) {
                throw new FolderNotFoundException();
            }
            check(response);
            JsonArray files = json(response).getAsJsonArray("files");
            if (files == null || files.size() == 0) {
                return null;
            }
            return files.get(0).getAsJsonObject().get("id").getAsString();
        }
    }

    private static Task<AuthorizationResult> authorize(@NonNull Context context, @Nullable String email) {
        AuthorizationRequest.Builder request = AuthorizationRequest.builder()
                .setRequestedScopes(Collections.singletonList(new Scope(SCOPE)));
        if (email != null && !email.isEmpty()) {
            request.setAccount(new Account(email, "com.google"));
        }
        return Identity.getAuthorizationClient(context).authorize(request.build());
    }

    @Nullable
    private static String grantedAccount(@NonNull Context app, @NonNull Intent data) throws IOException {
        try {
            AuthorizationResult result = Identity.getAuthorizationClient(app).getAuthorizationResultFromIntent(data);
            return resolveAccount(app, result, preferredEmail(app));
        } catch (ApiException e) {
            if (e.getStatusCode() == CommonStatusCodes.CANCELED) {
                return null;
            }
            throw GoogleDrive.Service.refusal(app, e);
        }
    }

    @NonNull
    private static String resolveAccount(
            @NonNull Context app,
            @NonNull AuthorizationResult result,
            @Nullable String hint) throws IOException {
        String token = result.getAccessToken();
        if (token == null) {
            throw new IOException("No access granted");
        }
        try {
            return GoogleDrive.email(CloudSync.http(), token);
        } catch (IOException | RuntimeException ignored) {
            return hint != null ? hint : "";
        }
    }

    @Nullable
    private static String preferredEmail(@NonNull Context app) {
        SharedPreferences p = prefs(app);
        String own = nonEmpty(p.getString(PREF_ACCOUNT, null));
        if (own != null) {
            return own;
        }
        CloudService connected = CloudSync.connected(app);
        if (connected != null && "google".equals(connected.id())) {
            return nonEmpty(p.getString(CloudSync.PREF_PREFIX + "account", null));
        }
        return null;
    }

    @Nullable
    private static String nonEmpty(@Nullable String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }

    @NonNull
    private static String escapeQuery(@NonNull String value) {
        return value.replace("\\", "\\\\").replace("'", "\\'");
    }

    private static SharedPreferences prefs(@NonNull Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    private static Response check(@NonNull Response response) throws IOException {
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
            // fallback to HTTP code
        }
        response.close();
        if (code == 401) {
            throw new Cloud.AuthException("Google Drive HTTP 401");
        }
        if (code == 403 && "storageQuotaExceeded".equals(reason)) {
            throw new IOException("Google Drive is full: free some space");
        }
        throw new IOException("Google Drive HTTP " + code + (message.isEmpty() ? "" : ": " + message));
    }

    private static JsonObject json(@NonNull Response response) throws IOException {
        return JsonParser.parseString(response.body().string()).getAsJsonObject();
    }

    private static final class FolderNotFoundException extends Exception {
    }

    private static final class TokenSession {
        private final Context app;
        @Nullable
        private final String email;
        private final OkHttpClient http;
        @Nullable
        private String token;

        TokenSession(Context app, @Nullable String email, OkHttpClient http) {
            this.app = app;
            this.email = email;
            this.http = http;
        }

        Response call(Request.Builder request) throws IOException {
            String used = token();
            Response response = Cloud.send(http, request.header("Authorization", "Bearer " + used).build());
            if (response.code() != 401) {
                return response;
            }
            response.close();
            token = null;
            try {
                Tasks.await(Identity.getAuthorizationClient(app)
                        .clearToken(ClearTokenRequest.builder().setToken(used).build()), 10, TimeUnit.SECONDS);
            } catch (ExecutionException | TimeoutException ignored) {
                // retry gets 401 again and turns into AuthException
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("Interrupted");
            }
            return Cloud.send(http, request.header("Authorization", "Bearer " + token()).build());
        }

        private String token() throws IOException {
            if (token != null) {
                return token;
            }
            AuthorizationResult result;
            try {
                result = Tasks.await(authorize(app, email), 30, TimeUnit.SECONDS);
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                if (cause instanceof ApiException) {
                    int status = ((ApiException) cause).getStatusCode();
                    if (status == CommonStatusCodes.SIGN_IN_REQUIRED
                            || status == CommonStatusCodes.INVALID_ACCOUNT) {
                        throw new Cloud.AuthException("Google account is not available: connect again");
                    }
                }
                throw new IOException("Google authorization failed: "
                        + (cause != null ? cause.getMessage() : e.getMessage()), cause);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("Interrupted");
            } catch (TimeoutException e) {
                throw new IOException("Google authorization timed out", e);
            }
            if (result.hasResolution() || result.getAccessToken() == null) {
                throw new Cloud.AuthException("Google Drive access is withdrawn: connect again");
            }
            return token = result.getAccessToken();
        }
    }
}
