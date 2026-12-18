package com.libraryseat.app.data;

import org.junit.Test;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.*;

public class DemoAccountTest {
    private final long now = LocalDate.of(2026, 12, 17).atTime(12, 0)
            .atZone(SeatCredit.SEOUL).toInstant().toEpochMilli();

    @Test public void populatedMonthContainsEachIntensityAndMixedDay() {
        DemoAccount demo = new DemoAccount(now);
        Set<Integer> normal = new HashSet<>();
        Set<Integer> bad = new HashSet<>();
        long total = 0;
        long previous = now;
        for (Visit visit : demo.history) {
            assertTrue(visit.start <= previous);
            assertTrue(visit.end <= now);
            previous = visit.start;
            if (visit.day.getMonthValue() != 11) continue;
            total += visit.seconds;
            long seconds = demo.daily.get(visit.day);
            (visit.violation() ? bad : normal).add(seconds >= 18000 ? 3 : seconds >= 10800 ? 2 : seconds >= 3600 ? 1 : 0);
        }
        assertEquals(4, normal.size());
        assertEquals(4, bad.size());
        assertEquals(total, demo.seconds(YearMonth.of(2026, 11)));
        assertEquals(5, demo.violations);
        assertEquals(2, demo.history.stream().filter(v -> v.day.equals(LocalDate.of(2026,11,8))).count());
    }

    @Test public void suspendedTagLeavesSeatEmptyUntilExpiry() {
        DemoAccount demo = new DemoAccount(now);
        demo.select(DemoAccount.Mode.SUSPENDED, now);
        Seat original = demo.seats.get("A-01");
        assertFalse(demo.tryCheckIn("A-01", 1, now));
        assertFalse(demo.tryCheckIn("A-01", 1, demo.suspendedUntil - 1));
        assertSame(original, demo.seats.get("A-01"));
        assertEquals(Seat.STATUS_EMPTY, original.status);
        assertTrue(demo.tryCheckIn("A-01", 1, demo.suspendedUntil));
        assertEquals(DemoAccount.ID, demo.seats.get("A-01").userId);
    }

    @Test public void switchingScenariosResetsState() {
        DemoAccount demo = new DemoAccount(now);
        demo.select(DemoAccount.Mode.SUSPENDED, now);
        assertTrue(demo.suspendedUntil > now);
        assertEquals(6, demo.violations);
        demo.select(DemoAccount.Mode.CLEAN, now);
        assertEquals(0, demo.suspendedUntil);
        assertEquals(0, demo.violations);
        for (DemoAccount.Mode mode : new DemoAccount.Mode[]{DemoAccount.Mode.USING, DemoAccount.Mode.OUT,
                DemoAccount.Mode.AWAY, DemoAccount.Mode.OVERTIME}) {
            demo.select(mode, now);
            Seat seat = demo.seats.get("A-01");
            assertEquals(DemoAccount.ID, seat.userId);
            assertEquals(mode.name(), SeatState.of(seat, now).name());
        }
        demo.select(DemoAccount.Mode.EMPTY, now);
        assertTrue(demo.history.isEmpty());
        assertTrue(demo.daily.isEmpty());
        assertEquals(0, demo.seconds(YearMonth.of(2026, 12)));
    }
}
