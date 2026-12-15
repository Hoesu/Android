package com.libraryseat.app;

import android.content.Intent;
import android.nfc.FormatException;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.Ndef;
import android.nfc.tech.NdefFormatable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.libraryseat.app.databinding.ActivityNfcWriteBinding;

import java.io.IOException;

/**
 * NFC 스티커에 좌석 정보를 기록하는 관리자용 화면.
 * 스티커 4장에 A-01 ~ A-04를 한 번씩 기록해 두면 된다.
 *
 * [NFC 쓰기]
 * - 기록 내용(NDEF 메시지) = 좌석 주소 레코드 + AAR(Android Application Record)
 *   AAR은 "이 스티커는 com.libraryseat.app 앱으로 열어라"라는 표시로, 다른 앱이 대신 열리는 것을 막는다.
 * - 이 화면이 켜져 있는 동안은 Reader Mode를 사용한다. 스티커를 대도 NfcTagActivity가 열리지 않고
 *   이 화면이 스티커를 직접 받아서 기록한다.
 */
public class NfcWriteActivity extends AppCompatActivity {

    private ActivityNfcWriteBinding binding;
    private NfcAdapter nfcAdapter;
    private volatile String selectedSeatId = AppConfig.SEAT_IDS[0];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityNfcWriteBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        // 좌석 선택 Spinner (수업 5.3 Spinner + ArrayAdapter)
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, AppConfig.SEAT_IDS);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spinnerSeat.setAdapter(adapter);
        binding.spinnerSeat.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selectedSeatId = AppConfig.SEAT_IDS[position];
                binding.tvStatus.setText(getString(R.string.nfc_write_ready_format, selectedSeatId));
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        // NFC 설정 화면 열기 (수업 2.4 암시적 인텐트)
        binding.btnNfcSettings.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_NFC_SETTINGS)));

        nfcAdapter = NfcAdapter.getDefaultAdapter(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (nfcAdapter == null) {
            binding.tvStatus.setText(R.string.nfc_not_supported);
            return;
        }
        boolean enabled = nfcAdapter.isEnabled();
        binding.btnNfcSettings.setVisibility(enabled ? View.GONE : View.VISIBLE);
        if (!enabled) {
            binding.tvStatus.setText(R.string.nfc_disabled);
            return;
        }
        binding.tvStatus.setText(getString(R.string.nfc_write_ready_format, selectedSeatId));
        // 화면이 켜져 있는 동안 NFC-A(NTAG213 방식) 태그를 이 화면이 직접 받는다
        nfcAdapter.enableReaderMode(this, this::writeTag, NfcAdapter.FLAG_READER_NFC_A, null);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (nfcAdapter != null) nfcAdapter.disableReaderMode(this);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    /** 태그가 감지되면 호출된다 (UI 스레드가 아닌 별도 스레드에서 호출됨) */
    private void writeTag(Tag tag) {
        String seatId = selectedSeatId;
        NdefMessage message = new NdefMessage(
                NdefRecord.createUri(AppConfig.seatUri(seatId)),
                NdefRecord.createApplicationRecord(getPackageName()));

        String result;
        try {
            Ndef ndef = Ndef.get(tag);
            if (ndef != null) {
                // 이미 NDEF 형식인 스티커 (NTAG213은 보통 이 경우)
                ndef.connect();
                if (!ndef.isWritable()) {
                    result = getString(R.string.nfc_write_readonly);
                } else if (ndef.getMaxSize() < message.getByteArrayLength()) {
                    result = getString(R.string.nfc_write_too_small);
                } else {
                    ndef.writeNdefMessage(message);
                    result = getString(R.string.nfc_write_done_format, seatId);
                }
                ndef.close();
            } else {
                // 아직 포맷되지 않은 새 스티커
                NdefFormatable formatable = NdefFormatable.get(tag);
                if (formatable == null) {
                    result = getString(R.string.nfc_write_unsupported);
                } else {
                    formatable.connect();
                    formatable.format(message);
                    formatable.close();
                    result = getString(R.string.nfc_write_done_format, seatId);
                }
            }
        } catch (IOException | FormatException e) {
            result = getString(R.string.nfc_write_failed);
        }

        final String msg = result;
        runOnUiThread(() -> binding.tvStatus.setText(msg));
    }
}
