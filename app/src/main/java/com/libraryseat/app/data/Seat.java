package com.libraryseat.app.data;

/**
 * Firebase의 seats/{좌석ID} 노드 하나에 대응하는 DTO.
 * Firebase가 값을 자동으로 채워 넣으려면 빈 생성자와 public 필드(또는 getter/setter)가 필요하다.
 * 데이터 구조는 기획서 6-2 참고.
 */
public class Seat {

    public static final String STATUS_EMPTY = "empty";
    public static final String STATUS_USING = "using";
    public static final String STATUS_OUT = "out";

    public String status = STATUS_EMPTY;
    public String userId = "";
    public long checkInAt;   // 체크인 시각 (서버 시각, ms)
    public long endAt;       // 사용 종료 시각 (연장·외출 복귀 때 뒤로 밀림. 0이면 시간 제한 없음 = v0.4 이전 데이터)
    public long outAt;       // 외출 태그 시각 (외출 중이 아니면 0)
    public Long creditedSeconds; // 이번 이용에서 인정한 초. 집계 도입 전 입실은 null
    public long lastSeen;    // 비콘 마지막 감지 시각

    public Seat() {
        // Firebase 역직렬화용 빈 생성자
    }

    /** 좌석 노드가 아직 DB에 없을 때 쓰는 빈 좌석 */
    public static Seat empty() {
        return new Seat();
    }
}
