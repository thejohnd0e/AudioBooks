package link.intertop.audiobooks.sync;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import org.junit.Before;
import org.junit.Test;

public class GoogleDriveTest {

    private static final MediaType JSON = MediaType.get("application/json; charset=UTF-8");
    private static final MediaType OCTET = MediaType.get("application/gzip");
    private static final String API = "https://drive.test/v3/";
    private static final String UPLOAD = "https://drive.test/upload/v3/files";
    private static final String TOKEN_URL = "https://oauth2.test/token";

    @Before
    public void resetCache() {
        GoogleDriveAuth.clearDeviceTokenCache();
        GoogleDriveAuth.cacheAccessToken("ref-token", "access-token", 3600L, System::currentTimeMillis);
    }

    @Test
    public void readOnEmptyDrive_returnsNullWithoutCreatingFolder() throws Exception {
        List<String> calls = new ArrayList<>();
        OkHttpClient http = new OkHttpClient.Builder()
                .addInterceptor(chain -> {
                    Request req = chain.request();
                    calls.add(req.method() + " " + req.url().encodedPath());
                    return jsonResponse(req, 200, "{\"files\":[]}");
                })
                .build();

        GoogleDrive drive = newDrive(http, null);
        assertNull(drive.read());
        assertEquals(1, calls.size());
        assertEquals("GET /v3/files", calls.get(0));
    }

    @Test
    public void writeCreatesFolderAndFile_thenPatchesAndReturnsConsistentTag() throws Exception {
        boolean[] folderCreated = new boolean[]{false};
        AtomicInteger fileListCalls = new AtomicInteger();
        byte[][] stored = new byte[1][];
        int[] version = new int[]{0};

        OkHttpClient http = new OkHttpClient.Builder()
                .addInterceptor(chain -> {
                    Request req = chain.request();
                    String path = req.url().encodedPath();
                    String method = req.method();
                    if ("GET".equals(method) && "/v3/files".equals(path)) {
                        String q = req.url().queryParameter("q");
                        if (q != null && q.contains("application/vnd.google-apps.folder")) {
                            return folderCreated[0]
                                    ? jsonResponse(req, 200, "{\"files\":[{\"id\":\"folder-1\"}]}")
                                    : jsonResponse(req, 200, "{\"files\":[]}");
                        }
                        int n = fileListCalls.incrementAndGet();
                        if (stored[0] == null || n == 2) {
                            // Simulate eventual consistency returning empty list on first tag() after create
                            return jsonResponse(req, 200, "{\"files\":[]}");
                        }
                        return jsonResponse(req, 200,
                                "{\"files\":[{\"id\":\"file-1\",\"version\":\"" + version[0] + "\"}]}");
                    }
                    if ("POST".equals(method) && "/v3/files".equals(path)) {
                        folderCreated[0] = true;
                        return jsonResponse(req, 200, "{\"id\":\"folder-1\"}");
                    }
                    if ("POST".equals(method) && "/upload/v3/files".equals(path)) {
                        stored[0] = readBody(req);
                        version[0] = 1;
                        return jsonResponse(req, 200, "{\"id\":\"file-1\",\"version\":\"1\"}");
                    }
                    if ("PATCH".equals(method) && "/upload/v3/files/file-1".equals(path)) {
                        stored[0] = readBody(req);
                        version[0] = 2;
                        return jsonResponse(req, 200, "{\"id\":\"file-1\",\"version\":\"2\"}");
                    }
                    if ("GET".equals(method) && "/v3/files/file-1".equals(path)) {
                        if ("media".equals(req.url().queryParameter("alt"))) {
                            return binaryResponse(req, stored[0]);
                        }
                        return jsonResponse(req, 200,
                                "{\"id\":\"file-1\",\"version\":\"" + version[0] + "\",\"trashed\":false}");
                    }
                    throw new IOException("Unexpected request: " + method + " " + req.url());
                })
                .build();

        GoogleDrive drive = newDrive(http, null);
        byte[] v1 = "payload-v1".getBytes(StandardCharsets.UTF_8);
        drive.write(v1);
        // Even if files.list temporarily lags, tag() falls back to files/{id}
        assertEquals("file-1/1", drive.tag());

        byte[] v2 = "payload-v2".getBytes(StandardCharsets.UTF_8);
        drive.write(v2);
        assertEquals("file-1/2", drive.tag());

        Cloud.Remote remote = drive.read();
        assertNotNull(remote);
        assertEquals("file-1/2", remote.tag);
        assertNotNull(remote.data);
        assertEquals(stored[0].length, remote.data.length);
    }

    @Test
    public void readMigratesLegacyAppDataIntoAudioBooksFolder() throws Exception {
        byte[] legacyBytes = "legacy-snapshot".getBytes(StandardCharsets.UTF_8);
        byte[][] uploadedBytes = new byte[1][];
        boolean[] created = new boolean[]{false};

        OkHttpClient http = new OkHttpClient.Builder()
                .addInterceptor(chain -> {
                    Request req = chain.request();
                    String path = req.url().encodedPath();
                    String method = req.method();
                    if ("GET".equals(method) && "/v3/files".equals(path)) {
                        String q = req.url().queryParameter("q");
                        if (q != null && q.contains("application/vnd.google-apps.folder")) {
                            return created[0]
                                    ? jsonResponse(req, 200, "{\"files\":[{\"id\":\"folder-1\"}]}")
                                    : jsonResponse(req, 200, "{\"files\":[]}");
                        }
                        return jsonResponse(req, 200, "{\"files\":[]}");
                    }
                    if ("POST".equals(method) && "/v3/files".equals(path)) {
                        created[0] = true;
                        return jsonResponse(req, 200, "{\"id\":\"folder-1\"}");
                    }
                    if ("POST".equals(method) && "/upload/v3/files".equals(path)) {
                        uploadedBytes[0] = readBody(req);
                        return jsonResponse(req, 200, "{\"id\":\"migrated-1\",\"version\":\"1\"}");
                    }
                    throw new IOException("Unexpected request: " + method + " " + req.url());
                })
                .build();

        GoogleDrive drive = newDrive(http, () -> legacyBytes);
        Cloud.Remote remote = drive.read();
        assertNotNull(remote);
        assertArrayEquals(legacyBytes, remote.data);
        assertEquals("migrated-1/1", remote.tag);
        assertNotNull(uploadedBytes[0]);
    }

    @Test
    public void writeRecoversWhenFolderOrFileReturns404() throws Exception {
        AtomicInteger createUploads = new AtomicInteger();
        AtomicInteger patchCalls = new AtomicInteger();

        OkHttpClient http = new OkHttpClient.Builder()
                .addInterceptor(chain -> {
                    Request req = chain.request();
                    String path = req.url().encodedPath();
                    String method = req.method();
                    if ("GET".equals(method) && "/v3/files".equals(path)) {
                        String q = req.url().queryParameter("q");
                        if (q != null && q.contains("application/vnd.google-apps.folder")) {
                            return jsonResponse(req, 200, "{\"files\":[{\"id\":\"folder-new\"}]}");
                        }
                        return jsonResponse(req, 200,
                                patchCalls.get() == 0
                                        ? "{\"files\":[{\"id\":\"stale-file\",\"version\":\"1\"}]}"
                                        : "{\"files\":[]}");
                    }
                    if ("PATCH".equals(method) && "/upload/v3/files/stale-file".equals(path)) {
                        patchCalls.incrementAndGet();
                        return jsonResponse(req, 404, "{\"error\":{\"message\":\"not found\"}}");
                    }
                    if ("POST".equals(method) && "/upload/v3/files".equals(path)) {
                        int n = createUploads.incrementAndGet();
                        if (n == 1) {
                            return jsonResponse(req, 404, "{\"error\":{\"message\":\"folder gone\"}}");
                        }
                        return jsonResponse(req, 200, "{\"id\":\"fresh-file\",\"version\":\"1\"}");
                    }
                    throw new IOException("Unexpected request: " + method + " " + req.url());
                })
                .build();

        GoogleDrive drive = newDrive(http, null);
        drive.write("hello".getBytes(StandardCharsets.UTF_8));
        assertEquals(1, patchCalls.get());
        assertEquals(2, createUploads.get());
    }

    private static GoogleDrive newDrive(OkHttpClient http, GoogleDrive.LegacyReader legacyReader) {
        GoogleDriveAuth.Session session = new GoogleDriveAuth.Session(
                null, "user@example.com", "ref-token", http, TOKEN_URL, "cid", "csec", System::currentTimeMillis);
        return new GoogleDrive(http, session, API, UPLOAD, legacyReader);
    }

    private static byte[] readBody(Request req) throws IOException {
        Buffer buffer = new Buffer();
        if (req.body() != null) {
            req.body().writeTo(buffer);
        }
        return buffer.readByteArray();
    }

    private static Response jsonResponse(Request req, int code, String json) {
        return new Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(code == 200 ? "OK" : "ERR")
                .body(ResponseBody.create(json, JSON))
                .build();
    }

    private static Response binaryResponse(Request req, byte[] data) {
        return new Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(ResponseBody.create(data, OCTET))
                .build();
    }
}
