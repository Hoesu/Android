package com.libraryseat.app;

import android.view.View;

import com.libraryseat.app.data.MyStatus;
import com.libraryseat.app.databinding.ViewStatusCardBinding;

/** 닉네임과 학번 */
public final class StatusCard {

    private StatusCard() {
    }

    public static void bind(ViewStatusCardBinding b, MyStatus s) {
        boolean hasNick = !s.nickname.isEmpty();
        String name = hasNick ? s.nickname : s.studentId;
        b.tvMyName.setText(name);
        b.tvStudentId.setText(s.studentId);
        b.tvStudentId.setVisibility(hasNick ? View.VISIBLE : View.GONE);
    }
}
