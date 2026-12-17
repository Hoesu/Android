package com.libraryseat.app.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.Transaction;
import com.libraryseat.app.AppConfig;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;

/**
 * 사용자 위반 기록과 이용 정지 처리 (기획서 4-6), 착석 시간 기록 (기획서 4-8 엉덩이 랭킹).
 *
 * 위반 3회마다 정지되고, 정지 기간은 1주일씩 늘어난다.
 *   3회 → 1주일, 6회 → 2주일, 9회 → 3주일 … (3N회 → N주일)
 * 위반 기록은 초기화하지 않는다.
 */
public final class UserRepository {

    private UserRepository() {
    }

    /** 위반 횟수에 따른 정지 기간 (정지 대상이 아니면 0) */
    public static long suspensionFor(long violations) {
        if (violations <= 0 || violations % AppConfig.VIOLATIONS_PER_SUSPENSION != 0) return 0;
        long units = violations / AppConfig.VIOLATIONS_PER_SUSPENSION;
        return units * AppConfig.SUSPENSION_UNIT_MS;
    }

    /**
     * 위반 1회를 추가하고, 정지 대상이면 정지 해제 시각을 설정한다.
     * 다른 사람의 휴대폰이 대신 기록할 수도 있으므로 트랜잭션으로 처리한다.
     * 기록이 끝나면(성공·실패 모두) onDone을 실행한다.
     */
    public static void addViolation(String studentId, Runnable onDone) {
        final long now = FirebaseRefs.serverNow();
        FirebaseRefs.users().child(studentId).runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData data) {
                Long v = data.child("violations").getValue(Long.class);
                long violations = (v == null ? 0 : v) + 1;
                data.child("violations").setValue(violations);

                long suspension = suspensionFor(violations);
                if (suspension > 0) {
                    data.child("suspendedUntil").setValue(now + suspension);
                } else if (!data.hasChild("suspendedUntil")) {
                    data.child("suspendedUntil").setValue(0);
                }
                return Transaction.success(data);
            }

            @Override
            public void onComplete(@Nullable DatabaseError error, boolean committed,
                                   @Nullable DataSnapshot snapshot) {
                // 결과는 users/{학번} 리스너(좌석 현황 화면)가 받아서 화면에 반영한다
                onDone.run();
            }
        });
    }

    /** 월 경계를 넘긴 감지 구간도 일별·월별 합계에 함께 반영한다. */
    static void addSeatedTime(String studentId, Map<LocalDate, Long> credited) {
        if (credited.isEmpty()) return;
        Map<String, Object> updates = new HashMap<>();
        Map<YearMonth, Long> totals = new HashMap<>();
        credited.forEach((day, seconds) -> {
            updates.put("dailySeconds/" + day, ServerValue.increment(seconds));
            totals.merge(YearMonth.from(day), seconds, Long::sum);
        });
        totals.forEach((month, seconds) ->
                updates.put("monthlySeconds/" + month, ServerValue.increment(seconds)));
        FirebaseRefs.users().child(studentId).updateChildren(updates)
                .addOnFailureListener(error -> android.util.Log.e("SeatCredit", "착석 시간 저장 실패", error));
    }
}
