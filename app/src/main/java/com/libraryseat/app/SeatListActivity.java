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
import com.google.firebase.database.Query;
import com.google.firebase.database.ValueEventListener;
import com.libraryseat.app.beacon.BeaconPermissions;
import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.MorningReminder;
import com.libraryseat.app.beacon.BeaconService;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.data.Seat;
import com.libraryseat.app.data.SeatRepository;
import com.libraryseat.app.data.SeatState;
import com.libraryseat.app.databinding.ActivitySeatListBinding;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 열람실 좌석 현황 화면 (기획서 4-4).
 * - Firebase의 seats 노드를 실시간으로 구독해서, 값이 바뀌면 바로 화면에 반영한다.
 * - "N분째 자리 비움"의 경과 시간은 일정 주기마다 다시 계산해서 갱신한다.
 * - 비콘 감지에 필요한 권한을 요청하고, 내 좌석이 있으면 비콘 감시 서비스(BeaconService)를 시작한다.
 * - 화면을 보고 있는 동안 자리 비움 2시간이 지난 좌석을 찾아 자동 반납한다 (기획서 6-3).
 * - 상태 카드: 내 누적 위반, 다음 정지까지 남은 횟수, 최근 5회 결과와 캐릭터 모드, 이용 정지 상태 (v0.5).
 */
public class SeatListActivity extends AppCompatActivity {

    private ActivitySeatListBinding binding;
    private SeatAdapter adapter;
    private String myStudentId;
    private String myNickname = "";

    private ValueEventListener seatsListener;
    private ValueEventListener myUserListener;
    private ValueEventListener recentListener;
    private Query recentQuery;
    /** 최근 이용 결과 (오래된 것 → 최근 것) */
    private List<String> myRecent = new ArrayList<>();
    private boolean hasMySeat = false;
    private List<SeatAdapter.SeatItem> latestItems = new ArrayList<>();
    /** 지금 반납 처리 중인 좌석 (같은 좌석을 중복으로 처리하지 않도록) */
    private final Set<String> releasing = new HashSet<>();
    private long myViolations = 0;
    private long mySuspendedUntil = 0;
    /** 내 좌석 (없으면 null) */
    private Seat mySeat = null;
    /** 캐릭터가 지금 말하고 있는 상황과 대사 원본 (상황이 바뀔 때만 새 대사를 고른다) */
    private String characterSituation = null;
    private String characterTemplate = "";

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
            releaseExpiredSeats();
            updateMyInfo();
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
        updateMyInfo();

        // RecyclerView: 2열 격자
        adapter = new SeatAdapter(myStudentId);
        binding.rvSeats.setLayoutManager(new GridLayoutManager(this, 2));
        binding.rvSeats.setAdapter(adapter);

        binding.tvWarning.setOnClickListener(v -> onWarningClicked());

        FirebaseRefs.startServerTimeSync();
        listenSeats();
        listenMyUser();
        listenRecentHistory();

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
                mySeat = null;
                for (String seatId : AppConfig.SEAT_IDS) {
                    Seat seat = snapshot.child(seatId).getValue(Seat.class);
                    if (seat != null && !Seat.STATUS_EMPTY.equals(seat.status)
                            && myStudentId.equals(seat.userId)) {
                        hasMySeat = true;
                        mySeat = seat;
                    }
                    // DB에 아직 좌석 노드가 없으면 빈 좌석으로 취급
                    items.add(new SeatAdapter.SeatItem(seatId, seat != null ? seat : Seat.empty()));
                }
                latestItems = items;
                adapter.setItems(items, FirebaseRefs.serverNow());
                updateMyInfo();
                releaseExpiredSeats();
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

    /** users/{내 학번} 구독: 위반 횟수와 정지 해제 시각 */
    private void listenMyUser() {
        myUserListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String nick = snapshot.child("nickname").getValue(String.class);
                myNickname = nick == null ? "" : nick;
                Long v = snapshot.child("violations").getValue(Long.class);
                Long until = snapshot.child("suspendedUntil").getValue(Long.class);
                myViolations = v == null ? 0 : v;
                mySuspendedUntil = until == null ? 0 : until;
                updateMyInfo();
                // 정지 중이면 아침 알림 예약, 아니면 취소
                MorningReminder.update(SeatListActivity.this, mySuspendedUntil);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
            }
        };
        FirebaseRefs.users().child(myStudentId).addValueEventListener(myUserListener);
    }

    /** 최근 5회 이용 기록 구독: 이용이 끝날 때마다 캐릭터 모드가 바로 바뀐다 */
    private void listenRecentHistory() {
        recentQuery = HistoryRepository.recentQuery(myStudentId);
        recentListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                myRecent = HistoryRepository.parse(snapshot);
                updateMyInfo();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
            }
        };
        recentQuery.addValueEventListener(recentListener);
    }

    /** 지금 캐릭터 모드: 정지 중이면 악마, 아니면 최근 5회 중 위반 횟수로 (기획서 4-7) */
    private CharacterMood currentMood() {
        boolean suspended = mySuspendedUntil > FirebaseRefs.serverNow();
        return CharacterMood.of(suspended, HistoryRepository.countViolations(myRecent));
    }

    /** 상태 카드 갱신 */
    private void updateMyInfo() {
        updateCharacter();
        CharacterMood mood = currentMood();

        binding.tvMyName.setText(myNickname.isEmpty() ? myStudentId
                : getString(R.string.status_name_format, myNickname, myStudentId));
        binding.tvViolations.setText(getString(R.string.status_violations_format, myViolations));
        // 위반 3회마다 정지: 다음 정지까지 남은 횟수
        long toNext = AppConfig.VIOLATIONS_PER_SUSPENSION - myViolations % AppConfig.VIOLATIONS_PER_SUSPENSION;
        binding.tvNextSuspension.setText(getString(R.string.status_next_suspension_format, toNext));

        // 최근 5회: ⭕(정상 퇴실) ❌(위반으로 반납), 오래된 것부터
        String modeName = getString(mood.label);
        if (myRecent.isEmpty()) {
            binding.tvRecent.setText(getString(R.string.status_recent_none_format, modeName));
        } else {
            StringBuilder marks = new StringBuilder();
            for (String r : myRecent) {
                marks.append(HistoryRepository.isViolation(r) ? "❌" : "⭕");
            }
            binding.tvRecent.setText(getString(R.string.status_recent_format,
                    myRecent.size(), marks.toString(), modeName));
        }

        long remaining = mySuspendedUntil - FirebaseRefs.serverNow();
        if (remaining > 0) {
            binding.tvSuspended.setText(getString(R.string.my_suspended_format, TimeFormat.remaining(this, remaining)));
            binding.tvSuspended.setVisibility(android.view.View.VISIBLE);
        } else {
            binding.tvSuspended.setVisibility(android.view.View.GONE);
        }
    }

    /**
     * 내 상황에 맞춰 캐릭터를 표시한다 (기획서 4-7).
     * 이미지는 캐릭터 모드(천사/의심/잔소리/악마), 대사는 상황에 따라.
     * 평상시(좌석 없음 / 사용 중)에는 모드별 대사, 자리 비움·시간 초과·정지 중에는 화난 대사.
     */
    private void updateCharacter() {
        long now = FirebaseRefs.serverNow();
        boolean suspended = mySuspendedUntil > now;
        CharacterMood mood = currentMood();
        SeatState state = mySeat == null ? SeatState.EMPTY : SeatState.of(mySeat, now);

        String situation;
        int lines;
        String timeArg = "";
        if (suspended) {
            situation = "suspended";
            lines = R.array.char_idle_suspended;
            timeArg = TimeFormat.remaining(this, mySuspendedUntil - now);
        } else if (state == SeatState.EMPTY) {
            situation = "no_seat:" + mood; // 모드가 바뀌면 대사도 새로 고른다
            lines = mood.idleNoSeatLines;
        } else if (state == SeatState.USING) {
            situation = "using:" + mood;
            lines = mood.idleUsingLines;
        } else if (state == SeatState.OVERTIME) {
            // 사용 시간 초과: 자동 반납까지 남은 시간
            situation = "overtime";
            lines = R.array.char_idle_overtime;
            long over = now - mySeat.endAt;
            timeArg = TimeFormat.elapsed(this, Math.max(0, AppConfig.OVERTIME_LIMIT_MS - over));
        } else {
            boolean out = state == SeatState.OUT;
            situation = out ? "out" : "away";
            lines = out ? R.array.char_idle_out : R.array.char_idle_away;
            long elapsed = now - SeatState.awaySince(mySeat);
            timeArg = TimeFormat.elapsed(this, Math.max(0, AppConfig.RETURN_LIMIT_MS - elapsed));
        }

        // 상황이 바뀌었을 때만 새 대사를 고른다 (시간 표시는 매번 갱신)
        if (!situation.equals(characterSituation)) {
            characterSituation = situation;
            characterTemplate = Mascot.pick(this, lines);
        }
        Mascot.show(binding.character, mood, Mascot.fill(characterTemplate, timeArg));
    }

    /** 자리 비움 2시간이 지난 좌석을 반납한다. 실제 반납·위반 기록은 트랜잭션이 한 번만 처리한다 */
    private void releaseExpiredSeats() {
        long now = FirebaseRefs.serverNow();
        for (SeatAdapter.SeatItem item : latestItems) {
            if (releasing.contains(item.seatId) || !SeatRepository.isExpired(item.seat, now)) continue;
            releasing.add(item.seatId);
            SeatRepository.releaseIfExpired(item.seatId, new SeatRepository.Callback() {
                @Override
                public void onSuccess() {
                    releasing.remove(item.seatId);
                }

                @Override
                public void onFailure() {
                    releasing.remove(item.seatId);
                }
            });
        }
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
        if (myUserListener != null) {
            FirebaseRefs.users().child(myStudentId).removeEventListener(myUserListener);
        }
        if (recentListener != null) {
            recentQuery.removeEventListener(recentListener);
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
        if (item.getItemId() == R.id.action_ranking) {
            startActivity(new Intent(this, RankingActivity.class));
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
