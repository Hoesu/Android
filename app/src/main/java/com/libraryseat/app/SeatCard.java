package com.libraryseat.app;

import android.content.Context;
import android.view.View;

import androidx.annotation.ColorRes;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.libraryseat.app.data.Seat;
import com.libraryseat.app.data.SeatState;
import com.libraryseat.app.databinding.ItemSeatBinding;

/**
 * 좌석 상태 → 색과 문구 (기획서 4-4). 좌석 배치도(SeatMapView)와 아래 상세 카드(item_seat.xml)가 함께 쓴다.
 * - 색: 빈 좌석(초록) / 사용 중(파랑) / 외출·자리 비움·시간 초과(주황)
 * - 문구: "빈 좌석", "사용 중", "N분째 자리 비움", "N분째 시간 초과"
 * - 사용 시간: "~ 15:30까지", 외출 중이면 "사용 시간 멈춤 · N 남음", 시간 초과면 "15:30 종료"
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
        b.card.setCardBackgroundColor(ContextCompat.getColor(ctx, color(state)));
        b.tvMine.setVisibility(isMine(seat, state, myStudentId) ? View.VISIBLE : View.GONE);
    }

    /** 외출·무단 자리 비움·시간 초과는 구분 없이 주의 색 (기획서 4-4) */
    @ColorRes
    public static int color(SeatState state) {
        switch (state) {
            case EMPTY:
                return R.color.seat_empty;
            case USING:
                return R.color.seat_using;
            default:
                return R.color.seat_away;
        }
    }

    public static boolean isMine(Seat seat, SeatState state, String myStudentId) {
        return state != SeatState.EMPTY && myStudentId.equals(seat.userId);
    }

    public static String statusText(Context ctx, Seat seat, SeatState state, long now) {
        switch (state) {
            case EMPTY:
                return ctx.getString(R.string.seat_empty);
            case USING:
                return ctx.getString(R.string.seat_using);
            case OVERTIME:
                return ctx.getString(R.string.seat_overtime_format,
                        TimeFormat.elapsed(ctx, Math.max(0, now - seat.endAt)));
            default:
                long elapsed = Math.max(0, now - SeatState.awaySince(seat));
                return ctx.getString(R.string.seat_away_format, TimeFormat.elapsed(ctx, elapsed));
        }
    }

    /** 사용 시간 줄 (빈 좌석이거나 시간 제한이 없으면 null) */
    @Nullable
    public static String endText(Context ctx, Seat seat, SeatState state, long now) {
        if (state == SeatState.EMPTY || !SeatState.hasTimeLimit(seat)) return null;
        switch (state) {
            case OUT:
                return ctx.getString(R.string.seat_end_paused_format,
                        TimeFormat.elapsed(ctx, Math.max(0, SeatState.remainingUseMs(seat, now))));
            case OVERTIME:
                return ctx.getString(R.string.seat_ended_format, TimeFormat.clock(seat.endAt));
            default:
                return ctx.getString(R.string.seat_end_format, TimeFormat.clock(seat.endAt));
        }
    }
}
