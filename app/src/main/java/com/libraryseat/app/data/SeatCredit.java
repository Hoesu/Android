package com.libraryseat.app.data;

import com.libraryseat.app.AppConfig;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

/** 마지막 감지부터 이번 감지 또는 NFC 태그까지 서버가 인정할 수 있는 구간. */
public final class SeatCredit {
    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private SeatCredit() {}

    public static LocalDate date(long ms) {
        return Instant.ofEpochMilli(ms).atZone(SEOUL).toLocalDate();
    }

    static Map<LocalDate, Long> seconds(Seat seat, long now) {
        Map<LocalDate, Long> result = new LinkedHashMap<>();
        if (seat == null || !Seat.STATUS_USING.equals(seat.status)
                || seat.lastSeen <= 0 || now - seat.lastSeen > AppConfig.AWAY_THRESHOLD_MS) {
            return result;
        }
        long from = Math.max(seat.checkInAt, seat.lastSeen) / 1000;
        long end = (seat.endAt > 0 ? Math.min(now, seat.endAt) : now) / 1000;
        while (from < end) {
            LocalDate day = date(from * 1000);
            long until = Math.min(end, day.plusDays(1).atStartOfDay(SEOUL).toEpochSecond());
            result.put(day, until - from);
            from = until;
        }
        return result;
    }
}
