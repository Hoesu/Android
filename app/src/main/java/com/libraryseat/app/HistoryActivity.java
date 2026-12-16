package com.libraryseat.app;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.Query;
import com.google.firebase.database.ValueEventListener;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.databinding.ActivityHistoryBinding;

import java.util.List;

/**
 * 이용 기록 화면 (윤지현 시안).
 * 내 상태 카드 + 최근 이용 내역 목록(날짜, 이용 시간, 정상 퇴실 / 자리 비움 반납 / 시간 초과 반납).
 * 최근 5회의 결과가 캐릭터 모드를 정한다.
 */
public class HistoryActivity extends StatusActivity {

    private ActivityHistoryBinding binding;
    private HistoryAdapter adapter;
    private Query listQuery;
    private ValueEventListener listListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityHistoryBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        adapter = new HistoryAdapter();
        binding.rvHistory.setLayoutManager(new LinearLayoutManager(this));
        binding.rvHistory.setAdapter(adapter);

        startStatus(null, false);
        listenHistory();
    }

    private void listenHistory() {
        listQuery = HistoryRepository.listQuery(status.studentId);
        listListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<HistoryRepository.Entry> entries = HistoryRepository.parseEntries(snapshot);
                adapter.setItems(entries);
                binding.tvEmpty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
            }
        };
        listQuery.addValueEventListener(listListener);
    }

    @Override
    protected void render() {
        StatusCard.bind(binding.statusCard, status);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (listListener != null) listQuery.removeEventListener(listListener);
    }
}
