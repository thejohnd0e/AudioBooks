package link.intertop.audiobooks.smb;

/** Folder entries for the tests of other packages. */
public final class SmbEntries {
    private SmbEntries() {
    }

    public static SmbSession.Entry folder(String name) {
        return new SmbSession.Entry(name, true, 0, false);
    }

    public static SmbSession.Entry link(String name) {
        return new SmbSession.Entry(name, true, 0, true);
    }

    public static SmbSession.Entry file(String name) {
        return new SmbSession.Entry(name, false, 0, false);
    }
}
