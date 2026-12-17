package com.libraryseat.app;

import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.tabs.TabLayout;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.data.MonthKey;
import com.libraryseat.app.data.SeatCredit;
import com.libraryseat.app.data.Visit;
import com.libraryseat.app.databinding.ActivityUsageHistoryBinding;
import com.libraryseat.app.databinding.ItemVisitBinding;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class UsageHistoryActivity extends StatusActivity {
    private static final int[] LABELS = {R.string.profile_all, R.string.profile_good, R.string.profile_bad};
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy년 M월 d일 EEEE", Locale.KOREA);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.KOREA)
            .withZone(SeatCredit.SEOUL);
    private ActivityUsageHistoryBinding binding;
    private final List<Visit> visible = new ArrayList<>();
    private final VisitAdapter adapter = new VisitAdapter();
    private LocalDate day;
    private YearMonth month;
    private int filter;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityUsageHistoryBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        String date = saved == null ? getIntent().getStringExtra("date") : saved.getString("date");
        if (date != null) day = LocalDate.parse(date);
        if (saved != null) {
            if (saved.containsKey("month")) month = YearMonth.parse(saved.getString("month"));
            filter = saved.getInt("filter");
        }
        binding.records.setAdapter(adapter);
        binding.period.setOnClickListener(v -> {
            if (day != null) month = YearMonth.from(day);
            else month = month == null ? currentMonth() : null;
            day = null;
            resetList();
        });
        binding.picker.prev.setOnClickListener(v -> {
            month = month.minusMonths(1);
            resetList();
        });
        binding.picker.next.setOnClickListener(v -> {
            if (month.isBefore(currentMonth())) month = month.plusMonths(1);
            resetList();
        });
        for (int i = 0; i < LABELS.length; i++) {
            binding.filters.addTab(binding.filters.newTab().setText(LABELS[i]), filter == i);
        }
        binding.filters.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                filter = tab.getPosition();
                resetList();
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });
        startStatus(null, false);
        render();
    }

    private YearMonth currentMonth() {
        return YearMonth.from(SeatCredit.date(FirebaseRefs.serverNow()));
    }

    private void resetList() {
        render();
        binding.records.scrollToPosition(0);
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle state) {
        if (month != null) state.putString("month", month.toString());
        if (day != null) state.putString("date", day.toString());
        state.putInt("filter", filter);
        super.onSaveInstanceState(state);
    }

    @Override public void onMyStatusError(String message) {
        binding.empty.setText(R.string.profile_load_error);
        binding.empty.setVisibility(View.VISIBLE);
    }

    @Override protected void render() {
        binding.toolbar.setTitle(day == null ? getString(R.string.profile_history)
                : getString(R.string.profile_day_title, day.getMonthValue(), day.getDayOfMonth()));
        if (demo != null) binding.toolbar.setSubtitle("체험 계정");
        binding.period.setText(day != null ? R.string.profile_full_month :
                month == null ? R.string.profile_monthly : R.string.profile_all_dates);
        binding.picker.getRoot().setVisibility(month == null ? View.GONE : View.VISIBLE);
        if (month != null) {
            binding.picker.month.setText(MonthKey.label(month.toString()));
            binding.picker.next.setEnabled(month.isBefore(currentMonth()));
        }
        if (demo == null && status.userData == null) return;
        int[] counts = new int[3];
        visible.clear();
        for (Visit visit : status.visits()) {
            if (day != null && !visit.day.equals(day)) continue;
            if (month != null && !YearMonth.from(visit.day).equals(month)) continue;
            counts[0]++;
            int category = visit.active() ? 0 : visit.violation() ? 2 : 1;
            if (category != 0) counts[category]++;
            if (filter == 0 || category == filter) visible.add(visit);
        }
        for (int i = 0; i < LABELS.length; i++) {
            binding.filters.getTabAt(i).setText(getString(R.string.profile_counts, getString(LABELS[i]), counts[i]));
        }
        adapter.notifyDataSetChanged();
        binding.empty.setVisibility(visible.isEmpty() ? View.VISIBLE : View.GONE);
        binding.empty.setText(filter == 2 ? R.string.profile_violations_empty :
                filter == 0 ? R.string.profile_history_empty : R.string.profile_no_result);
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final ItemVisitBinding row;
        Holder(ItemVisitBinding row) {
            super(row.getRoot());
            this.row = row;
        }
    }

    private final class VisitAdapter extends RecyclerView.Adapter<Holder> {
        @Override public int getItemCount() { return visible.size(); }

        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Holder(ItemVisitBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override public void onBindViewHolder(@NonNull Holder holder, int index) {
            Visit visit = visible.get(index);
            ItemVisitBinding row = holder.row;
            boolean header = index == 0 || !visit.day.equals(visible.get(index - 1).day);
            row.day.setVisibility(header ? View.VISIBLE : View.GONE);
            row.day.setText(DATE.format(visit.day));
            String end = "…";
            if (visit.end != null) {
                LocalDate endDay = SeatCredit.date(visit.end);
                end = (visit.day.equals(endDay) ? "" : endDay.getMonthValue() + "/" +
                        endDay.getDayOfMonth() + " ") + CLOCK.format(Instant.ofEpochMilli(visit.end));
            }
            String interval = CLOCK.format(Instant.ofEpochMilli(visit.start)) + " – " + end;
            row.duration.setVisibility(visit.seconds == null ? View.GONE : View.VISIBLE);
            if (visit.seconds != null) {
                String duration = visit.seconds > 0 && visit.seconds < 60
                        ? getString(R.string.profile_short)
                        : TimeFormat.duration(UsageHistoryActivity.this, visit.seconds * 1000);
                row.duration.setText(duration);
            }
            row.interval.setText(interval);
            row.result.setText(visit.active() ? R.string.profile_active :
                    HistoryRepository.RESULT_AWAY.equals(visit.result) ? R.string.profile_away :
                    visit.violation() ? R.string.profile_over : R.string.profile_checkout);
            GradientDrawable chip = new GradientDrawable();
            chip.setCornerRadius(100 * getResources().getDisplayMetrics().density);
            chip.setColor(visit.violation() ? 0xffffe4e5 : visit.active() ? 0xffedf1f5 : 0xffdef2ff);
            row.result.setBackground(chip);
            row.result.setTextColor(visit.violation() ? 0xffa3323c : visit.active() ? 0xff4a5b71 : 0xff235e88);
        }
    }
}
