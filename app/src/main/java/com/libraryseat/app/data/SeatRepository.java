package com.libraryseat.app.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;
import com.libraryseat.app.AppConfig;

/**
 * 좌석 상태를 바꾸는 작업(체크인 / 외출 / 복귀 / 퇴실 / 자동 반납)을 모아둔 클래스.
 *
 * 모든 작업은 Firebase 트랜잭션(runTransaction)으로 처리한다.
 * 트랜잭션은 "현재 값을 읽고 → 조건을 확인하고 → 새 값을 쓰는" 과정을 한 번에 처리해서,
 * 두 사람이 동시에 같은 좌석에 체크인하는 경우에도 한 명만 성공하게 해준다.
 */
public final class SeatRepository {

    public interface Callback {
        void onSuccess();

        void onFailure();
    }

    private SeatRepository() {
    }

    /** 빈 좌석에 체크인. 이미 누가 쓰고 있으면 실패 */
    public static void checkIn(String seatId, String studentId, Callback cb) {
        final long now = FirebaseRefs.serverNow();
        run(seatId, cb, current -> {
            if (current != null && !Seat.STATUS_EMPTY.equals(current.status)) {
                return null; // 이미 사용 중 → 중단
            }
            Seat seat = new Seat();
            seat.status = Seat.STATUS_USING;
            seat.userId = studentId;
            seat.checkInAt = now;
            seat.lastSeen = now;
            seat.outAt = 0;
            return seat;
        }, result -> isMine(result, studentId) && Seat.STATUS_USING.equals(result.status));
    }

    /** 외출 처리. 내 좌석이고 사용 중일 때만 */
    public static void goOut(String seatId, String studentId, Callback cb) {
        final long now = FirebaseRefs.serverNow();
        run(seatId, cb, current -> {
            if (!isMine(current, studentId) || !Seat.STATUS_USING.equals(current.status)) return null;
            current.status = Seat.STATUS_OUT;
            current.outAt = now;
            return current;
        }, result -> isMine(result, studentId) && Seat.STATUS_OUT.equals(result.status));
    }

    /** 외출에서 복귀. 자기 좌석 NFC를 태그했다는 것 자체가 자리에 돌아왔다는 증거 */
    public static void comeBack(String seatId, String studentId, Callback cb) {
        final long now = FirebaseRefs.serverNow();
        run(seatId, cb, current -> {
            if (!isMine(current, studentId)) return null;
            current.status = Seat.STATUS_USING;
            current.outAt = 0;
            current.lastSeen = now;
            return current;
        }, result -> isMine(result, studentId) && Seat.STATUS_USING.equals(result.status));
    }

    /** 퇴실. 좌석을 빈 좌석으로 되돌린다 */
    public static void checkOut(String seatId, String studentId, Callback cb) {
        run(seatId, cb, current -> {
            if (!isMine(current, studentId)) return null;
            return Seat.empty();
        }, result -> result == null || Seat.STATUS_EMPTY.equals(result.status));
    }

    // ===== 자동 반납 (기획서 4-5, 6-3) =====

    /** 자리 비움(외출·무단)이 반납 기준 시간을 넘었는지 */
    public static boolean isExpired(@Nullable Seat seat, long now) {
        SeatState state = SeatState.of(seat, now);
        if (state != SeatState.OUT && state != SeatState.AWAY) return false;
        return now - SeatState.awaySince(seat) > AppConfig.RETURN_LIMIT_MS;
    }

    /**
     * 기준 시간이 지난 좌석이면 빈 좌석으로 되돌리고, 원래 사용자에게 위반 1회를 기록한다.
     * 여러 휴대폰이 동시에 시도해도 트랜잭션 덕분에 한 번만 반납·기록된다.
     * 반납했으면 onSuccess, 반납할 필요가 없었으면 onFailure.
     */
    public static void releaseIfExpired(String seatId, Callback cb) {
        final long now = FirebaseRefs.serverNow();
        // 트랜잭션이 여러 번 다시 실행될 수 있어서, 마지막 실행에서 반납한 사용자를 기록해 둔다
        final String[] releasedUser = {null};

        FirebaseRefs.seats().child(seatId).runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData data) {
                releasedUser[0] = null;
                Seat current = data.getValue(Seat.class);
                if (current == null) return Transaction.success(data); // 캐시 없음 → 서버 값으로 재실행
                if (!isExpired(current, now)) return Transaction.abort();
                releasedUser[0] = current.userId;
                data.setValue(Seat.empty());
                return Transaction.success(data);
            }

            @Override
            public void onComplete(@Nullable DatabaseError error, boolean committed,
                                   @Nullable DataSnapshot snapshot) {
                if (error == null && committed && releasedUser[0] != null && !releasedUser[0].isEmpty()) {
                    // 위반 기록까지 끝난 뒤에 성공을 알린다 (바로 다음에 정지 여부를 확인할 수 있게)
                    UserRepository.addViolation(releasedUser[0], cb::onSuccess);
                } else {
                    cb.onFailure();
                }
            }
        });
    }

    /** 좌석 전체 중 기준 시간이 지난 좌석을 모두 반납한 뒤 done을 실행한다 */
    public static void releaseAllExpired(DataSnapshot seatsSnap, Runnable done) {
        long now = FirebaseRefs.serverNow();
        java.util.List<String> expired = new java.util.ArrayList<>();
        for (String id : AppConfig.SEAT_IDS) {
            if (isExpired(seatsSnap.child(id).getValue(Seat.class), now)) expired.add(id);
        }
        if (expired.isEmpty()) {
            done.run();
            return;
        }
        final int[] remaining = {expired.size()};
        Callback countDown = new Callback() {
            @Override
            public void onSuccess() {
                if (--remaining[0] == 0) done.run();
            }

            @Override
            public void onFailure() {
                if (--remaining[0] == 0) done.run();
            }
        };
        for (String id : expired) releaseIfExpired(id, countDown);
    }

    // ===== 내부 =====

    private static boolean isMine(@Nullable Seat seat, String studentId) {
        return seat != null
                && !Seat.STATUS_EMPTY.equals(seat.status)
                && studentId.equals(seat.userId);
    }

    /** 현재 좌석 값을 받아 새 값을 돌려준다. null을 돌려주면 트랜잭션을 중단한다 */
    private interface Updater {
        @Nullable
        Seat update(@Nullable Seat current);
    }

    /** 트랜잭션이 끝난 뒤 최종 값이 원하는 상태인지 확인한다 */
    private interface Verifier {
        boolean ok(@Nullable Seat result);
    }

    /*
     * 주의: 트랜잭션은 처음에 휴대폰에 캐시된 값으로 먼저 실행되는데, 캐시가 없으면 current가 null로 들어온다.
     * 이때 바로 중단해 버리면 서버의 실제 값을 확인하지 못하므로, null이면 값을 바꾸지 않고 진행시켜
     * 서버가 실제 값으로 다시 실행하게 한다. 그리고 끝난 뒤 Verifier로 결과를 확인한다.
     */
    private static void run(String seatId, Callback cb, Updater updater, Verifier verifier) {
        FirebaseRefs.seats().child(seatId).runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData data) {
                Seat current = data.getValue(Seat.class);
                Seat next = updater.update(current);
                if (next == null) {
                    return current == null ? Transaction.success(data) : Transaction.abort();
                }
                data.setValue(next);
                return Transaction.success(data);
            }

            @Override
            public void onComplete(@Nullable DatabaseError error, boolean committed,
                                   @Nullable DataSnapshot snapshot) {
                Seat result = snapshot == null ? null : snapshot.getValue(Seat.class);
                if (error == null && committed && verifier.ok(result)) cb.onSuccess();
                else cb.onFailure();
            }
        });
    }
}
