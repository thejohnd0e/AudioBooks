package link.intertop.audiobooks.sync;

import android.accounts.Account;
import android.app.UiModeManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import link.intertop.audiobooks.BuildConfig;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.dialogs.PaletteDialogBuilder;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.ClearTokenRequest;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.CommonStatusCodes;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import okhttp3.FormBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Google Drive authentication helpers shared by cloud sync and finished-books export:
 * native Play Services {@code AuthorizationClient} on phones/tablets and OAuth 2.0 Device Flow
 * ({@code google.com/device}) on Android TV or devices without Play Services.
 */
final class GoogleDriveAuth {

    static final String SCOPE_FILE = "https://www.googleapis.com/auth/drive.file";
    static final String SCOPE_LEGACY_APPDATA = "https://www.googleapis.com/auth/drive.appdata";
    static final String DEVICE_CODE_URL = "https://oauth2.googleapis.com/device/code";
    static final String TOKEN_URL = "https://oauth2.googleapis.com/token";

    private static final String DEFAULT_VERIFICATION_URL = "https://www.google.com/device";
    private static final String GRANT_DEVICE_CODE = "urn:ietf:params:oauth:grant-type:device_code";
    private static final long TOKEN_SAFETY_MARGIN_MS = 60_000L;
    private static final Map<String, CachedToken> DEVICE_TOKENS = new HashMap<>();

    private GoogleDriveAuth() {
    }

    static boolean isTelevision(@NonNull Context context) {
        UiModeManager uiMode = context.getSystemService(UiModeManager.class);
        if (uiMode != null && uiMode.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true;
        }
        PackageManager pm = context.getPackageManager();
        return pm != null && (pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                || pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION));
    }

    static boolean hasPlayServices(@NonNull Context context) {
        return GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
                == ConnectionResult.SUCCESS;
    }

    static boolean hasDeviceFlowConfig() {
        return !BuildConfig.GOOGLE_TV_CLIENT_ID.isEmpty()
                && !BuildConfig.GOOGLE_TV_CLIENT_SECRET.isEmpty();
    }

    static boolean shouldUseDeviceFlow(@NonNull Context context) {
        return hasDeviceFlowConfig();
    }

    static boolean isAvailable(@NonNull Context context) {
        return hasDeviceFlowConfig() || (!isTelevision(context) && hasPlayServices(context));
    }

    @NonNull
    static Task<AuthorizationResult> authorizePlayServices(
            @NonNull Context context,
            @Nullable String email,
            @NonNull String scope) {
        AuthorizationRequest.Builder request = AuthorizationRequest.builder()
                .setRequestedScopes(Collections.singletonList(new Scope(scope)));
        if (email != null && !email.isEmpty()) {
            request.setAccount(new Account(email, "com.google"));
        }
        return Identity.getAuthorizationClient(context).authorize(request.build());
    }

    /**
     * Best-effort silent token read for migrating legacy {@code appDataFolder} sync data once.
     * Never prompts UI and returns {@code null} on any refusal or missing grant.
     */
    @Nullable
    static String silentLegacyAppDataToken(@NonNull Context app, @Nullable String email) {
        if (!hasPlayServices(app)) {
            return null;
        }
        try {
            AuthorizationResult result = Tasks.await(
                    authorizePlayServices(app, email, SCOPE_LEGACY_APPDATA), 15, TimeUnit.SECONDS);
            if (result.hasResolution()) {
                return null;
            }
            return nonEmpty(result.getAccessToken());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException | TimeoutException | RuntimeException ignored) {
            return null;
        }
    }

    static void startDeviceFlowSignIn(
            @NonNull Fragment host,
            @NonNull OkHttpClient http,
            @NonNull Consumer<Callable<CloudAccount>> finish) {
        if (!host.isAdded()) {
            return;
        }
        Context context = host.requireContext();
        Context app = context.getApplicationContext();
        if (!hasDeviceFlowConfig()) {
            finish.accept(() -> {
                throw new IOException(app.getString(R.string.sync_google_tv_unconfigured));
            });
            return;
        }

        View view = LayoutInflater.from(context).inflate(R.layout.dialog_google_device_auth, null);
        View loadingView = view.findViewById(R.id.device_auth_loading);
        View contentView = view.findViewById(R.id.device_auth_content);
        TextView stepUrlView = view.findViewById(R.id.device_auth_step_url);
        TextView urlView = view.findViewById(R.id.device_auth_url);
        urlView.setTextColor(PaletteBinder.accent(context));
        TextView codeView = view.findViewById(R.id.device_auth_code);
        Button openButton = view.findViewById(R.id.device_auth_open_button);
        boolean tv = isTelevision(context);
        if (!tv && stepUrlView != null) {
            stepUrlView.setText(R.string.sync_google_device_step_touch);
        }

        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicBoolean finished = new AtomicBoolean(false);
        AtomicReference<Thread> workerRef = new AtomicReference<>();

        AlertDialog dialog = new PaletteDialogBuilder(context)
                .setTitle(R.string.sync_google_tv_title)
                .setView(view)
                .setCancelable(true)
                .setNegativeButton(R.string.cancel, (d, which) -> d.cancel())
                .create();

        Runnable cancelWork = () -> {
            cancelled.set(true);
            Thread worker = workerRef.get();
            if (worker != null) {
                worker.interrupt();
            }
        };

        DefaultLifecycleObserver lifecycleObserver = new DefaultLifecycleObserver() {
            @Override
            public void onDestroy(@NonNull LifecycleOwner owner) {
                cancelWork.run();
                if (dialog.isShowing()) {
                    dialog.dismiss();
                }
            }
        };

        dialog.setOnDismissListener(d -> {
            cancelWork.run();
            host.getLifecycle().removeObserver(lifecycleObserver);
        });
        host.getLifecycle().addObserver(lifecycleObserver);
        dialog.show();

        Handler main = new Handler(Looper.getMainLooper());
        Runnable dismissDialog = () -> {
            try {
                if (dialog.isShowing()) {
                    dialog.dismiss();
                }
            } catch (IllegalArgumentException ignored) {
                // window already detached while background call finished
            }
        };

        Thread worker = new Thread(() -> runDeviceFlowLoop(
                app,
                http,
                cancelled,
                finished,
                deviceCode -> main.post(() -> {
                    if (cancelled.get() || !host.isAdded()) {
                        return;
                    }
                    String displayUrl = formatVerificationUrl(deviceCode.verificationUrl);
                    urlView.setText(displayUrl);
                    codeView.setText(deviceCode.userCode);
                    if (!tv && openButton != null) {
                        openButton.setVisibility(View.VISIBLE);
                        openButton.setOnClickListener(v -> {
                            ClipboardManager clipboard =
                                    (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
                            if (clipboard != null) {
                                clipboard.setPrimaryClip(ClipData.newPlainText("Google Drive code", deviceCode.userCode));
                            }
                            Toast.makeText(app,
                                    app.getString(R.string.sync_google_device_code_copied, deviceCode.userCode),
                                    Toast.LENGTH_SHORT).show();
                            if (!host.isAdded()) {
                                return;
                            }
                            try {
                                host.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(deviceCode.verificationUrl)));
                            } catch (RuntimeException e) {
                                Toast.makeText(app,
                                        app.getString(R.string.sync_google_device_no_browser, displayUrl),
                                        Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                    loadingView.setVisibility(View.GONE);
                    contentView.setVisibility(View.VISIBLE);
                }),
                () -> main.post(dismissDialog),
                finish), "google-device-auth");
        worker.setDaemon(true);
        workerRef.set(worker);
        worker.start();
    }

    private static void runDeviceFlowLoop(
            @NonNull Context app,
            @NonNull OkHttpClient http,
            @NonNull AtomicBoolean cancelled,
            @NonNull AtomicBoolean finished,
            @NonNull Consumer<DeviceCode> onCodeReady,
            @NonNull Runnable dismissDialog,
            @NonNull Consumer<Callable<CloudAccount>> finish) {
        try {
            DeviceCode code = requestDeviceCode(http, DEVICE_CODE_URL, BuildConfig.GOOGLE_TV_CLIENT_ID, SCOPE_FILE);
            if (cancelled.get()) {
                return;
            }
            onCodeReady.accept(code);

            long intervalSec = Math.max(5, code.intervalSec);
            long deadlineMs = SystemClock.elapsedRealtime() + code.expiresInSec * 1000L;
            while (!cancelled.get()) {
                long remainingMs = deadlineMs - SystemClock.elapsedRealtime();
                if (remainingMs <= 0) {
                    deliverOnce(finished, dismissDialog, finish, () -> {
                        throw new IOException(app.getString(R.string.sync_google_tv_expired));
                    });
                    return;
                }
                Thread.sleep(Math.min(intervalSec * 1000L, remainingMs));
                if (cancelled.get()) {
                    return;
                }
                PollResult result = pollDeviceTokenOnce(
                        http,
                        TOKEN_URL,
                        BuildConfig.GOOGLE_TV_CLIENT_ID,
                        BuildConfig.GOOGLE_TV_CLIENT_SECRET,
                        code.deviceCode);
                switch (result.status) {
                    case PENDING:
                        break;
                    case SLOW_DOWN:
                        intervalSec += 5;
                        break;
                    case DENIED:
                        deliverOnce(finished, dismissDialog, finish, () -> null);
                        return;
                    case EXPIRED:
                        deliverOnce(finished, dismissDialog, finish, () -> {
                            throw new IOException(app.getString(R.string.sync_google_tv_expired));
                        });
                        return;
                    case SUCCESS:
                        cacheAccessToken(result.refreshToken, result.accessToken, result.expiresInSec,
                                System::currentTimeMillis);
                        String email = GoogleDrive.email(http, result.accessToken);
                        deliverOnce(finished, dismissDialog, finish,
                                () -> new CloudAccount(email, result.refreshToken));
                        return;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            if (!cancelled.get()) {
                deliverOnce(finished, dismissDialog, finish, () -> {
                    throw e;
                });
            }
        }
    }

    private static void deliverOnce(
            @NonNull AtomicBoolean finished,
            @NonNull Runnable dismissDialog,
            @NonNull Consumer<Callable<CloudAccount>> finish,
            @NonNull Callable<CloudAccount> outcome) {
        if (finished.compareAndSet(false, true)) {
            dismissDialog.run();
            finish.accept(outcome);
        }
    }

    @NonNull
    @VisibleForTesting
    static String formatVerificationUrl(@NonNull String url) {
        String formatted = url.trim();
        if (formatted.startsWith("https://")) {
            formatted = formatted.substring("https://".length());
        } else if (formatted.startsWith("http://")) {
            formatted = formatted.substring("http://".length());
        }
        if (formatted.startsWith("www.")) {
            formatted = formatted.substring("www.".length());
        }
        return formatted.isEmpty() ? "google.com/device" : formatted;
    }

    @NonNull
    @VisibleForTesting
    static DeviceCode requestDeviceCode(
            @NonNull OkHttpClient http,
            @NonNull String url,
            @NonNull String clientId,
            @NonNull String scope) throws IOException {
        FormBody body = new FormBody.Builder()
                .add("client_id", clientId)
                .add("scope", scope)
                .build();
        Request request = new Request.Builder().url(url).post(body).build();
        try (Response response = Cloud.send(http, request)) {
            String raw = response.body() != null ? response.body().string() : "";
            JsonObject json = parseJsonObject(raw);
            if (!response.isSuccessful()) {
                throw new IOException(formatOAuthError("Google OAuth device code", response.code(), json));
            }
            String deviceCode = nonEmpty(stringField(json, "device_code"));
            String userCode = nonEmpty(stringField(json, "user_code"));
            if (deviceCode == null || userCode == null) {
                throw new IOException("Google OAuth device code response is incomplete");
            }
            String verificationUrl = nonEmpty(stringField(json, "verification_url"));
            if (verificationUrl == null) {
                verificationUrl = nonEmpty(stringField(json, "verification_uri"));
            }
            if (verificationUrl == null) {
                verificationUrl = DEFAULT_VERIFICATION_URL;
            }
            long expiresIn = longField(json, "expires_in", 1800L);
            long interval = Math.max(5L, longField(json, "interval", 5L));
            return new DeviceCode(deviceCode, userCode, verificationUrl, expiresIn, interval);
        }
    }

    @NonNull
    @VisibleForTesting
    static PollResult pollDeviceTokenOnce(
            @NonNull OkHttpClient http,
            @NonNull String url,
            @NonNull String clientId,
            @NonNull String clientSecret,
            @NonNull String deviceCode) throws IOException {
        FormBody body = new FormBody.Builder()
                .add("client_id", clientId)
                .add("client_secret", clientSecret)
                .add("device_code", deviceCode)
                .add("grant_type", GRANT_DEVICE_CODE)
                .build();
        Request request = new Request.Builder().url(url).post(body).build();
        try (Response response = Cloud.send(http, request)) {
            String raw = response.body() != null ? response.body().string() : "";
            JsonObject json = parseJsonObject(raw);
            if (response.isSuccessful()) {
                String accessToken = nonEmpty(stringField(json, "access_token"));
                String refreshToken = nonEmpty(stringField(json, "refresh_token"));
                if (accessToken == null || refreshToken == null) {
                    throw new IOException("Google OAuth token response is incomplete");
                }
                long expiresIn = longField(json, "expires_in", 3600L);
                return new PollResult(PollStatus.SUCCESS, accessToken, refreshToken, expiresIn);
            }
            String error = stringField(json, "error");
            if (response.code() == 428 || "authorization_pending".equals(error)) {
                return PollResult.pending();
            }
            if ("slow_down".equals(error)) {
                return PollResult.slowDown();
            }
            if ("access_denied".equals(error)) {
                return PollResult.denied();
            }
            if ("expired_token".equals(error)) {
                return PollResult.expired();
            }
            throw new IOException(formatOAuthError("Google OAuth poll", response.code(), json));
        }
    }

    @NonNull
    @VisibleForTesting
    static TokenResponse refreshAccessToken(
            @NonNull OkHttpClient http,
            @NonNull String url,
            @NonNull String clientId,
            @NonNull String clientSecret,
            @NonNull String refreshToken) throws IOException {
        FormBody body = new FormBody.Builder()
                .add("client_id", clientId)
                .add("client_secret", clientSecret)
                .add("refresh_token", refreshToken)
                .add("grant_type", "refresh_token")
                .build();
        Request request = new Request.Builder().url(url).post(body).build();
        try (Response response = Cloud.send(http, request)) {
            String raw = response.body() != null ? response.body().string() : "";
            JsonObject json = parseJsonObject(raw);
            if (response.isSuccessful()) {
                String accessToken = nonEmpty(stringField(json, "access_token"));
                if (accessToken == null) {
                    throw new IOException("Google OAuth refresh response has no access token");
                }
                long expiresIn = longField(json, "expires_in", 3600L);
                return new TokenResponse(accessToken, expiresIn);
            }
            String error = stringField(json, "error");
            if ((response.code() == 400 || response.code() == 401)
                    && ("invalid_grant".equals(error) || "unauthorized_client".equals(error))) {
                throw new Cloud.AuthException("Google Drive access is withdrawn: connect again");
            }
            throw new IOException(formatOAuthError("Google OAuth refresh", response.code(), json));
        }
    }

    @VisibleForTesting
    static void cacheAccessToken(
            @NonNull String refreshToken,
            @NonNull String accessToken,
            long expiresInSec,
            @NonNull LongSupplier clockMs) {
        long expiresAt = clockMs.getAsLong() + Math.max(0L, expiresInSec * 1000L - TOKEN_SAFETY_MARGIN_MS);
        synchronized (DEVICE_TOKENS) {
            DEVICE_TOKENS.put(refreshToken, new CachedToken(accessToken, expiresAt));
        }
    }

    @NonNull
    @VisibleForTesting
    static String getDeviceAccessToken(
            @NonNull OkHttpClient http,
            @NonNull String tokenUrl,
            @NonNull String clientId,
            @NonNull String clientSecret,
            @NonNull String refreshToken,
            @NonNull LongSupplier clockMs) throws IOException {
        if (clientId.isEmpty() || clientSecret.isEmpty()) {
            throw new Cloud.AuthException("Google TV OAuth client is not configured");
        }
        synchronized (DEVICE_TOKENS) {
            CachedToken cached = DEVICE_TOKENS.get(refreshToken);
            if (cached != null && clockMs.getAsLong() < cached.expiresAtMs) {
                return cached.accessToken;
            }
        }
        TokenResponse refreshed = refreshAccessToken(http, tokenUrl, clientId, clientSecret, refreshToken);
        cacheAccessToken(refreshToken, refreshed.accessToken, refreshed.expiresInSec, clockMs);
        return refreshed.accessToken;
    }

    @VisibleForTesting
    static void invalidateDeviceAccessToken(@NonNull String refreshToken) {
        synchronized (DEVICE_TOKENS) {
            DEVICE_TOKENS.remove(refreshToken);
        }
    }

    @VisibleForTesting
    static void clearDeviceTokenCache() {
        synchronized (DEVICE_TOKENS) {
            DEVICE_TOKENS.clear();
        }
    }

    @Nullable
    private static JsonObject parseJsonObject(@NonNull String raw) {
        if (raw.trim().isEmpty()) {
            return null;
        }
        try {
            JsonElement parsed = JsonParser.parseString(raw);
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @Nullable
    private static String stringField(@Nullable JsonObject obj, @NonNull String field) {
        if (obj == null || !obj.has(field) || obj.get(field).isJsonNull()) {
            return null;
        }
        try {
            return obj.get(field).getAsString();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static long longField(@Nullable JsonObject obj, @NonNull String field, long fallback) {
        if (obj == null || !obj.has(field) || obj.get(field).isJsonNull()) {
            return fallback;
        }
        try {
            return obj.get(field).getAsLong();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    @NonNull
    private static String formatOAuthError(@NonNull String prefix, int code, @Nullable JsonObject json) {
        String error = stringField(json, "error");
        String desc = stringField(json, "error_description");
        StringBuilder sb = new StringBuilder(prefix).append(" HTTP ").append(code);
        if (error != null && !error.isEmpty()) {
            sb.append(" (").append(error).append(')');
        }
        if (desc != null && !desc.isEmpty()) {
            sb.append(": ").append(desc);
        }
        return sb.toString();
    }

    @Nullable
    private static String nonEmpty(@Nullable String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    /** Authenticated Drive REST caller supporting both Device Flow refresh tokens and Play Services tokens. */
    static final class Session {

        @Nullable
        private final Context app;
        @Nullable
        private final String email;
        @Nullable
        private final String refreshToken;
        private final OkHttpClient http;
        private final String tokenUrl;
        private final String clientId;
        private final String clientSecret;
        private final LongSupplier clockMs;
        @Nullable
        private String playServicesToken;

        Session(@NonNull Context app, @Nullable String email, @Nullable String refreshToken, @NonNull OkHttpClient http) {
            this(app.getApplicationContext(), email, nonEmpty(refreshToken), http, TOKEN_URL,
                    BuildConfig.GOOGLE_TV_CLIENT_ID, BuildConfig.GOOGLE_TV_CLIENT_SECRET, System::currentTimeMillis);
        }

        @VisibleForTesting
        Session(
                @Nullable Context app,
                @Nullable String email,
                @Nullable String refreshToken,
                @NonNull OkHttpClient http,
                @NonNull String tokenUrl,
                @NonNull String clientId,
                @NonNull String clientSecret,
                @NonNull LongSupplier clockMs) {
            this.app = app;
            this.email = email;
            this.refreshToken = nonEmpty(refreshToken);
            this.http = http;
            this.tokenUrl = tokenUrl;
            this.clientId = clientId;
            this.clientSecret = clientSecret;
            this.clockMs = clockMs;
        }

        boolean isDeviceFlow() {
            return refreshToken != null;
        }

        @Nullable
        String email() {
            return email;
        }

        Response call(@NonNull Request.Builder request) throws IOException {
            String used = accessToken();
            Response response = Cloud.send(http, request.header("Authorization", "Bearer " + used).build());
            if (response.code() != 401) {
                return response;
            }
            response.close();
            invalidate(used);
            return Cloud.send(http, request.header("Authorization", "Bearer " + accessToken()).build());
        }

        private String accessToken() throws IOException {
            if (refreshToken != null) {
                return getDeviceAccessToken(http, tokenUrl, clientId, clientSecret, refreshToken, clockMs);
            }
            if (app != null && shouldUseDeviceFlow(app)) {
                throw new Cloud.AuthException("Google Drive requires unified sign-in: connect again");
            }
            if (playServicesToken != null) {
                return playServicesToken;
            }
            if (app == null) {
                throw new Cloud.AuthException("Google account context is missing");
            }
            AuthorizationResult result;
            try {
                result = Tasks.await(authorizePlayServices(app, email, SCOPE_FILE), 30, TimeUnit.SECONDS);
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
            return playServicesToken = result.getAccessToken();
        }

        private void invalidate(@NonNull String used) throws InterruptedIOException {
            if (refreshToken != null) {
                invalidateDeviceAccessToken(refreshToken);
                return;
            }
            playServicesToken = null;
            if (app == null) {
                return;
            }
            try {
                Tasks.await(Identity.getAuthorizationClient(app)
                        .clearToken(ClearTokenRequest.builder().setToken(used).build()), 10, TimeUnit.SECONDS);
            } catch (ExecutionException | TimeoutException ignored) {
                // retry gets 401 again and turns into AuthException
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("Interrupted");
            }
        }
    }

    static final class DeviceCode {
        final String deviceCode;
        final String userCode;
        final String verificationUrl;
        final long expiresInSec;
        final long intervalSec;

        DeviceCode(String deviceCode, String userCode, String verificationUrl, long expiresInSec, long intervalSec) {
            this.deviceCode = deviceCode;
            this.userCode = userCode;
            this.verificationUrl = verificationUrl;
            this.expiresInSec = expiresInSec;
            this.intervalSec = intervalSec;
        }
    }

    enum PollStatus {
        PENDING,
        SLOW_DOWN,
        DENIED,
        EXPIRED,
        SUCCESS
    }

    static final class PollResult {
        final PollStatus status;
        @Nullable
        final String accessToken;
        @Nullable
        final String refreshToken;
        final long expiresInSec;

        private PollResult(
                PollStatus status,
                @Nullable String accessToken,
                @Nullable String refreshToken,
                long expiresInSec) {
            this.status = status;
            this.accessToken = accessToken;
            this.refreshToken = refreshToken;
            this.expiresInSec = expiresInSec;
        }

        static PollResult pending() {
            return new PollResult(PollStatus.PENDING, null, null, 0);
        }

        static PollResult slowDown() {
            return new PollResult(PollStatus.SLOW_DOWN, null, null, 0);
        }

        static PollResult denied() {
            return new PollResult(PollStatus.DENIED, null, null, 0);
        }

        static PollResult expired() {
            return new PollResult(PollStatus.EXPIRED, null, null, 0);
        }
    }

    static final class TokenResponse {
        final String accessToken;
        final long expiresInSec;

        TokenResponse(String accessToken, long expiresInSec) {
            this.accessToken = accessToken;
            this.expiresInSec = expiresInSec;
        }
    }

    private static final class CachedToken {
        final String accessToken;
        final long expiresAtMs;

        CachedToken(String accessToken, long expiresAtMs) {
            this.accessToken = accessToken;
            this.expiresAtMs = expiresAtMs;
        }
    }
}
