package com.libraryseat.app.data;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.libraryseat.app.AppConfig;

import java.util.HashMap;
import java.util.Map;

/**
 * Firebase 접근을 한곳에 모은 도우미 클래스.
 * - DB 경로(seats, users)를 문자열로 여기저기 쓰지 않도록 메서드로 제공한다.
 * - 서버 시각 보정값(serverTimeOffset)을 계속 받아서 "지금 서버 시각"을 계산해 준다.
 */
public final class FirebaseRefs {

    private static long serverTimeOffset = 0;
    private static boolean offsetListening = false;

    private FirebaseRefs() {
    }

    public static FirebaseDatabase db() {
        return FirebaseDatabase.getInstance(AppConfig.DB_URL);
    }

    public static DatabaseReference seats() {
        return db().getReference("seats");
    }

    public static DatabaseReference users() {
        return db().getReference("users");
    }

    /** 닉네임 중복 방지용 (소문자 닉네임 → 학번) */
    public static DatabaseReference nicknames() {
        return db().getReference("nicknames");
    }

    /** 프로필 사진 (학번 → 작은 JPEG를 Base64 문자열로). users와 따로 두어 랭킹이 사진까지 받지 않게 한다 */
    public static DatabaseReference photos() {
        return db().getReference("photos");
    }

    /** 현재 로그인한 사용자의 학번 (로그인 안 했으면 빈 문자열) */
    public static String currentStudentId() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user == null ? "" : AppConfig.toStudentId(user.getEmail());
    }

    // ===== 서버 시각 =====

    /**
     * Firebase가 알려주는 "휴대폰 시계와 서버 시계의 차이"를 받아 둔다.
     * 휴대폰 시계를 조작해도 경과 시간 계산이 틀어지지 않게 하기 위함 (기획서 6-1).
     */
    public static void startServerTimeSync() {
        if (offsetListening) return;
        offsetListening = true;
        db().getReference(".info/serverTimeOffset").addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                Double offset = snapshot.getValue(Double.class);
                if (offset != null) serverTimeOffset = offset.longValue();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                offsetListening = false;
            }
        });
    }

    /** 서버 기준 현재 시각 (ms) */
    public static long serverNow() {
        return System.currentTimeMillis() + serverTimeOffset;
    }

    // ===== 사용자 =====

    /**
     * users/{학번}에 기본값이 없으면 채워 둔다.
     * 노드 전체가 아니라 빠진 항목만 채운다: 가입 직후 닉네임이 먼저 저장되어도 기본값이 빠지지 않게.
     */
    public static void ensureUserNode(String studentId) {
        DatabaseReference ref = users().child(studentId);
        ref.get().addOnSuccessListener(snapshot -> {
            Map<String, Object> missing = new HashMap<>();
            if (!snapshot.hasChild("violations")) missing.put("violations", 0);
            if (!snapshot.hasChild("suspendedUntil")) missing.put("suspendedUntil", 0);
            if (!missing.isEmpty()) ref.updateChildren(missing);
        });
    }
}
