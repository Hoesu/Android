package com.libraryseat.app.data;

import com.libraryseat.app.AppConfig;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 단말 메모리에서만 생성하는 예시 기록. 인증, 좌석 저장소, 알림을 사용하지 않는다. */
public final class DemoAccount {
    public static final String ID = "DEMO-001";
    public enum Mode { MIXED, CLEAN, SUSPENDED, USING, OUT, AWAY, OVERTIME, EMPTY }
    public String nickname = "잔디왕";
    public Mode mode = Mode.MIXED;
    public int rank = 1;
    public final List<Visit> history = new ArrayList<>();
    public final Map<LocalDate, Long> daily = new HashMap<>();
    public final Map<String, Seat> seats = new HashMap<>();
    public long violations;
    public long suspendedUntil;
    public long announcedRelease;
    /** 체험 재판의 용서 요청 상태 (사건 ID → 저장값). 메모리에만 있고 체험 종료 시 사라진다 */
    public final Map<String, String> pleas = new HashMap<>();
    /** 체험 홈 치와와의 일상 행동과 고른 시각. 메모리에만 있다 (실제 사용자의 선택과 분리) */
    public String dailyAction;
    public long dailyPickedAt;
    private final Map<YearMonth, Long> totals = new HashMap<>();
    private static final long MINUTE = 60000L;

    public DemoAccount(long now) {
        select(Mode.MIXED, now);
    }

    /** 시간 선택 화면을 연 뒤 체험 상태가 바뀌어도 정지 중이거나 사용 중인 좌석에는 입실하지 않는다. */
    public boolean tryCheckIn(String id, int hours, long now) {
        Seat previous = seats.get(id);
        if (suspendedUntil > now || previous == null || !Seat.STATUS_EMPTY.equals(previous.status)) return false;
        for (Seat other : seats.values()) {
            if (ID.equals(other.userId)) return false;
        }
        Seat seat = new Seat();
        seat.userId = ID;
        seat.status = Seat.STATUS_USING;
        seat.checkInAt = seat.lastSeen = now;
        seat.endAt = now + hours * AppConfig.USE_HOUR_MS;
        seats.put(id, seat);
        return true;
    }

    public void select(Mode next, long now) {
        mode = next;
        history.clear();
        daily.clear();
        totals.clear();
        violations = 0;
        suspendedUntil = 0;
        LocalDate today = SeatCredit.date(now);
        LocalDate first = today.withDayOfMonth(1);
        if (mode != Mode.EMPTY) {
            for (LocalDate day = first.minusMonths(2); day.isBefore(today); day = day.plusDays(1)) {
                int d = day.getDayOfMonth();
                boolean lastMonth = YearMonth.from(day).equals(YearMonth.from(first.minusMonths(1)));
                boolean incident = mode != Mode.CLEAN && (lastMonth && (d == 2 || d == 8 || d == 15 || d == 23)
                        || day.equals(first));
                if (!incident && d % 6 == 0) continue;
                int minutes = new int[]{24, 92, 225, 338}[(d - 1) % 4];
                if (incident && lastMonth) minutes = d == 2 ? 24 : d == 8 ? 92 : d == 15 ? 225 : 338;
                String result = incident ? (d % 2 == 0 ? HistoryRepository.RESULT_AWAY :
                        HistoryRepository.RESULT_OVERTIME) : HistoryRepository.RESULT_CHECKOUT;
                long morning = day.atTime(8, 20).atZone(SeatCredit.SEOUL).toInstant().toEpochMilli();
                add(morning, minutes, result);
                if (d % 5 == 0 || incident && d == 8) add(morning + 570 * MINUTE, 32, HistoryRepository.RESULT_CHECKOUT);
            }
            if (mode == Mode.SUSPENDED) {
                while (violations % AppConfig.VIOLATIONS_PER_SUSPENSION != 0) {
                    long evening = today.minusDays(1).atTime(20, 0).atZone(SeatCredit.SEOUL).toInstant().toEpochMilli();
                    add(evening + (violations % 3) * 65 * MINUTE, 22, HistoryRepository.RESULT_OVERTIME);
                }
                suspendedUntil = now + 3 * 24 * 60 * MINUTE;
            }
            history.sort((a, b) -> Long.compare(b.start, a.start));
        }
        seats.clear();
        for (String id : AppConfig.SEAT_IDS) seats.put(id, Seat.empty());
        seats.put("A-02", seat("sample-2", Mode.OUT, now));
        seats.put("A-03", seat("sample-3", Mode.AWAY, now));
        seats.put("A-04", seat("sample-4", Mode.OVERTIME, now));
        if (next == Mode.USING || next == Mode.OUT || next == Mode.AWAY || next == Mode.OVERTIME) {
            Seat mine = seat(ID, next, now);
            seats.put("A-01", mine);
            credit(mine.checkInAt, mine.creditedSeconds);
        } else if (next != Mode.EMPTY && next != Mode.SUSPENDED) {
            long midnight = today.atStartOfDay(SeatCredit.SEOUL).toInstant().toEpochMilli();
            int minutes = (int) Math.min(188, (now - midnight) / MINUTE);
            if (minutes > 0) {
                add(now - minutes * MINUTE, minutes, HistoryRepository.RESULT_CHECKOUT);
                Collections.rotate(history, 1);
            }
        }
    }

    private void add(long start, int minutes, String result) {
        long extra = 0;
        if (HistoryRepository.isViolation(result)) {
            violations++;
            extra = HistoryRepository.RESULT_AWAY.equals(result) ? 121 : 31;
        }
        history.add(new Visit(start, start + (minutes + extra) * MINUTE, result, minutes * 60L));
        credit(start, minutes * 60L);
    }

    private void credit(long start, long seconds) {
        LocalDate date = SeatCredit.date(start);
        daily.merge(date, seconds, Long::sum);
        totals.merge(YearMonth.from(date), seconds, Long::sum);
    }

    public long seconds(YearMonth month) {
        return totals.getOrDefault(month, 0L);
    }

    private static Seat seat(String id, Mode state, long now) {
        Seat seat = new Seat();
        seat.userId = id;
        seat.status = state == Mode.OUT ? Seat.STATUS_OUT : Seat.STATUS_USING;
        seat.checkInAt = now - 90 * MINUTE;
        seat.endAt = state == Mode.OVERTIME ? now - 12 * MINUTE : now + 90 * MINUTE;
        seat.outAt = state == Mode.OUT ? now - 35 * MINUTE : 0;
        seat.lastSeen = state == Mode.AWAY ? now - 28 * MINUTE : now;
        seat.creditedSeconds = (state == Mode.AWAY ? 62L : state == Mode.OUT ? 55L :
                state == Mode.OVERTIME ? 78L : 90L) * 60;
        return seat;
    }
}
