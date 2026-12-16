package com.libraryseat.app;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;

import androidx.core.content.ContextCompat;

import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.HistoryRepository;
import com.libraryseat.app.data.MyStatus;
import com.libraryseat.app.databinding.ViewStatusCardBinding;

/**
 * 내 상태 카드(view_status_card.xml)를 채운다. 좌석 현황 / 내 프로필 / 이용 기록 화면에서 함께 쓴다.
 * 캐릭터 모드 이름은 보여주지 않는다 (그림과 말투로만 드러난다).
 */
public final class StatusCard {

    private StatusCard() {
    }

    public static void bind(ViewStatusCardBinding b, MyStatus s) {
        Context ctx = b.getRoot().getContext();

        b.tvMyName.setText(s.nickname.isEmpty() ? s.studentId
                : ctx.getString(R.string.status_name_format, s.nickname, s.studentId));
        b.tvViolations.setText(ctx.getString(R.string.status_violations_format, s.violations));
        b.tvNextSuspension.setText(ctx.getString(R.string.status_next_suspension_format, s.toNextSuspension()));

        // 최근 5회: ○(정상 퇴실) ×(위반으로 반납, 빨간색), 오래된 것부터 (윤지현 시안)
        if (s.recent.isEmpty()) {
            b.tvRecent.setText(R.string.status_recent_none);
        } else {
            SpannableStringBuilder text = new SpannableStringBuilder(
                    ctx.getString(R.string.status_recent_format, s.recent.size(), ""));
            int red = ContextCompat.getColor(ctx, R.color.violation_text);
            for (String r : s.recent) {
                boolean bad = HistoryRepository.isViolation(r);
                int start = text.length();
                text.append(bad ? " ×" : " ○");
                if (bad) {
                    text.setSpan(new ForegroundColorSpan(red), start, text.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            b.tvRecent.setText(text);
        }

        long remaining = s.suspendedUntil - FirebaseRefs.serverNow();
        if (remaining > 0) {
            b.tvSuspended.setText(ctx.getString(R.string.my_suspended_format, TimeFormat.remaining(ctx, remaining)));
            b.tvSuspended.setVisibility(View.VISIBLE);
        } else {
            b.tvSuspended.setVisibility(View.GONE);
        }
    }
}
