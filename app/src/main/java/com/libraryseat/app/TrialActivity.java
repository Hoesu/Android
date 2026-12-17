package com.libraryseat.app;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.VibratorManager;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.DrawableRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Scene;
import com.libraryseat.app.character.Speech;
import com.libraryseat.app.data.DemoAccount;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.databinding.ActivityTrialBinding;

import java.util.Random;

/**
 * 열람실 최고법원: 자동 반납으로 확정된 위반을 판사 치와와가 엄숙하게 선고하는 연출 (약 9초).
 *
 * 판사 등장 → 죄목 낭독 → 판결 선고 → 도장 쾅 + 짧은 진동 → 용서 요청 화면("할 말 있어?").
 * - 처벌은 이미 반납 트랜잭션에서 끝났다. 여기서는 Firebase에 아무것도 쓰지 않는다.
 * - 건너뛰기 없음: 화면 터치에는 반응하지 않고, 뒤로 가기는 판결이 끝날 때까지 막는다.
 * - 판결 연출이 끝나야 사건을 '완료'로 저장한다. 도중에 앱을 끄면 다음 실행 때 다시 재판한다.
 * - 용서 요청은 선택 사항이다 (Forgiveness). 용서해도 실제 처벌·캐릭터 성격은 그대로다.
 * - 소리는 내지 않는다.
 */
public final class TrialActivity extends AppCompatActivity {
    private static final String EXTRA_KEY = "trialKey";
    private static final String EXTRA_STUDENT = "trialStudent";
    private static final String EXTRA_REASON = "trialReason";
    private static final String EXTRA_SUSPENSION = "trialSuspension";
    private static final String EXTRA_MOOD = "trialMood";

    /** 연출 시점 (ms). 자막마다 끝까지 읽을 시간을 두어 전체 약 9초 */
    private static final long AT_RISE = 700;
    private static final long AT_CHARGE = 2700;
    private static final long AT_VERDICT = 5300;
    private static final long AT_STAMP = 7600;
    private static final long AT_PLEA = 9000;
    /** 용서 요청 후 다음 요청을 받기까지 (연속 클릭으로 여러 번 시도되지 않도록) */
    private static final long PLEA_COOLDOWN = 700;

    /** 말풍선 효과는 장면이 아니라 성격(감정별 폰트)으로 정해진다. 긴급하지 않은 장면을 쓴다 */
    private static final Scene PLEA_SCENE = Scene.HOME_NO_SEAT;

    private ActivityTrialBinding binding;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private boolean finished;
    private boolean pleading;
    private Forgiveness forgiveness;
    private CharacterMood mood;
    private int lastReject = -1;

    public static Intent intent(Context ctx, TrialCase trial, String studentId, CharacterMood mood, boolean demo) {
        return new Intent(ctx, TrialActivity.class)
                .putExtra(EXTRA_KEY, trial.key)
                .putExtra(EXTRA_STUDENT, studentId)
                .putExtra(EXTRA_REASON, trial.reason)
                .putExtra(EXTRA_SUSPENSION, trial.suspensionMs)
                .putExtra(EXTRA_MOOD, mood.name())
                .putExtra(DemoHomeActivity.EXTRA, demo);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        WindowCompat.enableEdgeToEdge(getWindow());
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightNavigationBars(false);
        binding = ActivityTrialBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        // 판결이 끝나기 전에는 뒤로 가기를 무시한다. 끝난 뒤에는 홈으로 돌아간다
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (finished) finish();
            }
        });
        binding.home.setOnClickListener(v -> finish());
        binding.forgive.setOnClickListener(v -> plead());

        String moodName = getIntent().getStringExtra(EXTRA_MOOD);
        mood = moodName == null ? CharacterMood.DEVIL : CharacterMood.valueOf(moodName);
        String key = getIntent().getStringExtra(EXTRA_KEY);
        String student = getIntent().getStringExtra(EXTRA_STUDENT);
        if (key != null && student != null) {
            forgiveness = Forgiveness.load(this, student, key, DemoHomeActivity.account(this));
        }

        binding.judge.setImageResource(image(this, "chi_judge", R.drawable.chi_angry));
        long suspension = getIntent().getLongExtra(EXTRA_SUSPENSION, 0);
        boolean overtime = HistoryRepository.RESULT_OVERTIME.equals(getIntent().getStringExtra(EXTRA_REASON));
        String charge = getString(R.string.trial_charge_format, getString(
                overtime ? R.string.trial_charge_overtime : R.string.trial_charge_away));
        String verdict = suspension > 0
                ? getString(R.string.trial_verdict_suspend_format, TimeFormat.remaining(this, suspension))
                : getString(R.string.trial_verdict);
        binding.stamp.setText(suspension > 0 ? R.string.trial_stamp_suspend : R.string.trial_stamp_seize);
        binding.penalty.setText(suspension > 0
                ? getString(R.string.trial_penalty_suspend_format, TimeFormat.remaining(this, suspension))
                : getString(R.string.trial_penalty_seize));

        enterJudge();
        handler.postDelayed(() -> say(getString(R.string.trial_rise), false), AT_RISE);
        handler.postDelayed(() -> say(charge, false), AT_CHARGE);
        handler.postDelayed(() -> say(verdict, true), AT_VERDICT);
        handler.postDelayed(this::slamStamp, AT_STAMP);
        handler.postDelayed(this::conclude, AT_PLEA);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }

    /**
     * 이름으로 그림을 찾고, 아직 파일이 없으면 기존 그림을 임시로 쓴다.
     * 같은 이름의 PNG를 drawable에 넣기만 하면 코드 수정 없이 자동으로 적용된다.
     * (chi_judge, chi_forgive_wait/reject/accept는 assets/chihuahua 원본을 drawable-nodpi에 넣어 적용됨)
     */
    @DrawableRes
    static int image(Context ctx, String name, @DrawableRes int fallback) {
        int id = ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName());
        return id != 0 ? id : fallback;
    }

    /** 판사 등장: 살짝 아래에서 커지며 나타난다 */
    private void enterJudge() {
        binding.judge.setScaleX(0.86f);
        binding.judge.setScaleY(0.86f);
        binding.judge.setTranslationY(40f);
        binding.judge.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(650).setInterpolator(new DecelerateInterpolator()).start();
    }

    /** 자막 교체: 잠깐 사라졌다가 새 대사로. 판결 선고만 굵은 궁서체 */
    private void say(String line, boolean bold) {
        binding.subtitle.animate().cancel();
        binding.subtitle.animate().alpha(0f).setDuration(140).withEndAction(() -> {
            binding.subtitle.setText(line);
            binding.subtitle.setTypeface(getResources().getFont(R.font.gungsuh),
                    bold ? Typeface.BOLD : Typeface.NORMAL);
            binding.subtitle.animate().alpha(1f).setDuration(220).start();
        }).start();
    }

    /** 붉은 도장이 위에서 크게 내려와 쾅 찍히고, 화면이 살짝 흔들리며 짧게 진동한다 */
    private void slamStamp() {
        View stamp = binding.stamp;
        stamp.setAlpha(0f);
        stamp.setScaleX(2.6f);
        stamp.setScaleY(2.6f);
        stamp.setVisibility(View.VISIBLE);
        stamp.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180)
                .setInterpolator(new OvershootInterpolator(1.2f))
                .withEndAction(() -> {
                    ObjectAnimator.ofFloat(binding.court, View.TRANSLATION_X,
                            0f, -14f, 12f, -8f, 5f, 0f).setDuration(260).start();
                    vibrate();
                }).start();
    }

    private void vibrate() {
        VibratorManager manager = getSystemService(VibratorManager.class);
        if (manager != null) manager.getDefaultVibrator().vibrate(
                VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE));
    }

    /** 판결 연출 끝: 사건을 완료로 저장하고 용서 요청 화면을 보여준다 */
    private void conclude() {
        finished = true;
        String key = getIntent().getStringExtra(EXTRA_KEY);
        String student = getIntent().getStringExtra(EXTRA_STUDENT);
        // 체험 계정은 휴대폰에 아무것도 저장하지 않는다
        if (DemoHomeActivity.account(this) == null && key != null && student != null) {
            TrialCase.markDone(this, student, key);
        }
        binding.stamp.animate().alpha(0f).setDuration(250).start();
        binding.subtitle.setVisibility(View.GONE);
        binding.plea.setAlpha(0f);
        binding.plea.setVisibility(View.VISIBLE);
        binding.plea.animate().alpha(1f).setDuration(300).start();

        if (forgiveness != null && forgiveness.forgiven()) {
            // 이미 용서받은 사건: 다시 요청할 수 없다
            showForgiven(false);
        } else {
            binding.judge.setImageResource(image(this, "chi_forgive_wait", R.drawable.chi_waiting));
            // "할 말 있어?"는 성격과 상관없이 항상 화난 말투(악마 말풍선)로 묻는다
            Speech.replayNextLine(binding.pleaLine);
            Speech.show(binding.pleaLine, CharacterMood.DEVIL, PLEA_SCENE, getString(R.string.trial_last_word));
            binding.forgive.setVisibility(forgiveness == null ? View.GONE : View.VISIBLE);
        }
    }

    /** 용서해 주세요... (한 번 누르면 결과를 보여줄 때까지 다시 누를 수 없다) */
    private void plead() {
        if (pleading || forgiveness == null || forgiveness.forgiven()) return;
        pleading = true;
        binding.forgive.setEnabled(false);
        Forgiveness.Result result = forgiveness.plead(this, mood, random);
        if (result == Forgiveness.Result.SAVE_FAILED) {
            Toast.makeText(this, R.string.trial_forgive_save_failed, Toast.LENGTH_SHORT).show();
        } else if (result == Forgiveness.Result.FORGIVEN) {
            showForgiven(true);
            return;
        } else {
            binding.judge.setImageResource(image(this, "chi_forgive_reject", R.drawable.chi_sulking));
            String[] lines = getResources().getStringArray(R.array.trial_forgive_reject);
            int pick = random.nextInt(lines.length);
            if (pick == lastReject) pick = (pick + 1) % lines.length; // 같은 대사가 연달아 나오지 않게
            lastReject = pick;
            speak(lines[pick]);
            ObjectAnimator.ofFloat(binding.judge, View.TRANSLATION_X, 0f, -10f, 10f, -6f, 0f)
                    .setDuration(300).start();
        }
        handler.postDelayed(() -> {
            pleading = false;
            binding.forgive.setEnabled(true);
        }, PLEA_COOLDOWN);
    }

    /** 마지못해 용서: 대사가 부드럽게 나타나고 용서 요청 버튼은 사라진다 */
    private void showForgiven(boolean animate) {
        binding.forgive.setVisibility(View.GONE);
        binding.judge.setImageResource(image(this, "chi_forgive_accept", R.drawable.chi_peace));
        String[] lines = getResources().getStringArray(R.array.trial_forgive_accept);
        speak(lines[random.nextInt(lines.length)]);
        if (animate) {
            binding.pleaLine.setAlpha(0f);
            binding.pleaLine.animate().alpha(1f).setDuration(700).start();
        }
    }

    /** 용서 요청 화면의 말풍선 (기존 감정별 말풍선·폰트). 매번 등장 효과를 다시 재생한다 */
    private void speak(String line) {
        Speech.replayNextLine(binding.pleaLine);
        Speech.show(binding.pleaLine, mood, PLEA_SCENE, line);
    }
}
