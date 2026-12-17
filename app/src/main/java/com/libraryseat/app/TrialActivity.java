package com.libraryseat.app;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.VibratorManager;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.databinding.ActivityTrialBinding;

/**
 * 열람실 최고법원: 자동 반납으로 확정된 위반을 판사 치와와가 엄숙하게 선고하는 연출 (약 7초).
 *
 * 판사 등장 → 죄목 낭독 → 판결 선고 → 도장 쾅 + 짧은 진동 → "할 말 있어?" → 홈 버튼.
 * - 처벌은 이미 반납 트랜잭션에서 끝났다. 여기서는 Firebase에 아무것도 쓰지 않는다.
 * - 건너뛰기 없음: 화면 터치에는 반응하지 않고, 뒤로 가기는 판결이 끝날 때까지 막는다.
 * - 판결 연출이 끝나야 사건을 '완료'로 저장한다. 도중에 앱을 끄면 다음 실행 때 다시 재판한다.
 * - 소리는 내지 않는다.
 */
public final class TrialActivity extends AppCompatActivity {
    private static final String EXTRA_KEY = "trialKey";
    private static final String EXTRA_STUDENT = "trialStudent";
    private static final String EXTRA_REASON = "trialReason";
    private static final String EXTRA_SUSPENSION = "trialSuspension";

    /** 연출 시점 (ms). 전체 약 7초 */
    private static final long AT_RISE = 700;
    private static final long AT_CHARGE = 2100;
    private static final long AT_VERDICT = 3700;
    private static final long AT_STAMP = 5200;
    private static final long AT_LAST_WORD = 6300;
    private static final long AT_HOME = 6900;

    private ActivityTrialBinding binding;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean finished;

    public static Intent intent(Context ctx, TrialCase trial, String studentId, boolean demo) {
        return new Intent(ctx, TrialActivity.class)
                .putExtra(EXTRA_KEY, trial.key)
                .putExtra(EXTRA_STUDENT, studentId)
                .putExtra(EXTRA_REASON, trial.reason)
                .putExtra(EXTRA_SUSPENSION, trial.suspensionMs)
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

        binding.judge.setImageResource(judgeImage(this));
        long suspension = getIntent().getLongExtra(EXTRA_SUSPENSION, 0);
        boolean overtime = HistoryRepository.RESULT_OVERTIME.equals(getIntent().getStringExtra(EXTRA_REASON));
        String charge = getString(R.string.trial_charge_format, getString(
                overtime ? R.string.trial_charge_overtime : R.string.trial_charge_away));
        String verdict = suspension > 0
                ? getString(R.string.trial_verdict_suspend_format, TimeFormat.remaining(this, suspension))
                : getString(R.string.trial_verdict);
        binding.stamp.setText(suspension > 0 ? R.string.trial_stamp_suspend : R.string.trial_stamp_seize);

        enterJudge();
        handler.postDelayed(() -> say(getString(R.string.trial_rise)), AT_RISE);
        handler.postDelayed(() -> say(charge), AT_CHARGE);
        handler.postDelayed(() -> say(verdict), AT_VERDICT);
        handler.postDelayed(this::slamStamp, AT_STAMP);
        handler.postDelayed(() -> say(getString(R.string.trial_last_word)), AT_LAST_WORD);
        handler.postDelayed(this::conclude, AT_HOME);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }

    /**
     * 판사 이미지. chi_judge.png를 drawable에 넣으면 자동으로 그 이미지를 쓴다.
     * TODO(지현): 판사 치와와 이미지(chi_judge.png)가 준비되기 전까지는 chi_angry를 임시로 사용
     */
    static int judgeImage(Context ctx) {
        int judge = ctx.getResources().getIdentifier("chi_judge", "drawable", ctx.getPackageName());
        return judge != 0 ? judge : R.drawable.chi_angry;
    }

    /** 판사 등장: 살짝 아래에서 커지며 나타난다 */
    private void enterJudge() {
        binding.judge.setScaleX(0.86f);
        binding.judge.setScaleY(0.86f);
        binding.judge.setTranslationY(40f);
        binding.judge.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(650).setInterpolator(new DecelerateInterpolator()).start();
    }

    /** 자막 교체: 잠깐 사라졌다가 새 대사로 */
    private void say(String line) {
        binding.subtitle.animate().cancel();
        binding.subtitle.animate().alpha(0f).setDuration(140).withEndAction(() -> {
            binding.subtitle.setText(line);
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

    /** 판결 연출 끝: 사건을 완료로 저장하고 홈 버튼을 보여준다 */
    private void conclude() {
        finished = true;
        String key = getIntent().getStringExtra(EXTRA_KEY);
        String student = getIntent().getStringExtra(EXTRA_STUDENT);
        // 체험 계정(key 없음)은 휴대폰에도 아무것도 저장하지 않는다
        if (key != null && student != null) TrialCase.markDone(this, student, key);
        binding.home.setAlpha(0f);
        binding.home.setVisibility(View.VISIBLE);
        binding.home.animate().alpha(1f).setDuration(300).start();
    }
}
