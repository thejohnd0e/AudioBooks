package link.intertop.audiobooks.update;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Where a new version of the app is published and how GitHub says so; pure Java, so the parsing is tested on the JVM.
 * The only place is the project's own GitHub releases.
 */
public final class UpdateSources {

    /** Redirects to {@code …/releases/tag/<tag>} of the newest release (drafts and pre-releases excluded). */
    static final String GITHUB_LATEST = "https://github.com/thejohnd0e/AudioBooks/releases/latest";
    /** Every release, pre-releases included, newest first: the feed the «beta channel» reads. */
    static final String GITHUB_FEED = "https://github.com/thejohnd0e/AudioBooks/releases.atom";
    static final String GITHUB_DOWNLOAD = "https://github.com/thejohnd0e/AudioBooks/releases/download/";

    private static final Pattern TAG = Pattern.compile("/releases/tag/([^/?#]+)$");
    /** A version, with an optional pre-release suffix: 8.6.0, 8.6.0-beta1. */
    private static final Pattern VERSION = Pattern.compile("\\d+(?:\\.\\d+)*(?:-[A-Za-z0-9.]+)?");
    /** A release tag inside the releases feed: its entries link to {@code …/releases/tag/<tag>}. */
    private static final Pattern FEED_TAG = Pattern.compile("/releases/tag/([^\"'<>/?#\\s]+)");
    /** A line of {@code SHA256SUMS.txt}: the hash and the APK it belongs to. */
    private static final Pattern SUM = Pattern.compile("(?m)^([0-9a-fA-F]{64})\\s+\\*?(\\S+\\.apk)\\s*$");

    private UpdateSources() {
    }

    /** A published version: where its APK is and, when the source gives it, the APK's SHA-256 (lower case). */
    public static final class Release {
        @NonNull public final String version;
        @NonNull public final String apkUrl;
        @Nullable public final String sha256;

        Release(@NonNull String version, @NonNull String apkUrl, @Nullable String sha256) {
            this.version = version;
            this.apkUrl = apkUrl;
            this.sha256 = sha256 == null ? null : sha256.toLowerCase(Locale.ROOT);
        }

        @NonNull
        @Override
        public String toString() {
            return version + " " + apkUrl;
        }
    }

    /**
     * Compares dotted numeric versions ("7.10" > "7.9.1" > "7.9"); a part that is not a number counts as 0. A
     * pre-release suffix ("8.6.0-beta1") makes the version older than the same one without it ("8.6.0"), and
     * "-beta2" newer than "-beta1".
     */
    public static int compare(@NonNull String a, @NonNull String b) {
        String x = a.trim();
        String y = b.trim();
        int dx = x.indexOf('-');
        int dy = y.indexOf('-');
        int base = compareNumbers(dx < 0 ? x : x.substring(0, dx), dy < 0 ? y : y.substring(0, dy));
        if (base != 0) {
            return base;
        }
        if (dx < 0 || dy < 0) {
            return dx < 0 ? (dy < 0 ? 0 : 1) : -1; // the release is newer than its pre-release
        }
        return comparePreRelease(x.substring(dx + 1), y.substring(dy + 1));
    }

    private static int compareNumbers(String a, String b) {
        String[] x = a.split("\\.");
        String[] y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            long p = i < x.length ? number(x[i]) : 0;
            long q = i < y.length ? number(y[i]) : 0;
            if (p != q) {
                return p < q ? -1 : 1;
            }
        }
        return 0;
    }

    /** "beta1" against "beta2", "alpha1" against "beta1": the letters as text, then the number after them. */
    private static int comparePreRelease(String a, String b) {
        String la = a.replaceAll("[^A-Za-z]", "");
        String lb = b.replaceAll("[^A-Za-z]", "");
        int letters = la.compareToIgnoreCase(lb);
        if (letters != 0) {
            return letters < 0 ? -1 : 1;
        }
        return Long.compare(number(a.replaceAll("[^0-9]", "")), number(b.replaceAll("[^0-9]", "")));
    }

    private static long number(String part) {
        try {
            return Long.parseLong(part.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The release tag in the {@code Location} of {@link #GITHUB_LATEST}, or null. */
    @Nullable
    static String githubTag(@Nullable String location) {
        Matcher m = location == null ? null : TAG.matcher(location);
        return m != null && m.find() ? m.group(1) : null;
    }

    /** The tags of the versions {@code feed} lists (pre-releases too), the highest version first. */
    @NonNull
    static List<String> newestTags(@Nullable String feed) {
        List<String> tags = new ArrayList<>();
        Matcher m = FEED_TAG.matcher(feed == null ? "" : feed);
        while (m.find()) {
            String tag = m.group(1);
            if (versionOf(tag) != null && !tags.contains(tag)) {
                tags.add(tag);
            }
        }
        Collections.sort(tags, (a, b) -> compare(versionOf(b), versionOf(a)));
        return tags;
    }

    /** The version a tag names ("v7.9.1" → "7.9.1"), or null when it names none. */
    @Nullable
    static String versionOf(@NonNull String tag) {
        String v = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
        return VERSION.matcher(v).matches() ? v : null;
    }

    /** The release's APK from its {@code SHA256SUMS.txt}: the APK listed there with its hash; null when none is. */
    @Nullable
    static Release githubRelease(@NonNull String tag, @NonNull String version, @NonNull String sums) {
        Matcher m = SUM.matcher(sums);
        return m.find() ? new Release(version, GITHUB_DOWNLOAD + tag + "/" + m.group(2), m.group(1)) : null;
    }
}
