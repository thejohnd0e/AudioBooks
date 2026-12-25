package link.intertop.audiobooks.reviews;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared package-private helpers for formatting dates, URL encoding, and reading optional JSON fields.
 */
public final class ReviewTextUtil {

    private static final Pattern ISO_DATE_PREFIX = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})");
    private static final Pattern MULTI_NEWLINE = Pattern.compile("\\n{3,}");

    private ReviewTextUtil() {
    }

    @NonNull
    static String urlEncode(@NonNull String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }

    /** Formats ISO-like "2024-03-19T..." or "2024-03-19 14:22:10" into "19.03.2024". */
    @NonNull
    static String formatDate(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        Matcher m = ISO_DATE_PREFIX.matcher(trimmed);
        if (m.find()) {
            return m.group(3) + "." + m.group(2) + "." + m.group(1);
        }
        return trimmed;
    }

    @NonNull
    static String normalizeParagraphs(@Nullable String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        normalized = MULTI_NEWLINE.matcher(normalized).replaceAll("\n\n");
        return normalized.trim();
    }

    @Nullable
    static String optString(@Nullable JsonObject obj, @NonNull String key) {
        if (obj == null || !obj.has(key)) {
            return null;
        }
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return null;
        }
        return el.getAsString();
    }

    static int optInt(@Nullable JsonObject obj, @NonNull String key, int fallback) {
        if (obj == null || !obj.has(key)) {
            return fallback;
        }
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return el.getAsInt();
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    static long optLong(@Nullable JsonObject obj, @NonNull String key, long fallback) {
        if (obj == null || !obj.has(key)) {
            return fallback;
        }
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return el.getAsLong();
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @Nullable
    static Double optDouble(@Nullable JsonObject obj, @NonNull String key) {
        if (obj == null || !obj.has(key)) {
            return null;
        }
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return null;
        }
        try {
            return el.getAsDouble();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Nullable
    static Double optDoubleOrFirst(@Nullable JsonObject obj, @NonNull String key) {
        if (obj == null || !obj.has(key)) {
            return null;
        }
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) {
            return null;
        }
        if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            if (arr.size() == 0) {
                return null;
            }
            el = arr.get(0);
        }
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return null;
        }
        try {
            return el.getAsDouble();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @NonNull
    public static Map<String, String> parseCookieHeader(@Nullable String cookieHeader) {
        Map<String, String> cookies = new LinkedHashMap<>();
        if (cookieHeader == null || cookieHeader.trim().isEmpty()) {
            return cookies;
        }
        for (String pair : cookieHeader.split(";")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String name = pair.substring(0, eq).trim();
            String value = pair.substring(eq + 1).trim();
            if (!name.isEmpty()) {
                cookies.put(name, value);
            }
        }
        return cookies;
    }

    static boolean optBoolean(@Nullable JsonObject obj, @NonNull String key, boolean fallback) {
        if (obj == null || !obj.has(key)) {
            return fallback;
        }
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return fallback;
        }
        return el.getAsBoolean();
    }
}
