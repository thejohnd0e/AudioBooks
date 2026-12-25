package link.intertop.audiobooks.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.Before;
import org.junit.Test;

public class GoogleDriveAuthTest {

    private static final MediaType JSON = MediaType.get("application/json; charset=UTF-8");
    private static final String DEVICE_URL = "https://oauth2.test/device/code";
    private static final String TOKEN_URL = "https://oauth2.test/token";

    @Before
    public void resetCache() {
        GoogleDriveAuth.clearDeviceTokenCache();
    }

    @Test
    public void formatVerificationUrl_stripsSchemeAndWww() {
        assertEquals("google.com/device", GoogleDriveAuth.formatVerificationUrl("https://www.google.com/device"));
        assertEquals("google.com/device", GoogleDriveAuth.formatVerificationUrl("https://google.com/device"));
        assertEquals("google.com/device", GoogleDriveAuth.formatVerificationUrl(""));
    }

    @Test
    public void requestDeviceCode_parsesFieldsAndClampsInterval() throws Exception {
        OkHttpClient http = clientWithResponses(
                jsonResponse(200, "{"
                        + "\"device_code\":\"dev-123\","
                        + "\"user_code\":\"ABC-DEF-GHI\","
                        + "\"verification_url\":\"https://www.google.com/device\","
                        + "\"expires_in\":1800,"
                        + "\"interval\":2"
                        + "}"));

        GoogleDriveAuth.DeviceCode code = GoogleDriveAuth.requestDeviceCode(
                http, DEVICE_URL, "tv-client-id", GoogleDriveAuth.SCOPE_FILE);
        assertEquals("dev-123", code.deviceCode);
        assertEquals("ABC-DEF-GHI", code.userCode);
        assertEquals("https://www.google.com/device", code.verificationUrl);
        assertEquals(1800L, code.expiresInSec);
        assertEquals(5L, code.intervalSec);
    }

    @Test
    public void pollDeviceTokenOnce_handlesAllOAuthStates() throws Exception {
        OkHttpClient http = clientWithResponses(
                jsonResponse(428, "{\"error\":\"authorization_pending\"}"),
                jsonResponse(400, "{\"error\":\"authorization_pending\"}"),
                jsonResponse(400, "{\"error\":\"slow_down\"}"),
                jsonResponse(400, "{\"error\":\"access_denied\"}"),
                jsonResponse(400, "{\"error\":\"expired_token\"}"),
                jsonResponse(200, "{"
                        + "\"access_token\":\"acc-1\","
                        + "\"refresh_token\":\"ref-1\","
                        + "\"expires_in\":3600"
                        + "}"));

        assertEquals(GoogleDriveAuth.PollStatus.PENDING,
                GoogleDriveAuth.pollDeviceTokenOnce(http, TOKEN_URL, "cid", "csec", "dev").status);
        assertEquals(GoogleDriveAuth.PollStatus.PENDING,
                GoogleDriveAuth.pollDeviceTokenOnce(http, TOKEN_URL, "cid", "csec", "dev").status);
        assertEquals(GoogleDriveAuth.PollStatus.SLOW_DOWN,
                GoogleDriveAuth.pollDeviceTokenOnce(http, TOKEN_URL, "cid", "csec", "dev").status);
        assertEquals(GoogleDriveAuth.PollStatus.DENIED,
                GoogleDriveAuth.pollDeviceTokenOnce(http, TOKEN_URL, "cid", "csec", "dev").status);
        assertEquals(GoogleDriveAuth.PollStatus.EXPIRED,
                GoogleDriveAuth.pollDeviceTokenOnce(http, TOKEN_URL, "cid", "csec", "dev").status);

        GoogleDriveAuth.PollResult ok = GoogleDriveAuth.pollDeviceTokenOnce(http, TOKEN_URL, "cid", "csec", "dev");
        assertEquals(GoogleDriveAuth.PollStatus.SUCCESS, ok.status);
        assertEquals("acc-1", ok.accessToken);
        assertEquals("ref-1", ok.refreshToken);
        assertEquals(3600L, ok.expiresInSec);
    }

    @Test
    public void getDeviceAccessToken_cachesRefreshesInvalidatesAndDetectsRevocation() throws Exception {
        AtomicLong nowMs = new AtomicLong(1_000_000L);
        AtomicInteger calls = new AtomicInteger();
        OkHttpClient http = new OkHttpClient.Builder()
                .addInterceptor(chain -> {
                    int n = calls.incrementAndGet();
                    Request req = chain.request();
                    if (req.url().toString().equals(TOKEN_URL)) {
                        if (n == 1) {
                            return response(req, 200, "{\"access_token\":\"tok-1\",\"expires_in\":300}");
                        }
                        if (n == 2) {
                            return response(req, 200, "{\"access_token\":\"tok-2\",\"expires_in\":300}");
                        }
                        if (n == 4) {
                            return response(req, 200, "{\"access_token\":\"tok-3\",\"expires_in\":300}");
                        }
                        return response(req, 400, "{\"error\":\"invalid_grant\"}");
                    }
                    if (n == 3) {
                        assertEquals("Bearer tok-2", req.header("Authorization"));
                        return response(req, 401, "{\"error\":{\"message\":\"expired\"}}");
                    }
                    assertEquals("Bearer tok-3", req.header("Authorization"));
                    return response(req, 200, "{\"ok\":true}");
                })
                .build();

        String t1 = GoogleDriveAuth.getDeviceAccessToken(http, TOKEN_URL, "cid", "csec", "ref-abc", nowMs::get);
        assertEquals("tok-1", t1);
        assertEquals(1, calls.get());

        // Still fresh (safety margin 60s on 300s -> valid for 240s)
        nowMs.addAndGet(100_000L);
        assertEquals("tok-1", GoogleDriveAuth.getDeviceAccessToken(http, TOKEN_URL, "cid", "csec", "ref-abc", nowMs::get));
        assertEquals(1, calls.get());

        // Past expiry window -> refreshes
        nowMs.addAndGet(200_000L);
        assertEquals("tok-2", GoogleDriveAuth.getDeviceAccessToken(http, TOKEN_URL, "cid", "csec", "ref-abc", nowMs::get));
        assertEquals(2, calls.get());

        // Session handles 401 by invalidating cache, refreshing to tok-3, and retrying once
        GoogleDriveAuth.Session session = new GoogleDriveAuth.Session(
                null, "user@example.com", "ref-abc", http, TOKEN_URL, "cid", "csec", nowMs::get);
        try (Response res = session.call(new Request.Builder().url("https://drive.test/v3/files"))) {
            assertEquals(200, res.code());
        }

        // Revoked refresh token throws AuthException
        GoogleDriveAuth.invalidateDeviceAccessToken("ref-abc");
        try {
            GoogleDriveAuth.getDeviceAccessToken(http, TOKEN_URL, "cid", "csec", "ref-abc", nowMs::get);
            fail("Expected Cloud.AuthException on invalid_grant");
        } catch (Cloud.AuthException expected) {
            assertNull(expected.getCause());
        }
    }

    private static OkHttpClient clientWithResponses(ResponseSpec... specs) {
        Queue<ResponseSpec> queue = new ArrayDeque<>();
        java.util.Collections.addAll(queue, specs);
        return new OkHttpClient.Builder()
                .addInterceptor(chain -> {
                    ResponseSpec next = queue.poll();
                    if (next == null) {
                        throw new IOException("Unexpected HTTP call: " + chain.request().url());
                    }
                    return response(chain.request(), next.code, next.body);
                })
                .build();
    }

    private static ResponseSpec jsonResponse(int code, String body) {
        return new ResponseSpec(code, body);
    }

    private static Response response(Request request, int code, String body) {
        return new Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(code == 200 ? "OK" : "ERR")
                .body(ResponseBody.create(body, JSON))
                .build();
    }

    private static final class ResponseSpec {
        final int code;
        final String body;

        ResponseSpec(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }
}
