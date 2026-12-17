package com.libraryseat.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.libraryseat.app.data.Seat;
import com.libraryseat.app.data.SeatState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 열람실 좌석 배치도 (30석). Canvas로 직접 그린다.
 *
 *  ┌──────────────── 창가 ────────────────┐
 *  │▌□   [A구역]      [B구역]         □▐│   ▌▐ 벽 쪽 책상, □ 좌석
 *  │▌□   ■▐▌■        □▐▌□          □▐│   ■ 실제 좌석 A-01 ~ A-04 (NFC 스티커가 붙은 자리)
 *  │▌□   ■▐▌■        □▐▌□          □▐│
 *  │▌□   □▐▌□        □▐▌□          □▐│   왼쪽·오른쪽 벽 7석씩 + 가운데 섬 2개 × 8석 = 30석
 *  │▌□   □▐▌□        □▐▌□          □▐│
 *  │▌□                              □▐│
 *  │▌□                              □▐│
 *  └──────────────  출입구  ──────────────┘
 *
 * 실제로 쓰는 좌석은 AppConfig.SEAT_IDS의 4개뿐이다. 나머지 26석은 배치도를 위한 그림(미운영)이라 누를 수 없다.
 * 좌표는 '칸' 단위(좌석 한 칸 = 1)로 정해 두고, 화면 너비에 맞춰 늘리거나 줄여서 그린다.
 */
public class SeatMapView extends View {

    public interface OnSeatClickListener {
        void onSeatClick(String seatId);
    }

    // ===== 배치 (단위: 칸) =====
    private static final float W = 12.3f;          // 방 너비
    private static final float TOP = 1.1f;         // 첫 줄 위쪽 (구역 이름 자리)
    private static final float ROW = 1.25f;        // 줄 간격
    private static final int WALL_ROWS = 7;        // 벽 쪽 좌석 줄 수
    private static final int ISLAND_FIRST_ROW = 1; // 가운데 섬이 시작하는 줄
    private static final int ISLAND_ROWS = 4;      // 가운데 섬 줄 수
    private static final float H = TOP + WALL_ROWS * ROW + 0.9f; // 방 높이 (아래는 출입구 자리)
    private static final float SEAT = 1f;
    private static final float DESK_GAP = 0.1f;
    private static final float ISLAND_DESK = 0.8f;
    private static final float WALL_DESK = 0.6f;
    private static final float LEFT_DESK_X = 0.35f;
    private static final float LEFT_SEAT_X = LEFT_DESK_X + WALL_DESK + DESK_GAP;
    private static final float RIGHT_SEAT_X = W - LEFT_SEAT_X - SEAT;
    private static final float RIGHT_DESK_X = W - LEFT_DESK_X - WALL_DESK;
    private static final float ISLAND_W = SEAT + DESK_GAP + ISLAND_DESK + DESK_GAP + SEAT;
    /** 벽 쪽 좌석과 섬 사이, 섬과 섬 사이 통로 너비 (세 통로를 같게) */
    private static final float AISLE = (RIGHT_SEAT_X - (LEFT_SEAT_X + SEAT) - 2 * ISLAND_W) / 3f;
    private static final float ISLAND1_X = LEFT_SEAT_X + SEAT + AISLE;
    private static final float ISLAND2_X = ISLAND1_X + ISLAND_W + AISLE;
    /** 누르는 범위를 좌석보다 조금 넓게 (작은 화면에서 누르기 쉽게) */
    private static final float TOUCH_SLOP = 0.2f;

    /** 그릴 좌석 하나 */
    private static final class Spot {
        final RectF rect;      // 칸 단위
        final RectF screen = new RectF(); // 화면 px (크기가 바뀔 때 계산)
        @Nullable final String seatId; // 실제 좌석이면 "A-01" 등, 그림이면 null
        final String label;     // 실제 좌석 번호 ("01")

        Spot(float x, float y, @Nullable String seatId, String label) {
            this.rect = new RectF(x, y, x + SEAT, y + SEAT);
            this.seatId = seatId;
            this.label = label;
        }
    }

    private final List<Spot> spots = new ArrayList<>();
    private final List<RectF> desks = new ArrayList<>();
    private final List<RectF> deskScreens = new ArrayList<>();
    private final RectF room = new RectF();
    @Nullable private DashPathEffect doorDash;

    private Map<String, Seat> seats = new HashMap<>();
    private long now;
    private String myStudentId = "";
    @Nullable private String selectedSeatId;
    @Nullable private OnSeatClickListener listener;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();
    private float unit = 1f; // 1칸 = 몇 px

    private final Typeface regular, bold;

    public SeatMapView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        regular = context.getResources().getFont(R.font.pretendard);
        bold = Typeface.create(regular, Typeface.BOLD);
        stroke.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        buildLayout();
    }

    /** 30석 배치를 만든다. 실제 좌석은 가운데 첫 번째 섬(A구역)의 위쪽 두 줄, 책상을 마주 보는 4자리 */
    private void buildLayout() {
        int dummy = 0;
        String[] real = AppConfig.SEAT_IDS;
        for (int row = 0; row < WALL_ROWS; row++) {
            float y = TOP + row * ROW;
            spots.add(new Spot(LEFT_SEAT_X, y, null, String.valueOf(++dummy)));
            spots.add(new Spot(RIGHT_SEAT_X, y, null, String.valueOf(++dummy)));
        }
        desks.add(new RectF(LEFT_DESK_X, TOP, LEFT_DESK_X + WALL_DESK, TOP + (WALL_ROWS - 1) * ROW + SEAT));
        desks.add(new RectF(RIGHT_DESK_X, TOP, RIGHT_DESK_X + WALL_DESK, TOP + (WALL_ROWS - 1) * ROW + SEAT));

        float[] islands = {ISLAND1_X, ISLAND2_X};
        for (int island = 0; island < islands.length; island++) {
            float x = islands[island];
            float deskX = x + SEAT + DESK_GAP;
            float top = TOP + ISLAND_FIRST_ROW * ROW;
            desks.add(new RectF(deskX, top, deskX + ISLAND_DESK, top + (ISLAND_ROWS - 1) * ROW + SEAT));
            for (int row = 0; row < ISLAND_ROWS; row++) {
                float y = top + row * ROW;
                for (int side = 0; side < 2; side++) {
                    float sx = side == 0 ? x : deskX + ISLAND_DESK + DESK_GAP;
                    int realIndex = row * 2 + side; // A-01 A-02 / A-03 A-04
                    if (island == 0 && realIndex < real.length) {
                        String id = real[realIndex];
                        spots.add(new Spot(sx, y, id, id.substring(id.indexOf('-') + 1)));
                    } else {
                        spots.add(new Spot(sx, y, null, String.valueOf(++dummy)));
                    }
                }
            }
        }
    }

    // ===== 데이터 =====

    /** 실제 좌석 상태를 넣고 다시 그린다 */
    public void setSeats(Map<String, Seat> seats, long now, String myStudentId) {
        this.seats = seats;
        this.now = now;
        this.myStudentId = myStudentId;
        updateDescription();
        invalidate();
    }

    /** 좌석 칸의 위치 (이 뷰 기준 px). 쁘띠의 사용 설명서에서 좌석을 강조할 때 쓴다 */
    public boolean seatBounds(String seatId, RectF out) {
        for (Spot spot : spots) {
            if (seatId.equals(spot.seatId)) {
                out.set(spot.screen);
                return !out.isEmpty();
            }
        }
        return false;
    }

    public void setSelectedSeat(@Nullable String seatId) {
        selectedSeatId = seatId;
        invalidate();
    }

    public void setOnSeatClickListener(@Nullable OnSeatClickListener listener) {
        this.listener = listener;
    }

    /** 화면 읽기 기능용 설명: 실제 좌석 4개의 상태 */
    private void updateDescription() {
        Context ctx = getContext();
        StringBuilder sb = new StringBuilder(ctx.getString(R.string.map_desc));
        for (String id : AppConfig.SEAT_IDS) {
            Seat seat = seat(id);
            sb.append(". ").append(id).append(' ')
                    .append(SeatCard.statusText(ctx, seat, SeatState.of(seat, now), now));
        }
        setContentDescription(sb);
    }

    @NonNull
    private Seat seat(String id) {
        Seat s = seats.get(id);
        return s != null ? s : Seat.empty();
    }

    // ===== 크기 =====

    /** 너비는 부모에 맞추고, 높이는 방 비율대로 */
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = Math.round(width * H / W);
        setMeasuredDimension(width, resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        unit = Math.min(w / W, h / H);
        // 그릴 때마다 계산하지 않도록 화면 좌표를 미리 구해 둔다
        for (Spot spot : spots) toScreen(spot.rect, spot.screen);
        deskScreens.clear();
        for (RectF d : desks) {
            RectF out = new RectF();
            toScreen(d, out);
            deskScreens.add(out);
        }
        room.set(0.1f * unit, 0.1f * unit, (W - 0.1f) * unit, (H - 0.1f) * unit);
        doorDash = new DashPathEffect(new float[]{unit * 0.15f, unit * 0.12f}, 0);
    }

    private void toScreen(RectF units, RectF out) {
        out.set(units.left * unit, units.top * unit, units.right * unit, units.bottom * unit);
    }

    // ===== 그리기 =====

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        drawRoom(canvas);

        fill.setColor(color(R.color.desk));
        for (RectF d : deskScreens) {
            canvas.drawRoundRect(d, unit * 0.15f, unit * 0.15f, fill);
        }

        // 구역 이름
        text.setTypeface(bold);
        text.setTextSize(unit * 0.42f);
        text.setColor(color(R.color.brand));
        float labelY = (TOP + ISLAND_FIRST_ROW * ROW - 0.3f) * unit;
        canvas.drawText(getContext().getString(R.string.map_zone_a), (ISLAND1_X + ISLAND_W / 2) * unit, labelY, text);
        text.setColor(color(R.color.text_sub));
        canvas.drawText(getContext().getString(R.string.map_zone_b), (ISLAND2_X + ISLAND_W / 2) * unit, labelY, text);

        for (Spot spot : spots) {
            if (spot.seatId == null) drawDummy(canvas, spot);
        }
        for (Spot spot : spots) {
            if (spot.seatId != null) drawRealSeat(canvas, spot);
        }
    }

    /** 바닥, 벽, 창가(위쪽), 출입구(아래쪽 가운데) */
    private void drawRoom(Canvas canvas) {
        float wall = unit * 0.07f;
        fill.setColor(color(R.color.floor));
        canvas.drawRoundRect(room, unit * 0.4f, unit * 0.4f, fill);

        stroke.setColor(color(R.color.outline));
        stroke.setStrokeWidth(wall);
        stroke.setPathEffect(null);
        canvas.drawRoundRect(room, unit * 0.4f, unit * 0.4f, stroke);

        // 창가: 위쪽 벽을 하늘색 이중선으로
        stroke.setColor(color(R.color.window));
        stroke.setStrokeWidth(wall * 1.6f);
        canvas.drawLine(1.2f * unit, 0.1f * unit, (W - 1.2f) * unit, 0.1f * unit, stroke);
        text.setTypeface(regular);
        text.setTextSize(unit * 0.36f);
        text.setColor(color(R.color.text_sub));
        canvas.drawText(getContext().getString(R.string.map_window), W / 2 * unit, 0.62f * unit, text);

        // 출입구: 아래쪽 벽 가운데를 비우고 점선
        float doorL = (W / 2 - 1.3f) * unit;
        float doorR = (W / 2 + 1.3f) * unit;
        float bottom = (H - 0.1f) * unit;
        stroke.setColor(color(R.color.floor));
        stroke.setStrokeWidth(wall * 1.5f);
        canvas.drawLine(doorL, bottom, doorR, bottom, stroke);
        stroke.setColor(color(R.color.text_sub));
        stroke.setStrokeWidth(wall * 0.6f);
        stroke.setPathEffect(doorDash);
        canvas.drawLine(doorL, bottom, doorR, bottom, stroke);
        stroke.setPathEffect(null);
        canvas.drawText(getContext().getString(R.string.map_door), W / 2 * unit, (H - 0.35f) * unit, text);
    }

    /** 미운영 좌석: 연한 회색 */
    private void drawDummy(Canvas canvas, Spot spot) {
        RectF r = spot.screen;
        fill.setColor(color(R.color.seat_dummy));
        canvas.drawRoundRect(r, unit * 0.22f, unit * 0.22f, fill);
    }

    /** 실제 좌석: 상태 색 + 번호. 내 좌석은 네이비 배경, 선택한 좌석은 바깥 고리 */
    private void drawRealSeat(Canvas canvas, Spot spot) {
        Seat seat = seat(spot.seatId);
        SeatState state = SeatState.of(seat, now);
        RectF r = spot.screen;
        float radius = unit * 0.22f;

        if (spot.seatId.equals(selectedSeatId)) {
            tmp.set(r);
            tmp.inset(-unit * 0.095f, -unit * 0.095f);
            stroke.setColor(color(R.color.text_main));
            stroke.setStrokeWidth(unit * 0.07f);
            canvas.drawRoundRect(tmp, radius * 1.4f, radius * 1.4f, stroke);
        }

        boolean mine = SeatCard.isMine(seat, state, myStudentId);
        fill.setColor(color(mine ? R.color.brand : SeatCard.color(state)));
        canvas.drawRoundRect(r, radius, radius, fill);
        text.setTypeface(bold);
        text.setColor(mine ? android.graphics.Color.WHITE : color(R.color.seat_text));
        if (mine) {
            text.setTextSize(unit * 0.28f);
            canvas.drawText("MY", r.centerX(), r.centerY() - unit * 0.09f, text);
        }
        text.setTextSize(unit * (mine ? 0.42f : 0.48f));
        float center = r.centerY() + (mine ? unit * 0.18f : 0);
        canvas.drawText(spot.label, r.centerX(), center - (text.descent() + text.ascent()) / 2, text);
    }

    private int color(@ColorRes int res) {
        return ContextCompat.getColor(getContext(), res);
    }

    // ===== 누르기 =====

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            return findSeat(event.getX(), event.getY()) != null;
        }
        if (event.getAction() == MotionEvent.ACTION_UP) {
            String id = findSeat(event.getX(), event.getY());
            if (id != null) {
                performClick();
                setSelectedSeat(id);
                if (listener != null) listener.onSeatClick(id);
                return true;
            }
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    /** 누른 위치의 실제 좌석 (그림 좌석이나 빈 곳이면 null) */
    @Nullable
    private String findSeat(float px, float py) {
        float x = px / unit;
        float y = py / unit;
        for (Spot spot : spots) {
            if (spot.seatId == null) continue;
            RectF r = spot.rect;
            if (x >= r.left - TOUCH_SLOP && x <= r.right + TOUCH_SLOP
                    && y >= r.top - TOUCH_SLOP && y <= r.bottom + TOUCH_SLOP) {
                return spot.seatId;
            }
        }
        return null;
    }
}
