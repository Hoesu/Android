package com.libraryseat.app.data;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.Query;
import com.google.firebase.database.ServerValue;
import com.libraryseat.app.character.CharacterMood;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 이용 기록 (기획서 v0.5, 4-11).
 *
 * 이용 1회(체크인 ~ 퇴실/반납)가 끝날 때마다 users/{학번}/history에 한 줄씩 쌓는다.
 * push()로 만든 키는 시간 순서대로 정렬되므로, 마지막 5개가 곧 최근 5회다.
 * 최근 5회 중 위반으로 끝난 횟수로 캐릭터 모드(천사/의심/잔소리/악마)를 정한다.
 */
public final class HistoryRepository {

    /** 끝난 이유 */
    public static final String RESULT_CHECKOUT = "checkout"; // NFC 퇴실 (정상)
    public static final String RESULT_AWAY = "away";         // 자리 비움 2시간 초과로 반납 (위반)
    public static final String RESULT_OVERTIME = "overtime"; // 사용 시간 30분 초과로 반납 (위반)

    /** 이용 내역 화면에 보여줄 최대 개수 */
    public static final int LIST_COUNT = 30;

    /** 이용 1회 기록 */
    public static class Entry {
        public final long checkInAt;
        public final long endedAt;
        public final String result;

        public Entry(long checkInAt, long endedAt, String result) {
            this.checkInAt = checkInAt;
            this.endedAt = endedAt;
            this.result = result;
        }
    }

    public interface RecentCallback {
        void onLoaded(List<String> recentResults);
    }

    public interface MoodCallback {
        void onMood(CharacterMood mood);
    }

    private HistoryRepository() {
    }

    /** 이용 1회가 끝났을 때 기록한다 */
    public static void record(String studentId, long checkInAt, String result) {
        if (studentId == null || studentId.isEmpty()) return;
        Map<String, Object> entry = new HashMap<>();
        entry.put("checkInAt", checkInAt);
        entry.put("endedAt", ServerValue.TIMESTAMP);
        entry.put("result", result);
        FirebaseRefs.users().child(studentId).child("history").push().setValue(entry);
    }

    /** 최근 N회 기록을 가리키는 쿼리 (실시간 구독용) */
    public static Query recentQuery(String studentId) {
        return FirebaseRefs.users().child(studentId).child("history")
                .orderByKey().limitToLast(CharacterMood.RECENT_COUNT);
    }

    /** 쿼리 결과를 오래된 것 → 최근 것 순서의 결과 목록으로 바꾼다 */
    public static List<String> parse(DataSnapshot snapshot) {
        List<String> results = new ArrayList<>();
        for (DataSnapshot child : snapshot.getChildren()) {
            String r = child.child("result").getValue(String.class);
            results.add(r == null ? RESULT_CHECKOUT : r);
        }
        return results;
    }

    /** 이용 내역 화면용: 최근 LIST_COUNT회를 가리키는 쿼리 */
    public static Query listQuery(String studentId) {
        return FirebaseRefs.users().child(studentId).child("history")
                .orderByKey().limitToLast(LIST_COUNT);
    }

    /** 쿼리 결과를 최근 것 → 오래된 것 순서의 기록 목록으로 바꾼다 */
    public static List<Entry> parseEntries(DataSnapshot snapshot) {
        List<Entry> entries = new ArrayList<>();
        for (DataSnapshot child : snapshot.getChildren()) {
            Long in = child.child("checkInAt").getValue(Long.class);
            Long end = child.child("endedAt").getValue(Long.class);
            String r = child.child("result").getValue(String.class);
            entries.add(0, new Entry(in == null ? 0 : in, end == null ? 0 : end, r == null ? RESULT_CHECKOUT : r));
        }
        return entries;
    }

    public static boolean isViolation(String result) {
        return RESULT_AWAY.equals(result) || RESULT_OVERTIME.equals(result);
    }

    public static int countViolations(List<String> results) {
        int n = 0;
        for (String r : results) {
            if (isViolation(r)) n++;
        }
        return n;
    }

    /** 최근 기록을 한 번 읽어 온다 (실패하면 빈 목록) */
    public static void loadRecent(String studentId, RecentCallback cb) {
        recentQuery(studentId).get()
                .addOnSuccessListener(snap -> cb.onLoaded(parse(snap)))
                .addOnFailureListener(e -> cb.onLoaded(new ArrayList<>()));
    }

    /** 정지 여부 + 최근 기록으로 지금 캐릭터 모드를 한 번 계산한다 */
    public static void loadMood(String studentId, MoodCallback cb) {
        FirebaseRefs.users().child(studentId).child("suspendedUntil").get()
                .addOnCompleteListener(task -> {
                    Long until = task.isSuccessful() && task.getResult() != null
                            ? task.getResult().getValue(Long.class) : null;
                    boolean suspended = until != null && until > FirebaseRefs.serverNow();
                    loadRecent(studentId, recent ->
                            cb.onMood(CharacterMood.of(suspended, countViolations(recent))));
                });
    }
}
