package com.libraryseat.app;

import com.libraryseat.app.data.Seat;
import com.libraryseat.app.data.SeatState;

/** 화면과 알림이 공유하는 읽기 전용 경고 시점. 좌석 갱신·반납은 기존 저장소가 담당한다. */
public final class WarningStage {
    public final String seatId;
    public final String key;
    public final boolean overtime;
    public final int index;
    public final boolean last;
    public final long since;
    public final long deadline;

    private WarningStage(String id, Seat seat, boolean over, long start, long end,
                         long[] times, int stage) {
        seatId = id;
        overtime = over;
        since = start;
        deadline = end;
        index = stage;
        last = stage == times.length - 1;
        key = id + ":" + seat.checkInAt + ":" + over + ":" + start + ":" + stage;
    }

    public static WarningStage current(String id, Seat seat, long now) {
        boolean away = SeatState.isAway(seat, now);
        boolean over = SeatState.isOvertime(seat, now);
        if (!away && !over) return null;
        long awayEnd = seat.lastSeen + AppConfig.RETURN_LIMIT_MS;
        long timeEnd = seat.endAt + AppConfig.OVERTIME_LIMIT_MS;
        // 두 위반이 겹치면 먼저 반납되는 쪽의 경고만 보낸다.
        boolean useTime = over && (!away || timeEnd <= awayEnd);
        long end = useTime ? timeEnd : awayEnd;
        if (now >= end) return null;
        long start = useTime ? seat.endAt : seat.lastSeen;
        long[] times = useTime ? AppConfig.TIME_ALERT_TIMES : AppConfig.AWAY_ALERT_TIMES;
        int stage = times.length - 1;
        while (stage > 0 && now - start < times[stage]) stage--;
        return new WarningStage(id, seat, useTime, start, end, times, stage);
    }

    /** 다음 경계에만 깨운다. 최초 판정은 SeatState와 같은 엄격한 초과 조건이다. */
    public static long nextDelay(Seat seat, long now) {
        if (seat == null || !Seat.STATUS_USING.equals(seat.status)) return Long.MAX_VALUE;
        long next = Long.MAX_VALUE;
        for (long time : AppConfig.AWAY_ALERT_TIMES) {
            long at = seat.lastSeen + time + (time == AppConfig.AWAY_THRESHOLD_MS ? 1 : 0);
            if (at > now) next = Math.min(next, at);
        }
        if (SeatState.hasTimeLimit(seat)) {
            for (long time : AppConfig.TIME_ALERT_TIMES) {
                long at = seat.endAt + time + (time == 0 ? 1 : 0);
                if (at > now) next = Math.min(next, at);
            }
        }
        return next == Long.MAX_VALUE ? next : next - now;
    }
}
