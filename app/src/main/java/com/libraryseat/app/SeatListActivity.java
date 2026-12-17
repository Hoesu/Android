package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.View;

import com.google.android.material.tabs.TabLayout;
import com.libraryseat.app.data.SeatState;
import com.libraryseat.app.databinding.ItemSeatBinding;
import android.view.MenuItem;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.Seat;
import com.libraryseat.app.databinding.ActivitySeatListBinding;

import java.util.HashMap;
import java.util.Map;

/** 운영 좌석의 상태를 배치도와 목록으로 표시한다. */
public class SeatListActivity extends StatusActivity {

    private ActivitySeatListBinding binding;
    private final Map<String, ItemSeatBinding> rows = new HashMap<>();
    @Nullable
    private String selectedSeatId;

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

        for (String id : AppConfig.SEAT_IDS) {
            rows.put(id, ItemSeatBinding.inflate(getLayoutInflater(), binding.seatRows, true));
        }
        binding.availability.setMax(rows.size());
        TabLayout tabs = binding.viewTabs;
        tabs.addTab(tabs.newTab().setText(R.string.seat_map_tab));
        tabs.addTab(tabs.newTab().setText(R.string.seat_list_tab));
        if (savedInstanceState != null) {
            selectedSeatId = savedInstanceState.getString("seat");
            tabs.selectTab(tabs.getTabAt(savedInstanceState.getInt("tab")));
        }
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                render();
                binding.seatScroll.scrollTo(0, 0);
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });

        // 배치도에서 실제 좌석을 누르면 아래 카드가 그 좌석으로 바뀐다
        binding.seatMap.setOnSeatClickListener(seatId -> {
            selectedSeatId = seatId;
            render();
            binding.seatScroll.post(() -> binding.seatScroll.smoothScrollTo(0,
                    binding.seatScroll.getChildAt(0).getHeight()));
        });

        startStatus(binding.tvWarning, true);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("seat", selectedSeatId);
        out.putInt("tab", binding.viewTabs.getSelectedTabPosition());
    }

    @Override
    protected void render() {
        long now = FirebaseRefs.serverNow();

        if (demo != null || status.seats != null) {
            boolean list = binding.viewTabs.getSelectedTabPosition() == 1;
            binding.mapGroup.setVisibility(list ? View.GONE : View.VISIBLE);
            binding.seatRows.setVisibility(list ? View.VISIBLE : View.GONE);
            int available = 0;
            String fallback = AppConfig.SEAT_IDS[0];
            Map<String, Seat> seats = new HashMap<>();
            for (String seatId : AppConfig.SEAT_IDS) {
                Seat seat = demo != null ? demo.seats.get(seatId) : status.seats.child(seatId).getValue(Seat.class);
                // DB에 아직 좌석 노드가 없으면 빈 좌석으로 취급
                if (seat == null) seat = Seat.empty();
                seats.put(seatId, seat);
                if (SeatState.of(seat, now) == SeatState.EMPTY) {
                    if (available == 0) fallback = seatId;
                    available++;
                }
                if (list) SeatCard.bind(rows.get(seatId), seatId, seat, now, status.studentId);
            }
            binding.tvAvailable.setText(getString(R.string.seat_summary_count, available, seats.size()));
            binding.availability.setProgress(available);
            if (list) return;
            String shown = selectedSeatId != null ? selectedSeatId
                    : seats.containsKey(status.mySeatId) ? status.mySeatId : fallback;
            binding.seatMap.setSeats(seats, now, status.studentId);
            binding.seatMap.setSelectedSeat(shown);
            SeatCard.bind(binding.seatDetail, shown, seats.get(shown), now, status.studentId);
        }
    }

    /** 홈으로 돌아간다 (알림에서 바로 들어와서 뒤에 홈이 없을 때도) */
    private void goHome() {
        if (demo != null) {
            finish();
            return;
        }
        Intent intent = new Intent(this, HomeActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    // ===== 옵션 메뉴 (수업 6.3 xml로 Options Menu 만들기) =====

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (Tutorial.owns(demo)) return false; // 튜토리얼 중에는 메뉴를 두지 않는다
        getMenuInflater().inflate(R.menu.menu_seat_list, menu);
        if (demo != null) {
            menu.removeItem(R.id.action_nfc_write);
            menu.findItem(R.id.action_logout).setTitle(R.string.demo_exit);
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            goHome();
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
