package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.StringRes;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.MyScene;
import com.libraryseat.app.character.SceneLine;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.SeatState;
import com.libraryseat.app.databinding.ActivityProfileBinding;
import com.libraryseat.app.databinding.ViewInfoRowBinding;

/**
 * 내 프로필 화면 (윤지현 시안).
 * 캐릭터 + 내 상태 카드 + 학번 / 내 좌석 / 이용 상태 / 이번 달 착석 시간, 이용 기록 보기, 로그아웃.
 */
public class ProfileActivity extends StatusActivity {

    private ActivityProfileBinding binding;
    private final SceneLine sceneLine = new SceneLine();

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

        startStatus(null, false);
    }

    @Override
    protected void render() {
        long now = FirebaseRefs.serverNow();

        CharacterMood mood = status.mood(now);
        MyScene my = MyScene.of(this, status, now);
        Mascot.showLine(binding.character, mood, my.idle, sceneLine.line(this, mood, my.idle, my.timeArg));

        StatusCard.bind(binding.statusCard, status);

        row(binding.rowStudentId, R.string.profile_student_id, status.studentId);
        row(binding.rowSeat, R.string.profile_my_seat,
                status.mySeatId == null ? getString(R.string.profile_no_seat) : status.mySeatId);
        row(binding.rowState, R.string.profile_my_state, stateText(now));
        row(binding.rowMonth, R.string.profile_month, TimeFormat.duration(this, status.monthSeconds * 1000L));
    }

    private static void row(ViewInfoRowBinding row, @StringRes int label, String value) {
        row.tvLabel.setText(label);
        row.tvValue.setText(value);
    }

    private String stateText(long now) {
        if (status.isSuspended(now)) {
            return getString(R.string.my_suspended_format, TimeFormat.remaining(this, status.suspendedUntil - now));
        }
        SeatState state = status.myState(now);
        switch (state) {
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
}
