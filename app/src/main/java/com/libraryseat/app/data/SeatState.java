package com.libraryseat.app.data;

import com.libraryseat.app.AppConfig;

/**
 * 좌석의 화면상 상태 (기획서 5장 좌석 상태 정의).
 * DB에는 empty / using / out 만 저장되고, '무단 자리 비움'은 lastSeen으로, '시간 초과'는 endAt으로 계산한다.
 */
public enum SeatState {
    EMPTY,     // 빈 좌석
    USING,     // 사용 중
    OUT,       // 외출 (NFC 외출 태그)
    AWAY,      // 무단 자리 비움 (비콘 신호 끊김)
    OVERTIME;  // 사용 시간 초과 (퇴실·연장 안 함, v0.5)

    /**
     * 좌석 데이터와 현재 서버 시각으로 상태를 판정한다.
     * 시간 초과와 무단 자리 비움이 겹치면 화면에는 시간 초과로 보여준다.
     * (두 반납 조건은 SeatRepository.isExpired에서 각각 따로 검사한다)
     */
    public static SeatState of(Seat seat, long now) {
        if (seat == null || Seat.STATUS_EMPTY.equals(seat.status)) {
            return EMPTY;
        }
        if (Seat.STATUS_OUT.equals(seat.status)) {
            return OUT;
        }
        if (isOvertime(seat, now)) {
            return OVERTIME;
        }
        if (isAway(seat, now)) {
            return AWAY;
        }
        return USING;
    }

    /** 무단 자리 비움인지 (시간 초과와 겹칠 수 있어서 따로 판단할 때 사용) */
    public static boolean isAway(Seat seat, long now) {
        return seat != null && Seat.STATUS_USING.equals(seat.status)
                && now - seat.lastSeen > AppConfig.AWAY_THRESHOLD_MS;
    }

    /** 자리를 비운 시작 시각. 외출은 태그 시각, 무단 자리 비움은 비콘 마지막 감지 시각 */
    public static long awaySince(Seat seat) {
        return Seat.STATUS_OUT.equals(seat.status) ? seat.outAt : seat.lastSeen;
    }

    // ===== 사용 시간 (기획서 4-10) =====

    /** 사용 시간 제한이 있는 좌석인지 (v0.4 이전에 체크인한 좌석은 endAt이 0) */
    public static boolean hasTimeLimit(Seat seat) {
        return seat != null && seat.endAt > 0;
    }

    /** 남은 사용 시간. 외출 중에는 외출한 순간에서 멈춰 있다. 음수면 초과한 것 */
    public static long remainingUseMs(Seat seat, long now) {
        return Seat.STATUS_OUT.equals(seat.status) ? seat.endAt - seat.outAt : seat.endAt - now;
    }

    /** 사용 시간이 끝났는데 퇴실·연장하지 않은 상태인지 (외출 중에는 시간이 멈추므로 해당 없음) */
    public static boolean isOvertime(Seat seat, long now) {
        return hasTimeLimit(seat) && Seat.STATUS_USING.equals(seat.status) && now > seat.endAt;
    }

    /** 지금 연장할 수 있는지: 사용 중이고, 종료 30분 전부터 (시간 초과 중 포함) */
    public static boolean canExtend(Seat seat, long now) {
        return hasTimeLimit(seat) && Seat.STATUS_USING.equals(seat.status)
                && seat.endAt - now <= AppConfig.EXTEND_WINDOW_MS;
    }
}
