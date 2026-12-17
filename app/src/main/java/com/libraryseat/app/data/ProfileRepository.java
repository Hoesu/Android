package com.libraryseat.app.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 닉네임 프로필 (기획서 v0.5, 4-1).
 *
 * 닉네임 중복 방지: nicknames/{소문자 닉네임} = 학번 노드를 트랜잭션으로 "먼저 차지한 사람"만 쓸 수 있다.
 * 두 사람이 동시에 같은 닉네임을 골라도 한 명만 성공한다.
 */
public final class ProfileRepository {

    /** 2~10자, 한글·영문·숫자만 (Firebase 키에 쓸 수 없는 . # $ [ ] / 문자도 자연히 걸러진다) */
    private static final Pattern NICKNAME = Pattern.compile("^[가-힣a-zA-Z0-9]{2,10}$");

    public enum Result { OK, TAKEN, ERROR }

    public interface Callback {
        void onResult(Result result);
    }

    private ProfileRepository() {
    }

    public static boolean isValidNickname(String nickname) {
        return NICKNAME.matcher(nickname).matches();
    }

    /** 대소문자만 다른 닉네임(Abc / abc)도 같은 닉네임으로 본다 */
    private static String key(String nickname) {
        return nickname.toLowerCase(Locale.ROOT);
    }

    public static void rename(String studentId, String previous, String nickname, Callback cb) {
        claimNickname(studentId, nickname, result -> {
            if (result == Result.OK && isValidNickname(previous) && !key(previous).equals(key(nickname))) {
                // 이전 이름이 여전히 내 소유일 때만 반환한다.
                FirebaseRefs.nicknames().child(key(previous)).runTransaction(new Transaction.Handler() {
                    @NonNull
                    @Override
                    public Transaction.Result doTransaction(@NonNull MutableData current) {
                        String owner = current.getValue(String.class);
                        if (owner != null && !studentId.equals(owner)) return Transaction.abort();
                        current.setValue(null);
                        return Transaction.success(current);
                    }

                    @Override
                    public void onComplete(@Nullable DatabaseError error, boolean committed,
                                           @Nullable DataSnapshot snapshot) {
                        if (error != null) android.util.Log.w("ProfileRepository", "Nickname release failed", error.toException());
                    }
                });
            }
            cb.onResult(result);
        });
    }

    /** 닉네임을 차지하고, 성공하면 users/{학번}/nickname에 저장한다 */
    public static void claimNickname(String studentId, String nickname, Callback cb) {
        FirebaseRefs.nicknames().child(key(nickname)).runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData current) {
                String owner = current.getValue(String.class);
                if (owner == null || owner.equals(studentId)) {
                    current.setValue(studentId);
                    return Transaction.success(current);
                }
                return Transaction.abort(); // 다른 사람이 이미 사용 중
            }

            @Override
            public void onComplete(@Nullable DatabaseError error, boolean committed,
                                   @Nullable DataSnapshot snapshot) {
                if (error != null) {
                    cb.onResult(Result.ERROR);
                } else if (!committed) {
                    cb.onResult(Result.TAKEN);
                } else {
                    FirebaseRefs.users().child(studentId).child("nickname").setValue(nickname)
                            .addOnSuccessListener(v -> cb.onResult(Result.OK))
                            .addOnFailureListener(e -> cb.onResult(Result.ERROR));
                }
            }
        });
    }
}
