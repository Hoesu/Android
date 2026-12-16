package com.libraryseat.app;

import android.content.Context;
import android.view.View;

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

        // 최근 5회: ⭕(정상 퇴실) ❌(위반으로 반납), 오래된 것부터
        if (s.recent.isEmpty()) {
            b.tvRecent.setText(R.string.status_recent_none);
        } else {
            StringBuilder marks = new StringBuilder();
            for (String r : s.recent) {
                marks.append(HistoryRepository.isViolation(r) ? "❌" : "⭕");
            }
            b.tvRecent.setText(ctx.getString(R.string.status_recent_format, s.recent.size(), marks.toString()));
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
