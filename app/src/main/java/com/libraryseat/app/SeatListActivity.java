package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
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
import com.libraryseat.app.databinding.ActivitySeatListBinding;

import java.util.HashMap;
import java.util.Map;

/**
 * 열람실 좌석 현황 화면 (기획서 4-4).
 * - 30석 열람실 배치도(SeatMapView)에 실제 좌석 4개의 상태를 색으로 보여준다. 나머지 26석은 그림(미운영).
 * - 좌석을 누르면 아래 카드에 자세한 상태("N분째 자리 비움", 종료 시각)를 보여준다. 처음에는 내 좌석, 없으면 A-01.
 * - 경과 시간은 일정 주기마다 다시 계산한다.
 * - 위쪽에 캐릭터와 대사만 보여준다. 내 정보(위반, 최근 기록)는 내 프로필 화면에서 본다.
 * - 내 상태 구독, 자동 반납, 비콘 권한·서비스는 부모 StatusActivity / MyStatus가 맡는다.
 */
public class SeatListActivity extends StatusActivity {

    private ActivitySeatListBinding binding;
    /** 아래 카드에 보여줄 좌석 (사용자가 누르기 전에는 null = 내 좌석 또는 A-01) */
    @Nullable
    private String selectedSeatId;
    /** 같은 상황이 이어지는 동안 캐릭터 대사를 유지한다 */
    private final SceneLine sceneLine = new SceneLine();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivitySeatListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        // 툴바 설정 (수업 6.3 Menu - 툴바 설정하기). 왼쪽 위 ← 버튼으로 홈으로 돌아간다
        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        // 배치도에서 실제 좌석을 누르면 아래 카드가 그 좌석으로 바뀐다
        binding.seatMap.setOnSeatClickListener(seatId -> {
            selectedSeatId = seatId;
            render();
        });

        startStatus(binding.tvWarning, true);
    }

    @Override
    protected void render() {
        long now = FirebaseRefs.serverNow();

        if (status.seats != null) {
            Map<String, Seat> seats = new HashMap<>();
            for (String seatId : AppConfig.SEAT_IDS) {
                Seat seat = status.seats.child(seatId).getValue(Seat.class);
                // DB에 아직 좌석 노드가 없으면 빈 좌석으로 취급
                seats.put(seatId, seat != null ? seat : Seat.empty());
            }
            String shown = selectedSeatId != null ? selectedSeatId
                    : status.mySeatId != null ? status.mySeatId : AppConfig.SEAT_IDS[0];
            binding.seatMap.setSeats(seats, now, status.studentId);
            binding.seatMap.setSelectedSeat(shown);
            SeatCard.bind(binding.seatDetail, shown, seats.get(shown), now, status.studentId);
        }

        // 캐릭터: 내 상황(정지 / 좌석 상태)과 모드에 맞는 그림·대사 (기획서 4-7)
        CharacterMood mood = status.mood(now);
        MyScene my = MyScene.of(this, status, now);
        Mascot.showLine(binding.character, mood, my.idle, sceneLine.line(this, mood, my.idle, my.timeArg), my.elapsedMs);
    }

    /** 홈으로 돌아간다 (알림에서 바로 들어와서 뒤에 홈이 없을 때도) */
    private void goHome() {
        Intent intent = new Intent(this, HomeActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    // ===== 옵션 메뉴 (수업 6.3 xml로 Options Menu 만들기) =====

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_seat_list, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            goHome();
            return true;
        }
        if (item.getItemId() == R.id.action_ranking) {
            startActivity(new Intent(this, RankingActivity.class));
            return true;
        }
        if (item.getItemId() == R.id.action_character_preview) {
            startActivity(new Intent(this, CharacterPreviewActivity.class));
            return true;
        }
        if (item.getItemId() == R.id.action_nfc_write) {
            startActivity(new Intent(this, NfcWriteActivity.class));
            return true;
        }
        if (item.getItemId() == R.id.action_logout) {
            confirmLogout();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
