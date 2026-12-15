package com.libraryseat.app;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.libraryseat.app.data.Seat;
import com.libraryseat.app.data.SeatState;
import com.libraryseat.app.databinding.ItemSeatBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * 좌석 현황 RecyclerView 어댑터 (수업 5.3 RecyclerView.Adapter&lt;ViewHolder&gt; 패턴).
 * 데이터 소스: 좌석 ID 목록 + 각 좌석의 Seat 데이터.
 * 다른 사용자의 이름·학번은 표시하지 않는다 (기획서 4-4). 내 좌석만 "내 좌석"으로 강조한다.
 */
public class SeatAdapter extends RecyclerView.Adapter<SeatAdapter.SeatViewHolder> {

    /** 화면에 표시할 좌석 한 칸 */
    public static class SeatItem {
        public final String seatId;
        public final Seat seat;

        public SeatItem(String seatId, Seat seat) {
            this.seatId = seatId;
            this.seat = seat;
        }
    }

    private final List<SeatItem> items = new ArrayList<>();
    private final String myStudentId;
    private long now;

    public SeatAdapter(String myStudentId) {
        this.myStudentId = myStudentId;
    }

    /** 좌석 데이터가 바뀌었을 때 (Firebase 실시간 갱신) */
    public void setItems(List<SeatItem> newItems, long now) {
        items.clear();
        items.addAll(newItems);
        this.now = now;
        notifyDataSetChanged();
    }

    /** 데이터는 그대로지만 경과 시간("N분째") 표시만 갱신할 때 */
    public void setNow(long now) {
        this.now = now;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public SeatViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemSeatBinding b = ItemSeatBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        return new SeatViewHolder(b);
    }

    @Override
    public void onBindViewHolder(@NonNull SeatViewHolder holder, int position) {
        holder.bind(items.get(position), myStudentId, now);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class SeatViewHolder extends RecyclerView.ViewHolder {
        private final ItemSeatBinding b;

        SeatViewHolder(ItemSeatBinding b) {
            super(b.getRoot());
            this.b = b;
        }

        void bind(SeatItem item, String myStudentId, long now) {
            Context ctx = b.getRoot().getContext();
            SeatState state = SeatState.of(item.seat, now);

            b.tvSeatId.setText(item.seatId);
            b.tvStatus.setText(statusText(ctx, item.seat, state, now));

            int colorRes;
            switch (state) {
                case EMPTY:
                    colorRes = R.color.seat_empty;
                    break;
                case USING:
                    colorRes = R.color.seat_using;
                    break;
                default: // OUT, AWAY 모두 '자리 비움'으로 같은 색 (기획서 4-4: 구분 없이 표시)
                    colorRes = R.color.seat_away;
                    break;
            }
            b.card.setCardBackgroundColor(ContextCompat.getColor(ctx, colorRes));

            boolean mine = state != SeatState.EMPTY && myStudentId.equals(item.seat.userId);
            b.tvMine.setVisibility(mine ? android.view.View.VISIBLE : android.view.View.GONE);
        }

        static String statusText(Context ctx, Seat seat, SeatState state, long now) {
            switch (state) {
                case EMPTY:
                    return ctx.getString(R.string.seat_empty);
                case USING:
                    return ctx.getString(R.string.seat_using);
                default:
                    long elapsed = Math.max(0, now - SeatState.awaySince(seat));
                    return ctx.getString(R.string.seat_away_format, TimeFormat.elapsed(ctx, elapsed));
            }
        }
    }
}
