package com.libraryseat.app;

import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Lifecycle;

import com.google.firebase.auth.FirebaseAuth;
import com.libraryseat.app.beacon.BeaconPermissions;
import com.libraryseat.app.beacon.BeaconService;
import com.libraryseat.app.data.MyStatus;
import com.libraryseat.app.data.DemoAccount;
import com.libraryseat.app.data.FirebaseRefs;

/**
 * 내 상태(MyStatus)를 보여주는 화면들의 공통 부모 (홈, 좌석 현황, 프로필, 이용 기록).
 *
 * - 내 상태를 구독하고, 바뀌거나 일정 주기마다 render()를 부른다 (경과 시간 표시 갱신)
 * - 비콘 감지 권한을 요청하고, 감지가 안 되는 이유를 경고 배너로 보여준다
 * - 내 좌석이 있으면 비콘 감시 서비스(BeaconService)를 시작한다
 * - 로그아웃 확인 다이얼로그
 */
public abstract class StatusActivity extends AppCompatActivity implements MyStatus.Listener {

    /** 권한 설명 다이얼로그는 앱을 켤 때마다 한 번만 */
    private static boolean permissionAsked = false;

    protected MyStatus status;
    protected DemoAccount demo;

    protected Intent destination(Class<?> screen) {
        boolean tutorial = Tutorial.owns(demo);
        return new Intent(this, screen).putExtra(DemoHomeActivity.EXTRA, demo != null && !tutorial)
                .putExtra(Tutorial.EXTRA, tutorial);
    }
    @Nullable
    private TextView warningView;

    /** 런타임 권한 요청 결과를 받는 런처 (수업 범위 밖: 위험 권한은 실행 중에 사용자에게 허락을 받아야 한다) */
    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                updateWarning();
                startBeaconServiceIfNeeded();
            });

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            status.releaseExpiredSeats();
            render();
            handler.postDelayed(this, AppConfig.SEAT_LIST_REFRESH_MS);
        }
    };

    /** 화면에 내 상태를 그린다 (상태가 바뀔 때, 그리고 일정 주기마다) */
    protected abstract void render();

    /**
     * 화면(binding)을 만든 뒤 onCreate에서 호출한다.
     *
     * @param warningView     비콘 경고 배너 (없으면 null)
     * @param askPermissions  권한이 없을 때 설명 후 요청할지
     */
    protected void startStatus(@Nullable TextView warningView, boolean askPermissions) {
        demo = DemoHomeActivity.account(this);
        status = new MyStatus(this, this, demo);
        if (demo != null) {
            status.refreshDemo(FirebaseRefs.serverNow());
            return;
        }
        this.warningView = warningView;
        if (warningView != null) warningView.setOnClickListener(v -> onWarningClicked());
        status.start();
        if (askPermissions && !permissionAsked && !BeaconPermissions.hasAll(this)) {
            permissionAsked = true;
            askPermissions();
        }
    }

    @Override
    public void onMyStatusChanged() {
        render();
        startBeaconServiceIfNeeded();
    }

    @Override
    public void onMyStatusError(String message) {
        Toast.makeText(this, getString(R.string.db_error_format, message), Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (demo != null) status.refreshDemo(FirebaseRefs.serverNow());
        handler.post(tick);
        updateWarning();
        startBeaconServiceIfNeeded();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (status != null) status.stop();
    }

    // ===== 비콘 감시 서비스 / 권한 =====

    /**
     * 내 좌석이 있고 권한이 있으면 비콘 감시 서비스를 시작한다.
     * Foreground Service는 앱이 화면에 보일 때만 시작할 수 있어서, 이 화면이 보이는 상태(RESUMED)인지 확인한다.
     */
    private void startBeaconServiceIfNeeded() {
        if (demo != null || status == null || status.mySeat == null) return;
        if (!getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) return;
        BeaconService.start(this);
    }

    /** 권한이 왜 필요한지 먼저 설명하고 요청한다 (수업 6.2 AlertDialog) */
    private void askPermissions() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.perm_title)
                .setMessage(R.string.perm_message)
                .setPositiveButton(R.string.perm_allow, (d, w) ->
                        permissionLauncher.launch(BeaconPermissions.required()))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** 비콘 감지가 안 되는 이유가 있으면 경고 배너를 띄운다 */
    private void updateWarning() {
        if (warningView == null) return;
        int msg = 0;
        if (!BeaconPermissions.canScan(this)) msg = R.string.warn_permission;
        else if (!BeaconPermissions.isBluetoothOn(this)) msg = R.string.warn_bluetooth;
        else if (!BeaconPermissions.isLocationOn(this)) msg = R.string.warn_location;

        warningView.setVisibility(msg == 0 ? View.GONE : View.VISIBLE);
        if (msg != 0) warningView.setText(msg);
    }

    /** 경고를 누르면 해결할 수 있는 곳으로 이동 (수업 2.4 암시적 인텐트) */
    private void onWarningClicked() {
        if (!BeaconPermissions.canScan(this)) {
            permissionLauncher.launch(BeaconPermissions.required());
        } else if (!BeaconPermissions.isBluetoothOn(this)) {
            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        } else if (!BeaconPermissions.isLocationOn(this)) {
            startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        }
    }

    // ===== 로그아웃 =====

    /** 로그아웃 확인 다이얼로그 (수업 6.2 AlertDialog). 로그인 화면으로 가면서 쌓인 화면을 모두 닫는다 */
    protected void confirmLogout() {
        if (demo != null) {
            DemoHomeActivity.exit(this);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.logout)
                .setMessage(R.string.logout_confirm)
                .setPositiveButton(R.string.logout, (d, w) -> {
                    BeaconService.stop(this);
                    if (status != null) status.stop();
                    FirebaseAuth.getInstance().signOut();
                    Intent intent = new Intent(this, LoginActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
