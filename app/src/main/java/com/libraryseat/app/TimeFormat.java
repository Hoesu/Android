package com.libraryseat.app;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Locale;

/** 경과 시간을 "N분", "N시간 M분" 형태의 문자열로 바꾼다. 시연 모드에서는 초 단위로 보여준다. */
public final class TimeFormat {

    private TimeFormat() {
    }

    public static String warningLeft(Context ctx, long ms, boolean last) {
        if (!last) return elapsed(ctx, ms);
        // 전송이 조금 늦어져도 9분 59초는 10분으로 표시한다.
        long minutes = (Math.max(0L, ms) + 59_999L) / 60_000L;
        return ctx.getString(R.string.alert_final_time, minutes / 60, minutes % 60);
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

    /**
     * 실제 시간 길이 표시 (예: 12시간 30분). 시연 모드에서도 줄이지 않는다.
     * 엉덩이 랭킹의 착석 시간처럼 시연 모드와 상관없이 실제로 흐른 시간을 보여줄 때 쓴다.
     */
    public static String duration(Context ctx, long ms) {
        long totalMin = ms / 60000;
        long hours = totalMin / 60;
        long minutes = totalMin % 60;
        if (hours > 0) {
            return ctx.getString(R.string.time_hours_minutes, hours, minutes);
        }
        return ctx.getString(R.string.time_minutes, minutes);
    }

    /** 시각 표시 (예: 15:30). 시연 모드에서는 초까지 (15:30:12) */
    public static String clock(long timeMs) {
        return new SimpleDateFormat(AppConfig.DEMO_MODE ? "HH:mm:ss" : "HH:mm", Locale.KOREA).format(timeMs);
    }

    /** 사용 시간 선택지 문구 (예: 2시간). 시연 모드에서는 실제 길이도 함께 (2시간 (시연 2분)) */
    public static String hoursOption(Context ctx, int hours) {
        String label = ctx.getString(R.string.hours_option_format, hours);
        if (!AppConfig.DEMO_MODE) return label;
        return ctx.getString(R.string.hours_option_demo_format, label,
                elapsed(ctx, hours * AppConfig.USE_HOUR_MS));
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
