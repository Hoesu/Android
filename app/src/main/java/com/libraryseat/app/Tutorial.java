package com.libraryseat.app;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.libraryseat.app.data.DemoAccount;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.Seat;

/**
 * 쁘띠의 사용 설명서 (신규 사용자 실습형 튜토리얼, STEP 08).
 *
 * - 실제 화면(홈·좌석 현황·NFC 태그·랭킹·프로필)을 그대로 띄우고, 그 위에 {@link TutorialOverlay}를 덮어
 *   지금 눌러야 하는 버튼만 밝게 보여 준다. 화면 이동은 Activity 생명주기 콜백으로 감지한다.
 * - 이용 상태는 체험 계정과 같은 {@link DemoAccount}(메모리 전용)에만 기록한다.
 *   Firebase·알림·비콘·위반 기록·랭킹에는 아무것도 쓰지 않고, 앱이 꺼지면 진행 단계와 함께 사라진다.
 * - 완료/건너뛰기 여부만 계정별로 휴대폰(SharedPreferences)에 저장해 다시 자동 실행하지 않는다.
 */
public final class Tutorial {

    /** 튜토리얼 화면임을 표시하는 인텐트 extra (가상 계정을 쓰라는 뜻) */
    static final String EXTRA = "tutorial";
    private static final String PREFS = "tutorial";
    /** 튜토리얼의 가상 좌석 */
    static final String SEAT = "A-01";

    enum Screen { HOME, SEATS, NFC, RANKING, PROFILE }

    enum Look { BIG, TALK, DRAG, RULES }

    /**
     * 진행 단계. screen: 이 단계를 보여 주는 화면, arrive: 이 화면이 열리면 다음 단계로 넘어간다,
     * act: 사용자가 강조된 버튼을 직접 눌러야 넘어간다 (아니면 대화창을 눌러 넘긴다).
     */
    enum Step {
        INTRO(Screen.HOME, null, Look.BIG, false, R.array.tut_intro),
        SEATS_TILE(Screen.HOME, Screen.SEATS, Look.TALK, true, R.array.tut_seats_tile),
        SEATS(Screen.SEATS, null, Look.TALK, false, R.array.tut_seats),
        NFC_DRAG(Screen.SEATS, Screen.NFC, Look.DRAG, true, R.array.tut_drag),
        CHECKIN(Screen.NFC, null, Look.TALK, true, R.array.tut_checkin),
        CHECKIN_DONE(Screen.NFC, null, Look.TALK, false, R.array.tut_checkin_done),
        OUT_TAG(Screen.HOME, Screen.NFC, Look.TALK, true, R.array.tut_out_tag),
        OUT_CHOOSE(Screen.NFC, null, Look.TALK, true, R.array.tut_out_choose),
        OUT_DONE(Screen.NFC, null, Look.TALK, false, R.array.tut_out_done),
        BACK_TAG(Screen.HOME, Screen.NFC, Look.TALK, true, R.array.tut_back_tag),
        BACK_CHOOSE(Screen.NFC, null, Look.TALK, true, R.array.tut_back_choose),
        BACK_DONE(Screen.NFC, null, Look.TALK, false, R.array.tut_back_done),
        EXTEND_TAG(Screen.HOME, Screen.NFC, Look.TALK, true, R.array.tut_extend_tag),
        EXTEND_CHOOSE(Screen.NFC, null, Look.TALK, true, R.array.tut_extend_choose),
        EXTEND_DONE(Screen.NFC, null, Look.TALK, false, R.array.tut_extend_done),
        LEAVE_TAG(Screen.HOME, Screen.NFC, Look.TALK, true, R.array.tut_leave_tag),
        LEAVE_CHOOSE(Screen.NFC, null, Look.TALK, true, R.array.tut_leave_choose),
        LEAVE_DONE(Screen.NFC, null, Look.TALK, false, R.array.tut_leave_done),
        RULES(Screen.HOME, null, Look.RULES, false, R.array.tut_rules),
        RULES_AFTER(Screen.HOME, null, Look.TALK, false, R.array.tut_rules_after),
        RANKING_TILE(Screen.HOME, Screen.RANKING, Look.TALK, true, R.array.tut_ranking_tile),
        RANKING(Screen.RANKING, null, Look.TALK, false, R.array.tut_ranking),
        PROFILE_TILE(Screen.HOME, Screen.PROFILE, Look.TALK, true, R.array.tut_profile_tile),
        PROFILE(Screen.PROFILE, null, Look.TALK, false, R.array.tut_profile),
        OUTRO(Screen.HOME, null, Look.BIG, false, R.array.tut_outro);

        final Screen screen;
        @Nullable final Screen arrive;
        final Look look;
        final boolean act;
        final int lines;

        Step(Screen screen, @Nullable Screen arrive, Look look, boolean act, int lines) {
            this.screen = screen;
            this.arrive = arrive;
            this.look = look;
            this.act = act;
            this.lines = lines;
        }

        /** 가상 NFC 태그 버튼을 쓰는 단계 */
        boolean tag() {
            return this == OUT_TAG || this == BACK_TAG || this == EXTEND_TAG || this == LEAVE_TAG;
        }
    }

    // ===== 진행 상태 (메모리에만 둔다: 중간에 앱이 꺼지면 처음부터) =====

    @Nullable private static DemoAccount session;
    private static Step step = Step.INTRO;
    private static boolean navigating;

    private static final Handler handler = new Handler(Looper.getMainLooper());
    /** 가상 비콘: 튜토리얼 중에는 늘 자리에 있는 것으로 본다 (자리 비움 판정이 끼어들지 않게) */
    private static final Runnable presence = new Runnable() {
        @Override public void run() {
            if (session == null) return;
            Seat seat = session.seats.get(SEAT);
            if (seat != null && Seat.STATUS_USING.equals(seat.status)) seat.lastSeen = FirebaseRefs.serverNow();
            handler.postDelayed(this, Math.min(15_000L, AppConfig.AWAY_THRESHOLD_MS / 2));
        }
    };

    private Tutorial() {}

    static boolean active() {
        return session != null;
    }

    @Nullable static DemoAccount session() {
        return session;
    }

    /** 이 가상 계정이 튜토리얼의 것인지 (체험 계정과 구분) */
    static boolean owns(@Nullable DemoAccount account) {
        return account != null && account == session;
    }

    static Step step() {
        return step;
    }

    // ===== 시작 / 종료 =====

    /** 닉네임 설정을 마친 신규 사용자: 다음 홈 진입 때 자동으로 시작한다 */
    static void markPending(Context ctx, String studentId) {
        prefs(ctx).edit().putBoolean("pending_" + studentId, true).apply();
    }

    static boolean shouldAutoStart(Context ctx, String studentId) {
        return !studentId.isEmpty() && prefs(ctx).getBoolean("pending_" + studentId, false)
                && !prefs(ctx).getBoolean("done_" + studentId, false);
    }

    /** 처음부터 시작한다 (자동 실행, 또는 프로필의 '쁘띠의 사용 설명서') */
    static void start(Activity from, String studentId, String nickname) {
        if (active()) return;
        long now = FirebaseRefs.serverNow();
        // 체험 계정의 예시 기록(위반 없는 이용자)을 빌려 쓰고, 내 좌석은 비워 둔다
        DemoAccount account = new DemoAccount(now);
        account.select(DemoAccount.Mode.CLEAN, now);
        account.rank = 4;
        if (!nickname.isEmpty()) account.nickname = nickname;
        session = account;
        owner = studentId;
        step = Step.INTRO;
        navigating = false;
        handler.removeCallbacks(presence);
        handler.post(presence);
        from.startActivity(new Intent(from, TutorialHomeActivity.class).putExtra(EXTRA, true));
    }

    private static String owner = "";

    /**
     * 완료 또는 건너뛰기: 가상 이용 상태를 버리고 실제 홈으로 간다.
     * 쌓인 튜토리얼 화면을 모두 닫기 위해 새 작업으로 실제 홈을 연다.
     */
    static void end(Activity from) {
        if (!owner.isEmpty()) prefs(from).edit().putBoolean("done_" + owner, true).apply();
        session = null;
        owner = "";
        step = Step.INTRO;
        navigating = false;
        handler.removeCallbacks(presence);
        Intent home = new Intent(from, HomeActivity.class);
        home.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        from.startActivity(home);
    }

    // ===== 단계 진행 =====

    /** 대화를 다 넘겼을 때: 다음 단계로. 다른 화면의 단계면 그 화면으로 이동한다 */
    static void next(Activity from, Step expected) {
        if (!active() || step != expected || navigating) return;
        if (expected == Step.OUTRO) {
            end(from);
            return;
        }
        step = Step.values()[expected.ordinal() + 1];
        if (step.screen == screenOf(from)) {
            show(from);
        } else if (step.screen == Screen.HOME) {
            navigating = true;
            from.startActivity(new Intent(from, TutorialHomeActivity.class).putExtra(EXTRA, true)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
    }

    /** 가상 NFC 태그 (드래그 체험 성공, 또는 홈의 가상 태그 버튼) */
    static void openTag(Activity from, Step expected) {
        if (!active() || step != expected || navigating) return;
        navigating = true;
        from.startActivity(new Intent(from, NfcTagActivity.class).putExtra(EXTRA, true));
    }

    /** 태그 화면에서 체크인·외출·복귀·연장·퇴실을 마쳤을 때 (NfcTagActivity가 부른다) */
    static void tagDone(Activity from) {
        if (!active() || step.screen != Screen.NFC || !step.act) return;
        step = Step.values()[step.ordinal() + 1];
        show(from);
    }

    // ===== 화면 연결 =====

    @Nullable
    static Screen screenOf(Activity activity) {
        if (activity instanceof TutorialHomeActivity) return Screen.HOME;
        if (activity instanceof SeatListActivity) return Screen.SEATS;
        if (activity instanceof NfcTagActivity) return Screen.NFC;
        if (activity instanceof RankingActivity) return Screen.RANKING;
        if (activity instanceof ProfileActivity) return Screen.PROFILE;
        return null;
    }

    private static void show(Activity activity) {
        TutorialOverlay overlay = TutorialOverlay.of(activity);
        if (overlay != null) overlay.show(step);
    }

    /** 화면이 보일 때마다: 도착한 화면이면 다음 단계로 넘기고 안내를 다시 그린다 */
    private static void attach(Activity activity) {
        Screen here = screenOf(activity);
        if (here == null) return;
        navigating = false;
        if (step.arrive == here) step = Step.values()[step.ordinal() + 1];
        TutorialOverlay.attach(activity).show(step);
    }

    /**
     * 튜토리얼 화면의 생명주기를 지켜본다 (Application에 한 번 등록).
     * 앱이 다시 시작돼 가상 계정이 사라진 뒤 복원된 튜토리얼 화면은 바로 닫는다.
     */
    static final Application.ActivityLifecycleCallbacks CALLBACKS = new Application.ActivityLifecycleCallbacks() {
        @Override public void onActivityResumed(@NonNull Activity activity) {
            if (!activity.getIntent().getBooleanExtra(EXTRA, false)) return;
            if (!active()) {
                activity.finish();
                return;
            }
            attach(activity);
        }

        @Override public void onActivityPaused(@NonNull Activity activity) {
            TutorialOverlay overlay = TutorialOverlay.of(activity);
            if (overlay != null) overlay.pause();
        }

        @Override public void onActivityDestroyed(@NonNull Activity activity) {
            TutorialOverlay overlay = TutorialOverlay.of(activity);
            if (overlay != null) overlay.release();
        }

        @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) {}
        @Override public void onActivityStarted(@NonNull Activity a) {}
        @Override public void onActivityStopped(@NonNull Activity a) {}
        @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) {}
    };

    private static android.content.SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
