package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import javax.net.ssl.SSLHandshakeException;
import link.intertop.audiobooks.BookRemovedException;
import link.intertop.audiobooks.BuildConfig;
import link.intertop.audiobooks.CookesExeption;
import link.intertop.audiobooks.search.ProviderPage;
import link.intertop.audiobooks.source.SoundRefusedException;
import org.jsoup.HttpStatusException;
import org.junit.Test;

public class ReportDraftTest {

    private static final String BOOK_URL = "https://akniga.org/king-stiven-ono";

    private static ReportDraft book(Throwable e) {
        return ReportDraft.of(ReportDraft.BOOK, e, BOOK_URL);
    }

    @Test
    public void aSiteThatChangedAndABugAreReported() {
        assertNotNull(book(new IllegalStateException("no playable chapters")));
        assertNotNull(book(new SoundRefusedException("akniga gives no sound for this book")));
        assertNotNull(book(new NullPointerException()));
        assertNotNull(book(new HttpStatusException("HTTP error fetching URL", 404, BOOK_URL)));
        assertNotNull(book(new IOException("not JSON: " + BOOK_URL))); // thrown by the app's own code, as this test is
        assertNotNull(book(new UncheckedIOException(new IOException("not JSON"))));
    }

    @Test
    public void theNetworkTheSitesRefusalAndARemovedBookAreNot() {
        assertNull(book(null));
        assertNull(book(new UnknownHostException("akniga.org")));
        assertNull(book(new SocketTimeoutException("timeout")));
        assertNull(book(new SSLHandshakeException("reset")));
        assertNull(book(new UncheckedIOException(new SocketTimeoutException("timeout"))));
        assertNull(book(new CookesExeption(BOOK_URL)));
        assertNull(book(new BookRemovedException("removed")));
        assertNull(book(new java.util.concurrent.TimeoutException()));
        for (int status : new int[]{403, 429, 451, 500, 503}) {
            assertNull("" + status, book(new HttpStatusException("HTTP error fetching URL", status, BOOK_URL)));
        }
        IOException broken = new IOException("unexpected end of stream");
        broken.setStackTrace(new StackTraceElement[]{new StackTraceElement("okio.RealSource", "read", "a.kt", 1)});
        assertNull(book(broken));
    }

    @Test
    public void thePageKeepsItsError() {
        IllegalStateException e = new IllegalStateException("no rows");
        ProviderPage<String> page = ProviderPage.failed(e);
        assertEquals(e, page.error);
        assertEquals(e, page.<Integer>asFailure().error);
        assertNull(ProviderPage.empty().error);
    }

    @Test
    public void saysWhereItHappened() {
        ReportDraft draft = book(new IllegalStateException("no playable\n chapters"));
        assertEquals("IllegalStateException: no playable chapters", draft.error);
        assertEquals("util.ReportDraftTest.saysWhereItHappened", draft.place);
        assertEquals(BOOK_URL, draft.url);
        assertEquals(BuildConfig.VERSION_CODE, draft.code);
        assertEquals("https://akniga.org/index/page1/",
                ReportDraft.of(ReportDraft.LIST, new IllegalStateException(), "https://akniga.org/index/page<page>/").url);
    }

    @Test
    public void theUsersOwnFilesAndServersStayAtHome() {
        assertEquals("", ReportDraft.of(ReportDraft.BOOK, new IllegalStateException(), "smb://nas/BOOKS/a").url);
        assertEquals("", ReportDraft.of(ReportDraft.BOOK, new IllegalStateException(), "content://media/12").url);
        assertEquals("E: <file>: open failed: ENOENT",
                ReportDraft.clean("E: /storage/emulated/0/Мои книги/01 глава.mp3: open failed: ENOENT"));
        assertEquals("(<file>)", ReportDraft.clean("(/data/user/0/link.intertop.audiobooks/files/a b.txt)"));
        assertEquals("<file> and <file>", ReportDraft.clean("smb://nas/BOOKS/x and content://media/external/12"));
        assertEquals("at <file>", ReportDraft.clean("at \\\\NAS\\BOOKS"));
        assertEquals("connect <address> via <address>", ReportDraft.clean("connect 192.168.0.12:9115 via 10.0.0.1"));
        assertEquals("https://site.ru/a", ReportDraft.clean("https://ivan:secret@site.ru/a"));
        assertEquals("for <mail>", ReportDraft.clean("for ivan.petrov@mail.ru"));
        String plain = "java.lang.Object@1f2e3d not JSON: https://akniga.org/a-1.2 8.9.38";
        assertEquals(plain, ReportDraft.clean(plain));
    }

    private static final String CRASH = "=== CRASH Sat Dec 26 10:00:00 GMT+03:00 2026 ===\n"
            + "Version: 8.9.38-beta13 (315)\nScreen: MainActivity\nMemory: used 1MB / free 2MB / max 3MB\n"
            + "EXCEPTION: java.lang.RuntimeException: Unable to start activity\n"
            + "    at android.app.ActivityThread.performLaunchActivity(ActivityThread.java:3)\n"
            + "Caused by: java.lang.NullPointerException: null\n"
            + "    at link.intertop.audiobooks.fragment.BooksFragment$$ExternalSyntheticLambda3.run(Unknown Source:4)\n"
            + "    at link.intertop.audiobooks.fragment.BooksFragment.lambda$updateEmpty$12$link-intertop-audiobooks-fragment-BooksFragment(BooksFragment.java:7)\n\n";

    @Test
    public void theLastCrashIsReadWithItsOwnVersion() {
        ReportDraft draft = ReportDraft.ofCrash(CRASH.replace("315", "300").replace("NullPointer", "Old") + CRASH);
        assertEquals("NullPointerException", draft.error);
        assertEquals("fragment.BooksFragment.updateEmpty", draft.place);
        assertEquals("8.9.38-beta13", draft.version);
        assertEquals(315, draft.code);
        assertFalse(draft.body.contains("GMT"));
        assertFalse(draft.body.contains("Old"));
        assertTrue(draft.body.startsWith("Version: "));
    }

    @Test
    public void aCrashOfAVersionThatDidNotNameItselfIsLeft() {
        assertNull(ReportDraft.ofCrash(""));
        assertNull(ReportDraft.ofCrash("=== CRASH Sat"));
        assertNull(ReportDraft.ofCrash(CRASH.replaceAll("Version: .*\n", "")));
        assertNull(ReportDraft.ofCrash(CRASH + CRASH.replaceAll("Version: .*\n", "")));
    }

    @Test
    public void whatIsShownIsWhatIsSent() {
        ReportDraft draft = book(new IllegalStateException("no playable chapters"));
        JsonObject json = JsonParser.parseString(draft.json("нажал «Слушать»")).getAsJsonObject();
        assertEquals("нажал «Слушать»", json.remove("note").getAsString());
        assertEquals("book", json.remove("kind").getAsString());
        for (String field : json.keySet()) {
            String value = json.get(field).getAsString();
            assertTrue(field + ": " + value, field.equals("place") || draft.shown().contains(value)
                    || draft.shown().contains(value.replaceFirst("^\\w+: ", "")));
        }
    }
}
