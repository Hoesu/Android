package com.libraryseat.app;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.data.MyStatus;
import com.libraryseat.app.databinding.ViewStatusCardBinding;

import java.util.Locale;

/**
 * 내 상태 카드(view_status_card.xml)를 채운다. 좌석 현황 / 내 프로필 / 이용 기록 화면에서 함께 쓴다.
 * - 머리: 닉네임 첫 글자 동그라미, 닉네임, 학번, 누적 위반
 * - 다음 정지까지: 위반 3회마다 정지이므로, 이번 주기에 쌓인 위반을 3칸 게이지로
 * - 최근 이용: 최근 5회를 동그라미 5칸으로 (○ 정상 퇴실 / × 위반으로 반납 / 점선 = 아직 없음)
 * 캐릭터 모드 이름은 보여주지 않는다 (그림과 말투로만 드러난다).
 */
public final class StatusCard {

    private StatusCard() {
    }

    public static void bind(ViewStatusCardBinding b, MyStatus s) {
        Context ctx = b.getRoot().getContext();

        // 머리
        boolean hasNick = !s.nickname.isEmpty();
        String name = hasNick ? s.nickname : s.studentId;
        b.tvMyName.setText(name);
        b.tvStudentId.setText(s.studentId);
        b.tvStudentId.setVisibility(hasNick ? View.VISIBLE : View.GONE);
        b.tvAvatar.setText(name.isEmpty() ? "" : name.substring(0, 1).toUpperCase(Locale.ROOT));

        // 누적 위반: 0회면 초록, 있으면 빨강
        boolean clean = s.violations == 0;
        b.tvViolations.setText(ctx.getString(R.string.status_violations_format, s.violations));
        b.tvViolations.setBackgroundResource(clean ? R.drawable.bg_pill_good : R.drawable.bg_pill_bad);
        b.tvViolations.setTextColor(ContextCompat.getColor(ctx, clean ? R.color.brand : R.color.violation_text));

        // 다음 정지까지: 이번 주기에 쌓인 위반 수만큼 칸을 채운다
        long filled = AppConfig.VIOLATIONS_PER_SUSPENSION - s.toNextSuspension();
        View[] strikes = {b.strike1, b.strike2, b.strike3};
        for (int i = 0; i < strikes.length; i++) {
            strikes[i].setBackgroundResource(i < filled ? R.drawable.bg_dot_on : R.drawable.bg_dot_off);
        }
        b.tvNextSuspension.setText(ctx.getString(R.string.status_next_count_format, s.toNextSuspension()));

        // 최근 이용 5칸: 오래된 것 → 최근 것, 남는 칸은 점선
        TextView[] slots = {b.slot1, b.slot2, b.slot3, b.slot4, b.slot5};
        for (int i = 0; i < slots.length; i++) {
            TextView slot = slots[i];
            if (i < s.recent.size()) {
                boolean bad = HistoryRepository.isViolation(s.recent.get(i));
                slot.setText(bad ? R.string.status_mark_bad : R.string.status_mark_good);
                slot.setBackgroundResource(bad ? R.drawable.bg_slot_bad : R.drawable.bg_slot_good);
                slot.setTextColor(ContextCompat.getColor(ctx, bad ? R.color.violation_text : R.color.brand));
            } else {
                slot.setText("");
                slot.setBackgroundResource(R.drawable.bg_slot_empty);
            }
        }
        b.tvRecentHint.setVisibility(s.recent.isEmpty() ? View.VISIBLE : View.GONE);

        // 이용 정지 중
        long remaining = s.suspendedUntil - FirebaseRefs.serverNow();
        if (remaining > 0) {
            b.tvSuspended.setText(ctx.getString(R.string.my_suspended_format, TimeFormat.remaining(ctx, remaining)));
            b.tvSuspended.setVisibility(View.VISIBLE);
        } else {
            b.tvSuspended.setVisibility(View.GONE);
        }
    }
}
