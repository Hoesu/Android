package com.libraryseat.app;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.ArrayRes;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.database.DataSnapshot;
import com.libraryseat.app.beacon.BeaconService;
import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.Seat;
import com.libraryseat.app.data.SeatRepository;
import com.libraryseat.app.databinding.ActivityNfcTagBinding;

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
 */
public class NfcTagActivity extends AppCompatActivity {

    private ActivityNfcTagBinding binding;
    private String studentId;
    private String seatId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityNfcTagBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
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
            say(CharacterMood.ANGEL, R.array.char_error);
            return;
        }
        binding.tvSeatId.setText(seatId);

        studentId = FirebaseRefs.currentStudentId();
        if (studentId.isEmpty()) {
            showResult(getString(R.string.tag_need_login));
            say(CharacterMood.ANGEL, R.array.char_error);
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
                        showResult(getString(R.string.tag_suspended_format, left));
                        say(CharacterMood.DEVIL, R.array.char_suspended, left);
                    } else {
                        loadSeatsAndDecide();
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
            // 내 좌석을 태그함 → 외출/퇴실 (외출 중이었다면 복귀/퇴실)
            askMySeatAction(Seat.STATUS_OUT.equals(tagged.status));
        } else if (mySeatId != null) {
            // 다른 좌석을 이미 사용 중
            showResult(getString(R.string.tag_already_have_seat_format, mySeatId));
            say(CharacterMood.ANGEL, R.array.char_already_have_seat, mySeatId);
        } else if (!Seat.STATUS_EMPTY.equals(tagged.status)) {
            // 다른 사람이 사용 중인 좌석 (만료된 좌석은 2)에서 이미 반납되었으므로 실제로 사용 중)
            showResult(getString(R.string.tag_seat_taken));
            say(CharacterMood.ANGEL, R.array.char_seat_taken);
        } else {
            doCheckIn();
        }
    }

    // ===== 좌석 작업 =====

    private void doCheckIn() {
        SeatRepository.checkIn(seatId, studentId, callback(
                getString(R.string.tag_checkin_done),
                getString(R.string.tag_seat_taken),
                R.array.char_checkin,
                () -> BeaconService.start(this)));
    }

    /** 내 좌석을 태그했을 때 선택 다이얼로그 (수업 6.2 AlertDialog) */
    private void askMySeatAction(boolean isOut) {
        binding.progress.hide();
        binding.tvMessage.setText(R.string.tag_choose_action);
        say(CharacterMood.ANGEL, R.array.char_choose_action);

        String first = getString(isOut ? R.string.action_come_back : R.string.action_go_out);
        String[] choices = {first, getString(R.string.action_check_out)};

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.tag_my_seat_title_format, seatId))
                .setItems(choices, (dialog, which) -> {
                    showLoading();
                    if (which == 0 && isOut) {
                        SeatRepository.comeBack(seatId, studentId, callback(
                                getString(R.string.tag_come_back_done), getString(R.string.tag_failed),
                                R.array.char_come_back,
                                () -> BeaconService.start(this)));
                    } else if (which == 0) {
                        SeatRepository.goOut(seatId, studentId, callback(
                                getString(R.string.tag_go_out_done), getString(R.string.tag_failed),
                                R.array.char_go_out,
                                () -> BeaconService.start(this)));
                    } else {
                        SeatRepository.checkOut(seatId, studentId, callback(
                                getString(R.string.tag_check_out_done), getString(R.string.tag_failed),
                                R.array.char_check_out,
                                () -> BeaconService.stop(this)));
                    }
                })
                .setNegativeButton(R.string.cancel, (d, w) -> goToSeatList())
                .setOnCancelListener(d -> goToSeatList())
                .show();
    }

    /**
     * 작업 결과를 화면에 표시하고, 성공하면 캐릭터 대사(successLines)를 보여준 뒤
     * afterSuccess(비콘 서비스 시작/종료)를 실행한다
     */
    private SeatRepository.Callback callback(String successMsg, String failMsg,
                                             @ArrayRes int successLines, Runnable afterSuccess) {
        return new SeatRepository.Callback() {
            @Override
            public void onSuccess() {
                showResult(successMsg);
                say(CharacterMood.ANGEL, successLines, seatId);
                // 화면이 보이는 동안에만 Foreground Service를 시작할 수 있다
                if (!isFinishing() && !isDestroyed()) afterSuccess.run();
            }

            @Override
            public void onFailure() {
                showResult(failMsg);
                say(CharacterMood.ANGEL, R.array.char_error);
            }
        };
    }

    // ===== 화면 =====

    private void showLoading() {
        binding.progress.show();
        binding.tvMessage.setText(R.string.tag_processing);
    }

    /** 캐릭터 대사 표시 (대사 문구는 res/values/character.xml) */
    private void say(CharacterMood mood, @ArrayRes int lines, Object... args) {
        if (isFinishing() || isDestroyed()) return;
        Mascot.show(binding.character, mood, lines, args);
    }

    private void showResult(@Nullable String message) {
        if (isFinishing() || isDestroyed()) return;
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
