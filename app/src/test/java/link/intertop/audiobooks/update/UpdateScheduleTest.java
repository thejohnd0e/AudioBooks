package link.intertop.audiobooks.update;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.concurrent.TimeUnit;

public class UpdateScheduleTest {

    @Test
    public void aFailedCheckIsRepeatedSoonAndThenLessOften() {
        long[] minutes = {90, 5, 15, 45, 90, 90};
        for (int failures = 0; failures < minutes.length; failures++) {
            assertEquals(TimeUnit.MINUTES.toMillis(minutes[failures]), UpdateSchedule.waitAfter(failures));
        }
        assertEquals(UpdateSchedule.PERIOD_MS, UpdateSchedule.waitAfter(1000));
    }
}
