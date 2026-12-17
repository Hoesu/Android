package com.libraryseat.app.data;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;

/** 한국 시간 기준으로 입실한 날짜마다 한 번만 출석을 인정한다. */
final class Attendance {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private final Set<LocalDate> dates = new HashSet<>();

    private static LocalDate date(long millis) {
        return Instant.ofEpochMilli(millis).atZone(SEOUL).toLocalDate();
    }

    void clear() {
        dates.clear();
    }

    void record(long start) {
        if (start > 0) dates.add(date(start));
    }

    int days(long now, long activeStart) {
        LocalDate today = date(now);
        LocalDate active = activeStart > 0 ? date(activeStart) : null;
        int count = 0;
        for (LocalDate day = today.withDayOfMonth(1); !day.isAfter(today); day = day.plusDays(1)) {
            if (dates.contains(day) || day.equals(active)) count++;
        }
        return count;
    }
}
