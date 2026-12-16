package com.libraryseat.app.character;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.libraryseat.app.AppConfig;
import com.libraryseat.app.R;
import com.libraryseat.app.TimeFormat;
import com.libraryseat.app.beacon.Alerts;

import java.util.Calendar;

/**
 * 이용 정지 기간 중 매일 아침 8시에 악마 캐릭터가 푸시 알림을 보낸다 (기획서 4-7 / 수업 범위 밖).
 *
 * - AlarmManager: 정해진 시각에 앱을 깨워 BroadcastReceiver(아래 Receiver)를 실행시키는 안드로이드 기능
 * - 정지 해제 시각은 SharedPreferences(휴대폰 내부 저장소)에 저장해 두고, 알람이 울릴 때 아직 정지 중인지 확인한다.
 *   (알람 시점에는 인터넷을 기다리지 않고 바로 판단하기 위함)
 * - 정지 중이면 알림을 보내고 다음 날 아침 알람을 다시 예약한다.
 * - 시연 모드에서는 아침 8시 대신 정지된 지 30초 뒤에 한 번 울린다.
 *   알람(setWindow)은 몇 분씩 늦게 울릴 수 있어서, 시연 모드에서는 앱이 켜져 있는 동안
 *   Handler로 정확히 30초 뒤에 보여준다. (앱이 완전히 꺼져 있으면 울리지 않음: 시연 전용)
 *
 * 한계: 휴대폰을 재부팅하면 예약된 알람이 사라지며, 앱을 다시 열면 다시 예약된다.
 */
public final class MorningReminder {

    private static final String PREFS = "morning_reminder";
    private static final String KEY_SUSPENDED_UNTIL = "suspendedUntil";
    private static final int MORNING_HOUR = 8;
    private static final int NOTIFICATION_ID = 3;
    private static final long DEMO_DELAY_MS = 30_000;

    /** 시연 모드 전용 타이머 */
    private static final Handler demoHandler = new Handler(Looper.getMainLooper());

    private MorningReminder() {
    }

    /** 정지 상태가 바뀔 때마다 호출한다. 정지 중이면 알람 예약, 아니면 취소 */
    public static void update(Context ctx, long suspendedUntil) {
        Context app = ctx.getApplicationContext();
        long saved = prefs(app).getLong(KEY_SUSPENDED_UNTIL, 0);
        prefs(app).edit().putLong(KEY_SUSPENDED_UNTIL, suspendedUntil).apply();

        if (suspendedUntil > System.currentTimeMillis()) {
            // 실제 모드: 항상 '다음 아침 8시'로 예약하므로 여러 번 불려도 같은 결과
            // 시연 모드: '30초 뒤'라 부를 때마다 밀리지 않도록, 같은 정지 기간이면 다시 예약하지 않는다
            if (!AppConfig.DEMO_MODE || saved != suspendedUntil) schedule(app);
        } else {
            alarmManager(app).cancel(pendingIntent(app));
            demoHandler.removeCallbacksAndMessages(null);
        }
    }

    private static void schedule(Context ctx) {
        if (AppConfig.DEMO_MODE) {
            demoHandler.removeCallbacksAndMessages(null);
            demoHandler.postDelayed(() -> notifyIfSuspended(ctx), DEMO_DELAY_MS);
            return;
        }
        Calendar next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY, MORNING_HOUR);
        next.set(Calendar.MINUTE, 0);
        next.set(Calendar.SECOND, 0);
        if (next.getTimeInMillis() <= System.currentTimeMillis()) next.add(Calendar.DAY_OF_MONTH, 1);
        long triggerAt = next.getTimeInMillis();
        // 정확한 시각 알람은 별도 권한이 필요해서, 15분 범위 안에서 울리는 알람(setWindow)을 사용한다
        alarmManager(ctx).setWindow(AlarmManager.RTC_WAKEUP, triggerAt, 15 * 60 * 1000L, pendingIntent(ctx));
    }

    private static PendingIntent pendingIntent(Context ctx) {
        return PendingIntent.getBroadcast(ctx, 0, new Intent(ctx, Receiver.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static AlarmManager alarmManager(Context ctx) {
        return ctx.getSystemService(AlarmManager.class);
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 아직 정지 중이면 악마 캐릭터 알림을 보낸다. 보냈으면 true */
    private static boolean notifyIfSuspended(Context ctx) {
        long until = prefs(ctx).getLong(KEY_SUSPENDED_UNTIL, 0);
        long remaining = until - System.currentTimeMillis();
        if (remaining <= 0) return false; // 정지가 끝났으면 아무것도 하지 않음

        Alerts.createChannels(ctx);
        Alerts.showStandalone(ctx, NOTIFICATION_ID,
                ctx.getString(R.string.char_morning_title),
                Mascot.line(ctx, CharacterMood.DEVIL, Scene.MORNING, TimeFormat.remaining(ctx, remaining)));
        return true;
    }

    /** 알람이 울리면 실행된다 */
    public static class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            if (notifyIfSuspended(ctx)) schedule(ctx); // 다음 날 아침 다시 예약
        }
    }
}
