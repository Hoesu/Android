package com.libraryseat.app;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.libraryseat.app.databinding.ItemRankingBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * 엉덩이 랭킹 목록 어댑터 (수업 5.3 RecyclerView.Adapter&lt;ViewHolder&gt; 패턴).
 * 닉네임으로 보여주고(없으면 학번 가운데를 가림), 내 순위만 "나"로 강조한다.
 */
public class RankingAdapter extends RecyclerView.Adapter<RankingAdapter.RankViewHolder> {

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

    private final List<Entry> entries = new ArrayList<>();
    private final String myStudentId;

    public RankingAdapter(String myStudentId) {
        this.myStudentId = myStudentId;
    }

    /** 이미 착석 시간 순으로 정렬된 목록을 받는다 */
    public void setEntries(List<Entry> sorted) {
        entries.clear();
        entries.addAll(sorted);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public RankViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new RankViewHolder(ItemRankingBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RankViewHolder holder, int position) {
        holder.bind(entries.get(position), position + 1, myStudentId);
    }

    @Override
    public int getItemCount() {
        return entries.size();
    }

    /** 학번 가운데를 가린다: 2019195061 → 2019****61 */
    static String mask(String studentId) {
        if (studentId.length() <= 6) return studentId;
        StringBuilder sb = new StringBuilder(studentId.substring(0, 4));
        for (int i = 4; i < studentId.length() - 2; i++) sb.append('*');
        return sb.append(studentId.substring(studentId.length() - 2)).toString();
    }

    static class RankViewHolder extends RecyclerView.ViewHolder {
        private final ItemRankingBinding b;

        RankViewHolder(ItemRankingBinding b) {
            super(b.getRoot());
            this.b = b;
        }

        void bind(Entry e, int rank, String myStudentId) {
            Context ctx = b.getRoot().getContext();
            // 1~3등은 메달 표시
            String rankText;
            switch (rank) {
                case 1:
                    rankText = "🥇";
                    break;
                case 2:
                    rankText = "🥈";
                    break;
                case 3:
                    rankText = "🥉";
                    break;
                default:
                    rankText = String.valueOf(rank);
            }
            b.tvRank.setText(rankText);

            boolean mine = myStudentId.equals(e.studentId);
            b.tvName.setText(mine ? ctx.getString(R.string.ranking_me_format, e.displayName())
                    : e.displayName());
            b.tvTime.setText(TimeFormat.duration(ctx, e.seconds * 1000));
            b.card.setCardBackgroundColor(ContextCompat.getColor(ctx,
                    mine ? R.color.ranking_me : R.color.ranking_row));
            b.tvName.setTypeface(null, mine ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            b.getRoot().setContentDescription(rank + " " + b.tvName.getText() + " " + b.tvTime.getText());
            b.tvRank.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }
}
