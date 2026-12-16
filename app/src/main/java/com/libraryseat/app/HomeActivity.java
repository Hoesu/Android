package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.MyScene;
import com.libraryseat.app.character.SceneLine;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.Seat;
import com.libraryseat.app.data.SeatState;
import com.libraryseat.app.databinding.ActivityHomeBinding;

import java.text.SimpleDateFormat;
import java.util.Locale;

/**
 * 홈 화면. 로그인하면 처음 보는 화면.
 * - 위: 오늘 날짜, 앱 이름, 프로필 사진(누르면 내 프로필)
 * - 큰 카드: 지금 상태 한 줄 + 캐릭터 인사말(상황·모드별 대사 char_home_*) + 큰 캐릭터. 악마 모드면 붉은 카드
 * - 타일: 좌석 현황(빈 좌석 수) / 엉덩이 랭킹(이번 달 착석 시간) / 내 프로필(누적 위반)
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

        binding.tileSeats.setOnClickListener(v -> startActivity(new Intent(this, SeatListActivity.class)));
        binding.tileRanking.setOnClickListener(v -> startActivity(new Intent(this, RankingActivity.class)));
        binding.tileProfile.setOnClickListener(v -> startActivity(new Intent(this, ProfileActivity.class)));
        binding.avatarBox.setOnClickListener(v -> startActivity(new Intent(this, ProfileActivity.class)));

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
        binding.heroCard.setCardBackgroundColor(ContextCompat.getColor(this,
                mood == CharacterMood.DEVIL ? R.color.hero_bad : R.color.brand));

        // 기기 언어와 상관없이 한국어 요일 ("수요일")
        binding.tvDate.setText(new SimpleDateFormat(getString(R.string.home_date_format), Locale.KOREAN)
                .format(System.currentTimeMillis()));
        Avatar.bind(binding.tvAvatar, binding.ivPhoto, name, status.photo);
        binding.tvSeatsSub.setText(getString(R.string.home_seats_sub_format, emptySeats(now), AppConfig.SEAT_IDS.length));
        binding.tvRankingSub.setText(status.monthSeconds > 0
                ? getString(R.string.home_ranking_sub_format, TimeFormat.duration(this, status.monthSeconds * 1000L))
                : getString(R.string.home_ranking_sub_none));
        binding.tvProfileSub.setText(status.violations > 0
                ? getString(R.string.home_profile_sub_format, (int) status.violations)
                : getString(R.string.home_profile_sub_clean));
    }

    /** 지금 비어 있는 실제 좌석 수 */
    private int emptySeats(long now) {
        int count = 0;
        for (String id : AppConfig.SEAT_IDS) {
            Seat seat = status.seats == null ? null : status.seats.child(id).getValue(Seat.class);
            if (seat == null || SeatState.of(seat, now) == SeatState.EMPTY) count++;
        }
        return count;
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
