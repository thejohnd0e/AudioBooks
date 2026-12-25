package link.intertop.audiobooks;

/** Bounds the chapter list while leaving room for the cover and for the rows around the list. */
public final class ChapterListSizing {
    private ChapterListSizing() { }

    /** @param othersHeight what the player's other rows take: the seek bar and the buttons stay on the screen */
    public static int maxHeight(int availableHeight, int rowHeight, int othersHeight) {
        return Math.max(0, Math.min(Math.min(availableHeight / 2, rowHeight * 6), availableHeight - othersHeight));
    }
}
