package com.libraryseat.app;

import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;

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
import com.libraryseat.app.character.CharacterMotion;
import com.libraryseat.app.character.Mascot;
import com.libraryseat.app.character.Scene;
import com.libraryseat.app.character.Speech;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.DemoAccount;
import java.time.YearMonth;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.data.MonthKey;
import com.libraryseat.app.databinding.ActivityRankingBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * 엉덩이 랭킹 화면 (기획서 4-8).
 * - 월간 누적 착석 시간('사용 중'이었던 시간만) 순위를 보여준다.
 * - 이전 달 / 다음 달 버튼으로 다른 달의 순위도 볼 수 있다.
 * - 긍정적인 랭킹만 운영한다: 위반 기록은 보여주지 않는다.
 * - 닉네임으로 표시한다. 닉네임이 없으면 학번 가운데를 가려서 보여준다.
 * - 처음 들어오면 인트로: 내 이번 달 등수에 맞는 강아지 이미지을 크게 보여준 뒤(누르면 건너뜀) 랭킹으로 넘어간다.
 *   1~3위는 금·은·동 이미지 + 칭찬, 4위 이하는 운동, 기록이 없으면 유령.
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
    private boolean preview;
    private DemoAccount demo;
    /** 내 캐릭터 모드 (기획서 4-7) */
    private CharacterMood mood = CharacterMood.ANGEL;
    /** 인트로 상태: 아직 순위를 못 받음 → 이미지 표시 중 → 끝 */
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

        demo = DemoHomeActivity.account(this);
        if (demo != null && !Tutorial.owns(demo)) getSupportActionBar().setTitle(R.string.demo_ranking);
        myStudentId = demo == null ? FirebaseRefs.currentStudentId() : DemoAccount.ID;
        adapter = new RankingAdapter(myStudentId);
        binding.rvRanking.setLayoutManager(new LinearLayoutManager(this));
        binding.rvRanking.setItemAnimator(null);
        binding.rvRanking.setAdapter(adapter);

        if (demo == null) FirebaseRefs.startServerTimeSync();
        currentMonth = MonthKey.of(FirebaseRefs.serverNow());
        String requested = getIntent().getStringExtra("month");
        shownMonth = requested != null && requested.matches("[0-9]{4}-(0[1-9]|1[0-2])")
                && requested.compareTo(currentMonth) <= 0 ? requested : currentMonth;

        binding.btnPrevMonth.setOnClickListener(v -> changeMonth(-1));
        binding.btnNextMonth.setOnClickListener(v -> changeMonth(1));
        if (demo == null && (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            preview = savedInstanceState != null && savedInstanceState.getBoolean("preview");
        }
        updateMonthHeader();
        if (preview) render();

        // 인트로: 화면을 돌려서 다시 만들어질 때는 건너뛴다
        // 튜토리얼 중에는 인트로를 건너뛰고 바로 순위 목록을 설명한다
        if (savedInstanceState == null && shownMonth.equals(currentMonth) && !Tutorial.owns(demo)) {
            binding.introOverlay.setOnClickListener(v -> closeIntro());
            binding.getRoot().postDelayed(closeIntro, INTRO_TIMEOUT_MS);
        } else {
            introDone = true;
            binding.introOverlay.setVisibility(View.GONE);
        }

        if (demo != null) {
            mood = CharacterMood.of(demo.suspendedUntil > FirebaseRefs.serverNow(), 0);
            render();
            return;
        }
        listenUsers();
        HistoryRepository.loadMood(myStudentId, m -> {
            mood = m;
            render();
        });
    }

    @Override
    public boolean onCreateOptionsMenu(android.view.Menu menu) {
        if (demo == null && (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            MenuItem toggle = menu.add(preview ? R.string.rank_live : R.string.rank_preview);
            toggle.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
            toggle.setOnMenuItemClickListener(item -> {
                preview = !preview;
                item.setTitle(preview ? R.string.rank_live : R.string.rank_preview);
                updateMonthHeader();
                render();
                binding.rvRanking.scrollToPosition(0);
                return true;
            });
        }
        return true;
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle state) {
        state.putBoolean("preview", preview);
        super.onSaveInstanceState(state);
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
                if (preview) return;
                binding.tvEmpty.setVisibility(View.VISIBLE);
                binding.tvEmpty.setText(getString(R.string.db_error_format, error.getMessage()));
            }
        };
        FirebaseRefs.users().addValueEventListener(usersListener);


    }

    private void changeMonth(int delta) {
        String next = MonthKey.shift(shownMonth, delta);
        if (next.compareTo(currentMonth) > 0) return; // 미래 달로는 가지 않는다
        shownMonth = next;
        updateMonthHeader();
        render();
    }

    private void updateMonthHeader() {
        binding.btnPrevMonth.setVisibility(preview ? View.GONE : View.VISIBLE);
        binding.btnNextMonth.setVisibility(preview ? View.GONE : View.VISIBLE);
        binding.tvMonth.setText(preview ? getString(R.string.rank_preview_header) : MonthKey.label(shownMonth));
        binding.btnNextMonth.setEnabled(shownMonth.compareTo(currentMonth) < 0);
    }

    /** 보여줄 달의 착석 시간을 모아 내림차순으로 정렬해서 표시한다 */
    private void render() {
        if (preview) {
            adapter.setEntries(sampleRanking());
            binding.tvEmpty.setVisibility(View.GONE);
            return;
        }
        if (demo != null) {
            List<RankingAdapter.Entry> entries = demoRanking();
            adapter.setEntries(entries);
            binding.tvEmpty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
            binding.tvEmpty.setText(R.string.ranking_empty);
            if (!introDone && !introPlaying) playIntro(entries);
            return;
        }
        if (lastUsers == null) {
            adapter.setEntries(new ArrayList<>());
            return;
        }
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

    private List<RankingAdapter.Entry> demoRanking() {
        long mine = demo.seconds(YearMonth.parse(shownMonth));
        List<RankingAdapter.Entry> rows = new ArrayList<>();
        if (mine == 0) return rows;
        List<RankingAdapter.Entry> samples = sampleRanking();
        for (int i = 1; i <= 10; i++) {
            if (i == demo.rank) {
                rows.add(new RankingAdapter.Entry(DemoAccount.ID, demo.nickname, mine));
            } else {
                RankingAdapter.Entry other = samples.get(i - 1);
                long seconds = mine + (demo.rank - i) * Math.max(1, mine / 11);
                rows.add(new RankingAdapter.Entry(other.studentId, other.nickname, seconds));
            }
        }
        return rows;
    }

    // 로컬 표시 전용. 실제 사용자 ID나 월별 기록과 연결하지 않는다.
    private static List<RankingAdapter.Entry> sampleRanking() {
        String[] names = {"관리자", "의자요정", "새벽두시", "열공러", "도서관지박령",
                "졸음방지턱", "몰입중", "한장만더", "커피수혈", "내일부터"};
        int[] minutes = {5782, 5093, 4736, 3982, 3681, 3103, 2640, 1955, 1372, 745};
        List<RankingAdapter.Entry> rows = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            rows.add(new RankingAdapter.Entry("preview-" + i, names[i], minutes[i] * 60L));
        }
        return rows;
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
        if (myRank >= 1 && myRank <= 3) {
            android.graphics.drawable.Drawable badge = getDrawable(RankingAdapter.medal(myRank));
            int size = Math.round(38 * getResources().getDisplayMetrics().density);
            badge.setBounds(0, 0, size, size);
            binding.tvIntroRank.setCompoundDrawablePadding(size / 5);
            binding.tvIntroRank.setCompoundDrawablesRelative(badge, null, null, null);
        }
        Speech.show(binding.tvIntroLine, mood, scene, Mascot.line(this, mood, scene, myRank, time));
        binding.ivIntro.setImageResource(Mascot.image(this, mood, scene, 0, myRank));
        CharacterMotion.joy(binding.ivIntro); // 순위별 이미지·배치는 그대로, 가벼운 등장 모션만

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

    /** 랭킹 목록을 바로 표시한다 */
    private void closeIntro() {
        if (introDone) return;
        introDone = true;
        binding.getRoot().removeCallbacks(closeIntro);
        binding.introOverlay.setClickable(false);
        binding.introOverlay.setVisibility(View.GONE);
    }
}
