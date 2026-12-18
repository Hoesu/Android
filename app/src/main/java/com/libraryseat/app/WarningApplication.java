package com.libraryseat.app;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.ValueEventListener;
import com.libraryseat.app.data.DemoAccount;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.Seat;

/** 현재 표시 중인 화면에서만 경고를 연다. 백그라운드 서비스에서는 Activity를 시작하지 않는다. */
public final class WarningApplication extends Application implements Application.ActivityLifecycleCallbacks {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::check;
    private Activity foreground;
    // NFC 화면이 위에 떠 있는 동안에도 해결된 경고를 뒤로가기 기록에서 제거한다.
    private WarningActivity warning;
    private ValueEventListener listener;
    private DemoAccount demo;
    // NFC 인텐트에는 체험 플래그가 없다. 직전 화면이 pause된 뒤에도 계정 구분을 유지한다.
    private boolean demoForTag;

    boolean inDemoForTag() {
        return demoForTag;
    }
    private Seat seat;
    private String seatId;
    private String lastReal;
    private String lastDemo;

    public boolean showingApp() {
        return foreground != null && demo == null;
    }

    @Override public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(this);
        // 쁘띠의 사용 설명서 화면에 안내 오버레이를 붙인다
        registerActivityLifecycleCallbacks(Tutorial.CALLBACKS);
    }

    @Override public void onActivityResumed(Activity activity) {
        unsubscribe();
        demoForTag = BuildConfig.DEBUG && activity.getIntent().getBooleanExtra(DemoHomeActivity.EXTRA, false);
        // 인증/태그 처리 화면 위에는 경고를 덮지 않는다.
        if (activity instanceof LoginActivity || activity instanceof SignUpActivity
                || activity instanceof ProfileSetupActivity || activity instanceof NfcWriteActivity) return;
        foreground = activity;
        demo = DemoHomeActivity.account(activity);
        if (demo != null) {
            // 튜토리얼의 가상 좌석으로는 경고·처벌 화면을 띄우지 않는다
            if (!Tutorial.owns(demo)) check();
            return;
        }
        String user = FirebaseRefs.currentStudentId();
        if (user.isEmpty()) {
            if (activity instanceof WarningActivity) activity.finish();
            return;
        }
        FirebaseRefs.startServerTimeSync();
        // 알림으로 직접 열어도 서버의 현재 좌석으로 다시 확인한다. 인텐트의 시간은 신뢰하지 않는다.
        listener = new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (listener != this) return;
                seat = null;
                for (String id : AppConfig.SEAT_IDS) {
                    Seat candidate = snapshot.child(id).getValue(Seat.class);
                    if (candidate != null && user.equals(candidate.userId)
                            && !Seat.STATUS_EMPTY.equals(candidate.status)) {
                        seatId = id;
                        seat = candidate;
                        break;
                    }
                }
                check();
            }

            @Override public void onCancelled(@NonNull DatabaseError error) {
                if (listener == this && foreground instanceof WarningActivity) foreground.finish();
            }
        };
        FirebaseRefs.seats().addValueEventListener(listener);
    }

    void demoActionCompleted(NfcTagActivity source) {
        if (foreground == source && demo != null) check();
    }

    private void check() {
        handler.removeCallbacks(tick);
        Activity host = foreground;
        if (host == null || host.isFinishing() || host.isDestroyed()) return;
        if (demo != null) {
            seatId = "A-01";
            seat = demo.seats.get(seatId);
            if (seat != null && !DemoAccount.ID.equals(seat.userId)) seat = null;
        }
        long now = FirebaseRefs.serverNow();
        WarningStage stage = WarningStage.current(seatId, seat, now);
        if (stage == null) {
            if (demo == null) lastReal = null;
            else lastDemo = null;
            if (warning != null && DemoHomeActivity.account(warning) == demo) {
                warning.finish();
                if (host == warning) return;
            }
        } else if (host instanceof WarningActivity) {
            if (demo == null) lastReal = stage.key;
            else lastDemo = stage.key;
            ((WarningActivity) host).display(stage, now);
        } else if (host instanceof NfcTagActivity) {
            // 태그 처리 화면은 가리지 않는다. 경고 단계와 알림은 실제 좌석이 바뀔 때까지 유지한다.
            return;
        } else if (!stage.key.equals(demo == null ? lastReal : lastDemo)) {
            // 데이터가 여러 번 바뀌어도 화면 전환 요청은 한 번만 한다.
            if (demo == null) lastReal = stage.key;
            else lastDemo = stage.key;
            host.startActivity(new Intent(host, WarningActivity.class)
                    .putExtra(DemoHomeActivity.EXTRA, demo != null));
            return;
        }
        long delay = WarningStage.nextDelay(seat, now);
        if (host instanceof WarningActivity || demo != null) delay = Math.min(delay, 1000L);
        if (delay != Long.MAX_VALUE) handler.postDelayed(tick, delay);
    }

    private void unsubscribe() {
        handler.removeCallbacks(tick);
        if (listener != null) FirebaseRefs.seats().removeEventListener(listener);
        listener = null;
        foreground = null;
        seat = null;
        demo = null;
    }

    @Override public void onActivityPaused(Activity activity) {
        if (activity == foreground) unsubscribe();
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {
        if (activity instanceof WarningActivity) warning = (WarningActivity) activity;
        // 서비스가 남아 있어도 앱을 새로 실행하면 현재 위반을 다시 확인한다.
        if (activity instanceof LoginActivity && state == null) lastReal = null;
    }
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {
        if (activity == warning) warning = null;
    }
}
