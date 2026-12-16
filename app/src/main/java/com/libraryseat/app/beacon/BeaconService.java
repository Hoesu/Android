package com.libraryseat.app.beacon;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;
import com.libraryseat.app.AppConfig;
import com.libraryseat.app.R;
import com.libraryseat.app.SeatListActivity;
import com.libraryseat.app.TimeFormat;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.Seat;
import com.libraryseat.app.data.SeatRepository;
import com.libraryseat.app.data.SeatState;
import com.libraryseat.app.data.UserRepository;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.UUID;

/**
 * 좌석을 사용하는 동안 비콘을 감시하는 Foreground Service (기획서 4-3, 6-1 / 수업 범위 밖).
 *
 * [Foreground Service란]
 * 화면이 꺼지거나 다른 앱을 쓰는 중에도 계속 실행되는 백그라운드 작업.
 * 대신 사용자가 알 수 있도록 상단 알림창에 알림을 항상 띄워야 한다.
 *
 * [하는 일]
 * 1) 우리 비콘(UUID/Major/Minor가 일치하는 iBeacon)만 골라서 검색한다.
 * 2) 비콘이 감지되는 동안 일정 주기(HEARTBEAT_MS)마다 seats/{내 좌석}/lastSeen을 서버 시각으로 갱신한다. (생존 신고)
 *    이때 직전 신고 이후 시간을 이번 달 착석 시간에 더한다. (엉덩이 랭킹)
 *    → 비콘이 안 잡히거나, 블루투스를 끄거나, 앱이 종료되면 갱신이 멈추고, 5분 뒤 '자리 비움'으로 판정된다.
 * 3) 외출 중에 비콘이 한동안 안 잡히다가 다시 잡히면 '사용 중'으로 자동 복귀한다.
 * 4) 내 좌석이 자리 비움 2시간 또는 사용 시간 30분 초과를 넘으면 스스로 반납한다 (기획서 6-3: 본인 앱도 같은 검사 수행).
 *    자리 비움·사용 시간 단계별 알림도 여기서 보낸다 (Alerts).
 * 5) 내 좌석이 없어지면(퇴실·자동 반납) 스스로 종료한다.
 */
public class BeaconService extends Service {

    private static final int NOTIFICATION_ID = 1;

    /** 좌석 사용 중이면 서비스를 시작한다. 권한이 없으면 아무것도 하지 않는다. 여러 번 호출해도 안전 */
    public static void start(Context ctx) {
        if (!BeaconPermissions.canScan(ctx)) return;
        ContextCompat.startForegroundService(ctx, new Intent(ctx, BeaconService.class));
    }

    public static void stop(Context ctx) {
        ctx.stopService(new Intent(ctx, BeaconService.class));
    }

    private final Handler handler = new Handler(Looper.getMainLooper());

    private String studentId;
    private String mySeatId;
    private Seat mySeat;
    private ValueEventListener seatsListener;
    private Alerts alerts;

    private BluetoothLeScanner scanner;
    private boolean scanning = false;

    /** 비콘을 마지막으로 감지한 시각 (기기 부팅 후 경과 시간 기준, 간격 계산용) */
    private long lastDetectedElapsed = 0;
    /** lastSeen을 마지막으로 서버에 올린 시각 (간격 계산용) */
    private long lastUploadElapsed = 0;
    /** 외출 상태에서 비콘이 한동안 끊겼다가 다시 감지되었는지 */
    private boolean comeBackRequested = false;

    /** 주기적으로 스캔 상태를 점검하고 알림 문구를 갱신한다 */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            ensureScanning();
            releaseMySeatIfExpired();
            if (mySeat != null) alerts.onTick(mySeatId, mySeat, FirebaseRefs.serverNow());
            updateNotification();
            handler.postDelayed(this, AppConfig.HEARTBEAT_MS);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        Alerts.createChannels(this);
        alerts = new Alerts(this);
        // 서비스 시작 후 몇 초 안에 반드시 startForeground를 호출해야 한다
        int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                | ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
        ServiceCompat.startForeground(this, NOTIFICATION_ID,
                buildNotification(getString(R.string.beacon_notif_preparing)), type);

        studentId = FirebaseRefs.currentStudentId();
        if (studentId.isEmpty() || !BeaconPermissions.canScan(this)) {
            stopSelf();
            return;
        }
        FirebaseRefs.startServerTimeSync();
        listenMySeat();
        handler.post(tick);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // 시스템이 서비스를 강제 종료해도 자동으로 다시 살리지 않는다.
        // (앱을 다시 열면 좌석 현황 화면이 서비스를 다시 시작한다)
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        stopScan();
        if (seatsListener != null) FirebaseRefs.seats().removeEventListener(seatsListener);
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ===== 내 좌석 감시 =====

    private void listenMySeat() {
        seatsListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String prevSeatId = mySeatId;
                Seat prevSeat = mySeat;
                mySeatId = null;
                mySeat = null;
                for (String id : AppConfig.SEAT_IDS) {
                    Seat s = snapshot.child(id).getValue(Seat.class);
                    if (s != null && !Seat.STATUS_EMPTY.equals(s.status) && studentId.equals(s.userId)) {
                        mySeatId = id;
                        mySeat = s;
                        break;
                    }
                }
                if (mySeat == null) {
                    // 퇴실했거나 자동 반납됨 → 자동 반납이었다면 알리고, 더 감시할 필요 없으니 종료
                    long now = FirebaseRefs.serverNow();
                    if (prevSeat != null && SeatRepository.isExpired(prevSeat, now)) {
                        notifyAutoReturnedThenStop(prevSeatId);
                    } else {
                        stopSelf();
                    }
                    return;
                }
                if (!Seat.STATUS_OUT.equals(mySeat.status)) comeBackRequested = false;
                updateNotification();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                stopSelf();
            }
        };
        FirebaseRefs.seats().addValueEventListener(seatsListener);
    }

    private boolean releasingMySeat = false;

    /** 내 좌석이 반납 기준 시간을 넘었으면 반납한다. 반납되면 좌석 리스너가 감지해서 서비스가 종료된다 */
    private void releaseMySeatIfExpired() {
        if (mySeat == null || mySeatId == null || releasingMySeat) return;
        if (!SeatRepository.isExpired(mySeat, FirebaseRefs.serverNow())) return;
        releasingMySeat = true;
        SeatRepository.releaseIfExpired(mySeatId, new SeatRepository.Callback() {
            @Override
            public void onSuccess() {
                releasingMySeat = false;
            }

            @Override
            public void onFailure() {
                releasingMySeat = false;
            }
        });
    }

    /** 위반 기록이 반영된 뒤의 사용자 정보를 읽어 자동 반납 알림을 보내고 서비스를 끝낸다 */
    private void notifyAutoReturnedThenStop(String seatId) {
        // 반납한 기기가 위반을 기록하는 데 약간 시간이 걸릴 수 있어 잠시 기다렸다가 읽는다
        handler.postDelayed(() -> FirebaseRefs.users().child(studentId).get()
                .addOnCompleteListener(task -> {
                    long violations = 0;
                    long suspendedUntil = 0;
                    if (task.isSuccessful() && task.getResult() != null) {
                        Long v = task.getResult().child("violations").getValue(Long.class);
                        Long u = task.getResult().child("suspendedUntil").getValue(Long.class);
                        violations = v == null ? 0 : v;
                        suspendedUntil = u == null ? 0 : u;
                    }
                    alerts.notifyAutoReturned(seatId, violations, suspendedUntil, FirebaseRefs.serverNow());
                    // 이번 반납으로 정지되었다면 아침 알림 예약
                    com.libraryseat.app.character.MorningReminder.update(BeaconService.this, suspendedUntil);
                    stopSelf();
                }), 2000);
    }

    // ===== 비콘 검색 =====

    @SuppressLint("MissingPermission") // canScan()으로 권한을 확인한 뒤에만 호출된다
    private void ensureScanning() {
        // 블루투스가 꺼지면 시스템이 검색을 멈춘다. 다시 켜졌을 때 새로 시작하도록 표시를 지운다
        if (!BeaconPermissions.isBluetoothOn(this)) {
            scanning = false;
            return;
        }
        if (scanning) return;
        if (!BeaconPermissions.canScan(this)) return;
        BluetoothManager bm = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
        if (adapter == null || !adapter.isEnabled()) return; // 블루투스가 꺼져 있으면 다음 tick에 다시 시도
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) return;

        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
                .build();
        scanner.startScan(Collections.singletonList(buildIBeaconFilter()), settings, scanCallback);
        scanning = true;
    }

    @SuppressLint("MissingPermission")
    private void stopScan() {
        if (scanning && scanner != null && BeaconPermissions.canScan(this)) {
            try {
                scanner.stopScan(scanCallback);
            } catch (IllegalStateException ignored) {
                // 블루투스가 이미 꺼진 경우
            }
        }
        scanning = false;
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            handler.post(BeaconService.this::onBeaconDetected);
        }

        @Override
        public void onScanFailed(int errorCode) {
            scanning = false; // 다음 tick에서 다시 시작
        }
    };

    /**
     * iBeacon 신호 형식에 맞춘 검색 필터. 우리 비콘의 UUID/Major/Minor가 일치하는 것만 통과시킨다.
     * iBeacon 광고 데이터(제조사 ID 0x004C = Apple 뒤에 오는 23바이트):
     * [0x02, 0x15] + UUID(16바이트) + Major(2바이트) + Minor(2바이트) + 신호세기 기준값(1바이트, 비교 안 함)
     */
    private static ScanFilter buildIBeaconFilter() {
        UUID uuid = UUID.fromString(AppConfig.BEACON_UUID);
        ByteBuffer data = ByteBuffer.allocate(23);
        data.put((byte) 0x02).put((byte) 0x15);
        data.putLong(uuid.getMostSignificantBits()).putLong(uuid.getLeastSignificantBits());
        data.putShort((short) AppConfig.BEACON_MAJOR).putShort((short) AppConfig.BEACON_MINOR);
        data.put((byte) 0);

        byte[] mask = new byte[23];
        for (int i = 0; i < 22; i++) mask[i] = (byte) 0xFF; // 마지막 1바이트(신호세기)는 무시

        return new ScanFilter.Builder()
                .setManufacturerData(0x004C, data.array(), mask)
                .build();
    }

    // ===== 비콘 감지 처리 =====

    private void onBeaconDetected() {
        long nowElapsed = SystemClock.elapsedRealtime();
        long gap = lastDetectedElapsed == 0 ? 0 : nowElapsed - lastDetectedElapsed;
        lastDetectedElapsed = nowElapsed;
        if (mySeat == null || mySeatId == null) return;

        if (Seat.STATUS_OUT.equals(mySeat.status)) {
            // 외출 태그 직후에는 아직 열람실 안이라 비콘이 계속 잡힌다. 그래서 바로 복귀시키지 않고,
            // 비콘이 '자리 비움 판정 시간' 이상 끊겼다가 다시 잡혔을 때만 돌아온 것으로 본다.
            if (gap > AppConfig.AWAY_THRESHOLD_MS && !comeBackRequested) {
                comeBackRequested = true;
                SeatRepository.comeBack(mySeatId, studentId, new SeatRepository.Callback() {
                    @Override
                    public void onSuccess() {
                    }

                    @Override
                    public void onFailure() {
                        comeBackRequested = false;
                    }
                });
            }
            return;
        }

        // 사용 중(또는 무단 자리 비움 상태): 생존 신고. 자리 비움 상태였다면 이것만으로 '사용 중'으로 돌아온다.
        if (lastUploadElapsed == 0 || nowElapsed - lastUploadElapsed >= AppConfig.HEARTBEAT_MS) {
            long sinceLastUpload = lastUploadElapsed == 0 ? 0 : nowElapsed - lastUploadElapsed;
            lastUploadElapsed = nowElapsed;
            FirebaseRefs.seats().child(mySeatId).child("lastSeen").setValue(ServerValue.TIMESTAMP);

            // 엉덩이 랭킹: 직전 생존 신고 이후 시간을 착석 시간으로 더한다 (기획서 4-8).
            // 간격이 자리 비움 판정 기준보다 길면 그사이엔 자리에 없었던 것이므로 더하지 않는다.
            if (sinceLastUpload > 0 && sinceLastUpload <= AppConfig.AWAY_THRESHOLD_MS) {
                UserRepository.addSeatedTime(studentId, sinceLastUpload);
            }
        }
    }

    // ===== 알림 =====

    private void updateNotification() {
        if (mySeatId == null) return;
        String text;
        long now = FirebaseRefs.serverNow();
        if (!BeaconPermissions.isBluetoothOn(this)) {
            text = getString(R.string.beacon_notif_bt_off);
        } else if (Seat.STATUS_OUT.equals(mySeat.status)) {
            text = getString(R.string.beacon_notif_out_format, mySeatId);
        } else if (SeatState.isOvertime(mySeat, now)) {
            text = getString(R.string.beacon_notif_overtime_format, mySeatId);
        } else {
            boolean present = lastDetectedElapsed != 0
                    && SystemClock.elapsedRealtime() - lastDetectedElapsed <= AppConfig.AWAY_THRESHOLD_MS;
            text = getString(present ? R.string.beacon_notif_present_format
                    : R.string.beacon_notif_searching_format, mySeatId);
            // 사용 종료 시각 함께 표시
            if (SeatState.hasTimeLimit(mySeat)) {
                text += " · " + getString(R.string.seat_end_format, TimeFormat.clock(mySeat.endAt));
            }
        }
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, buildNotification(text));
    }

    private Notification buildNotification(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, SeatListActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new NotificationCompat.Builder(this, Alerts.CHANNEL_SESSION)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }
}
