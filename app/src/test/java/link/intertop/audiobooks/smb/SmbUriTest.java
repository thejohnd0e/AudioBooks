package link.intertop.audiobooks.smb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SmbUriTest {
    private static final String PATH = "ABOOKS/Иванов & Ко/100% #1? {Чтец}/01+02 x.mp3";

    @Test
    public void aFileAddressGivesItsPathBack() {
        String url = SmbUri.file("s01", PATH);
        assertTrue(SmbUri.isFile(url));
        assertFalse(SmbUri.isBook(url));
        assertTrue(url, url.matches("smb://s01/[A-Za-z0-9%/._~-]+"));
        assertEquals("s01", SmbUri.idOf(url));
        assertEquals(PATH, SmbUri.pathOf(url));
    }

    @Test
    public void aBookAddressGivesItsFolderAndScopeBack() {
        for (SmbUri.Scope scope : SmbUri.Scope.values()) {
            for (String path : new String[]{PATH, "", "one"}) {
                String url = SmbUri.book("s01", path, scope);
                assertTrue(SmbUri.isBook(url));
                assertTrue(url.contains("/imported/"));
                assertEquals("s01", SmbUri.idOf(url));
                assertEquals(path, SmbUri.pathOf(url));
                assertEquals(scope, SmbUri.scopeOf(url));
            }
        }
    }

    @Test
    public void addressesAsPeopleWriteThem() {
        for (String text : new String[]{"\\\\nas\\Media\\My Books\\", "smb://nas/Media/My Books", "nas/Media/My Books",
                " //nas//Media/My Books "}) {
            SmbShare share = SmbShare.parse(text, " me ", " p ", null);
            assertEquals(text, "\\\\nas\\Media\\My Books", share.address());
            assertEquals("My Books", share.title());
            assertEquals("me", share.user);
            assertEquals(" p ", share.password);
        }
        for (String text : new String[]{"", "nas", "\\\\nas\\", "nas/Media/../x", "me@nas/Media"}) {
            assertNull(text, SmbShare.parse(text, "", "", null));
        }
    }

    @Test
    public void theIdComesFromServerAndShareAndOutlivesAnEdit() {
        String id = SmbShare.parse("NAS/Media/a", "", "", null).id;
        assertEquals(id, SmbShare.parse("nas/media/b", "x", "y", null).id);
        assertNotEquals(id, SmbShare.parse("nas/other", "", "", null).id);
        assertEquals(id, SmbShare.parse("10.0.0.2/media", "", "", id).id);
    }

    @Test
    public void onlyNetworkTroubleIsWaitedOut() {
        assertEquals(SmbFailure.Kind.LOGIN, SmbFailure.kindOf("STATUS_LOGON_FAILURE"));
        assertEquals(SmbFailure.Kind.MISSING, SmbFailure.kindOf("STATUS_OBJECT_NAME_NOT_FOUND"));
        assertEquals(SmbFailure.Kind.UNREACHABLE, SmbFailure.kindOf("STATUS_IO_TIMEOUT"));
        assertFalse(new SmbFailure(SmbFailure.Kind.LOGIN, null).mayPass());
        assertTrue(SmbFailure.of(new RuntimeException(new java.net.UnknownHostException())).mayPass());
    }
}
