package com.libraryseat.app.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.Query;
import com.google.firebase.database.ValueEventListener;
import com.libraryseat.app.AppConfig;
import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.MorningReminder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * '나'의 현재 상태를 실시간으로 모아 두는 클래스.
 * 홈·좌석 현황·프로필 화면이 같은 정보를 쓰므로 한곳에서 구독한다.
 *
 * 구독하는 것: seats(내 좌석 + 전체 좌석), users/{학번}(닉네임·위반·정지·이번 달 착석), 최근 5회 이용 기록
 * 함께 하는 일:
 * - 좌석 데이터가 바뀌거나 refresh()가 불릴 때, 반납 기준을 넘긴 좌석을 반납한다 (기획서 6-3)
 * - 정지 상태가 바뀌면 정지 중 아침 알림을 예약/취소한다 (기획서 4-7)
 */
public class MyStatus {

    public interface Listener {
        /** 상태가 바뀌었을 때 (화면 다시 그리기) */
        void onMyStatusChanged();

        /** DB를 읽지 못했을 때 */
        default void onMyStatusError(String message) {
        }
    }

    public final String studentId;
    public String nickname = "";
    public long violations = 0;
    public long suspendedUntil = 0;
    /** 이번 달 누적 착석 시간(초) */
    public long monthSeconds = 0;
    public DataSnapshot userData;
    private List<Visit> completed = new ArrayList<>();

    public List<Visit> visits() {
        List<Visit> result = new ArrayList<>();
        if (mySeat != null && mySeat.checkInAt > 0) {
            result.add(new Visit(mySeat.checkInAt, null, null, mySeat.creditedSeconds));
        }
        result.addAll(completed);
        return result;
    }

    private final Attendance attendance = new Attendance();

    public int attendanceDays(long now) {
        return attendance.days(now, mySeat == null ? 0 : mySeat.checkInAt);
    }
    /** 최근 이용 결과 (오래된 것 → 최근 것) */
    public List<String> recent = new ArrayList<>();
    /** 내 좌석 (없으면 null) */
    @Nullable
    public String mySeatId;
    @Nullable
    public Seat mySeat;
    /** 전체 좌석 (아직 못 읽었으면 null) */
    @Nullable
    public DataSnapshot seats;

    private final Context app;
    private final Listener listener;
    private ValueEventListener seatsListener;
    private ValueEventListener userListener;
    private ValueEventListener recentListener;
    private Query recentQuery;
    /** 지금 반납 처리 중인 좌석 (같은 좌석을 중복으로 처리하지 않도록) */
    private final Set<String> releasing = new HashSet<>();

    public MyStatus(Context ctx, Listener listener) {
        this(ctx, listener, null);
    }

    private final DemoAccount demo;

    public MyStatus(Context ctx, Listener listener, DemoAccount demo) {
        this.app = ctx.getApplicationContext();
        this.listener = listener;
        this.demo = demo;
        this.studentId = demo == null ? FirebaseRefs.currentStudentId() : DemoAccount.ID;
    }

    public void refreshDemo(long now) {
        if (demo == null) return;
        nickname = demo.nickname;
        violations = demo.violations;
        suspendedUntil = demo.suspendedUntil;
        monthSeconds = demo.seconds(java.time.YearMonth.from(SeatCredit.date(now)));
        completed = demo.history;
        attendance.clear();
        for (Visit entry : completed) attendance.record(entry.start);
        recent.clear();
        for (int i = Math.min(completed.size(), CharacterMood.RECENT_COUNT) - 1; i >= 0; i--) {
            recent.add(completed.get(i).result);
        }
        Seat seat = demo.seats.get("A-01");
        mySeat = seat != null && studentId.equals(seat.userId) ? seat : null;
        mySeatId = mySeat == null ? null : "A-01";
    }

    // ===== 계산 =====

    public boolean isSuspended(long now) {
        return suspendedUntil > now;
    }

    /** 캐릭터 모드: 정지 중이면 악마, 아니면 최근 5회 중 위반 횟수로 (기획서 4-7) */
    public CharacterMood mood(long now) {
        return CharacterMood.of(isSuspended(now), HistoryRepository.countViolations(recent));
    }

    public SeatState myState(long now) {
        return mySeat == null ? SeatState.EMPTY : SeatState.of(mySeat, now);
    }

    /** 위반 3회마다 정지: 다음 정지까지 남은 횟수 */
    public long toNextSuspension() {
        return AppConfig.VIOLATIONS_PER_SUSPENSION - violations % AppConfig.VIOLATIONS_PER_SUSPENSION;
    }

    // ===== 구독 =====

    public void start() {
        if (demo != null) return;
        FirebaseRefs.startServerTimeSync();
        if (studentId.isEmpty()) return;

        seatsListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                seats = snapshot;
                mySeatId = null;
                mySeat = null;
                for (String id : AppConfig.SEAT_IDS) {
                    Seat s = snapshot.child(id).getValue(Seat.class);
                    if (s != null && !Seat.STATUS_EMPTY.equals(s.status) && studentId.equals(s.userId)) {
                        mySeatId = id;
                        mySeat = s;
                        break;
                    }
                }
                releaseExpiredSeats();
                listener.onMyStatusChanged();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (seatsListener == this) reportError(error);
            }
        };
        FirebaseRefs.seats().addValueEventListener(seatsListener);

        userListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String nick = snapshot.child("nickname").getValue(String.class);
                Long v = snapshot.child("violations").getValue(Long.class);
                Long until = snapshot.child("suspendedUntil").getValue(Long.class);
                Long month = snapshot.child("monthlySeconds")
                        .child(MonthKey.of(FirebaseRefs.serverNow())).getValue(Long.class);
                nickname = nick == null ? "" : nick;
                violations = v == null ? 0 : v;
                suspendedUntil = until == null ? 0 : until;
                monthSeconds = month == null ? 0 : month;
                userData = snapshot;
                completed = Visit.parse(snapshot.child("history"));
                attendance.clear();
                for (Visit visit : completed) attendance.record(visit.start);
                // 정지 중이면 아침 알림 예약, 아니면 취소
                MorningReminder.update(app, suspendedUntil);
                listener.onMyStatusChanged();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (userListener == this) reportError(error);
            }
        };
        FirebaseRefs.users().child(studentId).addValueEventListener(userListener);

        // 최근 5회 이용 기록: 이용이 끝날 때마다 캐릭터 모드가 바로 바뀐다
        recentQuery = HistoryRepository.recentQuery(studentId);
        recentListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                recent = HistoryRepository.parse(snapshot);
                listener.onMyStatusChanged();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
            }
        };
        recentQuery.addValueEventListener(recentListener);

    }

    private void reportError(DatabaseError error) {
        // 로그아웃 후 이전 화면에서 늦게 도착한 권한 오류는 표시하지 않는다.
        if (error.getCode() == DatabaseError.PERMISSION_DENIED
                && !studentId.equals(FirebaseRefs.currentStudentId())) return;
        listener.onMyStatusError(error.getMessage());
    }

    public void stop() {
        if (seatsListener != null) FirebaseRefs.seats().removeEventListener(seatsListener);
        if (userListener != null) FirebaseRefs.users().child(studentId).removeEventListener(userListener);
        if (recentListener != null) recentQuery.removeEventListener(recentListener);
        seatsListener = null;
        userListener = null;
        recentListener = null;
    }

    // ===== 자동 반납 =====

    /** 반납 기준을 넘긴 좌석을 반납한다. 실제 반납·위반 기록은 트랜잭션이 한 번만 처리한다 */
    public void releaseExpiredSeats() {
        if (seats == null) return;
        long now = FirebaseRefs.serverNow();
        for (String id : AppConfig.SEAT_IDS) {
            Seat seat = seats.child(id).getValue(Seat.class);
            if (releasing.contains(id) || !SeatRepository.isExpired(seat, now)) continue;
            releasing.add(id);
            SeatRepository.releaseIfExpired(id, new SeatRepository.Callback() {
                @Override
                public void onSuccess() {
                    releasing.remove(id);
                }

                @Override
                public void onFailure() {
                    releasing.remove(id);
                }
            });
        }
    }
}
