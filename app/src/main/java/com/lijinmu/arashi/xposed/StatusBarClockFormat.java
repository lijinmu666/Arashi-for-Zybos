package com.lijinmu.arashi.xposed;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.Objects;

/** Uses the clock's own calendar so timezone and demo time stay consistent. */
public final class StatusBarClockFormat {
    private StatusBarClockFormat() {}

    /** Pattern comes from Android's localized MMM d EEE skeleton. */
    public static String suffix(Calendar calendar, Locale locale, String pattern) {
        // Chinese keeps the compact numeric date, but spells out 星期.
        String datePattern = "zh".equals(locale.getLanguage()) ? "M月d日EEEE" : pattern;
        SimpleDateFormat format = new SimpleDateFormat(datePattern, locale);
        format.setTimeZone(calendar.getTimeZone());
        return "  " + format.format(calendar.getTime());
    }

    /** Date text changes once per local day, independently of the seconds tick. */
    public static final class Cache {
        private int year = Integer.MIN_VALUE;
        private int month, day, weekday, era;
        private Locale locale;
        private String pattern;
        private String text;

        public String suffix(Calendar calendar, Locale currentLocale, String currentPattern) {
            int currentYear = calendar.get(Calendar.YEAR);
            int currentMonth = calendar.get(Calendar.MONTH);
            int currentDay = calendar.get(Calendar.DAY_OF_MONTH);
            int currentWeekday = calendar.get(Calendar.DAY_OF_WEEK);
            int currentEra = calendar.get(Calendar.ERA);
            if (text == null || year != currentYear || month != currentMonth
                    || day != currentDay || weekday != currentWeekday || era != currentEra
                    || !Objects.equals(locale, currentLocale) || !Objects.equals(pattern, currentPattern)) {
                year = currentYear;
                month = currentMonth;
                day = currentDay;
                weekday = currentWeekday;
                era = currentEra;
                locale = currentLocale;
                pattern = currentPattern;
                text = StatusBarClockFormat.suffix(calendar, locale, pattern);
            }
            return text;
        }
    }
}
