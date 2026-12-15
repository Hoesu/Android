package com.libraryseat.app.data;

import com.libraryseat.app.AppConfig;

/**
 * 좌석의 화면상 상태 (기획서 5장 좌석 상태 정의).
 * DB에는 empty / using / out 만 저장되고, '무단 자리 비움'은 lastSeen으로 계산한다.
 */
public enum SeatState {
    EMPTY,   // 빈 좌석
    USING,   // 사용 중
    OUT,     // 외출 (NFC 외출 태그)
    AWAY;    // 무단 자리 비움 (비콘 신호 끊김)

    /** 좌석 데이터와 현재 서버 시각으로 상태를 판정한다 */
    public static SeatState of(Seat seat, long now) {
        if (seat == null || Seat.STATUS_EMPTY.equals(seat.status)) {
            return EMPTY;
        }
        if (Seat.STATUS_OUT.equals(seat.status)) {
            return OUT;
        }
        if (now - seat.lastSeen > AppConfig.AWAY_THRESHOLD_MS) {
            return AWAY;
        }
        return USING;
    }

    /** 자리를 비운 시작 시각. 외출은 태그 시각, 무단 자리 비움은 비콘 마지막 감지 시각 */
    public static long awaySince(Seat seat) {
        return Seat.STATUS_OUT.equals(seat.status) ? seat.outAt : seat.lastSeen;
    }
}
