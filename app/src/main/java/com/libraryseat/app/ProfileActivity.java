package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;
import android.net.Uri;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.ValueEventListener;
import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.MyScene;
import com.libraryseat.app.character.SceneLine;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.MonthKey;
import com.libraryseat.app.data.PhotoRepository;
import com.libraryseat.app.data.SeatState;
import com.libraryseat.app.databinding.ActivityProfileBinding;

/**
 * 내 프로필 화면 (윤지현 시안).
 * - 캐릭터 + 내 상태 카드 (최근 5회 이용 결과 포함). 동그라미를 누르면 프로필 사진 고르기 / 지우기
 * - 내 정보: 학번 / 내 좌석 / 이용 상태 / 이번 달 랭킹 순위와 착석 시간 (누르면 랭킹 화면)
 * - 로그아웃
 */
public class ProfileActivity extends StatusActivity {

    private ActivityProfileBinding binding;
    private final SceneLine sceneLine = new SceneLine();

    /** 갤러리에서 사진 고르기 (Android Photo Picker: 권한 없이 사진 한 장을 고른다) */
    private final ActivityResultLauncher<PickVisualMediaRequest> photoPicker =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), this::onPhotoPicked);

    /** 전체 사용자 (이번 달 순위 계산용) */
    private ValueEventListener usersListener;
    private int monthRank = 0;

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
        binding.btnLogout.setOnClickListener(v -> confirmLogout());

        // 정보 줄 이름
        binding.rowStudentId.tvLabel.setText(R.string.profile_student_id);
        binding.rowSeat.tvLabel.setText(R.string.profile_my_seat);
        binding.rowState.tvLabel.setText(R.string.profile_my_state);
        binding.rowMonth.tvLabel.setText(R.string.profile_month);
        // 이번 달 랭킹 줄은 누르면 랭킹 화면으로
        binding.rowMonth.ivArrow.setVisibility(View.VISIBLE);
        binding.rowMonth.getRoot().setOnClickListener(v -> startActivity(new Intent(this, RankingActivity.class)));

        // 상태 카드의 동그라미를 누르면 프로필 사진 고르기 / 지우기
        binding.statusCard.avatarBox.setOnClickListener(v -> askPhotoAction());

        startStatus(null, false);
        listenUsers();
    }

    // ===== 프로필 사진 =====

    private void askPhotoAction() {
        boolean hasPhoto = status.photo != null;
        String[] items = hasPhoto
                ? new String[]{getString(R.string.photo_pick), getString(R.string.photo_delete)}
                : new String[]{getString(R.string.photo_pick)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.photo_title)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        photoPicker.launch(new PickVisualMediaRequest.Builder()
                                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                                .build());
                    } else {
                        PhotoRepository.delete(status.studentId, ok -> toast(ok
                                ? R.string.photo_deleted : R.string.photo_failed));
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** 고른 사진을 줄여서 저장한다 (고르지 않고 닫으면 uri가 null) */
    private void onPhotoPicked(@Nullable Uri uri) {
        if (uri == null) return;
        toast(R.string.photo_saving);
        PhotoRepository.save(getContentResolver(), uri, status.studentId,
                ok -> toast(ok ? R.string.photo_saved : R.string.photo_failed));
    }

    private void toast(@StringRes int msg) {
        if (!isFinishing() && !isDestroyed()) Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    /** 전체 사용자: 이번 달 내 순위 = 나보다 많이 앉은 사람 수 + 1 */
    private void listenUsers() {
        usersListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String month = MonthKey.of(FirebaseRefs.serverNow());
                Long mine = snapshot.child(status.studentId).child("monthlySeconds").child(month).getValue(Long.class);
                long my = mine == null ? 0 : mine;

                monthRank = 0;
                if (my > 0) {
                    monthRank = 1;
                    for (DataSnapshot user : snapshot.getChildren()) {
                        Long s = user.child("monthlySeconds").child(month).getValue(Long.class);
                        if (s != null && s > my) monthRank++;
                    }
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
        Mascot.showLine(binding.character, mood, my.idle, sceneLine.line(this, mood, my.idle, my.timeArg), my.elapsedMs);

        StatusCard.bind(binding.statusCard, status);

        // 내 정보
        binding.rowStudentId.tvValue.setText(status.studentId);
        binding.rowSeat.tvValue.setText(status.mySeatId == null ? getString(R.string.profile_no_seat) : status.mySeatId);
        binding.rowState.tvValue.setText(stateText(now));
        binding.rowState.tvValue.setTextColor(getColor(isWarning(now) ? R.color.violation_text : R.color.text_main));
        binding.rowMonth.tvValue.setText(monthText());
    }

    /** "2위 · 46시간 32분" / "이번 달 기록 없음" */
    private String monthText() {
        if (status.monthSeconds <= 0) return getString(R.string.profile_month_none);
        String time = TimeFormat.duration(this, status.monthSeconds * 1000L);
        return monthRank > 0 ? getString(R.string.profile_month_rank_format, monthRank, time) : time;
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
        if (usersListener != null) FirebaseRefs.users().removeEventListener(usersListener);
    }
}
