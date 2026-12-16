package com.libraryseat.app;

import android.os.Bundle;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.ValueEventListener;
import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.Scene;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.data.MonthKey;
import com.libraryseat.app.databinding.ActivityRankingBinding;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 엉덩이 랭킹 화면 (기획서 4-8).
 * - 월간 누적 착석 시간('사용 중'이었던 시간만) 순위를 보여준다.
 * - 이전 달 / 다음 달 버튼으로 다른 달의 순위도 볼 수 있다.
 * - 긍정적인 랭킹만 운영한다: 위반 기록은 보여주지 않는다.
 * - 닉네임으로 표시한다. 닉네임이 없으면 학번 가운데를 가려서 보여준다.
 * - 처음 들어오면 인트로: 내 이번 달 등수에 맞는 강아지 애니메이션을 크게 보여준 뒤(누르면 건너뜀) 랭킹으로 넘어간다.
 *   1~3위는 금·은·동 애니메이션 + 칭찬, 4위 아래는 박수, 기록이 없으면 기본 모습.
 */
public class RankingActivity extends AppCompatActivity {

    /** 캐릭터가 칭찬하는 순위 기준 */
    private static final int PRAISE_RANK = 3;
    /** 인트로를 보여주는 시간 */
    private static final long INTRO_MS = 2600;
    /** 순위 데이터가 이 시간 안에 안 오면 인트로를 그냥 닫는다 */
    private static final long INTRO_TIMEOUT_MS = 5000;

    private ActivityRankingBinding binding;
    private RankingAdapter adapter;
    private String myStudentId;

    private String currentMonth;   // 이번 달
    private String shownMonth;     // 화면에 보여주는 달
    private DataSnapshot lastUsers;
    private ValueEventListener usersListener;
    /** 프로필 사진 전체 구독 (학번 → 사진) */
    private ValueEventListener photosListener;
    /** 내 캐릭터 모드 (기획서 4-7) */
    private CharacterMood mood = CharacterMood.ANGEL;
    /** 인트로 상태: 아직 순위를 못 받음 → 애니메이션 재생 중 → 끝 */
    private boolean introPlaying;
    private boolean introDone;
    private final Runnable closeIntro = this::closeIntro;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityRankingBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        myStudentId = FirebaseRefs.currentStudentId();
        adapter = new RankingAdapter(myStudentId);
        binding.rvRanking.setLayoutManager(new LinearLayoutManager(this));
        binding.rvRanking.setAdapter(adapter);

        FirebaseRefs.startServerTimeSync();
        currentMonth = MonthKey.of(FirebaseRefs.serverNow());
        shownMonth = currentMonth;

        binding.btnPrevMonth.setOnClickListener(v -> changeMonth(-1));
        binding.btnNextMonth.setOnClickListener(v -> changeMonth(1));
        updateMonthHeader();

        // 인트로: 화면을 돌려서 다시 만들어질 때는 건너뛴다
        if (savedInstanceState == null) {
            binding.introOverlay.setOnClickListener(v -> closeIntro());
            binding.getRoot().postDelayed(closeIntro, INTRO_TIMEOUT_MS);
        } else {
            introDone = true;
            binding.introOverlay.setVisibility(View.GONE);
        }

        listenUsers();
        HistoryRepository.loadMood(myStudentId, m -> {
            mood = m;
            render();
        });
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        binding.getRoot().removeCallbacks(closeIntro);
        if (usersListener != null) FirebaseRefs.users().removeEventListener(usersListener);
        if (photosListener != null) FirebaseRefs.photos().removeEventListener(photosListener);
    }

    /** users 노드 전체를 실시간 구독: 누군가의 착석 시간이 늘면 순위가 바로 갱신된다 */
    private void listenUsers() {
        usersListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                lastUsers = snapshot;
                render();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                binding.tvEmpty.setVisibility(View.VISIBLE);
                binding.tvEmpty.setText(getString(R.string.db_error_format, error.getMessage()));
            }
        };
        FirebaseRefs.users().addValueEventListener(usersListener);

        photosListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                Map<String, String> photos = new HashMap<>();
                for (DataSnapshot p : snapshot.getChildren()) {
                    String data = p.getValue(String.class);
                    if (data != null) photos.put(p.getKey(), data);
                }
                adapter.setPhotos(photos);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
            }
        };
        FirebaseRefs.photos().addValueEventListener(photosListener);
    }

    private void changeMonth(int delta) {
        String next = MonthKey.shift(shownMonth, delta);
        if (next.compareTo(currentMonth) > 0) return; // 미래 달로는 가지 않는다
        shownMonth = next;
        updateMonthHeader();
        render();
    }

    private void updateMonthHeader() {
        binding.tvMonth.setText(MonthKey.label(shownMonth));
        binding.btnNextMonth.setEnabled(shownMonth.compareTo(currentMonth) < 0);
    }

    /** 보여줄 달의 착석 시간을 모아 내림차순으로 정렬해서 표시한다 */
    private void render() {
        if (lastUsers == null) return;
        List<RankingAdapter.Entry> entries = new ArrayList<>();
        for (DataSnapshot user : lastUsers.getChildren()) {
            Long seconds = user.child("monthlySeconds").child(shownMonth).getValue(Long.class);
            if (seconds != null && seconds > 0) {
                entries.add(new RankingAdapter.Entry(user.getKey(),
                        user.child("nickname").getValue(String.class), seconds));
            }
        }
        entries.sort((a, b) -> Long.compare(b.seconds, a.seconds));
        adapter.setEntries(entries);

        binding.tvEmpty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
        binding.tvEmpty.setText(R.string.ranking_empty);
        if (!introDone && !introPlaying) playIntro(entries);
    }

    /** 인트로: 이번 달 내 등수에 맞는 강아지를 크게 보여주고 INTRO_MS 뒤에 랭킹으로 넘어간다 */
    private void playIntro(List<RankingAdapter.Entry> entries) {
        introPlaying = true;
        int myRank = 0;
        long mySeconds = 0;
        for (int i = 0; i < entries.size(); i++) {
            if (myStudentId.equals(entries.get(i).studentId)) {
                myRank = i + 1;
                mySeconds = entries.get(i).seconds;
                break;
            }
        }
        Scene scene = myRank == 0 ? Scene.RANK_NONE
                : myRank <= PRAISE_RANK ? Scene.RANK_TOP : Scene.RANK_NORMAL;
        String time = TimeFormat.duration(this, mySeconds * 1000);

        binding.introProgress.setVisibility(View.GONE);
        binding.tvIntroRank.setText(rankTitle(myRank));
        binding.tvIntroLine.setText(Mascot.line(this, mood, scene, myRank, time));
        binding.ivIntro.play(Mascot.image(this, mood, scene, 0, myRank));

        // 크게 튀어나오듯 등장
        binding.ivIntro.setScaleX(0.6f);
        binding.ivIntro.setScaleY(0.6f);
        binding.ivIntro.setAlpha(0f);
        binding.ivIntro.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(450)
                .setInterpolator(new OvershootInterpolator()).start();

        binding.getRoot().removeCallbacks(closeIntro);
        binding.getRoot().postDelayed(closeIntro, INTRO_MS);
    }

    private String rankTitle(int rank) {
        switch (rank) {
            case 0: return getString(R.string.ranking_intro_none);
            case 1: return getString(R.string.ranking_intro_first);
            case 2: return getString(R.string.ranking_intro_second);
            case 3: return getString(R.string.ranking_intro_third);
            default: return getString(R.string.ranking_intro_rank_format, rank);
        }
    }

    /** 인트로를 서서히 지우고, 랭킹 목록을 아래에서 살짝 올라오게 보여준다 */
    private void closeIntro() {
        if (introDone) return;
        introDone = true;
        binding.getRoot().removeCallbacks(closeIntro);
        binding.introOverlay.setClickable(false);
        binding.introOverlay.animate().alpha(0f).setDuration(350)
                .withEndAction(() -> binding.introOverlay.setVisibility(View.GONE)).start();
        binding.rvRanking.setTranslationY(60f * getResources().getDisplayMetrics().density);
        binding.rvRanking.animate().translationY(0f).setDuration(450)
                .setInterpolator(new DecelerateInterpolator()).start();
    }
}
