package com.libraryseat.app.character;

/**
 * 캐릭터가 등장하는 상황 목록 (기획서 4-7).
 *
 * 상황마다 key가 있고, 대사·그림 리소스는 key로 이름을 만들어 찾는다 (Mascot 참고).
 *   대사: char_{key}_{모드} → char_{key}
 *   그림: character_{key}_{모드} → character_{key} → character_{모드}
 * 현재 무단 자리 비움이나 시간 초과는 모드와 무관하게 해당 상황의 공통 대사와 분노 그림을 쓴다.
 *
 * label과 sampleArgs는 '캐릭터 미리보기' 화면에서 쓴다. (sampleArgs = 대사 빈칸 %1$s, %2$s에 넣어 볼 예시 값)
 */
public enum Scene {
    // ===== 홈 화면 (큰 인사말. %1$s=닉네임) =====
    HOME_NO_SEAT("home_no_seat", "홈 · 좌석 없음", "열공러"),
    HOME_USING("home_using", "홈 · 사용 중", "열공러"),
    HOME_OUT("home_out", "홈 · 외출 중", "열공러"),
    HOME_AWAY("home_away", "홈 · 무단 자리 비움", "열공러"),
    HOME_OVERTIME("home_overtime", "홈 · 사용 시간 초과", "열공러"),
    HOME_SUSPENDED("home_suspended", "홈 · 이용 정지 중", "열공러"),

    // ===== 좌석 현황·프로필 화면 (말풍선) =====
    IDLE_NO_SEAT("idle_no_seat", "좌석 현황 · 좌석 없음"),
    IDLE_USING("idle_using", "좌석 현황 · 사용 중"),
    IDLE_OUT("idle_out", "좌석 현황 · 외출 중", "1시간 30분"),
    IDLE_AWAY("idle_away", "좌석 현황 · 무단 자리 비움", "1시간 50분"),
    IDLE_OVERTIME("idle_overtime", "좌석 현황 · 사용 시간 초과", "20분"),
    IDLE_SUSPENDED("idle_suspended", "좌석 현황 · 이용 정지 중", "3일"),

    // ===== NFC 태그 결과 화면 =====
    CHOOSE_HOURS("choose_hours", "NFC · 빈 좌석 → 사용 시간 선택"),
    CHECKIN("checkin", "NFC · 체크인 완료", "A-01", "15:30"),
    EXTEND("extend", "NFC · 연장 완료", "17:30"),
    GO_OUT("go_out", "NFC · 외출", "A-01"),
    COME_BACK("come_back", "NFC · 복귀", "A-01"),
    CHECK_OUT("check_out", "NFC · 퇴실", "A-01"),
    CHOOSE_ACTION("choose_action", "NFC · 내 좌석 → 외출/연장/퇴실 선택"),
    CHOOSE_ACTION_AWAY("choose_action_away", "NFC · 자리 비움 감지"),
    EXTEND_OVERTIME("extend_overtime", "NFC · 시간 초과 중 연장 선택"),
    CHOOSE_ACTION_OVERTIME("choose_action_overtime", "NFC · 시간 초과 중 → 연장/퇴실 선택"),
    SUSPENDED("suspended", "NFC · 정지 중 체크인 거부", "3일"),
    ALREADY_HAVE_SEAT("already_have_seat", "NFC · 이미 다른 좌석 사용 중", "A-02"),
    SEAT_TAKEN("seat_taken", "NFC · 남이 쓰는 좌석"),
    ERROR("error", "NFC · 오류 / 로그인 필요"),

    // ===== 기타 화면·알림 =====
    WELCOME("welcome", "가입 · 닉네임 설정"),
    RANK_TOP("rank_top", "랭킹 · 이번 달 3위 안", "2", "11시간 30분"),
    RANK_NORMAL("rank_normal", "랭킹 · 4위 이하", "7", "3시간 10분"),
    RANK_NONE("rank_none", "랭킹 · 이번 달 기록 없음"),
    MORNING("morning", "알림 · 정지 중 아침 8시", "3일");

    public final String key;
    public final String label;
    public final Object[] sampleArgs;

    Scene(String key, String label, Object... sampleArgs) {
        this.key = key;
        this.label = label;
        this.sampleArgs = sampleArgs;
    }
}
