import com.lijinmu.arashi.xposed.StatusBarClockFormat;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;
import java.util.Locale;

public class StatusBarClockFormatCheck {
    private static void expect(Calendar calendar, String text) {
        String result = StatusBarClockFormat.suffix(calendar, Locale.SIMPLIFIED_CHINESE, "M月d日EEE");
        if (!text.equals(result)) throw new AssertionError(result + " != " + text);
    }

    public static void main(String[] args) {
        Calendar clock = new GregorianCalendar(TimeZone.getTimeZone("Asia/Shanghai"));
        clock.clear();
        clock.set(2026, Calendar.OCTOBER, 17, 23, 59);
        expect(clock, "  10月17日星期六");
        clock.add(Calendar.MINUTE, 1);
        expect(clock, "  10月18日星期日");
        clock.set(2026, Calendar.DECEMBER, 31, 23, 59);
        expect(clock, "  12月31日星期四");
        clock.add(Calendar.MINUTE, 1);
        expect(clock, "  1月1日星期五");
        clock.set(2024, Calendar.FEBRUARY, 28, 23, 59);
        clock.add(Calendar.MINUTE, 1);
        expect(clock, "  2月29日星期四");
        clock.clear();
        clock.set(2026, Calendar.OCTOBER, 18, 0, 30);
        clock.getTimeInMillis();
        clock.setTimeZone(TimeZone.getTimeZone("America/Los_Angeles"));
        expect(clock, "  10月17日星期六");
        for (int i = 0; i < 7; i++) {
            clock.set(2026, Calendar.OCTOBER, 18 + i, 12, 0);
            expect(clock, "  10月" + (18 + i) + "日星期" + "日一二三四五六".charAt(i));
        }
        StatusBarClockFormat.Cache cache = new StatusBarClockFormat.Cache();
        clock.set(2026, Calendar.OCTOBER, 17, 16, 30, 57);
        String sameDay = cache.suffix(clock, Locale.SIMPLIFIED_CHINESE, "M月d日EEE");
        for (int i = 0; i < 10; i++) {
            if (cache.suffix(clock, Locale.SIMPLIFIED_CHINESE, "M月d日EEE") != sameDay) throw new AssertionError("date allocated during seconds tick");
            clock.add(Calendar.SECOND, 1);
        }
        clock.set(2026, Calendar.OCTOBER, 17, 23, 59, 59);
        cache.suffix(clock, Locale.SIMPLIFIED_CHINESE, "M月d日EEE");
        clock.add(Calendar.SECOND, 1);
        if (!"  10月18日星期日".equals(cache.suffix(clock, Locale.SIMPLIFIED_CHINESE, "M月d日EEE"))) throw new AssertionError("stale cached day");
        clock.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        if (!StatusBarClockFormat.suffix(clock, Locale.SIMPLIFIED_CHINESE, "M月d日EEE").equals(cache.suffix(clock, Locale.SIMPLIFIED_CHINESE, "M月d日EEE"))) throw new AssertionError("stale timezone");
        clock.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        clock.set(2026, Calendar.OCTOBER, 17, 12, 0);
        for (Object[] sample : new Object[][] {
                {Locale.US, "EEE, MMM d", "  Sat, Oct 17"},
                {Locale.UK, "EEE, d MMM", "  Sat, 17 Oct"},
                {Locale.FRANCE, "EEE d MMM", "  sam. 17 oct."},
                {Locale.GERMANY, "EEE, d. MMM", "  Sa., 17. Okt."},
                {Locale.JAPAN, "M月d日(EEE)", "  10月17日(土)"},
                {Locale.TRADITIONAL_CHINESE, "M月d日 EEE", "  10月17日星期六"},
                {Locale.forLanguageTag("ar-EG"), "EEE، d MMM", null},
                {Locale.forLanguageTag("ko-KR"), "M월 d일 EEE", null}
        }) {
            Locale locale = (Locale) sample[0];
            String pattern = (String) sample[1];
            String text = cache.suffix(clock, locale, pattern);
            if (sample[2] != null && !sample[2].equals(text)) throw new AssertionError(locale + ": " + text);
            if (!locale.getLanguage().equals("zh") && (text.contains("周") || text.contains("星期"))) throw new AssertionError("Chinese text leaked: " + text);
            if (cache.suffix(clock, locale, pattern) != text) throw new AssertionError("same-day cache missed");
        }
        String us = cache.suffix(clock, Locale.US, "EEE, MMM d");
        String uk = cache.suffix(clock, Locale.US, "EEE, d MMM");
        if (us.equals(uk)) throw new AssertionError("stale cached pattern");
        System.out.println("PASS: localized dates, locale/pattern cache, two spaces, midnight, year, leap day and timezone");
    }
}
