package com.libraryseat.app;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.databinding.ActivityLoginBinding;

/**
 * 학번 + 비밀번호 로그인 화면 (기획서 4-1).
 * 학번은 내부적으로 "학번@library.app" 이메일로 바꿔 Firebase Authentication에 로그인한다.
 * 이미 로그인된 상태라면 바로 좌석 현황 화면으로 넘어간다.
 */
public class LoginActivity extends AppCompatActivity {

    private ActivityLoginBinding binding;
    private FirebaseAuth auth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(R.style.Theme_Project);
        super.onCreate(savedInstanceState);
        auth = FirebaseAuth.getInstance();
        if (savedInstanceState == null && Intent.ACTION_MAIN.equals(getIntent().getAction())
                && ValueAnimator.areAnimatorsEnabled()) {
            showIntro();
        } else {
            showLoginOrRoute();
        }
    }

    private void showIntro() {
        WindowCompat.enableEdgeToEdge(getWindow());
        PuppyIntroView intro = new PuppyIntroView(this);
        ViewCompat.setOnApplyWindowInsetsListener(intro, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, 0, bars.right, bars.bottom);
            return insets;
        });
        setContentView(intro);
        WindowCompat.getInsetsController(getWindow(), intro).setAppearanceLightStatusBars(false);
        intro.play(() -> {
            if (!isFinishing() && !isDestroyed()) showLoginOrRoute();
        });
    }

    private void showLoginOrRoute() {
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(true);
        // 이미 로그인되어 있으면 로그인 화면을 건너뛴다
        if (auth.getCurrentUser() != null) {
            routeAfterLogin();
            return;
        }

        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowCompat.getInsetsController(getWindow(), binding.getRoot()).setAppearanceLightStatusBars(false);
        WindowCompat.getInsetsController(getWindow(), binding.getRoot()).setAppearanceLightNavigationBars(false);
        if (ValueAnimator.areAnimatorsEnabled()) {
            binding.ivCharacter.setTranslationY(12 * getResources().getDisplayMetrics().density);
            binding.ivCharacter.setAlpha(0f);
            binding.ivCharacter.animate().translationY(0f).alpha(1f).setDuration(320).start();
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            boolean keyboardOpening = insets.isVisible(WindowInsetsCompat.Type.ime())
                    && bars.bottom > v.getPaddingBottom();
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            if (keyboardOpening) {
                OneShotPreDrawListener.add(v, () -> {
                    Rect area = new Rect();
                    binding.btnLogin.getDrawingRect(area);
                    binding.getRoot().offsetDescendantRectToMyCoords(binding.btnLogin, area);
                    int visibleBottom = v.getHeight() - v.getPaddingBottom();
                    int gap = Math.round(12 * getResources().getDisplayMetrics().density);
                    v.scrollTo(0, Math.max(0, area.bottom + gap - visibleBottom));
                });
            }
            return insets;
        });

        if (BuildConfig.DEBUG) {
            binding.btnDemo.setVisibility(android.view.View.VISIBLE);
            binding.btnDemo.setOnClickListener(v -> DemoHomeActivity.open(this));
        }
        binding.btnLogin.setOnClickListener(v -> tryLogin());
        // 명시적 인텐트로 회원가입 화면 열기
        binding.btnSignUp.setOnClickListener(v -> startActivity(new Intent(this, SignUpActivity.class)));
    }

    private void tryLogin() {
        String studentId = binding.etStudentId.getText().toString().trim();
        String password = binding.etPassword.getText().toString();

        if (TextUtils.isEmpty(studentId) || TextUtils.isEmpty(password)) {
            Toast.makeText(this, R.string.login_empty, Toast.LENGTH_SHORT).show();
            return;
        }

        setLoading(true);
        auth.signInWithEmailAndPassword(AppConfig.toEmail(studentId), password)
                .addOnSuccessListener(result -> {
                    FirebaseRefs.ensureUserNode(studentId);
                    routeAfterLogin();
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    Toast.makeText(this, R.string.login_failed, Toast.LENGTH_SHORT).show();
                });
    }

    private void setLoading(boolean loading) {
        binding.btnLogin.setEnabled(!loading);
        binding.btnDemo.setEnabled(!loading);
        binding.progress.setVisibility(loading ? android.view.View.VISIBLE : android.view.View.GONE);
    }

    /**
     * 닉네임이 있으면 홈 화면으로, 없으면(기존 계정) 닉네임 설정 화면으로 보낸다.
     * 로그인 화면은 닫는다 (뒤로가기로 돌아오지 않게).
     */
    private void routeAfterLogin() {
        FirebaseRefs.users().child(FirebaseRefs.currentStudentId()).child("nickname").get()
                .addOnSuccessListener(snapshot -> open(snapshot.getValue(String.class) == null
                        ? ProfileSetupActivity.class : HomeActivity.class))
                // 네트워크 문제로 확인하지 못하면 일단 홈 화면으로
                .addOnFailureListener(e -> open(HomeActivity.class));
    }

    private void open(Class<?> screen) {
        startActivity(new Intent(this, screen));
        finish();
    }
}
