package com.libraryseat.app.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;
import com.libraryseat.app.AppConfig;

import java.time.LocalDate;
import java.util.Map;

/**
 * 좌석 상태를 바꾸는 작업(체크인 / 외출 / 복귀 / 연장 / 퇴실 / 자동 반납)을 모아둔 클래스.
 *
 * 모든 작업은 Firebase 트랜잭션(runTransaction)으로 처리한다.
 * 트랜잭션은 "현재 값을 읽고 → 조건을 확인하고 → 새 값을 쓰는" 과정을 한 번에 처리해서,
 * 두 사람이 동시에 같은 좌석에 체크인하는 경우에도 한 명만 성공하게 해준다.
 *
 * 이용이 끝나는 작업(퇴실, 자동 반납)은 성공했을 때 이용 기록(HistoryRepository)을 남긴다.
 */
public final class SeatRepository {

    public interface Callback {
        // 경고를 해소하는 NFC 처리만 서버 승인 전의 임시 상태를 구독자에게 숨긴다.
        default boolean waitForCommit() { return false; }

        void onSuccess();

        void onFailure();
    }

    private SeatRepository() {
    }

    /** 빈 좌석에 체크인. 사용 시간(hours)을 정한다. 이미 누가 쓰고 있으면 실패 */
    public static void checkIn(String seatId, String studentId, int hours, Callback cb) {
        final long now = FirebaseRefs.serverNow();
        run(seatId, now, cb, current -> {
            if (current != null && !Seat.STATUS_EMPTY.equals(current.status)) {
                return null; // 이미 사용 중 → 중단
            }
            Seat seat = new Seat();
            seat.status = Seat.STATUS_USING;
            seat.userId = studentId;
            seat.checkInAt = now;
            seat.creditedSeconds = 0L;
            seat.endAt = now + hours * AppConfig.USE_HOUR_MS;
            seat.lastSeen = now;
            seat.outAt = 0;
            return seat;
        }, result -> isMine(result, studentId) && Seat.STATUS_USING.equals(result.status));
    }

    /** 외출 처리. 내 좌석이고 사용 중일 때만 (시간 초과 중에는 외출 불가: 퇴실이나 연장만) */
    public static void goOut(String seatId, String studentId, Callback cb) {
        final long now = FirebaseRefs.serverNow();
        run(seatId, now, cb, current -> {
            if (!isMine(current, studentId) || !Seat.STATUS_USING.equals(current.status)) return null;
            if (SeatState.isOvertime(current, now)) return null;
            current.status = Seat.STATUS_OUT;
            current.outAt = now;
            return current;
        }, result -> isMine(result, studentId) && Seat.STATUS_OUT.equals(result.status));
    }

    /**
     * 외출에서 복귀. 자기 좌석 NFC를 태그했다는 것 자체가 자리에 돌아왔다는 증거.
     * 외출 중에는 사용 시간이 멈추므로, 외출한 시간만큼 종료 시각을 뒤로 민다 (기획서 4-10).
     */
    public static void comeBack(String seatId, String studentId, Callback cb) {
        final long now = FirebaseRefs.serverNow();
        run(seatId, now, cb, current -> {
            if (!isMine(current, studentId)) return null;
            if (Seat.STATUS_OUT.equals(current.status) && current.endAt > 0 && current.outAt > 0) {
                current.endAt += Math.max(0, now - current.outAt);
            }
            current.status = Seat.STATUS_USING;
            current.outAt = 0;
            current.lastSeen = now;
            return current;
        }, result -> isMine(result, studentId) && Seat.STATUS_USING.equals(result.status));
    }

    /**
     * 사용 시간 연장 (기획서 4-10). 종료 30분 전부터(시간 초과 중 포함) 가능하고, 횟수 제한은 없다.
     * 연장 시간은 원래 종료 시각에 더한다. 자기 좌석에서 태그했으므로 자리에 있는 것으로 본다(lastSeen 갱신).
     */
    public static void extend(String seatId, String studentId, int hours, Callback cb) {
        final long now = FirebaseRefs.serverNow();
        run(seatId, now, cb, current -> {
            if (!isMine(current, studentId) || !SeatState.canExtend(current, now)) return null;
            current.endAt += hours * AppConfig.USE_HOUR_MS;
            current.lastSeen = now;
            return current;
        }, result -> isMine(result, studentId) && Seat.STATUS_USING.equals(result.status));
    }

    /** 같은 입실 건에만 감지를 반영한다. 여러 기기에서 동시에 감지해도 구간이 겹치지 않는다. */
    public static void heartbeat(String seatId, String studentId, long checkInAt) {
        long now = FirebaseRefs.serverNow();
        run(seatId, now, null, current -> {
            if (!isMine(current, studentId) || current.checkInAt != checkInAt
                    || !Seat.STATUS_USING.equals(current.status) || current.lastSeen >= now) return null;
            current.lastSeen = now;
            return current;
        }, result -> isMine(result, studentId) && result.checkInAt == checkInAt);
    }

    /** 퇴실. 좌석을 빈 좌석으로 되돌리고 이용 기록(정상 퇴실)을 남긴다 */
    public static void checkOut(String seatId, String studentId, Callback cb) {
        // 트랜잭션이 여러 번 다시 실행될 수 있어서, 마지막 실행에서 비운 좌석의 체크인 시각을 기억해 둔다
        final long[] checkedInAt = {0};
        final Long[] credited = {null};
        Callback recordThenNotify = new Callback() {
            @Override public boolean waitForCommit() { return cb.waitForCommit(); }

            @Override
            public void onSuccess() {
                if (checkedInAt[0] > 0) {
                    HistoryRepository.record(studentId, checkedInAt[0], HistoryRepository.RESULT_CHECKOUT, credited[0]);
                }
                cb.onSuccess();
            }

            @Override
            public void onFailure() {
                cb.onFailure();
            }
        };
        run(seatId, FirebaseRefs.serverNow(), recordThenNotify, current -> {
            checkedInAt[0] = 0;
            if (!isMine(current, studentId)) return null;
            checkedInAt[0] = current.checkInAt;
            credited[0] = current.creditedSeconds;
            return Seat.empty();
        }, result -> result == null || Seat.STATUS_EMPTY.equals(result.status));
    }

    // ===== 자동 반납 (기획서 4-5, 6-3) =====

    /**
     * 반납 대상인지. 아래 중 하나라도 해당하면 반납한다 (먼저 도달한 쪽, 한 번의 이용에 위반은 1회).
     * - 외출 2시간 초과
     * - 무단 자리 비움 2시간 초과
     * - 사용 시간 30분 초과 (v0.5)
     */
    public static boolean isExpired(@Nullable Seat seat, long now) {
        if (seat == null) return false;
        if (Seat.STATUS_OUT.equals(seat.status)) {
            return now - seat.outAt > AppConfig.RETURN_LIMIT_MS;
        }
        if (!Seat.STATUS_USING.equals(seat.status)) return false;
        if (now - seat.lastSeen > AppConfig.RETURN_LIMIT_MS) return true;
        return SeatState.isOvertime(seat, now) && now - seat.endAt > AppConfig.OVERTIME_LIMIT_MS;
    }

    /**
     * 기준 시간이 지난 좌석이면 빈 좌석으로 되돌리고, 원래 사용자에게 위반 1회를 기록한다.
     * 여러 휴대폰이 동시에 시도해도 트랜잭션 덕분에 한 번만 반납·기록된다.
     * 반납했으면 onSuccess, 반납할 필요가 없었으면 onFailure.
     */
    public static void releaseIfExpired(String seatId, Callback cb) {
        final long now = FirebaseRefs.serverNow();
        // 트랜잭션이 여러 번 다시 실행될 수 있어서, 마지막 실행에서 반납한 사용자·이유를 기록해 둔다
        final String[] releasedUser = {null};
        final String[] reason = {null};
        final long[] checkedInAt = {0};
        final Long[] credited = {null};

        FirebaseRefs.seats().child(seatId).runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData data) {
                releasedUser[0] = null;
                Seat current = data.getValue(Seat.class);
                if (current == null) return Transaction.success(data); // 캐시 없음 → 서버 값으로 재실행
                if (!isExpired(current, now)) return Transaction.abort();
                releasedUser[0] = current.userId;
                credited[0] = current.creditedSeconds;
                checkedInAt[0] = current.checkInAt;
                // 반납 이유: 자리 비움(외출·무단) 2시간 초과인지, 사용 시간 30분 초과인지
                boolean awayExpired = Seat.STATUS_OUT.equals(current.status)
                        || now - current.lastSeen > AppConfig.RETURN_LIMIT_MS;
                reason[0] = awayExpired ? HistoryRepository.RESULT_AWAY : HistoryRepository.RESULT_OVERTIME;
                data.setValue(Seat.empty());
                return Transaction.success(data);
            }

            @Override
            public void onComplete(@Nullable DatabaseError error, boolean committed,
                                   @Nullable DataSnapshot snapshot) {
                if (error == null && committed && releasedUser[0] != null && !releasedUser[0].isEmpty()) {
                    // 이용 기록(위반으로 끝남)을 남기고, 위반 기록까지 끝난 뒤에 성공을 알린다
                    // (바로 다음에 정지 여부를 확인할 수 있게)
                    HistoryRepository.record(releasedUser[0], checkedInAt[0], reason[0], credited[0]);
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
    private static void run(String seatId, long now, @Nullable Callback cb, Updater updater, Verifier verifier) {
        FirebaseRefs.seats().child(seatId).runTransaction(new Transaction.Handler() {
            private Map<LocalDate, Long> credit;
            private String owner;

            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData data) {
                Seat current = data.getValue(Seat.class);
                // Firebase는 충돌 시 재실행한다. 최종 커밋된 구간만 사용자 합계에 더한다.
                owner = current == null ? null : current.userId;
                if (isExpired(current, now)) return Transaction.abort();
                credit = SeatCredit.seconds(current, now);
                if (current != null && current.creditedSeconds != null) {
                    for (long seconds : credit.values()) current.creditedSeconds += seconds;
                }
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
                if (error == null && committed && verifier.ok(result)) {
                    if (owner != null && !credit.isEmpty()) UserRepository.addSeatedTime(owner, credit);
                    if (cb != null) cb.onSuccess();
                } else if (cb != null) {
                    cb.onFailure();
                }
            }
        }, cb == null || !cb.waitForCommit());
    }
}
