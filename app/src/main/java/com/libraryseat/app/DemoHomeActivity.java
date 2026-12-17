package com.libraryseat.app;

import android.app.Activity;
import android.content.Intent;

import com.libraryseat.app.data.DemoAccount;
import com.libraryseat.app.data.FirebaseRefs;

/** 별도 홈을 백스택에 올려 체험 종료 시 원래 화면과 로그인을 그대로 복구한다. */
public final class DemoHomeActivity extends HomeActivity {
    static final String EXTRA = "localDemo";
    private static DemoAccount session;

    static void open(Activity source) {
        if (!BuildConfig.DEBUG) return;
        session = new DemoAccount(FirebaseRefs.serverNow());
        source.startActivity(new Intent(source, DemoHomeActivity.class).putExtra(EXTRA, true));
    }

    static DemoAccount account(Activity screen) {
        // 쁘띠의 사용 설명서 화면은 튜토리얼 전용 가상 계정을 쓴다 (출시 빌드에서도 동작, 없으면 null)
        if (screen.getIntent().getBooleanExtra(Tutorial.EXTRA, false)) return Tutorial.session();
        if (!BuildConfig.DEBUG || !screen.getIntent().getBooleanExtra(EXTRA, false)) return null;
        if (session == null) session = new DemoAccount(FirebaseRefs.serverNow());
        return session;
    }

    static void exit(Activity screen) {
        if (screen instanceof DemoHomeActivity) screen.finish();
        else screen.startActivity(new Intent(screen, DemoHomeActivity.class)
                .putExtra(EXTRA, true).putExtra("exit", true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.getBooleanExtra("exit", false)) finish();
    }
}
