package link.intertop.audiobooks.util;

import androidx.annotation.NonNull;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Times and dates in the app's texts written the Russian way on any device language: «Проверено 31 окт., 21:35», not
 * «Проверено Oct 31, 9:35 PM». The formats are made per call: they are not thread-safe and cost little.
 */
public final class RussianDates {

    private static final Locale RUSSIAN = new Locale("ru");

    private RussianDates() {
    }

    /** «21:35». */
    @NonNull
    public static String time(long at) {
        return DateFormat.getTimeInstance(DateFormat.SHORT, RUSSIAN).format(new Date(at));
    }

    /** «02.11.2026». */
    @NonNull
    public static String date(long at) {
        return DateFormat.getDateInstance(DateFormat.SHORT, RUSSIAN).format(new Date(at));
    }

    /** «31 окт., 21:35». */
    @NonNull
    public static String dayAndTime(long at) {
        return new SimpleDateFormat("d MMM, HH:mm", RUSSIAN).format(new Date(at));
    }

    /** When something happened, seen from {@code now}: «сегодня в 11:20», «вчера в 11:20», «12 дек. 2026, 11:20». */
    @NonNull
    public static String moment(long at, long now) {
        Calendar day = Calendar.getInstance();
        day.setTimeInMillis(now);
        if (sameDay(at, day)) {
            return "сегодня в " + time(at);
        }
        day.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(at, day)) {
            return "вчера в " + time(at);
        }
        return new SimpleDateFormat("d MMM yyyy, HH:mm", RUSSIAN).format(new Date(at));
    }

    private static boolean sameDay(long at, @NonNull Calendar day) {
        Calendar other = Calendar.getInstance();
        other.setTimeInMillis(at);
        return other.get(Calendar.YEAR) == day.get(Calendar.YEAR)
                && other.get(Calendar.DAY_OF_YEAR) == day.get(Calendar.DAY_OF_YEAR);
    }
}
