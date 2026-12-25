package link.intertop.audiobooks.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import org.junit.Test;

public class StorageFullTest {

    /** A file write that found no space, as Android words it, also wrapped by the code that made it. */
    @Test
    public void aWriteWithNoSpaceIsAFullStorage() {
        IOException full = new IOException("write failed: ENOSPC (No space left on device)");
        assertTrue(StorageFull.is(full));
        assertTrue(StorageFull.is(new RuntimeException(new IllegalStateException(full))));
    }

    /** Any other failure still closes the app as before: it is a bug to see. */
    @Test
    public void otherFailuresAreNot() {
        assertFalse(StorageFull.is(null));
        assertFalse(StorageFull.is(new IOException("connection reset")));
        assertFalse(StorageFull.is(new NullPointerException()));
        assertFalse(StorageFull.is(new RuntimeException("ENOSPC"))); // a word in a message is not a write
    }
}
