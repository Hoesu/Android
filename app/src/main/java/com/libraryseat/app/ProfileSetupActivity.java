package com.libraryseat.app;

import android.content.Intent;
import android.graphics.Matrix;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.Scene;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.ProfileRepository;
import com.libraryseat.app.databinding.ActivityProfileSetupBinding;

/**
 * 신규 회원 프로필(닉네임) 설정 화면 (기획서 v0.5, 4-1).
 * 회원가입 직후, 또는 닉네임이 없는 기존 계정으로 로그인했을 때 열린다.
 * 닉네임을 정해야 좌석 현황 화면으로 넘어갈 수 있다.
 */
public class ProfileSetupActivity extends AppCompatActivity {

    private ActivityProfileSetupBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityProfileSetupBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        // 캐릭터가 신규 회원을 맞이하며 규칙을 소개한다
        Mascot.show(binding.character, CharacterMood.ANGEL, Scene.WELCOME);
        layoutWelcome();
        binding.btnDone.setOnClickListener(v -> trySave());
    }

    private void layoutWelcome() {
        LinearLayout row = binding.character.getRoot();
        row.setPadding(0, 0, 0, 0);
        ImageView puppy = binding.character.ivCharacter;
        int size = Math.round(144 * getResources().getDisplayMetrics().density);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
        params.gravity = Gravity.BOTTOM;
        puppy.setLayoutParams(params);
        puppy.setScaleType(ImageView.ScaleType.MATRIX);
        // 양쪽 귀에 여백을 남기고 환영 그림의 위쪽 68%만 보여 준다.
        float width = puppy.getDrawable().getIntrinsicWidth();
        float scale = size / (width * .68f);
        Matrix crop = new Matrix();
        crop.setScale(scale, scale);
        crop.postTranslate((size - width * scale) / 2f, 0);
        puppy.setImageMatrix(crop);
    }

    private void trySave() {
        String nickname = binding.etNickname.getText().toString().trim();
        if (!ProfileRepository.isValidNickname(nickname)) {
            binding.tilNickname.setError(getString(R.string.profile_nickname_invalid));
            return;
        }
        binding.tilNickname.setError(null);

        setLoading(true);
        ProfileRepository.claimNickname(FirebaseRefs.currentStudentId(), nickname, result -> {
            setLoading(false);
            switch (result) {
                case OK:
                    // 첫 홈 진입 때 쁘띠의 사용 설명서가 자동으로 열린다
                    Tutorial.markPending(this, FirebaseRefs.currentStudentId());
                    Intent intent = new Intent(this, HomeActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    break;
                case TAKEN:
                    binding.tilNickname.setError(getString(R.string.profile_nickname_taken));
                    break;
                default:
                    binding.tilNickname.setError(getString(R.string.profile_save_failed));
            }
        });
    }

    private void setLoading(boolean loading) {
        binding.btnDone.setEnabled(!loading);
        binding.progress.setVisibility(loading ? View.VISIBLE : View.GONE);
    }
}
