package com.libraryseat.app;

import android.app.ActivityOptions;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.transition.TransitionManager;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.NumberPicker;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.database.DataSnapshot;
import com.libraryseat.app.beacon.BeaconService;
import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.CheckInCelebration;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.Scene;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.data.Seat;
import com.libraryseat.app.data.SeatRepository;
import com.libraryseat.app.data.SeatState;
import com.libraryseat.app.databinding.ActivityNfcTagBinding;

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

    /** 체크인 시간 고르기에서 처음 골라져 있는 시간 */
    private static final int DEFAULT_CHECKIN_HOURS = 2;

    private ActivityNfcTagBinding binding;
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
        FirebaseRefs.users().child(studentId).child("suspendedUntil").get()
                .addOnSuccessListener(snap -> {
                    Long until = snap.getValue(Long.class);
                    long now = FirebaseRefs.serverNow();
                    if (until != null && until > now) {
                        String left = TimeFormat.remaining(this, until - now);
                        mood = CharacterMood.DEVIL; // 정지 중이면 무조건 악마
                        showResult(getString(R.string.tag_suspended_format, left));
                        say(mood, Scene.SUSPENDED, left);
                    } else {
                        // 최근 5회 이용 기록으로 캐릭터 모드를 정한 뒤 진행
                        HistoryRepository.loadRecent(studentId, recent -> {
                            mood = CharacterMood.of(false, HistoryRepository.countViolations(recent));
                            loadSeatsAndDecide();
                        });
                    }
                })
                .addOnFailureListener(e -> showResult(getString(R.string.tag_network_error)));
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
        Seat tagged = seatsSnap.child(seatId).getValue(Seat.class);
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
        long now = FirebaseRefs.serverNow();
        binding.progress.hide();
        binding.tvMessage.setText(getString(R.string.tag_hours_message));
        say(mood, Scene.CHOOSE_HOURS);

        showHourPicker(now, AppConfig.MAX_CHECKIN_HOURS, DEFAULT_CHECKIN_HOURS,
                R.string.tag_hours_label, R.string.btn_check_in_hours, hours -> {
                    String end = TimeFormat.clock(FirebaseRefs.serverNow() + hours * AppConfig.USE_HOUR_MS);
                    showLoading();
                    SeatRepository.checkIn(seatId, studentId, hours, callback(
                            getString(R.string.tag_checkin_done_format, end),
                            getString(R.string.tag_seat_taken),
                            Scene.CHECKIN,
                            () -> BeaconService.start(this),
                            seatId, end));
                });
    }

    /** "2시간 · 16:00 종료" */
    private String hoursChoice(int hours, long endAt) {
        return getString(R.string.hours_choice_format, TimeFormat.hoursOption(this, hours), TimeFormat.clock(endAt));
    }

    /** 내 좌석을 태그했을 때: 상황에 맞는 선택지를 보여준다 (기획서 4-2, 4-10) */
    private void askMySeatAction(Seat seat) {
        long now = FirebaseRefs.serverNow();
        boolean out = Seat.STATUS_OUT.equals(seat.status);
        boolean overtime = SeatState.isOvertime(seat, now);
        boolean canExtend = SeatState.canExtend(seat, now);

        binding.progress.hide();
        binding.tvMessage.setText(mySeatInfo(seat, now, out, overtime, canExtend));
        // 시간 초과 중이면 모드는 그대로, 대사만 화난 대사
        say(mood, overtime ? Scene.CHOOSE_ACTION_OVERTIME : Scene.CHOOSE_ACTION);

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
        say(mood, Scene.CHOOSE_HOURS);

        showHourPicker(seat.endAt, AppConfig.MAX_EXTEND_HOURS, 1,
                R.string.tag_extend_label, R.string.btn_extend_hours, hours -> {
                    String end = TimeFormat.clock(seat.endAt + hours * AppConfig.USE_HOUR_MS);
                    showLoading();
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
        SeatRepository.goOut(seatId, studentId, callback(
                getString(R.string.tag_go_out_done), getString(R.string.tag_failed),
                Scene.GO_OUT,
                () -> BeaconService.start(this)));
    }

    private void doComeBack() {
        showLoading();
        SeatRepository.comeBack(seatId, studentId, callback(
                getString(R.string.tag_come_back_done), getString(R.string.tag_failed),
                Scene.COME_BACK,
                () -> BeaconService.start(this)));
    }

    private void doCheckOut() {
        showLoading();
        SeatRepository.checkOut(seatId, studentId, callback(
                getString(R.string.tag_check_out_done), getString(R.string.tag_failed),
                Scene.CHECK_OUT,
                () -> BeaconService.stop(this)));
    }

    /**
     * 작업 결과를 화면에 표시하고, 성공하면 캐릭터(successScene 상황)를 보여준 뒤
     * afterSuccess(비콘 서비스 시작/종료)를 실행한다.
     * lineArgs: 대사 빈칸에 넣을 값 (생략하면 좌석 번호)
     */
    private SeatRepository.Callback callback(String successMsg, String failMsg,
                                             Scene successScene, Runnable afterSuccess,
                                             Object... lineArgs) {
        return new SeatRepository.Callback() {
            @Override
            public void onSuccess() {
                if (successScene == Scene.CHECKIN && !isFinishing() && !isDestroyed()) {
                    // 체크인: 강아지가 다가와 쪽! 한 뒤 홈으로 쉭 넘어간다 (lineArgs = 좌석, 종료 시각)
                    afterSuccess.run();
                    celebrateCheckIn(String.valueOf(lineArgs[1]));
                    return;
                }
                showResult(successMsg);
                say(mood, successScene,
                        lineArgs.length == 0 ? new Object[]{seatId} : lineArgs);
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

    /** 체크인 성공 연출 → 홈으로 (오른쪽에서 들어오는 전환) */
    private void celebrateCheckIn(String end) {
        binding.progress.hide();
        CheckInCelebration.play(this, Mascot.image(this, mood, Scene.CHECKIN),
                getString(R.string.celebrate_caption_format, seatId, end), () -> {
                    if (isFinishing() || isDestroyed()) return;
                    Intent home = new Intent(this, HomeActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(home, ActivityOptions.makeCustomAnimation(this,
                            R.anim.slide_in_right, R.anim.slide_out_left).toBundle());
                    finish();
                });
    }

    /** 고른 시간으로 할 일 */
    private interface HoursAction {
        void run(int hours);
    }

    /**
     * 시간 고르기: 접힌 칸("2시간 · 16:00 종료 ▾")을 누르면 스크롤 휠이 펼쳐지고, 아래 버튼으로 확정한다.
     *
     * @param base    종료 시각 계산 기준 (체크인은 지금, 연장은 원래 종료 시각)
     * @param max     고를 수 있는 최대 시간 (1시간 단위)
     * @param initial 처음 골라져 있는 시간
     */
    private void showHourPicker(long base, int max, int initial,
                                @StringRes int label, @StringRes int confirm, HoursAction action) {
        binding.llChoices.removeAllViews();
        String[] values = new String[max];
        for (int h = 1; h <= max; h++) values[h - 1] = hoursChoice(h, base + h * AppConfig.USE_HOUR_MS);

        NumberPicker np = binding.npHours;
        np.setDisplayedValues(null); // 선택지 수가 바뀔 수 있어서 먼저 비운다
        np.setMinValue(1);
        np.setMaxValue(max);
        np.setDisplayedValues(values);
        np.setValue(Math.min(initial, max));
        np.setWrapSelectorWheel(false);
        np.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS); // 키보드 입력 막기
        np.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 20, getResources().getDisplayMetrics()));
        np.setOnValueChangedListener((picker, oldVal, newVal) -> binding.tvHourValue.setText(values[newVal - 1]));

        binding.tvHourLabel.setText(label);
        binding.tvHourValue.setText(values[np.getValue() - 1]);
        binding.hourToggle.setOnClickListener(v -> setHourWheelOpen(np.getVisibility() != View.VISIBLE));
        binding.btnHourConfirm.setText(confirm);
        binding.btnHourConfirm.setOnClickListener(v -> {
            binding.hourPicker.setVisibility(View.GONE);
            action.run(np.getValue());
        });
        np.setVisibility(View.GONE);
        binding.ivHourArrow.setRotation(0);
        binding.hourPicker.setVisibility(View.VISIBLE);
    }

    /** 스크롤 휠 펼치기 / 접기 (화살표도 위아래로 돌린다) */
    private void setHourWheelOpen(boolean open) {
        TransitionManager.beginDelayedTransition(binding.getRoot());
        binding.npHours.setVisibility(open ? View.VISIBLE : View.GONE);
        binding.ivHourArrow.animate().rotation(open ? 180 : 0).setDuration(200).start();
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
        binding.hourPicker.setVisibility(View.GONE);
        LayoutInflater inflater = getLayoutInflater();
        for (int i = 0; i < labels.size(); i++) {
            Button b = (Button) inflater.inflate(
                    i == primary ? R.layout.item_choice_primary : R.layout.item_choice, box, false);
            b.setText(labels.get(i));
            Runnable action = actions.get(i);
            b.setOnClickListener(v -> {
                box.removeAllViews();
                action.run();
            });
            box.addView(b);
        }
    }

    private void showLoading() {
        binding.llChoices.removeAllViews();
        binding.hourPicker.setVisibility(View.GONE);
        binding.progress.show();
        binding.tvMessage.setText(R.string.tag_processing);
    }

    /** 캐릭터 대사 표시 (대사 문구는 res/values/character.xml) */
    private void say(CharacterMood mood, Scene scene, Object... args) {
        if (isFinishing() || isDestroyed()) return;
        Mascot.show(binding.character, mood, scene, args);
    }

    private void showResult(@Nullable String message) {
        if (isFinishing() || isDestroyed()) return;
        binding.llChoices.removeAllViews();
        binding.hourPicker.setVisibility(View.GONE);
        binding.progress.hide();
        binding.tvMessage.setText(message);
    }

    private void goToSeatList() {
        Class<?> target = FirebaseRefs.currentStudentId().isEmpty()
                ? LoginActivity.class : SeatListActivity.class;
        Intent intent = new Intent(this, target);
        // 이미 떠 있는 좌석 현황 화면이 있으면 새로 만들지 않고 그 화면으로 돌아간다
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }
}
