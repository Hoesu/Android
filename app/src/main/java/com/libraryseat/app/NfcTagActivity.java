package com.libraryseat.app;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.database.DataSnapshot;
import com.libraryseat.app.beacon.BeaconService;
import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.Scene;
import com.libraryseat.app.character.Speech;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.data.Seat;
import com.libraryseat.app.data.SeatRepository;
import com.libraryseat.app.data.SeatState;
import com.libraryseat.app.data.DemoAccount;
import com.libraryseat.app.databinding.ActivityNfcTagBinding;
import com.libraryseat.app.databinding.ItemHourChoiceBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * 좌석 NFC 스티커를 태그했을 때 열리는 화면 (기획서 4-2).
 *
 * [동작 원리] 수업 2.4의 intent-filter 활용
 * 스티커에는 "libraryseat://seat/A-01" 주소가 기록되어 있다. 휴대폰이 스티커를 읽으면 안드로이드 시스템이
 * NDEF_DISCOVERED 액션과 이 주소(data)를 담은 암시적 인텐트를 만들고,
 * AndroidManifest의 intent-filter(scheme=libraryseat, host=seat)와 일치하는 이 액티비티를 실행한다.
 *
 * [처리 순서]
 * 1) 로그인 확인 → 2) 반납 기준 시간이 지난 좌석 정리(자동 반납 + 위반 기록)
 * → 3) 이용 정지 확인 → 4) 내 좌석 / 태그한 좌석 상태에 따라 분기
 *
 * [사용 시간 (기획서 4-10)]
 * - 빈 좌석: 사용 시간(1~4시간)을 고른 뒤 체크인
 * - 내 좌석: 상황에 따라 [외출 / 연장 / 퇴실], [연장 / 퇴실](시간 초과 중), [복귀 / 퇴실](외출 중)
 * 선택지는 팝업이 아니라 화면 안의 버튼으로 보여준다 (윤지현 시안).
 */
public class NfcTagActivity extends AppCompatActivity {

    private final List<ItemHourChoiceBinding> hourCards = new ArrayList<>();
    private final Runnable refreshHours = this::refreshCheckInTimes;

    private ActivityNfcTagBinding binding;
    static final String DEMO_TONE = "warningDemoTone";
    private DemoAccount demo;
    private boolean relief;
    private String studentId;
    private String seatId;
    /** 내 캐릭터 모드 (정지 확인 후 최근 이용 기록으로 정해진다, 기획서 4-7) */
    private CharacterMood mood = CharacterMood.ANGEL;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityNfcTagBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        // 시스템 바 여백을 레이아웃의 원래 여백(좌우 20dp, 위아래 16dp)에 더한다
        int padH = binding.getRoot().getPaddingLeft();
        int padV = binding.getRoot().getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(padH + bars.left, padV + bars.top, padH + bars.right, padV + bars.bottom);
            return insets;
        });
        binding.btnSeatList.setOnClickListener(v -> goToSeatList());

        handleIntent(getIntent());
    }

    /** 이 화면이 떠 있는 상태에서 스티커를 또 태그한 경우 (manifest의 launchMode="singleTop") */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        // 인텐트의 data에서 좌석 ID를 꺼낸다: libraryseat://seat/A-01 → "A-01"
        relief = false;
        if (intent.getData() != null && ((WarningApplication) getApplication()).inDemoForTag()) {
            intent.putExtra(DemoHomeActivity.EXTRA, true);
        }
        demo = DemoHomeActivity.account(this);
        if (Tutorial.owns(demo)) {
            startTutorialTag();
            return;
        }
        if (demo != null) {
            // 체험 버튼은 로컬 좌석만 읽으며 실제 인증·저장 경로로 넘어가지 않는다.
            seatId = intent.getData() == null ? "A-01" : intent.getData().getLastPathSegment();
            studentId = DemoAccount.ID;
            if (seatId == null || !AppConfig.isValidSeat(seatId)) {
                showResult(getString(R.string.tag_invalid));
                say(CharacterMood.ANGEL, Scene.ERROR);
                return;
            }
            binding.tvSeatId.setText(seatId);
            if (rejectSuspended(demo.suspendedUntil)) return;
            Seat sample = demo.seats.get(seatId);
            if (intent.getData() != null) {
                List<String> recent = new ArrayList<>();
                for (int i = 0; i < Math.min(demo.history.size(), CharacterMood.RECENT_COUNT); i++) {
                    recent.add(demo.history.get(i).result);
                }
                mood = CharacterMood.of(false, HistoryRepository.countViolations(recent));
                Seat mine = demo.seats.get("A-01");
                decide(DemoAccount.ID.equals(mine.userId) ? "A-01" : null, sample);
                return;
            }
            int tone = intent.getIntExtra(DEMO_TONE, -1);
            if (tone < 0 || tone >= CharacterMood.values().length || sample == null
                    || !studentId.equals(sample.userId)
                    || WarningStage.current(seatId, sample, FirebaseRefs.serverNow()) == null) {
                finish();
                return;
            }
            mood = CharacterMood.values()[tone];
            askMySeatAction(sample);
            return;
        }
        Uri data = intent.getData();
        seatId = data == null ? null : data.getLastPathSegment();
        if (seatId == null || !AppConfig.isValidSeat(seatId)) {
            showResult(getString(R.string.tag_invalid));
            say(CharacterMood.ANGEL, Scene.ERROR);
            return;
        }
        binding.tvSeatId.setText(seatId);

        studentId = FirebaseRefs.currentStudentId();
        if (studentId.isEmpty()) {
            showResult(getString(R.string.tag_need_login));
            say(CharacterMood.ANGEL, Scene.ERROR);
            binding.btnSeatList.setText(R.string.btn_login);
            return;
        }

        FirebaseRefs.startServerTimeSync();
        showLoading();
        releaseExpiredSeats();
    }

    /**
     * 2) 자리 비움 2시간이 지난 좌석을 먼저 반납한다 (기획서 6-3).
     * 그래서 만료된 남의 좌석을 태그하면 반납된 뒤 바로 체크인되고,
     * 내 좌석이 만료되었다면 위반이 먼저 기록된다.
     */
    private void releaseExpiredSeats() {
        FirebaseRefs.seats().get()
                .addOnSuccessListener(snap -> SeatRepository.releaseAllExpired(snap, this::checkSuspension))
                .addOnFailureListener(e -> showResult(getString(R.string.tag_network_error)));
    }

    /** 3) 이용 정지 중이면 체크인 거부 (기획서 4-6) */
    private void checkSuspension() {
        whenAllowed(() -> HistoryRepository.loadRecent(studentId, recent -> {
            mood = CharacterMood.of(false, HistoryRepository.countViolations(recent));
            loadSeatsAndDecide();
        }));
    }

    // 시간 선택 중에 정지될 수도 있으므로 태그 시점과 입실 확정 시점 모두 확인한다.
    private void whenAllowed(Runnable allowed) {
        Intent tag = getIntent();
        FirebaseRefs.users().child(studentId).child("suspendedUntil").get()
                .addOnSuccessListener(snap -> {
                    if (tag != getIntent() || isFinishing() || isDestroyed()) return;
                    Long until = snap.getValue(Long.class);
                    if (until == null || !rejectSuspended(until)) allowed.run();
                })
                .addOnFailureListener(e -> {
                    if (tag == getIntent()) showResult(getString(R.string.tag_network_error));
                });
    }

    private boolean rejectSuspended(long until) {
        long now = FirebaseRefs.serverNow();
        if (until <= now) return false;
        String left = TimeFormat.remaining(this, until - now);
        mood = CharacterMood.DEVIL;
        showResult(getString(R.string.tag_suspended_format, left));
        say(mood, Scene.SUSPENDED, left);
        return true;
    }

    /** 4) 좌석 전체를 읽어서, 내가 이미 쓰는 좌석이 있는지와 태그한 좌석의 상태로 분기 */
    private void loadSeatsAndDecide() {
        FirebaseRefs.seats().get()
                .addOnSuccessListener(this::decide)
                .addOnFailureListener(e -> showResult(getString(R.string.tag_network_error)));
    }

    private void decide(DataSnapshot seatsSnap) {
        String mySeatId = null;
        for (String id : AppConfig.SEAT_IDS) {
            Seat s = seatsSnap.child(id).getValue(Seat.class);
            if (s != null && !Seat.STATUS_EMPTY.equals(s.status) && studentId.equals(s.userId)) {
                mySeatId = id;
                break;
            }
        }
        decide(mySeatId, seatsSnap.child(seatId).getValue(Seat.class));
    }

    private void decide(String mySeatId, Seat tagged) {
        if (tagged == null) tagged = Seat.empty();

        if (seatId.equals(mySeatId)) {
            // 내 좌석을 태그함 → 상황에 맞는 선택지
            askMySeatAction(tagged);
        } else if (mySeatId != null) {
            // 다른 좌석을 이미 사용 중
            showResult(getString(R.string.tag_already_have_seat_format, mySeatId));
            say(mood, Scene.ALREADY_HAVE_SEAT, mySeatId);
        } else if (!Seat.STATUS_EMPTY.equals(tagged.status)) {
            // 다른 사람이 사용 중인 좌석 (만료된 좌석은 2)에서 이미 반납되었으므로 실제로 사용 중)
            showResult(getString(R.string.tag_seat_taken));
            say(mood, Scene.SEAT_TAKEN);
        } else {
            askCheckInHours();
        }
    }

    // ===== 좌석 작업 =====

    /** 빈 좌석: 사용 시간(1~4시간)을 고른 뒤 체크인. 선택지마다 종료 시각을 함께 보여준다 (윤지현 시안) */
    private void askCheckInHours() {
        binding.progress.hide();
        binding.tvMessage.setText(R.string.tag_hours_message);
        say(mood, Scene.CHOOSE_HOURS);

        showHourPicker(0, AppConfig.MAX_CHECKIN_HOURS, hours -> {
                    String end = TimeFormat.clock(FirebaseRefs.serverNow() + hours * AppConfig.USE_HOUR_MS);
                    showLoading();
                    if (demo != null) {
                        completeLocalAction(Scene.CHECKIN, hours);
                        return;
                    }
                    whenAllowed(() -> SeatRepository.checkIn(seatId, studentId, hours, callback(
                            getString(R.string.tag_checkin_done_format, end),
                            getString(R.string.tag_seat_taken),
                            Scene.CHECKIN,
                            () -> BeaconService.start(this),
                            seatId, end)));
                });
    }


    /** 내 좌석을 태그했을 때: 상황에 맞는 선택지를 보여준다 (기획서 4-2, 4-10) */
    private void askMySeatAction(Seat seat) {
        long now = FirebaseRefs.serverNow();
        boolean out = Seat.STATUS_OUT.equals(seat.status);
        boolean overtime = SeatState.isOvertime(seat, now);
        boolean canExtend = SeatState.canExtend(seat, now);

        binding.progress.hide();
        binding.tvMessage.setText(mySeatInfo(seat, now, out, overtime, canExtend));
        relief = WarningStage.current(seatId, seat, now) != null;
        if (relief) {
            binding.seatHeader.setBackgroundTintList(null);
            Mascot.showRelief(binding.character, mood);
            binding.llChoices.removeAllViews();
            hideHours();
            if (canExtend) askExtendHours(seat);
            if (!overtime) addChoice(getString(R.string.action_come_back), this::doComeBack, true);
            addChoice(getString(R.string.action_check_out), this::doCheckOut, false);
            return;
        }
        say(mood, Scene.CHOOSE_ACTION);

        // 선택지와 그때 할 일을 같은 순서로 담는다
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (out) {
            labels.add(getString(R.string.action_come_back));
            actions.add(this::doComeBack);
        } else if (!overtime) {
            labels.add(getString(R.string.action_go_out));
            actions.add(this::doGoOut);
        }
        if (canExtend) {
            labels.add(getString(R.string.action_extend));
            actions.add(() -> askExtendHours(seat));
        }
        labels.add(getString(R.string.action_check_out));
        actions.add(this::doCheckOut);

        // 연장이 있으면 연장을 강조 (윤지현 시안)
        showChoices(labels, actions, canExtend ? labels.indexOf(getString(R.string.action_extend)) : -1);
    }

    /** 내 좌석 태그 화면의 안내 문구: 종료 시각과 연장 가능 여부 */
    private String mySeatInfo(Seat seat, long now, boolean out, boolean overtime, boolean canExtend) {
        if (!SeatState.hasTimeLimit(seat)) return getString(R.string.tag_choose_action);
        if (out) {
            return getString(R.string.tag_info_out_format,
                    TimeFormat.elapsed(this, Math.max(0, SeatState.remainingUseMs(seat, now))));
        }
        if (overtime) {
            long over = now - seat.endAt;
            return getString(R.string.tag_info_overtime_format, TimeFormat.elapsed(this, over),
                    TimeFormat.elapsed(this, Math.max(0, AppConfig.OVERTIME_LIMIT_MS - over)));
        }
        if (canExtend) {
            return getString(R.string.tag_info_can_extend_format, TimeFormat.clock(seat.endAt));
        }
        return getString(R.string.tag_info_format, TimeFormat.clock(seat.endAt),
                TimeFormat.clock(seat.endAt - AppConfig.EXTEND_WINDOW_MS));
    }

    /** 연장할 시간(1~2시간)을 고른다. 원래 종료 시각에 더한다 (기획서 4-10) */
    private void askExtendHours(Seat seat) {
        binding.tvMessage.setText(getString(R.string.tag_extend_message));
        if (!relief) say(mood, Scene.CHOOSE_HOURS);

        showHourPicker(seat.endAt, AppConfig.MAX_EXTEND_HOURS, hours -> {
                    String end = TimeFormat.clock(seat.endAt + hours * AppConfig.USE_HOUR_MS);
                    showLoading();
                    if (demo != null) {
                        if (Tutorial.owns(demo)) completeLocalAction(Scene.EXTEND, hours);
                        else completeDemo(Scene.EXTEND, hours);
                        return;
                    }
                    SeatRepository.extend(seatId, studentId, hours, callback(
                            getString(R.string.tag_extend_done_format, end),
                            getString(R.string.tag_extend_failed),
                            Scene.EXTEND,
                            () -> BeaconService.start(this),
                            end));
                });
    }

    private void doGoOut() {
        showLoading();
        if (demo != null) {
            completeLocalAction(Scene.GO_OUT, 0);
            return;
        }
        SeatRepository.goOut(seatId, studentId, callback(
                getString(R.string.tag_go_out_done), getString(R.string.tag_failed),
                Scene.GO_OUT,
                () -> BeaconService.start(this)));
    }

    private void doComeBack() {
        showLoading();
        if (demo != null) {
            if (relief) completeDemo(Scene.COME_BACK, 0);
            else completeLocalAction(Scene.COME_BACK, 0);
            return;
        }
        SeatRepository.comeBack(seatId, studentId, callback(
                getString(R.string.tag_come_back_done), getString(R.string.tag_failed),
                Scene.COME_BACK,
                () -> BeaconService.start(this)));
    }

    private void doCheckOut() {
        showLoading();
        if (demo != null) {
            completeDemo(Scene.CHECK_OUT, 0);
            return;
        }
        SeatRepository.checkOut(seatId, studentId, callback(
                getString(R.string.tag_check_out_done), getString(R.string.tag_failed),
                Scene.CHECK_OUT,
                () -> BeaconService.stop(this)));
    }

    // ===== 쁘띠의 사용 설명서 (튜토리얼) =====
    // 실제 NFC·좌석·Firebase·비콘을 쓰지 않고, 튜토리얼 가상 계정의 좌석 A-01만 바꾼다.

    /** 가상 태그: 내 좌석이 없으면 이용 시간 선택, 있으면 외출/복귀/연장/퇴실 선택 */
    private void startTutorialTag() {
        seatId = Tutorial.SEAT;
        studentId = DemoAccount.ID;
        mood = CharacterMood.ANGEL;
        binding.tvSeatId.setText(seatId);
        Seat mine = demo.seats.get(seatId);
        if (mine == null || !studentId.equals(mine.userId) || Seat.STATUS_EMPTY.equals(mine.status)) {
            askCheckInHours();
            return;
        }
        boolean out = Seat.STATUS_OUT.equals(mine.status);
        binding.progress.hide();
        binding.tvMessage.setText(mySeatInfo(mine, FirebaseRefs.serverNow(), out, false, false));
        say(mood, Scene.CHOOSE_ACTION);
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (out) {
            labels.add(getString(R.string.action_come_back));
            actions.add(() -> completeLocalAction(Scene.COME_BACK, 0));
        } else {
            labels.add(getString(R.string.action_go_out));
            actions.add(() -> completeLocalAction(Scene.GO_OUT, 0));
            // 실제로는 종료 30분 전부터 연장할 수 있지만, 연습이라 바로 보여 준다
            labels.add(getString(R.string.action_extend));
            actions.add(() -> askExtendHours(mine));
        }
        labels.add(getString(R.string.action_check_out));
        actions.add(() -> completeLocalAction(Scene.CHECK_OUT, 0));
        showChoices(labels, actions, -1);
    }

    /** 실제 SeatRepository와 같은 방식으로 가상 좌석을 바꾼다 */
    private void completeLocalAction(Scene action, int hours) {
        long now = FirebaseRefs.serverNow();
        Seat seat = demo.seats.get(seatId);
        if (action != Scene.CHECKIN && (seat == null || !DemoAccount.ID.equals(seat.userId))) {
            showResult(getString(R.string.tag_failed));
            say(mood, Scene.ERROR);
            return;
        }
        Object[] args = {seatId};
        String message;
        switch (action) {
            case CHECKIN: {
                if (!demo.tryCheckIn(seatId, hours, now)) {
                    if (!rejectSuspended(demo.suspendedUntil)) {
                        showResult(getString(R.string.tag_failed));
                        say(mood, Scene.ERROR);
                    }
                    return;
                }
                seat = demo.seats.get(seatId);
                String end = TimeFormat.clock(seat.endAt);
                message = getString(R.string.tag_checkin_done_format, end);
                args = new Object[]{seatId, end};
                break;
            }
            case GO_OUT:
                seat.status = Seat.STATUS_OUT;
                seat.outAt = now;
                message = getString(R.string.tag_go_out_done);
                break;
            case COME_BACK:
                if (seat.endAt > 0 && seat.outAt > 0) seat.endAt += Math.max(0, now - seat.outAt);
                seat.status = Seat.STATUS_USING;
                seat.outAt = 0;
                seat.lastSeen = now;
                message = getString(R.string.tag_come_back_done);
                break;
            case EXTEND: {
                seat.endAt += hours * AppConfig.USE_HOUR_MS;
                seat.lastSeen = now;
                String end = TimeFormat.clock(seat.endAt);
                message = getString(R.string.tag_extend_done_format, end);
                args = new Object[]{end};
                break;
            }
            default:
                demo.seats.put(seatId, Seat.empty());
                message = getString(R.string.tag_check_out_done);
        }
        showResult(message);
        say(mood, action, args);
        if (Tutorial.owns(demo)) Tutorial.tagDone(this);
        else ((WarningApplication) getApplication()).demoActionCompleted(this);
    }

    /** 체험 계정에서도 선택을 확정한 시점에만 경고를 해소한다. */
    private void completeDemo(Scene action, int hours) {
        Seat seat = demo.seats.get(seatId);
        long now = FirebaseRefs.serverNow();
        if (seat == null || !DemoAccount.ID.equals(seat.userId)
                || SeatRepository.isExpired(seat, now)
                || (action == Scene.EXTEND && !SeatState.canExtend(seat, now))) {
            showResult(getString(R.string.tag_failed));
            say(mood, Scene.ERROR);
            return;
        }
        if (action == Scene.CHECK_OUT) {
            demo.seats.put(seatId, Seat.empty());
            showResult(getString(R.string.tag_check_out_done));
        } else {
            seat.lastSeen = now;
            if (action == Scene.EXTEND) {
                seat.endAt += hours * AppConfig.USE_HOUR_MS;
                String end = TimeFormat.clock(seat.endAt);
                showResult(getString(R.string.tag_extend_done_format, end));
                say(mood, Scene.EXTEND, end);
            } else {
                showResult(getString(R.string.tag_come_back_done));
            }
        }
        ((WarningApplication) getApplication()).demoActionCompleted(this);
    }

    /**
     * 작업 결과를 화면에 표시하고, 성공하면 캐릭터(successScene 상황)를 보여준 뒤
     * afterSuccess(비콘 서비스 시작/종료)를 실행한다.
     * lineArgs: 대사 빈칸에 넣을 값 (생략하면 좌석 번호)
     */
    private SeatRepository.Callback callback(String successMsg, String failMsg,
                                             Scene successScene, Runnable afterSuccess,
                                             Object... lineArgs) {
        boolean resolvingWarning = relief;
        return new SeatRepository.Callback() {
            @Override public boolean waitForCommit() { return resolvingWarning; }

            @Override
            public void onSuccess() {
                showResult(successMsg);
                if (!resolvingWarning || successScene == Scene.EXTEND) {
                    say(mood, successScene, lineArgs.length == 0 ? new Object[]{seatId} : lineArgs);
                }
                // 화면이 보이는 동안에만 Foreground Service를 시작할 수 있다
                if (!isFinishing() && !isDestroyed()) afterSuccess.run();
            }

            @Override
            public void onFailure() {
                showResult(failMsg);
                say(mood, Scene.ERROR);
            }
        };
    }

    // ===== 화면 =====

    /** 고른 시간으로 할 일 */
    private interface HoursAction {
        void run(int hours);
    }

    /** 연장은 기존 종료 시각 기준, 입실은 현재 시각 기준으로 종료 시각을 표시한다. */
    private void showHourPicker(long endAt, int max, HoursAction action) {
        binding.llChoices.removeAllViews();
        hideHours();
        for (int h = 1; h <= max; h++) {
            final int hours = h;
            ItemHourChoiceBinding card = ItemHourChoiceBinding.inflate(
                    getLayoutInflater(), binding.hourPicker, false);
            card.hours.setText(TimeFormat.hoursOption(this, hours));
            card.getRoot().setOnClickListener(v -> {
                if (binding.hourPicker.getVisibility() != View.VISIBLE) return;
                hideHours();
                action.run(hours);
            });
            binding.hourPicker.addView(card.getRoot());
            hourCards.add(card);
        }
        binding.hourPicker.setVisibility(View.VISIBLE);
        if (endAt > 0) updateTimes(endAt);
        else refreshCheckInTimes();
    }

    private void updateTimes(long base) {
        for (int i = 0; i < hourCards.size(); i++) {
            String end = TimeFormat.clock(base + (i + 1) * AppConfig.USE_HOUR_MS);
            hourCards.get(i).endsAt.setText(getString(R.string.hour_end, end));
        }
    }

    private void refreshCheckInTimes() {
        long now = FirebaseRefs.serverNow();
        updateTimes(now);
        long period = AppConfig.DEMO_MODE ? 1000L : 60000L;
        binding.hourPicker.postDelayed(refreshHours, period - now % period);
    }

    private void hideHours() {
        binding.hourPicker.removeCallbacks(refreshHours);
        binding.hourPicker.setVisibility(View.GONE);
        binding.hourPicker.removeAllViews();
        hourCards.clear();
    }

    @Override protected void onDestroy() {
        binding.hourPicker.removeCallbacks(refreshHours);
        super.onDestroy();
    }

    /**
     * 선택 버튼을 화면에 넣는다 (윤지현 시안: 팝업 대신 화면 안의 버튼).
     * 누르면 버튼을 모두 치우고 해당 작업을 실행한다. 취소는 아래 '좌석 현황 보기'.
     *
     * @param primary  강조할 버튼 순서 (없으면 -1)
     */
    private void showChoices(List<String> labels, List<Runnable> actions, int primary) {
        LinearLayout box = binding.llChoices;
        box.removeAllViews();
        hideHours();
        for (int i = 0; i < labels.size(); i++) {
            addChoice(labels.get(i), actions.get(i), i == primary);
        }
    }

    private void addChoice(String label, Runnable action, boolean primary) {
        LinearLayout box = binding.llChoices;
        Button button = (Button) getLayoutInflater().inflate(
                primary ? R.layout.item_choice_primary : R.layout.item_choice, box, false);
        button.setText(label);
        button.setOnClickListener(v -> {
            box.removeAllViews();
            action.run();
        });
        box.addView(button);
    }

    private void showLoading() {
        binding.llChoices.removeAllViews();
        hideHours();
        binding.progress.show();
        binding.tvMessage.setText(R.string.tag_processing);
    }

    /** 캐릭터 대사 표시 (대사 문구는 res/values/character.xml) */
    private void say(CharacterMood mood, Scene scene, Object... args) {
        if (isFinishing() || isDestroyed()) return;
        binding.seatHeader.setBackgroundTintList(Speech.urgent(scene)
                ? android.content.res.ColorStateList.valueOf(getColor(R.color.hero_bad)) : null);
        Mascot.show(binding.character, mood, scene, args);
    }

    private void showResult(@Nullable String message) {
        if (isFinishing() || isDestroyed()) return;
        binding.llChoices.removeAllViews();
        hideHours();
        binding.progress.hide();
        binding.tvMessage.setText(message);
    }

    private void goToSeatList() {
        Class<?> target = demo == null && FirebaseRefs.currentStudentId().isEmpty()
                ? LoginActivity.class : SeatListActivity.class;
        Intent intent = new Intent(this, target);
        if (demo != null) intent.putExtra(DemoHomeActivity.EXTRA, true);
        // 이미 떠 있는 좌석 현황 화면이 있으면 새로 만들지 않고 그 화면으로 돌아간다
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }
}
