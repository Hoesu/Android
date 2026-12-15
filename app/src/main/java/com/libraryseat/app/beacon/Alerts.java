package com.libraryseat.app.beacon;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.VibrationEffect;
import android.os.VibratorManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.libraryseat.app.AppConfig;
import com.libraryseat.app.R;
import com.libraryseat.app.SeatListActivity;
import com.libraryseat.app.TimeFormat;
import com.libraryseat.app.data.Seat;
import com.libraryseat.app.data.SeatState;

/**
 * 자리 비움 단계별 알림 (기획서 4-5).
 *
 * - 외출(NFC 외출 태그): 회유형. 진동 없는 일반 알림. 태그 직후 / 1시간 30분 / 1시간 50분
 * - 무단 자리 비움(비콘 끊김): 경고형. 화면 위로 뜨는 알림 + 진동.
 *   판정 즉시 / 30분 / 1시간 / 1시간 30분 / 1시간 50분(최종 경고, 강한 진동)
 * - 자동 반납: 반납 사실과 현재 위반 횟수·정지 정보를 알린다.
 *
 * BeaconService가 주기적으로 onTick()을 호출한다. 같은 자리 비움(같은 시작 시각) 동안
 * 각 단계 알림은 한 번만 보내고, 여러 단계를 한꺼번에 지났다면 가장 최근 단계만 보낸다.
 */
public class Alerts {

    public static final String CHANNEL_SESSION = "session";   // 상단 고정 알림 (조용히)
    private static final String CHANNEL_GENTLE = "gentle";    // 외출 알림 (소리만)
    private static final String CHANNEL_WARNING = "warning";  // 무단 자리 비움·반납 알림 (팝업 + 진동)

    private static final int ALERT_NOTIFICATION_ID = 2;       // 새 알림이 이전 알림을 대체한다

    // 알림 문구는 res/values/character.xml의 alert_* 항목 (윤지현 담당)
    private static final int[] OUT_TEXTS = {
            R.string.alert_out_0, R.string.alert_out_1, R.string.alert_out_2};
    private static final int[] AWAY_TEXTS = {
            R.string.alert_away_0, R.string.alert_away_1, R.string.alert_away_2,
            R.string.alert_away_3, R.string.alert_away_final};

    private final Context ctx;
    /** 지금 진행 중인 자리 비움을 구분하는 값 (상태 + 시작 시각) */
    private String episodeKey = null;
    /** 이번 자리 비움에서 마지막으로 보낸 단계 (-1이면 아직 없음) */
    private int sentStage = -1;

    public Alerts(Context ctx) {
        this.ctx = ctx;
    }

    /** 알림 채널 등록 (Android 8 이상에서는 채널이 있어야 알림을 보낼 수 있다) */
    public static void createChannels(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);

        nm.createNotificationChannel(new NotificationChannel(CHANNEL_SESSION,
                ctx.getString(R.string.beacon_channel_name), NotificationManager.IMPORTANCE_LOW));

        NotificationChannel gentle = new NotificationChannel(CHANNEL_GENTLE,
                ctx.getString(R.string.channel_gentle_name), NotificationManager.IMPORTANCE_DEFAULT);
        gentle.enableVibration(false);
        nm.createNotificationChannel(gentle);

        NotificationChannel warning = new NotificationChannel(CHANNEL_WARNING,
                ctx.getString(R.string.channel_warning_name), NotificationManager.IMPORTANCE_HIGH);
        warning.enableVibration(true);
        nm.createNotificationChannel(warning);
    }

    /** 내 좌석 상태를 보고 보낼 알림이 있으면 보낸다 */
    public void onTick(String seatId, Seat seat, long now) {
        SeatState state = SeatState.of(seat, now);
        if (state != SeatState.OUT && state != SeatState.AWAY) {
            // 자리에 돌아옴 → 다음 자리 비움을 위해 초기화
            episodeKey = null;
            sentStage = -1;
            return;
        }

        long since = SeatState.awaySince(seat);
        String key = state + ":" + since;
        if (!key.equals(episodeKey)) {
            episodeKey = key;
            sentStage = -1;
        }

        boolean out = state == SeatState.OUT;
        long[] times = out ? AppConfig.OUT_ALERT_TIMES : AppConfig.AWAY_ALERT_TIMES;
        long elapsed = Math.max(0, now - since);

        int reached = -1;
        for (int i = 0; i < times.length; i++) {
            if (elapsed >= times[i]) reached = i;
        }
        if (reached <= sentStage) return;
        sentStage = reached;

        long remaining = Math.max(0, AppConfig.RETURN_LIMIT_MS - elapsed);
        String text = ctx.getString(out ? OUT_TEXTS[reached] : AWAY_TEXTS[reached],
                seatId, TimeFormat.elapsed(ctx, remaining), TimeFormat.elapsed(ctx, elapsed));
        boolean isFinal = !out && reached == times.length - 1;

        show(out ? CHANNEL_GENTLE : CHANNEL_WARNING,
                ctx.getString(out ? R.string.alert_title_out : R.string.alert_title_away),
                text);
        if (isFinal) strongVibrate();
    }

    /** 자동 반납되었을 때 */
    public void notifyAutoReturned(String seatId, long violations, long suspendedUntil, long now) {
        String text = ctx.getString(R.string.alert_returned_format, seatId, violations);
        if (suspendedUntil > now) {
            text += "\n" + ctx.getString(R.string.alert_suspended_format,
                    TimeFormat.remaining(ctx, suspendedUntil - now));
        }
        show(CHANNEL_WARNING, ctx.getString(R.string.alert_title_returned), text);
        strongVibrate();
    }

    private void show(String channel, String title, String text) {
        show(ctx, channel, ALERT_NOTIFICATION_ID, title, text);
    }

    /** 서비스 밖(아침 알람 등)에서 경고 채널로 알림을 보낼 때 */
    public static void showStandalone(Context ctx, int notificationId, String title, String text) {
        show(ctx, CHANNEL_WARNING, notificationId, title, text);
    }

    private static void show(Context ctx, String channel, int notificationId, String title, String text) {
        // 알림 권한이 없으면 보내지 않는다 (Android 13 이상)
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        PendingIntent open = PendingIntent.getActivity(ctx, 1,
                new Intent(ctx, SeatListActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(ctx, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setPriority(CHANNEL_WARNING.equals(channel)
                        ? NotificationCompat.PRIORITY_HIGH : NotificationCompat.PRIORITY_DEFAULT);

        NotificationManagerCompat.from(ctx).notify(notificationId, builder.build());
    }

    /** 최종 경고·자동 반납 때 길고 강한 진동 */
    private void strongVibrate() {
        VibratorManager vm = ctx.getSystemService(VibratorManager.class);
        if (vm == null) return;
        long[] pattern = {0, 600, 200, 600, 200, 1000};
        vm.getDefaultVibrator().vibrate(VibrationEffect.createWaveform(pattern, -1));
    }
}
