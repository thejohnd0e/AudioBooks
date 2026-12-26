package link.intertop.audiobooks.util;

/** How the three parts of the player's whole-book time stand on a screen of any width. Pure. */
public final class BookTimeRows {

    /** The time behind, the percent and the time left on one line. */
    public static final int ONE = 1;
    /** The percent under the two times. */
    public static final int TWO = 2;
    /** The time behind above, the percent with the time left under it: a narrow screen or large letters. */
    public static final int STACKED = 3;

    private BookTimeRows() {
    }

    /**
     * @param played,middle,left the widths of the parts at their widest; the middle one stands in the middle of
     *                           {@code room}, whatever is beside it
     * @param gap                the least space between two parts
     */
    public static int of(float played, float middle, float left, float room, float gap) {
        if (Math.max(played, left) + gap + middle / 2 <= room / 2) {
            return ONE;
        }
        return played + gap + left <= room ? TWO : STACKED;
    }
}
