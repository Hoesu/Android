package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.ValueEventListener;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.Seat;
import com.libraryseat.app.databinding.ActivitySeatListBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * 열람실 좌석 현황 화면 (기획서 4-4).
 * - Firebase의 seats 노드를 실시간으로 구독해서, 값이 바뀌면 바로 화면에 반영한다.
 * - "N분째 자리 비움"의 경과 시간은 일정 주기마다 다시 계산해서 갱신한다.
 */
public class SeatListActivity extends AppCompatActivity {

    private ActivitySeatListBinding binding;
    private SeatAdapter adapter;
    private String myStudentId;

    private ValueEventListener seatsListener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshTick = new Runnable() {
        @Override
        public void run() {
            adapter.setNow(FirebaseRefs.serverNow());
            handler.postDelayed(this, AppConfig.SEAT_LIST_REFRESH_MS);
        }
    };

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

        // 툴바 설정 (수업 6.3 Menu - 툴바 설정하기)
        setSupportActionBar(binding.toolbar);

        myStudentId = FirebaseRefs.currentStudentId();
        binding.tvMyInfo.setText(getString(R.string.my_info_format, myStudentId));

        // RecyclerView: 2열 격자
        adapter = new SeatAdapter(myStudentId);
        binding.rvSeats.setLayoutManager(new GridLayoutManager(this, 2));
        binding.rvSeats.setAdapter(adapter);

        FirebaseRefs.startServerTimeSync();
        listenSeats();
    }

    /** seats 노드 실시간 구독: 누군가 체크인/퇴실하면 즉시 onDataChange가 호출된다 */
    private void listenSeats() {
        seatsListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<SeatAdapter.SeatItem> items = new ArrayList<>();
                for (String seatId : AppConfig.SEAT_IDS) {
                    Seat seat = snapshot.child(seatId).getValue(Seat.class);
                    // DB에 아직 좌석 노드가 없으면 빈 좌석으로 취급
                    items.add(new SeatAdapter.SeatItem(seatId, seat != null ? seat : Seat.empty()));
                }
                adapter.setItems(items, FirebaseRefs.serverNow());
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Toast.makeText(SeatListActivity.this,
                        getString(R.string.db_error_format, error.getMessage()), Toast.LENGTH_LONG).show();
            }
        };
        FirebaseRefs.seats().addValueEventListener(seatsListener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(refreshTick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refreshTick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (seatsListener != null) {
            FirebaseRefs.seats().removeEventListener(seatsListener);
        }
    }

    // ===== 옵션 메뉴 (수업 6.3 xml로 Options Menu 만들기) =====

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_seat_list, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_logout) {
            confirmLogout();
            return true;
        }
        if (item.getItemId() == R.id.action_nfc_write) {
            startActivity(new Intent(this, NfcWriteActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /** 로그아웃 확인 다이얼로그 (수업 6.2 AlertDialog) */
    private void confirmLogout() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.logout)
                .setMessage(R.string.logout_confirm)
                .setPositiveButton(R.string.logout, (d, w) -> {
                    FirebaseAuth.getInstance().signOut();
                    startActivity(new Intent(this, LoginActivity.class));
                    finish();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
