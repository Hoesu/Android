package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.GridLayoutManager;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.ValueEventListener;
import com.libraryseat.app.beacon.BeaconPermissions;
import com.libraryseat.app.beacon.BeaconService;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.Seat;
import com.libraryseat.app.databinding.ActivitySeatListBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * 열람실 좌석 현황 화면 (기획서 4-4).
 * - Firebase의 seats 노드를 실시간으로 구독해서, 값이 바뀌면 바로 화면에 반영한다.
 * - "N분째 자리 비움"의 경과 시간은 일정 주기마다 다시 계산해서 갱신한다.
 * - 비콘 감지에 필요한 권한을 요청하고, 내 좌석이 있으면 비콘 감시 서비스(BeaconService)를 시작한다.
 */
public class SeatListActivity extends AppCompatActivity {

    private ActivitySeatListBinding binding;
    private SeatAdapter adapter;
    private String myStudentId;

    private ValueEventListener seatsListener;
    private boolean hasMySeat = false;

    /** 런타임 권한 요청 결과를 받는 런처 (수업 범위 밖: 위험 권한은 실행 중에 사용자에게 허락을 받아야 한다) */
    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                updateWarning();
                startBeaconServiceIfNeeded();
            });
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

        binding.tvWarning.setOnClickListener(v -> onWarningClicked());

        FirebaseRefs.startServerTimeSync();
        listenSeats();

        if (!BeaconPermissions.hasAll(this)) {
            askPermissions();
        }
    }

    /** seats 노드 실시간 구독: 누군가 체크인/퇴실하면 즉시 onDataChange가 호출된다 */
    private void listenSeats() {
        seatsListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<SeatAdapter.SeatItem> items = new ArrayList<>();
                hasMySeat = false;
                for (String seatId : AppConfig.SEAT_IDS) {
                    Seat seat = snapshot.child(seatId).getValue(Seat.class);
                    if (seat != null && !Seat.STATUS_EMPTY.equals(seat.status)
                            && myStudentId.equals(seat.userId)) {
                        hasMySeat = true;
                    }
                    // DB에 아직 좌석 노드가 없으면 빈 좌석으로 취급
                    items.add(new SeatAdapter.SeatItem(seatId, seat != null ? seat : Seat.empty()));
                }
                adapter.setItems(items, FirebaseRefs.serverNow());
                startBeaconServiceIfNeeded();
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
        updateWarning();
        startBeaconServiceIfNeeded();
    }

    // ===== 비콘 감시 서비스 / 권한 =====

    /**
     * 내 좌석이 있고 권한이 있으면 비콘 감시 서비스를 시작한다.
     * Foreground Service는 앱이 화면에 보일 때만 시작할 수 있어서, 이 화면이 보이는 상태(RESUMED)인지 확인한다.
     */
    private void startBeaconServiceIfNeeded() {
        if (!hasMySeat) return;
        if (!getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) return;
        BeaconService.start(this);
    }

    /** 권한이 왜 필요한지 먼저 설명하고 요청한다 (수업 6.2 AlertDialog) */
    private void askPermissions() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.perm_title)
                .setMessage(R.string.perm_message)
                .setPositiveButton(R.string.perm_allow, (d, w) ->
                        permissionLauncher.launch(BeaconPermissions.required()))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** 비콘 감지가 안 되는 이유가 있으면 화면 위쪽에 경고를 띄운다 */
    private void updateWarning() {
        int msg = 0;
        if (!BeaconPermissions.canScan(this)) msg = R.string.warn_permission;
        else if (!BeaconPermissions.isBluetoothOn(this)) msg = R.string.warn_bluetooth;
        else if (!BeaconPermissions.isLocationOn(this)) msg = R.string.warn_location;

        binding.tvWarning.setVisibility(msg == 0 ? android.view.View.GONE : android.view.View.VISIBLE);
        if (msg != 0) binding.tvWarning.setText(msg);
    }

    /** 경고를 누르면 해결할 수 있는 곳으로 이동 (수업 2.4 암시적 인텐트) */
    private void onWarningClicked() {
        if (!BeaconPermissions.canScan(this)) {
            permissionLauncher.launch(BeaconPermissions.required());
        } else if (!BeaconPermissions.isBluetoothOn(this)) {
            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        } else if (!BeaconPermissions.isLocationOn(this)) {
            startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        }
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
                    BeaconService.stop(this);
                    FirebaseAuth.getInstance().signOut();
                    startActivity(new Intent(this, LoginActivity.class));
                    finish();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
