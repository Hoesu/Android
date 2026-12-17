package com.libraryseat.app.data;

import com.google.firebase.database.DataSnapshot;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 한 번의 입실 기록. 과거 기록에 없는 인정 시간을 이용 구간 길이로 추정하지 않는다. */
public final class Visit {
    public final long start;
    public final Long end;
    public final String result;
    public final Long seconds;
    public final LocalDate day;

    public Visit(long start, Long end, String result, Long seconds) {
        this.start = start;
        this.end = end;
        this.result = result;
        this.seconds = seconds;
        day = SeatCredit.date(start);
    }

    public boolean violation() {
        return HistoryRepository.isViolation(result);
    }

    public boolean active() {
        return result == null;
    }

    static List<Visit> parse(DataSnapshot history) {
        List<Visit> rows = new ArrayList<>();
        for (DataSnapshot entry : history.getChildren()) {
            Long start = entry.child("checkInAt").getValue(Long.class);
            Long end = entry.child("endedAt").getValue(Long.class);
            String result = entry.child("result").getValue(String.class);
            if (start == null || start <= 0) start = end;
            if (start == null || start <= 0 || result == null) continue;
            rows.add(new Visit(start, end, result, entry.child("creditedSeconds").getValue(Long.class)));
        }
        rows.sort(Comparator.comparingLong((Visit v) -> v.start).reversed());
        return rows;
    }
}
