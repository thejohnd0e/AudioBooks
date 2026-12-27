package link.intertop.audiobooks.net;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

import link.intertop.audiobooks.App;
import link.intertop.audiobooks.BuildConfig;
import link.intertop.audiobooks.policy.AuthorArticles;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import org.jsoup.Jsoup;

/**
 * Articles of the Russian Wikipedia by the page's number, whole and as plain text. What was read stays on the device: the
 * next time it opens at once, and without the network. Off the main thread only.
 */
public final class Wikipedia {

    private static final String TAG = "Wikipedia";
    private static final String HOST = "ru.wikipedia.org";
    /** Wikipedia asks a program to name itself, and turns away those that pretend to be a browser. */
    private static final String AGENT = "ABooks++/" + BuildConfig.VERSION_NAME;
    /** An older copy is read anew; without the network it still serves. */
    private static final long FRESH_MS = TimeUnit.DAYS.toMillis(60);
    /** Files kept, an article and a photo an author: some 30 MB at the most. */
    private static final int KEPT = 300;
    private static final long MAX_BYTES = 4 * 1024 * 1024;
    /** One of the widths Wikipedia keeps ready. */
    private static final int PHOTO_WIDTH = 500;

    /** The route that brought the last answer: TRUE the app's proxy, FALSE the device's own; null before the first. */
    private static volatile Boolean viaProxy;

    /** What is kept of an article. */
    @VisibleForTesting
    static final class Copy {
        String title;
        String text;
        /** Whose the photo is; null without one. */
        String credit;
        /** Its page on Wikimedia Commons. */
        String photoPage;
    }

    private Wikipedia() {
    }

    /** The page itself, for the source line. */
    @NonNull
    public static String url(int page) {
        return "https://" + HOST + "/?curid=" + page;
    }

    /** The article about {@code author}, from the device or read now. */
    @NonNull
    public static WikiArticle load(@NonNull Context context, @NonNull AuthorArticles.Author author) throws IOException {
        File dir = new File(context.getCacheDir(), "authors");
        File kept = new File(dir, author.page + ".json");
        File photo = new File(dir, author.page + ".jpg");
        Copy copy = read(kept);
        if (copy == null || System.currentTimeMillis() - kept.lastModified() > FRESH_MS) {
            try {
                copy = fetch(author, photo);
                write(kept, new Gson().toJson(copy).getBytes(StandardCharsets.UTF_8));
                prune(dir);
            } catch (IOException e) {
                if (copy == null) {
                    throw e;
                }
                Log.w(TAG, "the kept copy of " + author.page, e);
            }
        }
        WikiArticle article = new WikiArticle(copy.title, copy.text);
        if (article.isEmpty()) {
            throw new IOException("no text in " + author.page);
        }
        if (copy.credit != null && photo.exists()) {
            article.photo = photo;
            article.photoTime = photo.lastModified();
            article.photoCredit = copy.credit;
            article.photoPage = copy.photoPage;
        }
        return article;
    }

    private static Copy fetch(AuthorArticles.Author author, File photo) throws IOException {
        HttpUrl.Builder url = api().addQueryParameter("redirects", "1")
                .addQueryParameter("prop", author.photo ? "extracts|pageimages" : "extracts")
                .addQueryParameter("explaintext", "1").addQueryParameter("exsectionformat", "wiki")
                .addQueryParameter("pageids", String.valueOf(author.page));
        if (author.photo) {
            url.addQueryParameter("piprop", "name").addQueryParameter("pilicense", "free");
        }
        JsonObject page = page(new String(get(url.build()), StandardCharsets.UTF_8));
        Copy copy = new Copy();
        copy.title = text(page, "title");
        copy.text = text(page, "extract");
        if (copy.title == null || copy.text == null) {
            throw new IOException("no article " + author.page);
        }
        String image = text(page, "pageimage");
        if (image != null) {
            try { // the text stands without it
                photo(copy, image, photo);
            } catch (IOException e) {
                Log.w(TAG, "the photo of " + author.page, e);
            }
        }
        return copy;
    }

    /** Keeps the photo in {@code file}, if whose it is can be told: otherwise it can't be shown. */
    private static void photo(Copy copy, String image, File file) throws IOException {
        HttpUrl url = api().addQueryParameter("prop", "imageinfo").addQueryParameter("iiprop", "url|extmetadata")
                .addQueryParameter("iiurlwidth", String.valueOf(PHOTO_WIDTH))
                .addQueryParameter("iiextmetadatafilter", "Artist|LicenseShortName|NonFree")
                .addQueryParameter("titles", "File:" + image).build();
        JsonArray infos = page(new String(get(url), StandardCharsets.UTF_8)).getAsJsonArray("imageinfo");
        JsonObject info = infos == null || infos.isEmpty() ? null : infos.get(0).getAsJsonObject();
        String credit = info == null ? null : credit(info.getAsJsonObject("extmetadata"));
        String thumb = info == null ? null : text(info, "thumburl");
        HttpUrl from = thumb == null ? null : HttpUrl.parse(thumb);
        if (credit != null && from != null) {
            write(file, get(from));
            copy.credit = credit;
            copy.photoPage = text(info, "descriptionurl");
        }
    }

    /** "Сергей Бережной, CC BY-SA 2.5"; null for a picture that isn't free. */
    @VisibleForTesting
    @Nullable
    static String credit(@Nullable JsonObject metadata) {
        String license = value(metadata, "LicenseShortName");
        if (license == null || value(metadata, "NonFree") != null) {
            return null;
        }
        if (license.equalsIgnoreCase("Public domain")) {
            license = "общественное достояние";
        }
        String artist = value(metadata, "Artist");
        return artist == null || artist.length() > 80 ? license : artist + ", " + license;
    }

    @Nullable
    private static String value(@Nullable JsonObject metadata, String name) {
        JsonElement entry = metadata == null ? null : metadata.get(name);
        String html = entry == null || !entry.isJsonObject() ? null : text(entry.getAsJsonObject(), "value");
        String text = html == null ? "" : Jsoup.parse(html).text().trim();
        return text.isEmpty() ? null : text;
    }

    private static HttpUrl.Builder api() {
        return new HttpUrl.Builder().scheme("https").host(HOST).addPathSegments("w/api.php")
                .addQueryParameter("action", "query").addQueryParameter("format", "json")
                .addQueryParameter("formatversion", "2");
    }

    /** The only page of an answer. */
    @VisibleForTesting
    @NonNull
    static JsonObject page(@NonNull String json) throws IOException {
        try {
            JsonObject query = JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("query");
            JsonArray pages = query == null ? null : query.getAsJsonArray("pages");
            if (pages != null && !pages.isEmpty()) {
                return pages.get(0).getAsJsonObject();
            }
        } catch (JsonParseException | IllegalStateException | ClassCastException e) {
            throw new IOException("not an answer of the API", e);
        }
        throw new IOException("an answer without pages");
    }

    @Nullable
    private static String text(JsonObject object, String name) {
        JsonElement value = object.get(name);
        return value == null || !value.isJsonPrimitive() ? null : value.getAsString();
    }

    // ---------------------------------------------------------------- the network

    /** Wikipedia is no source, so no setting sends it direct: the device's own way first, then the app's proxy. */
    private static byte[] get(HttpUrl url) throws IOException {
        if (!AppProxy.proxyUsable()) {
            return get(App.getOkHttpClient(), url);
        }
        boolean proxy = Boolean.TRUE.equals(viaProxy);
        byte[] answer;
        try {
            return get(client(proxy), url);
        } catch (IOException e) {
            Log.w(TAG, (proxy ? "through the proxy " : "direct ") + url.host(), e);
            answer = get(client(!proxy), url);
        }
        viaProxy = !proxy;
        return answer;
    }

    private static OkHttpClient client(boolean proxy) {
        return proxy ? App.getOkHttpClient() : AppProxy.deviceClient(App.getOkHttpClient());
    }

    private static byte[] get(OkHttpClient client, HttpUrl url) throws IOException {
        Request request = new Request.Builder().url(url).header("User-Agent", AGENT).build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("HTTP " + response.code() + " of " + url.host());
            }
            if (response.body().source().request(MAX_BYTES + 1)) {
                throw new IOException("too large: " + url.host());
            }
            return response.body().bytes();
        }
    }

    // ---------------------------------------------------------------- the copies

    @Nullable
    private static Copy read(File file) {
        if (!file.exists()) {
            return null;
        }
        try (Reader in = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            Copy copy = new Gson().fromJson(in, Copy.class);
            return copy == null || copy.title == null || copy.text == null ? null : copy;
        } catch (IOException | JsonParseException e) {
            Log.w(TAG, file.getName(), e);
            return null;
        }
    }

    private static void write(File file, byte[] bytes) throws IOException {
        File dir = file.getParentFile();
        if (dir == null || !dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
            throw new IOException("no folder for " + file.getName());
        }
        File part = File.createTempFile("new", null, dir); // two screens may read one author at a time
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(bytes);
        }
        if (!part.renameTo(file)) {
            part.delete();
            throw new IOException("not kept: " + file.getName());
        }
    }

    /** The longest unread go first. */
    private static void prune(File dir) {
        File[] files = dir.listFiles();
        if (files == null || files.length <= KEPT) {
            return;
        }
        Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < files.length - KEPT; i++) {
            files[i].delete();
        }
    }
}
