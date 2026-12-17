package com.libraryseat.app.data;

import com.libraryseat.app.AppConfig;
import org.junit.Test;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.Assert.*;

public class SeatCreditTest {
    private final long midnight = Instant.parse("2026-12-31T15:00:00Z").toEpochMilli();

    private Seat seat() {
        Seat s = new Seat();
        s.status = Seat.STATUS_USING;
        s.lastSeen = midnight - 4000;
        s.checkInAt = midnight - 60000;
        s.endAt = midnight + 70000;
        s.creditedSeconds = 56L;
        return s;
    }

    @Test public void splitsKoreanNewYear() {
        Map<LocalDate, Long> parts = SeatCredit.seconds(seat(), midnight + 3000);
        assertEquals(2, parts.size());
        assertEquals(Long.valueOf(4), parts.get(LocalDate.of(2026, 12, 31)));
        assertEquals(Long.valueOf(3), parts.get(LocalDate.of(2027, 1, 1)));
    }

    @Test public void stopsAtDeadlineAndKeepsEarlierCredit() {
        Seat s = seat();
        s.endAt = midnight - 1000;
        assertEquals(Long.valueOf(3), SeatCredit.seconds(s, midnight + 2000).get(SeatCredit.date(s.lastSeen)));
        s.lastSeen = midnight + 2000;
        assertTrue(SeatCredit.seconds(s, midnight + 3000).isEmpty());
        assertEquals(Long.valueOf(56), s.creditedSeconds);
    }

    @Test public void noCreditForOutOrUnconfirmedGap() {
        Seat s = seat();
        s.status = Seat.STATUS_OUT;
        assertTrue(SeatCredit.seconds(s, midnight).isEmpty());
        s.status = Seat.STATUS_USING;
        assertTrue(SeatCredit.seconds(s, s.lastSeen + AppConfig.AWAY_THRESHOLD_MS + 1).isEmpty());
        assertTrue(SeatCredit.seconds(s, s.lastSeen).isEmpty());
        assertEquals(Long.valueOf(56), s.creditedSeconds);
    }
}
