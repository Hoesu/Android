package com.libraryseat.app.character;

import android.content.Context;

import com.libraryseat.app.AppConfig;
import com.libraryseat.app.TimeFormat;
import com.libraryseat.app.data.MyStatus;
import com.libraryseat.app.data.SeatState;

/**
 * 내 상태(정지 / 좌석 상태)로 캐릭터 상황을 고른다.
 * 좌석 현황·프로필 화면(idle)과 홈 화면(home)이 같은 판단을 쓴다.
 *
 * timeArg: 대사 빈칸 %1$s에 넣을 시간 (반납까지 남은 시간 / 남은 정지 기간). 없으면 빈 문자열
 */
public final class MyScene {

    public final Scene idle;
    public final Scene home;
    public final String timeArg;

    public final long elapsedMs;

    private MyScene(Scene idle, Scene home, String timeArg) {
        this(idle, home, timeArg, 0);
    }

    private MyScene(Scene idle, Scene home, String timeArg, long elapsedMs) {
        this.elapsedMs = elapsedMs;
        this.idle = idle;
        this.home = home;
        this.timeArg = timeArg;
    }

    public static MyScene of(Context ctx, MyStatus s, long now) {
        SeatState state = s.myState(now);
        if (state != SeatState.AWAY && state != SeatState.OVERTIME && s.isSuspended(now)) {
            return new MyScene(Scene.IDLE_SUSPENDED, Scene.HOME_SUSPENDED,
                    TimeFormat.remaining(ctx, s.suspendedUntil - now));
        }
        switch (state) {
            case EMPTY:
                return new MyScene(Scene.IDLE_NO_SEAT, Scene.HOME_NO_SEAT, "");
            case USING:
                return new MyScene(Scene.IDLE_USING, Scene.HOME_USING, "");
            case OVERTIME: {
                // 사용 시간 초과: 자동 반납까지 남은 시간
                long over = now - s.mySeat.endAt;
                return new MyScene(Scene.IDLE_OVERTIME, Scene.HOME_OVERTIME,
                        TimeFormat.elapsed(ctx, Math.max(0, AppConfig.OVERTIME_LIMIT_MS - over)), over);
            }
            default: {
                // 외출 / 무단 자리 비움: 자동 반납까지 남은 시간
                boolean out = state == SeatState.OUT;
                long elapsed = now - SeatState.awaySince(s.mySeat);
                return new MyScene(out ? Scene.IDLE_OUT : Scene.IDLE_AWAY,
                        out ? Scene.HOME_OUT : Scene.HOME_AWAY,
                        TimeFormat.elapsed(ctx, Math.max(0, AppConfig.RETURN_LIMIT_MS - elapsed)), elapsed);
            }
        }
    }
}
