package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;

import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;

import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.MyScene;
import com.libraryseat.app.character.SceneLine;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.Seat;
import com.libraryseat.app.databinding.ActivitySeatListBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * 열람실 좌석 현황 화면 (기획서 4-4).
 * - 좌석 상태를 실시간으로 보여주고, "N분째 자리 비움" 같은 경과 시간은 일정 주기마다 다시 계산한다.
 * - 위쪽에 캐릭터와 내 상태 카드(누적 위반, 다음 정지까지, 최근 5회 결과)를 보여준다.
 * - 내 상태 구독, 자동 반납, 비콘 권한·서비스는 부모 StatusActivity / MyStatus가 맡는다.
 */
public class SeatListActivity extends StatusActivity {

    private ActivitySeatListBinding binding;
    private SeatAdapter adapter;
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

        // RecyclerView: 2열 격자
        adapter = new SeatAdapter(FirebaseRefs.currentStudentId());
        binding.rvSeats.setLayoutManager(new GridLayoutManager(this, 2));
        binding.rvSeats.setAdapter(adapter);

        startStatus(binding.tvWarning, true);
    }

    @Override
    protected void render() {
        long now = FirebaseRefs.serverNow();

        if (status.seats != null) {
            List<SeatAdapter.SeatItem> items = new ArrayList<>();
            for (String seatId : AppConfig.SEAT_IDS) {
                Seat seat = status.seats.child(seatId).getValue(Seat.class);
                // DB에 아직 좌석 노드가 없으면 빈 좌석으로 취급
                items.add(new SeatAdapter.SeatItem(seatId, seat != null ? seat : Seat.empty()));
            }
            adapter.setItems(items, now);
        }

        StatusCard.bind(binding.statusCard, status);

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
