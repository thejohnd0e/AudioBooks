package link.intertop.audiobooks.update;

import java.util.concurrent.TimeUnit;

/** When {@link Updater} checks again; pure Java, tested on the JVM. */
final class UpdateSchedule {

    static final long PERIOD_MS = TimeUnit.MINUTES.toMillis(90);
    /** The wait after a failed check; three times longer after each next one, up to {@link #PERIOD_MS}. */
    static final long RETRY_MS = TimeUnit.MINUTES.toMillis(5);

    private UpdateSchedule() {
    }

    /** How long after a check the next one is due, {@code failures} checks in a row having failed. */
    static long waitAfter(int failures) {
        long wait = failures == 0 ? PERIOD_MS : RETRY_MS;
        for (int i = 1; i < failures && wait < PERIOD_MS; i++) {
            wait *= 3;
        }
        return Math.min(wait, PERIOD_MS);
    }
}
