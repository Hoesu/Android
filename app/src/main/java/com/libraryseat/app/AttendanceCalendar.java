package com.libraryseat.app;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Function;
import com.libraryseat.app.data.Visit;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

final class AttendanceCalendar {
    private static final int[] PERIWINKLE = {0xffdfe6ff, 0xffbccbff, 0xff91a5f1, 0xff566ac4};
    private static final int VIOLATION = 0xffffd9b5;
    private final LinearLayout grid;
    private final Context context;
    private final Consumer<LocalDate> open;
    private final TextView[] cells = new TextView[42];

    AttendanceCalendar(LinearLayout grid, Consumer<LocalDate> open) {
        this.grid = grid;
        this.context = grid.getContext();
        this.open = open;
        for (int week = -1; week < 6; week++) {
            LinearLayout row = new LinearLayout(context);
            grid.addView(row, -1, -2);
            for (int col = 0; col < 7; col++) {
                TextView cell = new TextView(context);
                cell.setGravity(Gravity.CENTER);
                cell.setTextSize(13);
                cell.setTextColor(context.getColor(R.color.text_sub));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(week < 0 ? 26 : 40), 1);
                lp.setMargins(dp(2), dp(2), dp(2), dp(2));
                row.addView(cell, lp);
                if (week < 0) cell.setText("일월화수목금토".substring(col, col + 1));
                else cells[week * 7 + col] = cell;
            }
        }
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static Map<LocalDate, Boolean> attendance(YearMonth month, LocalDate today, List<Visit> visits) {
        Map<LocalDate, Boolean> days = new HashMap<>();
        for (Visit visit : visits) {
            if (YearMonth.from(visit.day).equals(month) && !visit.day.isAfter(today)) {
                days.merge(visit.day, visit.violation(), Boolean::logicalOr);
            }
        }
        return days;
    }

    int show(YearMonth month, LocalDate today, List<Visit> visits, Function<LocalDate, Long> daily) {
        Map<LocalDate, Boolean> days = attendance(month, today, visits);
        int offset = month.atDay(1).getDayOfWeek().getValue() % 7;
        for (int i = 0; i < cells.length; i++) {
            if (i % 7 == 0) grid.getChildAt(1 + i / 7).setVisibility(
                    i < offset + month.lengthOfMonth() ? View.VISIBLE : View.GONE);
            TextView cell = cells[i];
            int day = i - offset + 1;
            if (!month.isValidDay(day)) {
                cell.setVisibility(View.INVISIBLE);
                continue;
            }
            cell.setVisibility(View.VISIBLE);
            LocalDate date = month.atDay(day);
            boolean future = date.isAfter(today);
            boolean attended = days.containsKey(date);
            boolean violation = Boolean.TRUE.equals(days.get(date));
            Long seconds = daily.apply(date);
            int level = level(seconds == null ? 0 : seconds);
            GradientDrawable tile = new GradientDrawable();
            tile.setCornerRadius(dp(9));
            tile.setColor(attended ? attendanceColor(violation, level) : future ? 0x00000000 : 0xffeff1f5);
            boolean current = date.equals(today);
            if (current) tile.setStroke(dp(2), context.getColor(R.color.brand));
            cell.setBackground(tile);
            cell.setText(Integer.toString(day));
            cell.setTypeface(cell.getResources().getFont(R.font.pretendard), current || attended ? Typeface.BOLD : Typeface.NORMAL);
            cell.setTextColor(future ? 0xffb5bbc5 : attended && !violation && level == 3 ? 0xffffffff : 0xff22304f);
            String label = date.format(DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREA));
            if (attended) {
                label += violation ? ", 위반 기록 있음" : ", 출석";
                if (seconds != null) label += ", " + TimeFormat.duration(context, seconds * 1000);
            }
            cell.setContentDescription(label);
            cell.setOnClickListener(attended ? v -> open.accept(date) : null);
            cell.setClickable(attended);
        }
        return days.size();
    }

    static int attendanceColor(boolean violation, int level) {
        return violation ? VIOLATION : PERIWINKLE[level];
    }

    static int level(long seconds) {
        return seconds >= 18000 ? 3 : seconds >= 10800 ? 2 : seconds >= 3600 ? 1 : 0;
    }
}
