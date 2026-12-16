package com.libraryseat.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.databinding.ActivitySignUpBinding;

/**
 * 회원가입 화면 (기획서 v0.5, 4-1).
 * 학번 + 비밀번호로 Firebase 계정을 만들고, 바로 닉네임 설정 화면으로 넘어간다.
 */
public class SignUpActivity extends AppCompatActivity {

    /** Firebase Authentication의 최소 비밀번호 길이 */
    private static final int MIN_PASSWORD = 6;

    private ActivitySignUpBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivitySignUpBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        binding.btnSignUp.setOnClickListener(v -> trySignUp());
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private void trySignUp() {
        String studentId = binding.etStudentId.getText().toString().trim();
        String password = binding.etPassword.getText().toString();
        String confirm = binding.etPasswordConfirm.getText().toString();

        if (TextUtils.isEmpty(studentId) || TextUtils.isEmpty(password)) {
            Toast.makeText(this, R.string.login_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        if (password.length() < MIN_PASSWORD) {
            binding.tilPassword.setError(getString(R.string.signup_password_short, MIN_PASSWORD));
            return;
        }
        binding.tilPassword.setError(null);
        if (!password.equals(confirm)) {
            binding.tilPasswordConfirm.setError(getString(R.string.signup_password_mismatch));
            return;
        }
        binding.tilPasswordConfirm.setError(null);

        setLoading(true);
        FirebaseAuth.getInstance()
                .createUserWithEmailAndPassword(AppConfig.toEmail(studentId), password)
                .addOnSuccessListener(result -> {
                    FirebaseRefs.ensureUserNode(studentId);
                    // 가입하면 자동으로 로그인된 상태가 된다 → 닉네임 설정으로
                    Intent intent = new Intent(this, ProfileSetupActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    int msg = e instanceof FirebaseAuthUserCollisionException
                            ? R.string.signup_already_exists : R.string.signup_failed;
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                });
    }

    private void setLoading(boolean loading) {
        binding.btnSignUp.setEnabled(!loading);
        binding.progress.setVisibility(loading ? View.VISIBLE : View.GONE);
    }
}
