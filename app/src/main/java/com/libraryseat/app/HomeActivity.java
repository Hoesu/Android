package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;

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
import com.libraryseat.app.databinding.ActivityHomeBinding;

/**
 * 홈 화면 (윤지현 시안). 로그인하면 처음 보는 화면.
 * - 캐릭터가 큰 글씨로 인사하고(상황·모드별 대사 char_home_*), 아래에 큰 캐릭터 그림을 보여준다.
 * - 지금 내 상태를 한 줄로 보여주고, 좌석 현황 / 엉덩이 랭킹 / 내 프로필로 이동한다.
 */
public class HomeActivity extends StatusActivity {

    private ActivityHomeBinding binding;
    private final SceneLine sceneLine = new SceneLine();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityHomeBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        // 시스템 바 여백을 레이아웃의 원래 여백(좌우 24dp)에 더한다
        int padH = binding.getRoot().getPaddingLeft();
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(padH + bars.left, bars.top, padH + bars.right, bars.bottom);
            return insets;
        });

        binding.btnSeats.setOnClickListener(v -> startActivity(new Intent(this, SeatListActivity.class)));
        binding.btnRanking.setOnClickListener(v -> startActivity(new Intent(this, RankingActivity.class)));
        binding.btnProfile.setOnClickListener(v -> startActivity(new Intent(this, ProfileActivity.class)));

        startStatus(binding.tvWarning, true);
    }

    @Override
    protected void render() {
        long now = FirebaseRefs.serverNow();
        CharacterMood mood = status.mood(now);
        MyScene my = MyScene.of(this, status, now);

        // 인사말 대사 (%1$s = 닉네임)
        String name = status.nickname.isEmpty() ? status.studentId : status.nickname;
        binding.tvHeadline.setText(sceneLine.line(this, mood, my.home, name));
        binding.ivCharacter.play(Mascot.image(this, mood, my.home, my.elapsedMs, 0));
        binding.tvSubline.setText(subline(now));
    }

    /** 지금 상태 한 줄 */
    private String subline(long now) {
        if (status.isSuspended(now)) {
            return getString(R.string.home_sub_suspended, TimeFormat.remaining(this, status.suspendedUntil - now));
        }
        if (status.mySeat == null) return getString(R.string.home_sub_no_seat);

        String seat = status.mySeatId;
        switch (status.myState(now)) {
            case OUT:
                return getString(R.string.home_sub_out, seat,
                        TimeFormat.elapsed(this, SeatState.remainingUseMs(status.mySeat, now)));
            case AWAY:
                return getString(R.string.home_sub_away, seat,
                        TimeFormat.elapsed(this, now - SeatState.awaySince(status.mySeat)));
            case OVERTIME:
                return getString(R.string.home_sub_overtime, seat,
                        TimeFormat.elapsed(this, now - status.mySeat.endAt));
            default:
                return SeatState.hasTimeLimit(status.mySeat)
                        ? getString(R.string.home_sub_using, seat, TimeFormat.clock(status.mySeat.endAt))
                        : getString(R.string.home_sub_using_nolimit, seat);
        }
    }
}
