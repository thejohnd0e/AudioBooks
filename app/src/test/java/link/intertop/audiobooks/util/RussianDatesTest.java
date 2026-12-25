package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Calendar;

/** Times and dates the Russian way, whatever the device's language. */
public class RussianDatesTest {

    private static long at(int year, int month, int day, int hour, int minute) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month, day, hour, minute);
        return calendar.getTimeInMillis();
    }

    @Test
    public void aTimeHasTwentyFourHoursAndADateIsDayMonthYear() {
        long evening = at(2026, Calendar.OCTOBER, 31, 21, 35);
        assertEquals("21:35", RussianDates.time(evening));
        assertEquals("31.10.2026", RussianDates.date(evening));
        assertEquals("31 окт., 21:35", RussianDates.dayAndTime(evening));
        assertEquals("02:48", RussianDates.time(at(2026, Calendar.NOVEMBER, 2, 2, 48)));
    }

    @Test
    public void momentIsTodayYesterdayOrTheDate() {
        long now = at(2027, Calendar.JANUARY, 1, 0, 30);
        assertEquals("сегодня в 00:10", RussianDates.moment(at(2027, Calendar.JANUARY, 1, 0, 10), now));
        assertEquals("вчера в 23:50", RussianDates.moment(at(2026, Calendar.DECEMBER, 31, 23, 50), now));
        assertEquals("12 дек. 2026, 11:20", RussianDates.moment(at(2026, Calendar.DECEMBER, 12, 11, 20), now));
    }
}
