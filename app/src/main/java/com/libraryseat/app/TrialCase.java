package com.libraryseat.app;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import com.google.firebase.database.DataSnapshot;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.data.MyStatus;
import com.libraryseat.app.data.UserRepository;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 재판 한 건(= 위반으로 끝난 이용 기록 한 줄).
 *
 * 재판은 이미 확정된 처벌(자동 반납·위반·정지)을 보여주는 연출일 뿐이라 Firebase에는 아무것도 쓰지 않는다.
 * 사건 번호는 users/{학번}/history의 push 키를 그대로 쓰고,
 * 재판을 끝까지 본 사건만 휴대폰(SharedPreferences)에 '완료'로 저장한다.
 * → 재판 도중 앱을 끄면 완료로 저장되지 않아 다음 실행 때 다시 진행된다.
 */
public final class TrialCase {
    private static final String PREFS = "trial";

    /** 사건 번호 (이용 기록 키). 체험 계정은 null */
    @Nullable public final String key;
    /** 위반 사유: HistoryRepository.RESULT_AWAY / RESULT_OVERTIME */
    public final String reason;
    /** 이 위반으로 시작된 이용 정지 기간 (정지 대상이 아니면 0) */
    public final long suspensionMs;

    public TrialCase(@Nullable String key, String reason, long suspensionMs) {
        this.key = key;
        this.reason = reason;
        this.suspensionMs = suspensionMs;
    }

    /**
     * 아직 재판하지 않은 사건 중 가장 오래된 것. 없으면 null.
     * 퇴실(자발적 해결)로 끝난 이용은 위반이 아니므로 처음부터 대상이 아니다.
     */
    @Nullable
    public static TrialCase pending(Context ctx, MyStatus status, long now) {
        if (status.userData == null || status.studentId.isEmpty()) return null;
        SharedPreferences prefs = prefs(ctx);
        String baselineKey = "baseline_" + status.studentId;
        // 이 기능이 들어오기 전의 지난 위반까지 한꺼번에 재판하지 않도록, 처음 확인한 시각부터 센다
        if (!prefs.contains(baselineKey)) {
            prefs.edit().putLong(baselineKey, now).apply();
            return null;
        }
        long baseline = prefs.getLong(baselineKey, now);
        Set<String> done = prefs.getStringSet(doneKey(status.studentId), new HashSet<>());

        List<DataSnapshot> violations = new ArrayList<>();
        for (DataSnapshot entry : status.userData.child("history").getChildren()) {
            if (HistoryRepository.isViolation(entry.child("result").getValue(String.class))) violations.add(entry);
        }
        // 반납 시 이용 기록이 먼저 저장되고 위반 횟수는 그다음에 오른다. 횟수가 따라올 때까지 기다린다
        if (status.violations < violations.size()) return null;

        for (int i = 0; i < violations.size(); i++) {
            DataSnapshot entry = violations.get(i);
            Long ended = entry.child("endedAt").getValue(Long.class);
            if (ended == null || ended <= baseline || done.contains(entry.getKey())) continue;
            // 이 위반이 몇 번째 위반이었는지 → 그때 정지가 시작됐는지 (UserRepository와 같은 규칙)
            long ordinal = status.violations - (violations.size() - 1 - i);
            return new TrialCase(entry.getKey(), entry.child("result").getValue(String.class),
                    UserRepository.suspensionFor(ordinal));
        }
        return null;
    }

    /** 판결 연출까지 끝난 사건을 완료로 저장한다 (같은 사건은 다시 재판하지 않는다) */
    public static void markDone(Context ctx, String studentId, String key) {
        SharedPreferences prefs = prefs(ctx);
        Set<String> done = new HashSet<>(prefs.getStringSet(doneKey(studentId), new HashSet<>()));
        done.add(key);
        prefs.edit().putStringSet(doneKey(studentId), done).apply();
    }

    private static String doneKey(String studentId) {
        return "done_" + studentId;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
