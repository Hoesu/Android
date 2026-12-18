package com.libraryseat.app.beacon;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import com.libraryseat.app.WarningActivity;
import com.libraryseat.app.WarningApplication;
import com.libraryseat.app.WarningStage;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.SeatRepository;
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
 *   판정 즉시 / 이후 15분 간격 / 자동 반납 10분 전 최종 경고
 * - 사용 시간 (v0.5, 기획서 4-10): 종료 10분 전 / 종료 / 15분 초과 / 20분 초과(최종 경고).
 *   30분 초과 시 자동 반납. 외출 중에는 사용 시간이 멈추므로 알리지 않는다.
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
    private static final int TIME_NOTIFICATION_ID = 4;        // 사용 시간 알림 (자리 비움 알림과 따로)

    // 알림 문구는 res/values/character.xml의 alert_* 항목 (윤지현 담당)
    private static final int[] OUT_TEXTS = {
            R.string.alert_out_0, R.string.alert_out_1, R.string.alert_out_2};
    private static final int[] AWAY_TEXTS = {
            R.string.alert_away_0, R.string.alert_away_1, R.string.alert_away_2,
            R.string.alert_away_3};
    private static final int WARNING_ID = 5;
    private final SharedPreferences prefs;

    private final Context ctx;
    /** 정상 외출은 기존 알림 주기와 식별 방식을 유지한다. */
    private String episodeKey = null;
    /** 이번 자리 비움에서 마지막으로 보낸 단계 (-1이면 아직 없음) */
    private int sentStage = -1;
    /** 사용 시간 알림: 지금 기준인 종료 시각(연장·복귀로 바뀌면 처음부터)과 마지막으로 보낸 단계 */
    private long timeEpisodeEnd = -1;
    private int timeSentStage = -1;

    public Alerts(Context ctx) {
        this.ctx = ctx;
        prefs = ctx.getSharedPreferences("seat_warnings", Context.MODE_PRIVATE);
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

    private final Handler timer = new Handler(Looper.getMainLooper());
    private String currentId;
    private Seat currentSeat;
    private final Runnable boundary = () -> onTick(currentId, currentSeat, FirebaseRefs.serverNow());

    /** 비콘 검사 주기는 유지하고, 경고 시각이 검사 사이에 있으면 그 시각에 한 번 더 확인한다. */
    public void onTick(String seatId, Seat seat, long now) {
        timer.removeCallbacks(boundary);
        currentId = seatId;
        currentSeat = seat;
        if (seat == null) {
            clearWarning();
            clearTime();
            return;
        }
        boolean out = Seat.STATUS_OUT.equals(seat.status);
        if (!out && episodeKey != null) {
            NotificationManagerCompat.from(ctx).cancel(ALERT_NOTIFICATION_ID);
            episodeKey = null;
            sentStage = -1;
        }
        if (out) {
            clearWarning();
            clearTime();
            onOutTick(seatId, seat, now);
            return;
        }
        if (SeatRepository.isExpired(seat, now)) {
            clearWarning();
            clearTime();
            return;
        }
        long delay = WarningStage.nextDelay(seat, now);
        if (delay != Long.MAX_VALUE) timer.postDelayed(boundary, delay);
        if (timeEpisodeEnd != seat.endAt) {
            clearTime();
            timeEpisodeEnd = seat.endAt;
        }
        if (SeatState.hasTimeLimit(seat) && now <= seat.endAt
                && now >= seat.endAt + AppConfig.TIME_ALERT_TIMES[0] && timeSentStage < 0) {
            timeSentStage = 0;
            show(ctx, CHANNEL_GENTLE, TIME_NOTIFICATION_ID, ctx.getString(R.string.alert_title_time_soon),
                    ctx.getString(R.string.alert_time_soon, seatId, TimeFormat.clock(seat.endAt)));
        }
        if (now > seat.endAt && timeSentStage >= 0) clearTime();

        WarningStage stage = WarningStage.current(seatId, seat, now);
        if (stage == null) {
            clearWarning();
            return;
        }
        String token = seat.userId + ":" + stage.key;
        if (token.equals(prefs.getString("stage", null))) return;
        int title;
        int body;
        if (stage.overtime) {
            title = stage.last ? R.string.alert_title_final : stage.index == 1
                    ? R.string.alert_title_overtime : R.string.alert_title_overtime_long;
            body = stage.last ? R.string.alert_overtime_final : stage.index == 1
                    ? R.string.alert_overtime_0 : R.string.alert_overtime_1;
        } else {
            title = stage.last ? R.string.alert_title_final : stage.index < 2
                    ? R.string.alert_title_away : R.string.alert_title_away_long;
            body = stage.last ? R.string.alert_away_final : AWAY_TEXTS[Math.min(stage.index, AWAY_TEXTS.length - 1)];
        }
        String left = TimeFormat.warningLeft(ctx, stage.deadline - now, stage.last);
        String elapsed = TimeFormat.elapsed(ctx, now - stage.since);
        String text = ctx.getString(body, seatId, stage.overtime ? TimeFormat.clock(seat.endAt) : left,
                elapsed, left);
        if (show(ctx, CHANNEL_WARNING, WARNING_ID, ctx.getString(title), text, stage.last)) {
            prefs.edit().putString("stage", token).apply();
        }
    }

    private void clearTime() {
        if (timeSentStage >= 0) NotificationManagerCompat.from(ctx).cancel(TIME_NOTIFICATION_ID);
        timeSentStage = -1;
        timeEpisodeEnd = -1;
    }

    private void clearWarning() {
        if (!prefs.contains("stage")) return;
        NotificationManagerCompat.from(ctx).cancel(WARNING_ID);
        prefs.edit().remove("stage").apply();
    }

    public void stop() {
        timer.removeCallbacks(boundary);
        currentSeat = null;
        clearWarning();
        clearTime();
    }

    private void onOutTick(String seatId, Seat seat, long now) {
        long since = SeatState.awaySince(seat);
        String key = seatId + ":" + since;
        if (!key.equals(episodeKey)) {
            episodeKey = key;
            sentStage = -1;
        }
        long elapsed = Math.max(0, now - since);
        int reached = -1;
        for (int i = 0; i < AppConfig.OUT_ALERT_TIMES.length; i++) {
            if (elapsed >= AppConfig.OUT_ALERT_TIMES[i]) reached = i;
        }
        if (reached <= sentStage) return;
        sentStage = reached;
        long remaining = Math.max(0, AppConfig.RETURN_LIMIT_MS - elapsed);
        String text = ctx.getString(OUT_TEXTS[reached], seatId,
                TimeFormat.elapsed(ctx, remaining), TimeFormat.elapsed(ctx, elapsed));
        show(CHANNEL_GENTLE, ctx.getString(reached == 0
                ? R.string.alert_title_out : R.string.alert_title_out_late), text);
    }

    public void notifyAutoReturned(String seatId, long violations, long suspendedUntil, long now) {
        String text = ctx.getString(R.string.alert_returned_format, seatId, violations);
        if (suspendedUntil > now) {
            text += "\n" + ctx.getString(R.string.alert_suspended_format,
                    TimeFormat.remaining(ctx, suspendedUntil - now));
        }
        show(CHANNEL_WARNING, ctx.getString(suspendedUntil > now
                ? R.string.alert_title_suspended : R.string.alert_title_returned), text);
        strongVibrate();
    }

    private void show(String channel, String title, String text) {
        show(ctx, channel, ALERT_NOTIFICATION_ID, title, text);
    }

    /** 서비스 밖(아침 알람 등)에서 경고 채널로 알림을 보낼 때 */
    public static void showStandalone(Context ctx, int notificationId, String title, String text) {
        show(ctx, CHANNEL_WARNING, notificationId, title, text);
    }

    private static boolean show(Context ctx, String channel, int notificationId, String title, String text) {
        return show(ctx, channel, notificationId, title, text, false);
    }

    public static void previewWarning(Context ctx, boolean last, String title, String text) {
        show(ctx, CHANNEL_WARNING, last ? 9002 : 9001, title, text, last);
    }

    private static boolean show(Context ctx, String channel, int notificationId, String title, String text,
                                boolean finalWarning) {
        // 알림 권한이 없으면 보내지 않는다 (Android 13 이상)
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        boolean violation = notificationId == WARNING_ID;
        Intent target = new Intent(ctx, violation ? WarningActivity.class : SeatListActivity.class);
        target.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (!violation) target.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent open = PendingIntent.getActivity(ctx, notificationId, target,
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

        if (finalWarning) {
            android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
            options.inSampleSize = 4;
            builder.setLargeIcon(android.graphics.BitmapFactory.decodeResource(
                    ctx.getResources(), R.drawable.chi_rage_bat, options));
        }
        if (violation && ((WarningApplication) ctx.getApplicationContext()).showingApp()) {
            builder.setSilent(true);
        }
        NotificationManagerCompat.from(ctx).notify(notificationId, builder.build());
        return true;
    }

    /** 최종 경고·자동 반납 때 길고 강한 진동 */
    private void strongVibrate() {
        VibratorManager vm = ctx.getSystemService(VibratorManager.class);
        if (vm == null) return;
        long[] pattern = {0, 600, 200, 600, 200, 1000};
        vm.getDefaultVibrator().vibrate(VibrationEffect.createWaveform(pattern, -1));
    }
}
