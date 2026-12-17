package com.libraryseat.app;

/**
 * 앱 전체에서 쓰는 설정값을 한곳에 모아둔 클래스.
 * 시간 기준은 기획서(docs/plan.md) 4-3, 4-5를 따른다.
 */
public final class AppConfig {

    private AppConfig() {
    }

    // ===== Firebase =====
    /** Realtime Database 주소 (싱가포르 리전은 주소를 직접 지정해야 한다) */
    public static final String DB_URL =
            "https://library-seat-a1342-default-rtdb.asia-southeast1.firebasedatabase.app/";

    /** 학번을 Firebase 이메일 로그인용 주소로 바꿀 때 붙이는 도메인 */
    public static final String EMAIL_DOMAIN = "@library.app";

    // ===== 열람실 좌석 =====
    /** 시연용 좌석 4개 (NFC 스티커 4장에 대응) */
    public static final String[] SEAT_IDS = {"A-01", "A-02", "A-03", "A-04"};

    // ===== NFC =====
    /** NFC 스티커에 기록하는 주소의 앞부분. 예: libraryseat://seat/A-01 */
    public static final String NFC_SCHEME = "libraryseat";
    public static final String NFC_HOST = "seat";

    public static String seatUri(String seatId) {
        return NFC_SCHEME + "://" + NFC_HOST + "/" + seatId;
    }

    public static boolean isValidSeat(String seatId) {
        for (String id : SEAT_IDS) {
            if (id.equals(seatId)) return true;
        }
        return false;
    }

    // ===== 비콘 (MBeacon, iBeacon 방식) =====
    public static final String BEACON_UUID = "e2c56db5-dffb-48d2-b060-d0f5a71096e0";
    public static final int BEACON_MAJOR = 1004;
    public static final int BEACON_MINOR = 1004;

    // ===== 시간 기준 =====
    /**
     * 시연 모드: true로 바꾸면 시간 기준이 짧아져 발표 중에 자동 반납까지 보여줄 수 있다.
     * (자리 비움 판정 5분 → 10초, 자동 반납 2시간 → 1분)
     */
    public static final boolean DEMO_MODE = false;

    private static final long SECOND = 1000L;
    private static final long MINUTE = 60 * SECOND;
    private static final long HOUR = 60 * MINUTE;

    /** 비콘 신호가 이 시간 이상 끊기면 '무단 자리 비움'으로 판정 */
    public static final long AWAY_THRESHOLD_MS = DEMO_MODE ? 10 * SECOND : 5 * MINUTE;

    /** 자리 비움이 이 시간을 넘으면 자동 반납 */
    public static final long RETURN_LIMIT_MS = DEMO_MODE ? MINUTE : 2 * HOUR;

    // ===== 자리 비움 알림 시점 (기획서 4-5, 자리 비움 시작 시각 기준) =====
    /** 외출: 태그 직후 / 1시간 30분 / 1시간 50분 */
    public static final long[] OUT_ALERT_TIMES = {0, scaled(90 * MINUTE), scaled(110 * MINUTE)};

    /** 마지막 비콘 시각 기준. 감지 후 15분 간격, 최종 경고 시각은 한 번만 포함한다. */
    public static final long[] AWAY_ALERT_TIMES = awayWarnings(
            AWAY_THRESHOLD_MS, scaled(15 * MINUTE), RETURN_LIMIT_MS - scaled(10 * MINUTE));

    static long[] awayWarnings(long detection, long interval, long last) {
        int count = (int) ((last - detection + interval - 1) / interval);
        long[] times = new long[count + 1];
        for (int i = 0; i < count; i++) times[i] = detection + i * interval;
        times[count] = last;
        return times;
    }

    /** 시연 모드에서는 '2시간 → 1분'과 같은 비율로 알림 시점도 줄인다 */
    private static long scaled(long realMs) {
        return DEMO_MODE ? realMs * MINUTE / (2 * HOUR) : realMs;
    }

    // ===== 사용 시간 (기획서 v0.5, 4-10) =====
    /** 사용 시간 1시간. 시연 모드에서는 1분 */
    public static final long USE_HOUR_MS = DEMO_MODE ? MINUTE : HOUR;

    /** 사용 시간 기준의 1분 (시연 모드에서는 1초). 종료 전 알림·초과 경고 시점 계산용 */
    private static final long USE_MINUTE_MS = USE_HOUR_MS / 60;

    /** 체크인 때 고를 수 있는 최대 사용 시간(시간), 한 번에 연장할 수 있는 최대 시간(시간) */
    public static final int MAX_CHECKIN_HOURS = 4;
    public static final int MAX_EXTEND_HOURS = 2;

    /** 종료 몇 분 전부터 연장할 수 있는지 (30분) */
    public static final long EXTEND_WINDOW_MS = 30 * USE_MINUTE_MS;

    /** 사용 시간이 끝나고 이만큼 지나도 퇴실·연장하지 않으면 자동 반납 + 위반 (30분) */
    public static final long OVERTIME_LIMIT_MS = 30 * USE_MINUTE_MS;

    /** 사용 시간 알림 시점 (종료 시각 기준): 10분 전 / 종료 / 15분 초과 / 20분 초과(최종 경고) */
    public static final long[] TIME_ALERT_TIMES = {
            -10 * USE_MINUTE_MS, 0, 15 * USE_MINUTE_MS, OVERTIME_LIMIT_MS - 10 * USE_MINUTE_MS};

    // ===== 패널티 (기획서 4-6) =====
    /** 이 횟수마다 이용 정지 */
    public static final int VIOLATIONS_PER_SUSPENSION = 3;

    /** 정지 기간의 단위. 3회 → 1단위, 6회 → 2단위 … (시연 모드에서는 2분) */
    public static final long SUSPENSION_UNIT_MS = DEMO_MODE ? 2 * MINUTE : 7 * 24 * HOUR;

    /** 비콘이 감지되는 동안 lastSeen(생존 신고)을 서버에 갱신하는 주기 */
    public static final long HEARTBEAT_MS = DEMO_MODE ? 3 * SECOND : MINUTE;

    /** 좌석 현황 화면의 경과 시간 표시를 갱신하는 주기 */
    public static final long SEAT_LIST_REFRESH_MS = DEMO_MODE ? SECOND : 30 * SECOND;

    /** 홈 치와와가 일상 행동(독서·낮잠·커피 …)을 바꾸는 주기 */
    public static final long DAILY_ACTION_MS = DEMO_MODE ? MINUTE : 30 * MINUTE;

    // ===== 유틸 =====
    public static String toEmail(String studentId) {
        return studentId + EMAIL_DOMAIN;
    }

    public static String toStudentId(String email) {
        if (email == null) return "";
        int at = email.indexOf('@');
        return at >= 0 ? email.substring(0, at) : email;
    }
}
