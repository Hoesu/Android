package com.libraryseat.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.View;

import androidx.annotation.ColorRes;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.libraryseat.app.data.Seat;
import com.libraryseat.app.data.SeatState;
import com.libraryseat.app.databinding.ItemSeatBinding;

/**
 * 좌석 상태 → 색과 문구 (기획서 4-4). 좌석 배치도(SeatMapView)와 아래 상세 카드(item_seat.xml)가 함께 쓴다.
 * 사용자 이름이나 학번은 보여주지 않는다.
 */
public final class SeatCard {

    private SeatCard() {
    }

    /** 상세 카드 채우기 */
    public static void bind(ItemSeatBinding b, String seatId, Seat seat, long now, String myStudentId) {
        Context ctx = b.getRoot().getContext();
        SeatState state = SeatState.of(seat, now);

        b.tvSeatId.setText(seatId);
        b.tvStatus.setText(statusText(ctx, seat, state, now));
        String end = endText(ctx, seat, state, now);
        b.tvEnd.setText(end);
        b.tvEnd.setVisibility(end == null ? View.GONE : View.VISIBLE);
        boolean mine = isMine(seat, state, myStudentId);
        b.tvStatus.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(ctx, color(state))));
        b.getRoot().setStrokeColor(ContextCompat.getColor(ctx, mine ? R.color.brand : R.color.card_stroke));
        b.tvMine.setVisibility(mine ? View.VISIBLE : View.GONE);
    }

    @ColorRes
    public static int color(SeatState state) {
        switch (state) {
            case EMPTY:
                return R.color.map_empty;
            case USING:
                return R.color.map_using;
            case OVERTIME:
                return R.color.map_overtime;
            default:
                return R.color.map_away;
        }
    }

    public static boolean isMine(Seat seat, SeatState state, String myStudentId) {
        return state != SeatState.EMPTY && myStudentId.equals(seat.userId);
    }

    public static String statusText(Context ctx, Seat seat, SeatState state, long now) {
        switch (state) {
            case EMPTY:
                return ctx.getString(R.string.seat_available);
            case USING:
                return ctx.getString(R.string.seat_using);
            case OVERTIME:
                return ctx.getString(R.string.seat_overtime_format,
                        TimeFormat.elapsed(ctx, Math.max(0, now - seat.endAt)));
            default:
                long elapsed = Math.max(0, now - SeatState.awaySince(seat));
                return ctx.getString(state == SeatState.OUT ? R.string.seat_out_format : R.string.seat_away_format, TimeFormat.elapsed(ctx, elapsed));
        }
    }

    /** 사용 시간 줄 (시간 제한이 없으면 null) */
    @Nullable
    public static String endText(Context ctx, Seat seat, SeatState state, long now) {
        if (state == SeatState.EMPTY) return ctx.getString(R.string.seat_tag_hint);
        if (!SeatState.hasTimeLimit(seat)) return null;
        switch (state) {
            case OUT:
                return ctx.getString(R.string.seat_end_paused_format,
                        TimeFormat.elapsed(ctx, Math.max(0, SeatState.remainingUseMs(seat, now))));
            case OVERTIME:
                return ctx.getString(R.string.seat_ended_format, TimeFormat.clock(seat.endAt));
            default:
                return ctx.getString(R.string.seat_time_left, TimeFormat.clock(seat.endAt),
                        TimeFormat.elapsed(ctx, Math.max(0, seat.endAt - now)));
        }
    }
}
