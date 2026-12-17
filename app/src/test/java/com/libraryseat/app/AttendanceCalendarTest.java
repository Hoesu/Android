package com.libraryseat.app;

import com.libraryseat.app.data.Visit;
import com.libraryseat.app.data.SeatCredit;
import org.junit.Test;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.Map;

import static org.junit.Assert.*;

public class AttendanceCalendarTest {
    @Test public void violationWinsRegardlessOfVisitOrder() {
        LocalDate today = LocalDate.of(2026, 12, 17);
        long start = today.atStartOfDay(SeatCredit.SEOUL).toInstant().toEpochMilli();
        Visit ok = new Visit(start, start + 5000, "checkout", 5L);
        for (String reason : new String[]{"away", "overtime"}) {
            Visit bad = new Visit(start + 10000, start + 60000, reason, 10L);
            for (boolean reverse : new boolean[]{true, false}) {
                Map<LocalDate, Boolean> days = AttendanceCalendar.attendance(YearMonth.from(today),
                        today, reverse ? Arrays.asList(ok, bad) : Arrays.asList(bad, ok));
                assertEquals(1, days.size());
                assertEquals(Boolean.TRUE, days.get(today));
            }
        }
    }

    @Test public void allViolationDaysUseOneLightOrange() {
        for (int level = 0; level < 4; level++) {
            assertEquals(0xffffd9b5, AttendanceCalendar.attendanceColor(true, level));
            assertNotEquals(0xffffd9b5, AttendanceCalendar.attendanceColor(false, level));
        }
    }

    @Test public void durationThresholds() {
        assertEquals(0, AttendanceCalendar.level(3599));
        assertEquals(1, AttendanceCalendar.level(3600));
        assertEquals(2, AttendanceCalendar.level(10800));
        assertEquals(3, AttendanceCalendar.level(18000));
    }
}
