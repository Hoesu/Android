package com.libraryseat.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.libraryseat.app.databinding.ItemRankingBinding;
import com.libraryseat.app.databinding.ItemRankingPodiumBinding;
import com.libraryseat.app.databinding.ViewPodiumPlaceBinding;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 엉덩이 랭킹 목록 어댑터 (수업 5.3 RecyclerView.Adapter&lt;ViewHolder&gt; 패턴).
 *
 * - 맨 위 한 칸은 1~3위 시상대(item_ranking_podium.xml): 가운데 1위가 가장 높다.
 * - 그 아래는 4위부터 한 줄씩(item_ranking.xml): 순위, 이름, 1위 대비 막대, 착석 시간.
 * 닉네임으로 보여주고(없으면 학번 가운데를 가림), 내 순위만 "(나)"로 강조한다.
 */
public class RankingAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    /** 랭킹 한 줄 */
    public static class Entry {
        public final String studentId;
        public final String nickname; // 없으면 null
        public final long seconds;

        public Entry(String studentId, String nickname, long seconds) {
            this.studentId = studentId;
            this.nickname = nickname;
            this.seconds = seconds;
        }

        /** 화면에 보일 이름: 닉네임, 없으면 가린 학번 */
        String displayName() {
            return nickname != null ? nickname : mask(studentId);
        }
    }

    private static final int TYPE_PODIUM = 0;
    private static final int TYPE_ROW = 1;
    /** 시상대에 올라가는 인원 */
    private static final int PODIUM_SIZE = 3;

    private final List<Entry> entries = new ArrayList<>();
    /** 학번 → 프로필 사진 (Base64). 없으면 첫 글자 */
    private Map<String, String> photos = new HashMap<>();
    private final String myStudentId;

    public RankingAdapter(String myStudentId) {
        this.myStudentId = myStudentId;
    }

    /** 이미 착석 시간 순으로 정렬된 목록을 받는다 */
    @SuppressLint("NotifyDataSetChanged")
    public void setEntries(List<Entry> sorted) {
        entries.clear();
        entries.addAll(sorted);
        notifyDataSetChanged();
    }

    /** 프로필 사진이 바뀌면 다시 그린다 */
    @SuppressLint("NotifyDataSetChanged")
    public void setPhotos(Map<String, String> photos) {
        this.photos = photos;
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        if (entries.isEmpty()) return 0;
        return 1 + Math.max(0, entries.size() - PODIUM_SIZE);
    }

    @Override
    public int getItemViewType(int position) {
        return position == 0 ? TYPE_PODIUM : TYPE_ROW;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_PODIUM) {
            return new PodiumHolder(ItemRankingPodiumBinding.inflate(inflater, parent, false));
        }
        return new RowHolder(ItemRankingBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof PodiumHolder) {
            ((PodiumHolder) holder).bind();
        } else {
            // 1번 칸 = 4위
            int index = position - 1 + PODIUM_SIZE;
            ((RowHolder) holder).bind(entries.get(index), index + 1);
        }
    }

    /** 학번 가운데를 가린다: 2019195061 → 2019****61 */
    static String mask(String studentId) {
        if (studentId.length() <= 6) return studentId;
        StringBuilder sb = new StringBuilder(studentId.substring(0, 4));
        for (int i = 4; i < studentId.length() - 2; i++) sb.append('*');
        return sb.append(studentId.substring(studentId.length() - 2)).toString();
    }

    private boolean isMine(Entry e) {
        return myStudentId.equals(e.studentId);
    }

    private String nameOf(Context ctx, Entry e) {
        return isMine(e) ? ctx.getString(R.string.ranking_me_format, e.displayName()) : e.displayName();
    }

    // ===== 1~3위 시상대 =====

    class PodiumHolder extends RecyclerView.ViewHolder {
        private final ItemRankingPodiumBinding b;

        PodiumHolder(ItemRankingPodiumBinding b) {
            super(b.getRoot());
            this.b = b;
        }

        void bind() {
            place(b.place1, 1, "🥇", 104, R.color.podium_gold, R.color.medal_gold);
            place(b.place2, 2, "🥈", 76, R.color.podium_silver, R.color.medal_silver);
            place(b.place3, 3, "🥉", 56, R.color.podium_bronze, R.color.medal_bronze);
        }

        private void place(ViewPodiumPlaceBinding p, int rank, String medal, int pedestalDp,
                           @ColorRes int pedestalColor, @ColorRes int medalColor) {
            if (entries.size() < rank) {
                // 빈자리는 공간만 차지하고 숨긴다 (시상대 모양 유지)
                p.getRoot().setVisibility(View.INVISIBLE);
                return;
            }
            Context ctx = p.getRoot().getContext();
            Entry e = entries.get(rank - 1);
            p.getRoot().setVisibility(View.VISIBLE);

            p.tvMedal.setText(medal);
            Avatar.bind(p.tvAvatar, p.ivPhoto, e.displayName(), photos.get(e.studentId));
            p.tvAvatar.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(ctx, medalColor)));
            p.tvName.setText(nameOf(ctx, e));
            p.tvName.setTextColor(ContextCompat.getColor(ctx, isMine(e) ? R.color.brand : R.color.text_main));
            p.tvTime.setText(TimeFormat.duration(ctx, e.seconds * 1000));

            p.tvPedestal.setText(String.valueOf(rank));
            p.tvPedestal.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(ctx, pedestalColor)));
            ViewGroup.LayoutParams lp = p.tvPedestal.getLayoutParams();
            lp.height = Math.round(pedestalDp * ctx.getResources().getDisplayMetrics().density);
            p.tvPedestal.setLayoutParams(lp);

            p.getRoot().setContentDescription(rank + " " + p.tvName.getText() + " " + p.tvTime.getText());
        }
    }

    // ===== 4위 이하 =====

    class RowHolder extends RecyclerView.ViewHolder {
        private final ItemRankingBinding b;

        RowHolder(ItemRankingBinding b) {
            super(b.getRoot());
            this.b = b;
        }

        void bind(Entry e, int rank) {
            Context ctx = b.getRoot().getContext();
            boolean mine = isMine(e);

            b.tvRank.setText(String.valueOf(rank));
            Avatar.bind(b.tvAvatar, b.ivPhoto, e.displayName(), photos.get(e.studentId));
            b.tvName.setText(nameOf(ctx, e));
            b.tvName.setTypeface(null, mine ? Typeface.BOLD : Typeface.NORMAL);
            b.tvTime.setText(TimeFormat.duration(ctx, e.seconds * 1000));
            b.card.setCardBackgroundColor(ContextCompat.getColor(ctx,
                    mine ? R.color.ranking_me : R.color.ranking_row));

            // 1위 착석 시간 대비 비율 (조금이라도 있으면 막대가 보이게 최소 2%)
            long top = entries.get(0).seconds;
            int percent = top <= 0 ? 0 : (int) Math.max(2, Math.round(100.0 * e.seconds / top));
            b.bar.setProgress(percent);

            b.getRoot().setContentDescription(rank + " " + b.tvName.getText() + " " + b.tvTime.getText());
            b.tvRank.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }
}
