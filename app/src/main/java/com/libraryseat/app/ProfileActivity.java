package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;
import android.net.Uri;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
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
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.MonthKey;
import com.libraryseat.app.data.PhotoRepository;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.data.ProfileRepository;
import com.libraryseat.app.databinding.ViewInfoRowBinding;
import com.libraryseat.app.databinding.ActivityProfileBinding;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** 내 프로필과 월별 기록, 이용 관리 */
public class ProfileActivity extends StatusActivity {

    private ActivityProfileBinding binding;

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

        binding.monthCard.setOnClickListener(v -> startActivity(new Intent(this, RankingActivity.class)));
        binding.statusCard.avatarBox.setOnClickListener(v -> askPhotoAction());
        binding.statusCard.tvMyName.setOnClickListener(v -> editNickname());
        menu(binding.rowHistory, R.string.profile_history, v -> showHistory(false));
        menu(binding.rowIncidents, R.string.profile_incidents, v -> showHistory(true));
        menu(binding.rowRules, R.string.profile_rules, v -> new AlertDialog.Builder(this)
                .setTitle(R.string.profile_rules)
                .setMessage(getString(R.string.profile_rules_body,
                        TimeFormat.elapsed(this, AppConfig.RETURN_LIMIT_MS),
                        TimeFormat.elapsed(this, AppConfig.OVERTIME_LIMIT_MS),
                        AppConfig.VIOLATIONS_PER_SUSPENSION,
                        TimeFormat.remaining(this, AppConfig.SUSPENSION_UNIT_MS)))
                .setPositiveButton(android.R.string.ok, null).show());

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

        StatusCard.bind(binding.statusCard, status);

        binding.durationValue.setText(TimeFormat.duration(this, status.monthSeconds * 1000L));
        binding.rankValue.setText(monthRank > 0 ? getString(R.string.profile_rank, monthRank)
                : getString(R.string.profile_rank_empty));

        boolean suspended = status.isSuspended(now);
        boolean warning = status.toNextSuspension() == 1;
        binding.notice.setVisibility(suspended || status.violations > 0 ? View.VISIBLE : View.GONE);
        binding.notice.setTextColor(getColor(suspended || warning ? R.color.violation_text : R.color.text_sub));
        if (suspended) {
            binding.notice.setText(getString(R.string.profile_suspended, DATE.format(
                    Instant.ofEpochMilli(status.suspendedUntil))));
        } else if (warning) {
            binding.notice.setText(R.string.profile_warning);
        } else {
            binding.notice.setText(getString(R.string.status_violations_format, status.violations));
        }
    }

    private static final DateTimeFormatter DATE = DateTimeFormatter
            .ofPattern("yyyy.MM.dd HH:mm", Locale.KOREA).withZone(ZoneId.systemDefault());

    private void menu(ViewInfoRowBinding row, @StringRes int label, View.OnClickListener action) {
        row.tvLabel.setText(label);
        row.ivArrow.setVisibility(View.VISIBLE);
        row.getRoot().setOnClickListener(action);
    }

    private void showHistory(boolean violationsOnly) {
        int title = violationsOnly ? R.string.profile_incidents : R.string.profile_history;
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title)
                .setMessage(R.string.profile_loading).setPositiveButton(android.R.string.ok, null).show();
        FirebaseRefs.users().child(status.studentId).child("history").orderByKey().get()
                .addOnCompleteListener(task -> {
                    if (!dialog.isShowing() || isFinishing() || isDestroyed()) return;
                    if (!task.isSuccessful()) {
                        dialog.setMessage(getString(R.string.profile_load_error));
                        return;
                    }
                    List<String> rows = new ArrayList<>();
                    for (DataSnapshot entry : task.getResult().getChildren()) {
                        String result = entry.child("result").getValue(String.class);
                        int label;
                        if (HistoryRepository.RESULT_AWAY.equals(result)) label = R.string.profile_away;
                        else if (HistoryRepository.RESULT_OVERTIME.equals(result)) label = R.string.profile_over;
                        else if (!violationsOnly && HistoryRepository.RESULT_CHECKOUT.equals(result)) {
                            label = R.string.profile_checkout;
                        } else continue;
                        Long start = entry.child("checkInAt").getValue(Long.class);
                        Long end = entry.child("endedAt").getValue(Long.class);
                        String period = start != null && start > 0 ? DATE.format(Instant.ofEpochMilli(start)) : "";
                        if (end != null) period += (period.isEmpty() ? "" : " – ") + DATE.format(Instant.ofEpochMilli(end));
                        rows.add(getString(label) + "\n" + period);
                    }
                    Collections.reverse(rows);
                    dialog.setMessage(rows.isEmpty() ? getString(violationsOnly
                            ? R.string.profile_violations_empty : R.string.profile_history_empty)
                            : String.join("\n\n", rows));
                });
    }

    private void editNickname() {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setText(status.nickname);
        input.setHint(R.string.profile_nickname_helper);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(this);
        container.setPadding(pad, 0, pad, 0);
        container.addView(input, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.profile_edit)
                .setView(container).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null).show();
        View save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        save.setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (!ProfileRepository.isValidNickname(name)) {
                input.setError(getString(R.string.profile_nickname_invalid));
                return;
            }
            if (name.equals(status.nickname)) {
                dialog.dismiss();
                return;
            }
            save.setEnabled(false);
            ProfileRepository.rename(status.studentId, status.nickname, name, result -> {
                if (!dialog.isShowing() || isDestroyed()) return;
                save.setEnabled(true);
                if (result == ProfileRepository.Result.OK) dialog.dismiss();
                else input.setError(getString(result == ProfileRepository.Result.TAKEN
                        ? R.string.profile_nickname_taken : R.string.profile_save_failed));
            });
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (usersListener != null) FirebaseRefs.users().removeEventListener(usersListener);
    }
}
