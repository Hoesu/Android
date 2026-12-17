package com.libraryseat.app.data;

import org.junit.Test;
import java.time.Instant;
import static org.junit.Assert.assertEquals;

public class AttendanceTest {
    private final Attendance attendance = new Attendance();
    private final long first = Instant.parse("2026-11-30T15:00:00Z").toEpochMilli();
    private final long second = first + 86_400_000L;

    @Test public void countsDistinctCheckInsIncludingActiveSeat() {
        attendance.record(first);
        attendance.record(first + 60000);
        assertEquals(1, attendance.days(second, first));
        assertEquals(2, attendance.days(second, second));
        attendance.record(second);
        assertEquals(2, attendance.days(second, second));
    }

    @Test public void resetsAtKoreanMidnightAndIgnoresFutureDates() {
        attendance.record(first - 1);
        attendance.record(second);
        assertEquals(1, attendance.days(first - 1, 0));
        assertEquals(0, attendance.days(first, first - 1));
        attendance.clear();
        assertEquals(0, attendance.days(second, 0));
    }
}
