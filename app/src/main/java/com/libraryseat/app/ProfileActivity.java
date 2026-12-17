package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;


import androidx.annotation.NonNull;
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
import com.libraryseat.app.data.SeatCredit;
import java.time.LocalDate;
import java.time.YearMonth;
import com.libraryseat.app.data.ProfileRepository;
import com.libraryseat.app.databinding.ViewInfoRowBinding;
import com.libraryseat.app.databinding.ActivityProfileBinding;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** 내 프로필과 월별 기록, 이용 관리 */
public class ProfileActivity extends StatusActivity {

    private ActivityProfileBinding binding;

    private AttendanceCalendar calendar;
    private YearMonth month;
    private DataSnapshot users;
    private boolean rankError;
    private ValueEventListener usersListener;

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

        if (savedInstanceState != null && savedInstanceState.containsKey("month")) {
            month = YearMonth.parse(savedInstanceState.getString("month"));
        }
        calendar = new AttendanceCalendar(binding.calendar, this::showHistory);
        binding.picker.prev.setOnClickListener(v -> changeMonth(-1));
        binding.picker.next.setOnClickListener(v -> changeMonth(1));
        binding.rankBox.setOnClickListener(v -> startActivity(destination(RankingActivity.class)
                .putExtra("month", selectedMonth().toString())));
        binding.statusCard.tvMyName.setOnClickListener(v -> editNickname());
        menu(binding.rowHistory, R.string.profile_history, v -> showHistory(null));
        menu(binding.rowRules, R.string.profile_rules, v -> RulesSheet.show(this));

        startStatus(null, false);
        // 쁘띠의 사용 설명서: 실제 사용자는 다시 체험(처음부터), 튜토리얼 중에는 안내용으로만 보인다
        menu(binding.rowGuide, R.string.tut_menu, v -> {
            if (demo == null) Tutorial.start(this, status.studentId, status.nickname);
        });
        binding.rowGuide.getRoot().setVisibility(demo == null || Tutorial.owns(demo) ? View.VISIBLE : View.GONE);
        if (Tutorial.owns(demo)) {
            binding.btnLogout.setVisibility(View.GONE);
        } else if (demo == null) {
            listenUsers();
            if (BuildConfig.DEBUG) {
                binding.btnDemo.setVisibility(View.VISIBLE);
                binding.btnDemo.setOnClickListener(v -> DemoHomeActivity.open(this));
            }
        } else {
            binding.toolbar.setTitle(R.string.demo_title);
            binding.btnLogout.setText(R.string.demo_exit);
        }
    }

    private YearMonth selectedMonth() {
        return month != null ? month : YearMonth.from(SeatCredit.date(FirebaseRefs.serverNow()));
    }

    private void changeMonth(int delta) {
        YearMonth next = selectedMonth().plusMonths(delta);
        YearMonth current = YearMonth.from(SeatCredit.date(FirebaseRefs.serverNow()));
        month = next.isBefore(current) ? next : null;
        render();
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle state) {
        if (month != null) state.putString("month", month.toString());
        super.onSaveInstanceState(state);
    }

    private void listenUsers() {
        usersListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                users = snapshot;
                rankError = false;
                render();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                rankError = true;
                render();
            }
        };
        FirebaseRefs.users().addValueEventListener(usersListener);
    }

    @Override
    protected void render() {
        if (binding == null) return;
        long now = FirebaseRefs.serverNow();

        StatusCard.bind(binding.statusCard, status);

        LocalDate today = SeatCredit.date(now);
        YearMonth selected = selectedMonth();
        String key = selected.toString();
        binding.picker.month.setText(MonthKey.label(key));
        binding.picker.next.setEnabled(selected.isBefore(YearMonth.from(today)));
        DataSnapshot user = status.userData;
        boolean loaded = demo != null || user != null;
        int days = calendar.show(selected, today, status.visits(), date -> {
            if (demo != null) return demo.daily.get(date);
            return user == null ? null : user.child("dailySeconds").child(date.toString()).getValue(Long.class);
        });
        binding.daysValue.setText(!loaded ? "—" : getString(R.string.time_days, days));
        int count = status.attendanceDays(now);
        binding.statusCard.dog.setImageResource(count >= 20 ? R.drawable.chi_applause :
                count >= 10 ? R.drawable.chi_joy : count >= 5 ? R.drawable.chi_peace :
                count > 0 ? R.drawable.chi_waiting : R.drawable.chi_base);
        Long seconds = user == null ? null : user.child("monthlySeconds").child(key).getValue(Long.class);
        long total = demo != null ? demo.seconds(selected) : seconds == null ? 0 : seconds;
        binding.durationValue.setText(!loaded ? "—" : TimeFormat.duration(this, total * 1000));
        if (demo != null) {
            binding.rankValue.setText(total > 0 ? getString(R.string.profile_rank, demo.rank)
                    : getString(R.string.profile_rank_empty));
        } else if (rankError || users == null || user == null) {
            binding.rankValue.setText("—");
        } else if (total == 0) {
            binding.rankValue.setText(R.string.profile_rank_empty);
        } else {
            int rank = 1;
            for (DataSnapshot other : users.getChildren()) {
                if (status.studentId.equals(other.getKey())) continue;
                Long value = other.child("monthlySeconds").child(key).getValue(Long.class);
                if (value != null && value > total) rank++;
            }
            binding.rankValue.setText(getString(R.string.profile_rank, rank));
        }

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
            .ofPattern("yyyy.MM.dd HH:mm", Locale.KOREA).withZone(SeatCredit.SEOUL);

    private void menu(ViewInfoRowBinding row, @StringRes int label, View.OnClickListener action) {
        row.tvLabel.setText(label);
        row.ivArrow.setVisibility(View.VISIBLE);
        row.getRoot().setOnClickListener(action);
    }

    private void showHistory(LocalDate date) {
        Intent intent = destination(UsageHistoryActivity.class);
        if (date != null) intent.putExtra("date", date.toString());
        startActivity(intent);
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
            if (demo != null) {
                demo.nickname = name;
                status.nickname = name;
                render();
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
