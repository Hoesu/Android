package com.libraryseat.app.beacon;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;

import androidx.core.content.ContextCompat;

/**
 * 비콘 감지에 필요한 런타임 권한과 기기 설정을 확인하는 도우미 (수업 범위 밖).
 *
 * - BLUETOOTH_SCAN: 주변 블루투스 기기(비콘) 검색
 * - ACCESS_FINE_LOCATION: iBeacon 신호는 위치를 알아낼 수 있는 정보로 취급되어, 위치 권한이 없으면
 *   안드로이드가 검색 결과에서 비콘을 걸러낸다.
 * - POST_NOTIFICATIONS: "자리 확인 중" 알림과 경고 알림 표시
 */
public final class BeaconPermissions {

    private BeaconPermissions() {
    }

    /** 사용자에게 요청할 권한 목록 (FINE을 요청할 때는 COARSE도 함께 요청해야 한다) */
    public static String[] required() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // 알림 권한은 Android 13(API 33)부터 생겼다
            return new String[]{
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.POST_NOTIFICATIONS,
            };
        }
        return new String[]{
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
        };
    }

    /** 비콘 스캔에 꼭 필요한 권한이 모두 허용되었는지 (알림 권한은 없어도 스캔은 가능) */
    public static boolean canScan(Context ctx) {
        return granted(ctx, Manifest.permission.BLUETOOTH_SCAN)
                && granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION);
    }

    public static boolean hasAll(Context ctx) {
        for (String p : required()) {
            if (!granted(ctx, p)) return false;
        }
        return true;
    }

    public static boolean isBluetoothOn(Context ctx) {
        BluetoothManager bm = ctx.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
        return adapter != null && adapter.isEnabled();
    }

    /** 위치 서비스(GPS 스위치)가 꺼져 있으면 비콘 검색 결과가 오지 않는다 */
    public static boolean isLocationOn(Context ctx) {
        LocationManager lm = ctx.getSystemService(LocationManager.class);
        return lm != null && lm.isLocationEnabled();
    }

    private static boolean granted(Context ctx, String permission) {
        return ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED;
    }
}
