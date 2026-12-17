package com.libraryseat.app;

import com.libraryseat.app.data.Seat;

import org.junit.Test;

import static org.junit.Assert.*;

public class WarningStageTest {
    private static final long START = 10_000_000L;
    private static final long MIN = AppConfig.USE_HOUR_MS / 60;
    private final Seat seat = new Seat();

    public WarningStageTest() {
        seat.status = Seat.STATUS_USING;
        seat.lastSeen = START;
    }

    private WarningStage at(long elapsed) {
        return WarningStage.current("A-01", seat, START + elapsed);
    }

    @Test public void awayStartsAtDetectionAndDoesNotDuplicateFinal() {
        assertNull(at(AppConfig.AWAY_THRESHOLD_MS));
        long[] times = AppConfig.AWAY_ALERT_TIMES;
        assertEquals(AppConfig.AWAY_THRESHOLD_MS, times[0]);
        assertEquals(AppConfig.RETURN_LIMIT_MS * 11 / 12, times[times.length - 1]);
        for (int i = 0; i < times.length; i++) {
            WarningStage s = at(times[i] + 1);
            assertEquals(i, s.index);
            assertEquals(i == times.length - 1, s.last);
            if (i > 0) assertEquals(AppConfig.RETURN_LIMIT_MS / 8, times[i] - times[i-1]);
        }
        assertNull(at(AppConfig.RETURN_LIMIT_MS));
        assertArrayEquals(new long[]{10, 25, 40, 50}, AppConfig.awayWarnings(10, 15, 50));
        assertArrayEquals(new long[]{10, 25, 40}, AppConfig.awayWarnings(10, 15, 40));
    }

    @Test public void overtimeUsesClockAndOnlyChangesKeyAtNewStage() {
        seat.endAt = START;
        assertArrayEquals(new long[]{-10 * MIN, 0, 15 * MIN, 20 * MIN}, AppConfig.TIME_ALERT_TIMES);
        assertNull(at(0));
        assertEquals(1, WarningStage.nextDelay(seat, START));
        assertEquals(at(1).key, at(15 * MIN - 1).key);
        assertNotEquals(at(1).key, at(15 * MIN).key);
        assertFalse(at(20 * MIN - 1).last);
        assertTrue(at(20 * MIN).last);
        assertNull(at(AppConfig.OVERTIME_LIMIT_MS));
    }

    @Test public void returnExtensionAndCheckoutEndWarnings() {
        long t = AppConfig.AWAY_THRESHOLD_MS + 1;
        assertNotNull(at(t));
        seat.lastSeen = START + t;
        assertNull(at(t));
        seat.endAt = START;
        assertTrue(at(t).overtime);
        seat.endAt += AppConfig.USE_HOUR_MS;
        assertNull(at(t));
        seat.status = Seat.STATUS_OUT;
        assertNull(at(2 * AppConfig.USE_HOUR_MS));
        assertEquals(Long.MAX_VALUE, WarningStage.nextDelay(seat, START));
        seat.status = Seat.STATUS_EMPTY;
        assertNull(at(t));
        assertNull(WarningStage.current(null, null, START));
    }

    @Test public void overlappingViolationsUseFirstDeadline() {
        seat.endAt = START + AppConfig.RETURN_LIMIT_MS - 2 * MIN;
        WarningStage stage = at(AppConfig.RETURN_LIMIT_MS - MIN);
        assertFalse(stage.overtime);
        assertTrue(stage.last);
        assertEquals(START + AppConfig.RETURN_LIMIT_MS, stage.deadline);
    }
}
