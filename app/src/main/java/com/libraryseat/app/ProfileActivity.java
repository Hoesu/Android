package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.ValueEventListener;
import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.MyScene;
import com.libraryseat.app.character.SceneLine;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.data.MonthKey;
import com.libraryseat.app.data.SeatState;
import com.libraryseat.app.databinding.ActivityProfileBinding;

/**
 * 내 프로필 화면 (윤지현 시안 + 이용 통계).
 * - 캐릭터 + 내 상태 카드
 * - 이용 통계: 총 이용 횟수, 정상 퇴실 비율, 누적 착석 시간 (전체 기간)
 * - 내 정보: 학번 / 내 좌석 / 이용 상태 / 이번 달 착석 시간과 랭킹 순위 (누르면 랭킹 화면)
 * - 이용 기록 보기, 로그아웃
 */
public class ProfileActivity extends StatusActivity {

    private ActivityProfileBinding binding;
    private final SceneLine sceneLine = new SceneLine();

    /** 전체 이용 기록 (통계용) */
    private DatabaseReference historyRef;
    private ValueEventListener historyListener;
    private int totalCount = 0;
    private int checkoutCount = 0;

    /** 전체 사용자 (이번 달 순위, 내 누적 착석 시간) */
    private ValueEventListener usersListener;
    private int monthRank = 0;
    private long totalSeconds = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityProfileBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnHistory.setOnClickListener(v -> startActivity(new Intent(this, HistoryActivity.class)));
        binding.btnLogout.setOnClickListener(v -> confirmLogout());

        // 고정된 글자: 통계 칸 이름, 정보 줄 이름
        binding.statCount.tvStatLabel.setText(R.string.profile_stat_count);
        binding.statCheckout.tvStatLabel.setText(R.string.profile_stat_checkout);
        binding.statTotal.tvStatLabel.setText(R.string.profile_stat_total);
        binding.rowStudentId.tvLabel.setText(R.string.profile_student_id);
        binding.rowSeat.tvLabel.setText(R.string.profile_my_seat);
        binding.rowState.tvLabel.setText(R.string.profile_my_state);
        binding.rowMonth.tvLabel.setText(R.string.profile_month);
        // 이번 달 착석 줄은 누르면 랭킹 화면으로
        binding.rowMonth.ivArrow.setVisibility(View.VISIBLE);
        binding.rowMonth.getRoot().setOnClickListener(v -> startActivity(new Intent(this, RankingActivity.class)));

        startStatus(null, false);
        listenHistory();
        listenUsers();
    }

    /** 전체 이용 기록: 총 이용 횟수와 정상 퇴실 횟수 */
    private void listenHistory() {
        historyRef = FirebaseRefs.users().child(status.studentId).child("history");
        historyListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                totalCount = 0;
                checkoutCount = 0;
                for (String result : HistoryRepository.parse(snapshot)) {
                    totalCount++;
                    if (!HistoryRepository.isViolation(result)) checkoutCount++;
                }
                render();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
            }
        };
        historyRef.addValueEventListener(historyListener);
    }

    /** 전체 사용자: 이번 달 내 순위(나보다 많이 앉은 사람 수 + 1)와 내 누적 착석 시간(모든 달 합) */
    private void listenUsers() {
        usersListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String month = MonthKey.of(FirebaseRefs.serverNow());
                DataSnapshot me = snapshot.child(status.studentId).child("monthlySeconds");
                Long mine = me.child(month).getValue(Long.class);
                long my = mine == null ? 0 : mine;

                monthRank = 0;
                if (my > 0) {
                    monthRank = 1;
                    for (DataSnapshot user : snapshot.getChildren()) {
                        Long s = user.child("monthlySeconds").child(month).getValue(Long.class);
                        if (s != null && s > my) monthRank++;
                    }
                }

                totalSeconds = 0;
                for (DataSnapshot m : me.getChildren()) {
                    Long s = m.getValue(Long.class);
                    if (s != null) totalSeconds += s;
                }
                render();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
            }
        };
        FirebaseRefs.users().addValueEventListener(usersListener);
    }

    @Override
    protected void render() {
        if (binding == null) return;
        long now = FirebaseRefs.serverNow();

        CharacterMood mood = status.mood(now);
        MyScene my = MyScene.of(this, status, now);
        Mascot.showLine(binding.character, mood, my.idle, sceneLine.line(this, mood, my.idle, my.timeArg));

        StatusCard.bind(binding.statusCard, status);

        // 이용 통계
        binding.statCount.tvStatValue.setText(getString(R.string.profile_count_format, totalCount));
        binding.statCheckout.tvStatValue.setText(totalCount == 0 ? getString(R.string.profile_stat_none)
                : getString(R.string.profile_percent_format, Math.round(100f * checkoutCount / totalCount)));
        binding.statTotal.tvStatValue.setText(shortDuration(totalSeconds));

        // 내 정보
        binding.rowStudentId.tvValue.setText(status.studentId);
        binding.rowSeat.tvValue.setText(status.mySeatId == null ? getString(R.string.profile_no_seat) : status.mySeatId);
        binding.rowState.tvValue.setText(stateText(now));
        binding.rowState.tvValue.setTextColor(getColor(isWarning(now) ? R.color.violation_text : R.color.text_main));
        binding.rowMonth.tvValue.setText(monthText());
    }

    /** 통계 칸용 짧은 시간: 1시간 이상이면 "46시간", 아니면 "32분" */
    private String shortDuration(long seconds) {
        long hours = seconds / 3600;
        return hours > 0 ? getString(R.string.profile_hours_format, (int) hours)
                : getString(R.string.profile_minutes_format, (int) (seconds / 60));
    }

    /** "46시간 32분 · 2위" / "아직 기록 없음" */
    private String monthText() {
        if (status.monthSeconds <= 0) return getString(R.string.profile_month_none);
        String time = TimeFormat.duration(this, status.monthSeconds * 1000L);
        return monthRank > 0 ? getString(R.string.profile_month_rank_format, time, monthRank) : time;
    }

    /** 이용 정지, 자리 비움, 시간 초과는 빨간 글씨로 */
    private boolean isWarning(long now) {
        if (status.isSuspended(now)) return true;
        SeatState s = status.myState(now);
        return s == SeatState.AWAY || s == SeatState.OVERTIME;
    }

    private String stateText(long now) {
        if (status.isSuspended(now)) {
            return getString(R.string.my_suspended_format, TimeFormat.remaining(this, status.suspendedUntil - now));
        }
        switch (status.myState(now)) {
            case USING:
                return getString(R.string.seat_using);
            case OUT:
                return getString(R.string.profile_state_out);
            case AWAY:
                return getString(R.string.profile_state_away);
            case OVERTIME:
                return getString(R.string.profile_state_overtime);
            default:
                return getString(R.string.profile_state_none);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (historyListener != null) historyRef.removeEventListener(historyListener);
        if (usersListener != null) FirebaseRefs.users().removeEventListener(usersListener);
    }
}
