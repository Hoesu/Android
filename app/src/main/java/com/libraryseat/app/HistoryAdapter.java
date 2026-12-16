package com.libraryseat.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.databinding.ItemHistoryBinding;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** 이용 내역 목록 (item_history.xml): 날짜, 이용 시간(시작 – 끝), 결과 */
public class HistoryAdapter extends RecyclerView.Adapter<HistoryAdapter.ViewHolder> {

    private List<HistoryRepository.Entry> items = new ArrayList<>();

    @SuppressLint("NotifyDataSetChanged")
    public void setItems(List<HistoryRepository.Entry> newItems) {
        items = newItems;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(ItemHistoryBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        HistoryRepository.Entry e = items.get(position);
        ItemHistoryBinding b = holder.binding;
        Context ctx = b.getRoot().getContext();

        b.tvDate.setText(format("M.d (E)", e.endedAt));
        b.tvTime.setText(ctx.getString(R.string.history_time_format,
                e.checkInAt > 0 ? TimeFormat.clock(e.checkInAt) : "?", TimeFormat.clock(e.endedAt)));

        boolean violation = HistoryRepository.isViolation(e.result);
        int label = HistoryRepository.RESULT_AWAY.equals(e.result) ? R.string.history_result_away
                : HistoryRepository.RESULT_OVERTIME.equals(e.result) ? R.string.history_result_overtime
                : R.string.history_result_checkout;
        b.tvResult.setText(label);
        b.tvResult.setTextColor(ContextCompat.getColor(ctx, violation ? R.color.violation_text : R.color.seat_text));
        b.tvResult.setBackgroundResource(violation ? R.drawable.bg_pill_bad : R.drawable.bg_pill_good);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static String format(String pattern, long ms) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.KOREA);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
        return f.format(new Date(ms));
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ItemHistoryBinding binding;

        ViewHolder(ItemHistoryBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
