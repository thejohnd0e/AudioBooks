package link.intertop.audiobooks.util;

import android.os.Build;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.Serializable;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import link.intertop.audiobooks.BookRemovedException;
import link.intertop.audiobooks.BuildConfig;
import link.intertop.audiobooks.CookesExeption;
import link.intertop.audiobooks.search.Provider;
import org.jsoup.HttpStatusException;

/**
 * An error report the user may send with «Отправить отчёт» ({@link ReportSender}): what broke, where, and nothing about
 * the person. The window shows {@link #shown}, the same that leaves the device. Read by site/lib/reports.js.
 */
public final class ReportDraft implements Serializable {

    /** What broke: the chapters of a book, a page of a catalog, the whole app. */
    public static final String BOOK = "book";
    public static final String LIST = "list";
    public static final String CRASH = "crash";

    private static final String OWN = "link.intertop.audiobooks.";
    private static final int MAX_ERROR = 300;
    private static final int MAX_BODY = 12000;

    /** Texts of an error may name the user's files, servers and accounts. */
    private static final Pattern LOCAL_LINK = Pattern.compile("\\b(?:content|file|smb)://\\S+|\\\\\\\\\\S+");
    private static final Pattern PATH = Pattern.compile("/(?:storage|sdcard|mnt|data)/[^\\n]*?(?=: |[)\"]|\\n|$)");
    private static final Pattern LOGIN = Pattern.compile("//[^/\\s@]+@");
    private static final Pattern MAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)*\\.[a-zA-Z]{2,}\\b");
    private static final Pattern ADDRESS = Pattern.compile("\\b\\d{1,3}(?:\\.\\d{1,3}){3}(?::\\d+)?\\b");

    private static final Pattern CRASH_VERSION = Pattern.compile("(?m)^Version: (\\S+) \\((\\d+)\\)$");
    private static final Pattern CRASH_ERROR = Pattern.compile("(?m)^(?:EXCEPTION|Caused by): (.+)$");
    private static final Pattern FRAME = Pattern.compile("(?m)^\\s*at (?:[\\w.]+/)?(" + Pattern.quote(OWN) + "[^(\\s]+)\\(");

    public final String kind;
    /** The page that failed; empty for a crash, a file of the user's own and a network folder. */
    public final String url;
    public final String error;
    /** The app's own method nearest to the error, without the package; empty when there is none. */
    public final String place;
    public final String body;
    public final String version;
    public final int code;

    private ReportDraft(String kind, String url, String error, String place, String body, String version, int code) {
        this.kind = kind;
        this.url = url;
        this.error = error;
        this.place = place;
        this.body = body;
        this.version = version;
        this.code = code;
    }

    /** A report of {@code error}; null when a fix of the app would not help: no network, the site's refusal, a removed book. */
    @Nullable
    public static ReportDraft of(@NonNull String kind, @Nullable Throwable error, @Nullable String url) {
        Throwable e = error instanceof UncheckedIOException && error.getCause() != null ? error.getCause() : error;
        if (!isOurs(e)) {
            return null;
        }
        StringWriter text = new StringWriter();
        PrintWriter out = new PrintWriter(text);
        e.printStackTrace(out);
        out.flush();
        String body = clean(text.toString());
        String message = e.getMessage();
        // a list's address has a place for the page's number: the first page opens from the report
        return new ReportDraft(kind, url != null && Provider.ofUrl(url) != null ? url.replace("<page>", "1") : "",
                oneLine(e.getClass().getSimpleName() + (message == null ? "" : ": " + message)), placeOf(body),
                cut(body, MAX_BODY), BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE);
    }

    /**
     * The last crash of {@code log} ({@code App.getCrashFile}); null when there is none or a version wrote it that did
     * not name itself: it cannot be told what to fix.
     */
    @Nullable
    public static ReportDraft ofCrash(@NonNull String log) {
        int start = log.lastIndexOf("=== CRASH ");
        int end = start < 0 ? -1 : log.indexOf('\n', start); // the first line is the time of day: not sent
        if (end < 0) {
            return null;
        }
        String body = clean(log.substring(end + 1).trim());
        Matcher version = CRASH_VERSION.matcher(body);
        Matcher errors = CRASH_ERROR.matcher(body);
        String error = null;
        while (errors.find()) {
            error = errors.group(1); // the innermost cause: the outer ones only say which screen was opening
        }
        if (error == null || !version.find()) {
            return null;
        }
        int name = error.indexOf(':');
        String type = name < 0 ? error : error.substring(0, name);
        String message = name < 0 || error.endsWith(": null") ? "" : error.substring(name);
        return new ReportDraft(CRASH, "", oneLine(type.substring(type.lastIndexOf('.') + 1) + message), placeOf(body),
                cut(body, MAX_BODY), version.group(1), Integer.parseInt(version.group(2)));
    }

    /** Whether the error speaks of the app or of a site that changed, not of the network, the site's state or the storage. */
    static boolean isOurs(@Nullable Throwable e) {
        if (e == null || e instanceof CookesExeption || e instanceof BookRemovedException || StorageFull.is(e)) {
            return false;
        }
        if (e instanceof HttpStatusException) {
            int status = ((HttpStatusException) e).getStatusCode(); // an address the site no longer has
            return status == 400 || status == 404 || status == 405 || status == 410;
        }
        if (e instanceof IOException) {
            StackTraceElement[] trace = e.getStackTrace(); // a parser's own «not JSON», not a broken connection
            return e.getClass() == IOException.class && trace.length > 0 && trace[0].getClassName().startsWith(OWN);
        }
        return !(e instanceof java.util.concurrent.TimeoutException) && !(e instanceof InterruptedException);
    }

    @NonNull
    static String clean(@NonNull String text) {
        String clean = LOCAL_LINK.matcher(text).replaceAll("<file>");
        clean = PATH.matcher(clean).replaceAll("<file>");
        clean = LOGIN.matcher(clean).replaceAll("//");
        clean = MAIL.matcher(clean).replaceAll("<mail>");
        return ADDRESS.matcher(clean).replaceAll("<address>");
    }

    private static String placeOf(String trace) {
        Matcher frame = FRAME.matcher(trace);
        while (frame.find()) {
            String method = frame.group(1).substring(OWN.length());
            if (!method.contains("$$")) { // the compiler's own class has another name in every build
                return method.replaceAll("lambda\\$(\\w+)\\$\\d+.*", "$1");
            }
        }
        return "";
    }

    private static String oneLine(String text) {
        return cut(clean(text).replaceAll("\\s+", " ").trim(), MAX_ERROR);
    }

    private static String cut(String text, int limit) {
        return text.length() <= limit ? text : text.substring(0, limit);
    }

    static String android() {
        return Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")";
    }

    static String device() {
        String maker = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER;
        String model = Build.MODEL == null ? "" : Build.MODEL;
        return (model.regionMatches(true, 0, maker, 0, maker.length()) ? model : maker + " " + model).trim();
    }

    /** All that is sent, besides the user's own line, as the window shows it. */
    @NonNull
    public String shown() {
        return "ABooks++ " + version + " (" + code + ")\n" + device() + ", Android " + android() + "\n"
                + (url.isEmpty() ? "" : url + "\n") + "\n" + body;
    }

    @NonNull
    String json(@NonNull String note) {
        JsonObject json = new JsonObject();
        json.addProperty("kind", kind);
        json.addProperty("version", version);
        json.addProperty("code", code);
        json.addProperty("android", android());
        json.addProperty("device", device());
        json.addProperty("url", url);
        json.addProperty("error", error);
        json.addProperty("place", place);
        json.addProperty("note", note);
        json.addProperty("body", body);
        return json.toString();
    }
}
