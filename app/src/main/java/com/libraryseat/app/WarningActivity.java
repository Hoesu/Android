package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.VibratorManager;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.Scene;
import com.libraryseat.app.character.Speech;
import com.libraryseat.app.databinding.ActivityWarningBinding;

import java.util.Locale;

/** 경고는 안내 전용이다. 좌석에 대한 모든 동작은 기존 NFC 화면에서 처리한다. */
public final class WarningActivity extends AppCompatActivity {
    private ActivityWarningBinding binding;
    private String displayed;
    private boolean ignoredOnce;
    private Scene scene;
    private int tone;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        WindowCompat.enableEdgeToEdge(getWindow());
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightNavigationBars(false);
        binding = ActivityWarningBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        binding.getRoot().setVisibility(View.INVISIBLE);
        binding.ignore.setOnClickListener(v -> {
            if (ignoredOnce) {
                finish();
                return;
            }
            ignoredOnce = true;
            Speech.replayNextLine(binding.line);
            Speech.show(binding.line, CharacterMood.DEVIL, scene, getString(R.string.warning_ignored));
        });
        if (DemoHomeActivity.account(this) != null) {
            binding.demoControls.setVisibility(View.VISIBLE);
            updateTone();
            binding.demoTone.setOnClickListener(v -> {
                tone = (tone + 1) % CharacterMood.values().length;
                updateTone();
            });
            binding.demoTag.setOnClickListener(v -> startActivity(new Intent(this, NfcTagActivity.class)
                    .putExtra(DemoHomeActivity.EXTRA, true)
                    .putExtra(NfcTagActivity.DEMO_TONE, tone)));
        }
    }

    void display(WarningStage stage, long now) {
        if (!stage.key.equals(displayed)) {
            displayed = stage.key;
            ignoredOnce = false;
            binding.warningDog.setImageResource(stage.last ? R.drawable.chi_rage_bat : R.drawable.chi_rage);
            String title = getString(stage.overtime ? R.string.warning_over : R.string.warning_away, stage.seatId);
            binding.title.setText(stage.last ? getString(R.string.warning_final, title) : title);
            binding.elapsedLabel.setText(stage.overtime ? R.string.warning_over_elapsed : R.string.warning_away_elapsed);
            binding.help.setText(stage.overtime ? R.string.warning_over_help : R.string.warning_away_help);
            scene = stage.overtime ? Scene.HOME_OVERTIME : Scene.HOME_AWAY;
            String line = Mascot.line(this, CharacterMood.DEVIL, scene, "야");
            binding.getRoot().setVisibility(View.VISIBLE);
            Speech.show(binding.line, CharacterMood.DEVIL, scene, line);
            VibratorManager manager = getSystemService(VibratorManager.class);
            if (manager != null) manager.getDefaultVibrator().vibrate(
                    VibrationEffect.createOneShot(105, VibrationEffect.DEFAULT_AMPLITUDE));
        }
        binding.elapsed.setText(clock((now - stage.since) / 1000));
        binding.remaining.setText(clock((stage.deadline - now + 999) / 1000));
    }

    static String clock(long seconds) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d",
                seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    private void updateTone() {
        binding.demoTone.setText(getString(R.string.warning_demo_tone, tone + 1, CharacterMood.values().length));
    }
}
