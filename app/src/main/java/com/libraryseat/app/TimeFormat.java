package com.libraryseat.app;

import android.content.Context;

/** 경과 시간을 "N분", "N시간 M분" 형태의 문자열로 바꾼다. 시연 모드에서는 초 단위로 보여준다. */
public final class TimeFormat {

    private TimeFormat() {
    }

    public static String elapsed(Context ctx, long ms) {
        long totalSec = ms / 1000;
        if (AppConfig.DEMO_MODE) {
            return ctx.getString(R.string.time_seconds, totalSec);
        }
        long totalMin = totalSec / 60;
        long hours = totalMin / 60;
        long minutes = totalMin % 60;
        if (hours > 0) {
            return ctx.getString(R.string.time_hours_minutes, hours, minutes);
        }
        return ctx.getString(R.string.time_minutes, minutes);
    }

    /** 남은 기간 표시 (이용 정지). 하루 이상이면 "N일", 그보다 짧으면 시간/분(시연 모드는 초) */
    public static String remaining(Context ctx, long ms) {
        long day = 24L * 60 * 60 * 1000;
        if (ms >= day) {
            return ctx.getString(R.string.time_days, (ms + day - 1) / day); // 올림
        }
        return elapsed(ctx, ms);
    }
}
