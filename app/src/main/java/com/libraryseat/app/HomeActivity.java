package com.libraryseat.app;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.libraryseat.app.beacon.Alerts;
import android.view.View;
import androidx.appcompat.app.AlertDialog;
import com.libraryseat.app.data.DemoAccount;
import android.os.Bundle;
import java.text.SimpleDateFormat;
import java.util.Locale;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.DailyLife;
import com.libraryseat.app.character.HomeStage;
import com.libraryseat.app.character.Scene;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.MyScene;
import com.libraryseat.app.character.SceneLine;
import com.libraryseat.app.character.Speech;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.data.UserRepository;
import com.libraryseat.app.data.Seat;
import com.libraryseat.app.data.SeatState;
import com.libraryseat.app.databinding.ActivityHomeBinding;

/**
 * 홈 화면. 로그인하면 처음 보는 화면.
 * - 위: 오늘 날짜, 앱 이름
 * - 큰 카드: 지금 상태 한 줄 + 캐릭터 인사말(상황·모드별 대사 char_home_*) + 큰 캐릭터. 악마 모드면 붉은 카드
 * - 타일: 좌석 현황(빈 좌석 수) / 엉덩이 랭킹(이번 달 착석 시간) / 내 프로필(누적 위반)
 */
public class HomeActivity extends StatusActivity {

    private ActivityHomeBinding binding;
    private final SceneLine sceneLine = new SceneLine();
    /** 재판 화면을 이미 열었는지 (상태가 여러 번 바뀌어도 한 번만 연다) */
    private boolean trialOpened;
    /** 신규 사용자 튜토리얼 자동 실행 여부를 확인했는지 */
    private boolean tutorialChecked;
    /** 생활 공간(열람실 배경 + 행동별 캐릭터 배치·애니메이션) */
    private HomeStage stage;
    /** 마지막으로 보여 준 일상 행동 (바뀔 때만 말풍선 효과를 다시 재생) */
    private DailyLife.Action shownAction;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityHomeBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        // 시스템 바 여백을 레이아웃의 원래 여백(좌우 24dp)에 더한다
        int padH = binding.getRoot().getPaddingLeft();
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(padH + bars.left, bars.top, padH + bars.right, bars.bottom);
            return insets;
        });

        binding.tileSeats.setOnClickListener(v -> startActivity(destination(SeatListActivity.class)));
        binding.tileRanking.setOnClickListener(v -> startActivity(destination(RankingActivity.class)));
        binding.tileProfile.setOnClickListener(v -> startActivity(destination(ProfileActivity.class)));

        stage = new HomeStage(binding.stage, binding.ivRoom, binding.ivCharacter, binding.ivTail, binding.tvZzz);
        startStatus(binding.tvWarning, true);
        if (demo != null && !Tutorial.owns(demo)) {
            ActivityResultLauncher<String> permission = registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(), granted -> {
                        if (granted) previewAlerts();
                        else alertSettings();
                    });
            binding.testAlerts.setVisibility(View.VISIBLE);
            binding.testAlerts.setOnClickListener(v -> {
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS);
                } else {
                    previewAlerts();
                }
            });
            binding.demoOptions.setVisibility(View.VISIBLE);
            int side = binding.demoOptions.getLayoutParams().width;
            binding.tvDate.setPadding(side, 0, side, 0);
            binding.demoOptions.setOnClickListener(v -> showOptions());
        }
    }

    private void alertSettings() {
        new AlertDialog.Builder(this).setMessage(R.string.test_alert_permission)
                .setPositiveButton(R.string.test_alert_settings, (d, i) -> startActivity(
                        new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void previewAlerts() {
        Alerts.createChannels(this);
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled() || manager.getNotificationChannel("warning")
                .getImportance() == NotificationManager.IMPORTANCE_NONE) {
            alertSettings();
            return;
        }
        String[] titles = {getString(R.string.alert_title_away_long), getString(R.string.alert_title_final)};
        new AlertDialog.Builder(this).setTitle(R.string.test_alerts)
                .setItems(titles, (dialog, index) -> {
                    long[] times = AppConfig.AWAY_ALERT_TIMES;
                    long elapsed = times[index == 0 ? 2 : times.length - 1];
                    String body = getString(index == 0 ? R.string.alert_away_2 : R.string.alert_away_final,
                            "A-01", TimeFormat.warningLeft(this, AppConfig.RETURN_LIMIT_MS - elapsed, index == 1),
                            TimeFormat.elapsed(this, elapsed));
                    Alerts.previewWarning(this, index == 1, titles[index], body);
                }).show();
    }

    private void showOptions() {
        String[] options = {"출석·위반 기록", "위반 없는 계정", "이용 정지 중", "좌석 이용 중",
                "외출 중", "자리 비움", "시간 초과", "기록 없는 계정", "내 랭킹 변경",
                getString(R.string.demo_trial_seize), getString(R.string.demo_trial_suspend),
                getString(R.string.demo_daily), getString(R.string.demo_release)};
        new AlertDialog.Builder(this)
                .setTitle("체험 계정 · " + options[demo.mode.ordinal()])
                .setItems(options, (dialog, index) -> {
                    int modes = DemoAccount.Mode.values().length;
                    if (index == modes + 4) {
                        showRelease(true);
                    } else if (index == modes + 3) {
                        showDailyOptions();
                    } else if (index > modes) {
                        // 재판 체험: 시간 경과·NFC 없이 바로 재판만 연다. 체험 계정 기록과 Firebase는 바꾸지 않는다
                        // 누를 때마다 새 사건이라 용서 요청(최대 3회)도 처음부터 다시 체험할 수 있다
                        boolean suspend = index == modes + 2;
                        TrialCase trial = new TrialCase("demo-" + System.currentTimeMillis(),
                                suspend ? HistoryRepository.RESULT_OVERTIME : HistoryRepository.RESULT_AWAY,
                                suspend ? UserRepository.suspensionFor(AppConfig.VIOLATIONS_PER_SUSPENSION) : 0);
                        startActivity(TrialActivity.intent(this, trial, DemoAccount.ID,
                                status.mood(FirebaseRefs.serverNow()), true));
                    } else if (index == modes) {
                        String[] ranks = new String[10];
                        for (int i = 0; i < 10; i++) ranks[i] = (i + 1) + "위";
                        new AlertDialog.Builder(this).setTitle("체험 순위 선택")
                                .setSingleChoiceItems(ranks, demo.rank - 1, (d, which) -> {
                                    demo.rank = which + 1;
                                    if (demo.mode == DemoAccount.Mode.EMPTY) select(DemoAccount.Mode.MIXED);
                                    d.dismiss();
                                    startActivity(destination(RankingActivity.class));
                                }).show();
                    } else select(DemoAccount.Mode.values()[index]);
                })
                .setNegativeButton(R.string.demo_exit, (dialog, which) -> DemoHomeActivity.exit(this))
                .setPositiveButton(R.string.cancel, null).show();
    }

    /** 체험 계정: 30분을 기다리지 않고 일상 행동을 바꾼다 (체험 계정 메모리에만 저장) */
    private void showDailyOptions() {
        String[] actions = getResources().getStringArray(R.array.demo_daily_actions);
        String[] items = new String[actions.length + 1];
        items[0] = getString(R.string.demo_daily_next);
        System.arraycopy(actions, 0, items, 1, actions.length);
        new AlertDialog.Builder(this).setTitle(R.string.demo_daily)
                .setItems(items, (d, which) -> {
                    DailyLife.Action target = which == 0 ? null : DailyLife.Action.values()[which - 1];
                    long now = FirebaseRefs.serverNow();
                    DailyLife.force(demo, target, baseImage(now) == R.drawable.character_home_using,
                            System.currentTimeMillis());
                    render();
                }).show();
    }

    /** 기존 상황·성격별 홈 그림 (기본 자세) */
    private int baseImage(long now) {
        MyScene my = MyScene.of(this, status, now);
        return Mascot.image(this, status.mood(now), my.home, my.elapsedMs, 0);
    }

    private void select(DemoAccount.Mode mode) {
        long now = FirebaseRefs.serverNow();
        demo.select(mode, now);
        status.refreshDemo(now);
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        trialOpened = false;
        stage.resume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stage.pause(); // 안 보이는 동안 애니메이션을 멈춘다
    }

    /**
     * 자동 반납으로 확정된 위반 중 아직 재판하지 않은 사건이 있으면 재판 화면을 연다.
     * 앱을 쓰지 않는 동안 반납됐어도 기록은 Firebase에 남아 있으므로, 다음에 홈을 열 때 진행된다.
     */
    private void openPendingTrial(long now) {
        // 홈이 화면에 보일 때만 연다 (NFC 태그 처리 등 다른 화면을 가리지 않도록)
        if (demo != null || trialOpened
                || !getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return;
        TrialCase trial = TrialCase.pending(this, status, now);
        if (trial == null) return;
        trialOpened = true;
        startActivity(TrialActivity.intent(this, trial, status.studentId, status.mood(now), false));
    }

    /** 닉네임 설정을 마친 신규 사용자면 쁘띠의 사용 설명서를 자동으로 연다 (실제 홈에서만, 한 번) */
    private void openTutorialIfNew() {
        if (demo != null || tutorialChecked || status.userData == null
                || !getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return;
        tutorialChecked = true;
        if (Tutorial.shouldAutoStart(this, status.studentId)) Tutorial.start(this, status.studentId, status.nickname);
    }

    private void showRelease(boolean preview) {
        android.widget.ImageView dog = new android.widget.ImageView(this);
        dog.setAdjustViewBounds(true);
        dog.setMaxHeight(Math.round(200 * getResources().getDisplayMetrics().density));
        dog.setImageResource(R.drawable.chi_release);
        new AlertDialog.Builder(this)
                .setTitle(preview ? R.string.demo_release : R.string.release_title)
                .setMessage(R.string.release_message)
                .setView(dog)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    /** 정지 종료 시각은 읽기만 한다. 같은 계정의 같은 만료 건은 이 기기에서 한 번만 알린다. */
    private void announceRelease(long now) {
        long until = status.suspendedUntil;
        if (until <= 0 || now < until || trialOpened || Tutorial.active()
                || !getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return;
        if (demo != null) {
            if (demo.announcedRelease == until) return;
            demo.announcedRelease = until;
        } else {
            if (status.userData == null) return;
            android.content.SharedPreferences seen = getSharedPreferences("release_notice", MODE_PRIVATE);
            if (seen.getLong(status.studentId, 0) >= until) return;
            seen.edit().putLong(status.studentId, until).apply();
        }
        showRelease(false);
    }

    @Override
    protected void render() {
        long now = FirebaseRefs.serverNow();
        openPendingTrial(now);
        openTutorialIfNew();
        announceRelease(now);
        CharacterMood mood = status.mood(now);
        MyScene my = MyScene.of(this, status, now);

        // 일상 행동: 좌석 없음·정상 이용 중일 때만. 외출·자리 비움·시간 초과·정지는 기존 상황 표현 우선
        int base = Mascot.image(this, mood, my.home, my.elapsedMs, 0);
        boolean daily = DailyLife.applies(my.home);
        // 튜토리얼 중에는 기본 자세로 고정한다 (일상 행동 전환이 안내를 방해하지 않게)
        DailyLife.Action action = daily && !Tutorial.owns(demo) ? DailyLife.current(this, status.studentId, demo,
                base == R.drawable.character_home_using, System.currentTimeMillis()) : DailyLife.Action.BASE;

        // 인사말 대사 (%1$s = 닉네임). 행동이 바뀌면 말풍선 효과를 다시 재생한다
        String name = status.nickname.isEmpty() ? status.studentId : status.nickname;
        if (shownAction != null && shownAction != action) Speech.replayNextLine(binding.tvHeadline);
        shownAction = action;
        Speech.show(binding.tvHeadline, mood, my.home,
                DailyLife.line(this, action, mood, sceneLine.line(this, mood, my.home, name)));
        // 위반·정지 상태에서는 기존 특수 배경(카드 색)을 그대로 쓴다
        boolean special = Speech.urgent(my.home) || my.home == Scene.HOME_SUSPENDED;
        Speech.styleTail(binding.ivTail, mood, my.home);
        stage.show(DailyLife.image(this, action, base), action, daily,
                special ? 0 : DailyLife.room(this));
        binding.tvSubline.setText(subline(now));
        binding.heroCard.setCardBackgroundColor(ContextCompat.getColor(this,
                Speech.urgent(my.home) ? R.color.hero_bad : R.color.brand));

        binding.tvDate.setText(new SimpleDateFormat(getString(R.string.home_date_format), Locale.KOREA)
                .format(System.currentTimeMillis()));
        binding.tvSeatsSub.setText(getString(R.string.home_seats_sub_format, emptySeats(now), AppConfig.SEAT_IDS.length));
        binding.tvRankingSub.setText(status.monthSeconds > 0
                ? getString(R.string.home_ranking_sub_format, TimeFormat.duration(this, status.monthSeconds * 1000L))
                : getString(R.string.home_ranking_sub_none));
        int days = status.attendanceDays(now);
        String badge = days >= 20 ? "👑" : days >= 10 ? "🔥" : days >= 5 ? "⭐" : days > 0 ? "🌱" : "📅";
        binding.tvProfileSub.setText(getString(R.string.home_profile_sub_format, badge, days));
    }

    /** 지금 비어 있는 실제 좌석 수 */
    private int emptySeats(long now) {
        int count = 0;
        for (String id : AppConfig.SEAT_IDS) {
            Seat seat = demo != null ? demo.seats.get(id) : status.seats == null ? null : status.seats.child(id).getValue(Seat.class);
            if (seat == null || SeatState.of(seat, now) == SeatState.EMPTY) count++;
        }
        return count;
    }

    /** 지금 상태 한 줄 */
    private String subline(long now) {
        if (status.isSuspended(now)) {
            return getString(R.string.home_sub_suspended, TimeFormat.remaining(this, status.suspendedUntil - now));
        }
        if (status.mySeat == null) return getString(R.string.home_sub_no_seat);

        String seat = status.mySeatId;
        switch (status.myState(now)) {
            case OUT:
                return getString(R.string.home_sub_out, seat,
                        TimeFormat.elapsed(this, SeatState.remainingUseMs(status.mySeat, now)));
            case AWAY:
                return getString(R.string.home_sub_away, seat,
                        TimeFormat.elapsed(this, now - SeatState.awaySince(status.mySeat)));
            case OVERTIME:
                return getString(R.string.home_sub_overtime, seat,
                        TimeFormat.elapsed(this, now - status.mySeat.endAt));
            default:
                return SeatState.hasTimeLimit(status.mySeat)
                        ? getString(R.string.home_sub_using, seat, TimeFormat.clock(status.mySeat.endAt),
                                TimeFormat.elapsed(this, SeatState.remainingUseMs(status.mySeat, now)))
                        : getString(R.string.home_sub_using_nolimit, seat);
        }
    }
}
