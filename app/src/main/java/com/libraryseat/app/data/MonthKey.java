package com.libraryseat.app.data;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * 월간 랭킹용 "연-월" 키 (예: 2026-12). DB의 users/{학번}/monthlySeconds/{키}에 쓰인다.
 * 한국 시간 기준으로 월을 나눈다.
 */
public final class MonthKey {

    private static final TimeZone KST = TimeZone.getTimeZone("Asia/Seoul");

    private MonthKey() {
    }

    /** 주어진 시각(ms)이 속한 달의 키 */
    public static String of(long timeMs) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM", Locale.KOREA);
        f.setTimeZone(KST);
        return f.format(timeMs);
    }

    /** 키에서 months만큼 이동한 달의 키 (예: shift("2026-01", -1) → "2025-12") */
    public static String shift(String key, int months) {
        Calendar c = toCalendar(key);
        c.add(Calendar.MONTH, months);
        return of(c.getTimeInMillis());
    }

    /** 화면 표시용 (예: 2026년 12월) */
    public static String label(String key) {
        Calendar c = toCalendar(key);
        return c.get(Calendar.YEAR) + "년 " + (c.get(Calendar.MONTH) + 1) + "월";
    }

    private static Calendar toCalendar(String key) {
        String[] parts = key.split("-");
        Calendar c = Calendar.getInstance(KST, Locale.KOREA);
        c.clear();
        c.set(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]) - 1, 15);
        return c;
    }
}
