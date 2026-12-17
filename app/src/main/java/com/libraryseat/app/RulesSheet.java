package com.libraryseat.app;

import android.content.Context;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.libraryseat.app.data.UserRepository;

final class RulesSheet {
    private RulesSheet() {}

    static void show(Context context) {
        BottomSheetDialog sheet = new BottomSheetDialog(context);
        NestedScrollView scroll = new NestedScrollView(context);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(24 * context.getResources().getDisplayMetrics().density);
        body.setPadding(pad, pad, pad, pad);
        scroll.addView(body);
        line(body, context.getString(R.string.profile_rules), 22, 0, true);
        section(body, R.string.rule_seat, context.getString(R.string.rule_seat_body));
        section(body, R.string.rule_away, context.getString(R.string.rule_away_body,
                TimeFormat.elapsed(context, AppConfig.RETURN_LIMIT_MS)));
        section(body, R.string.rule_over, context.getString(R.string.rule_over_body,
                TimeFormat.elapsed(context, AppConfig.EXTEND_WINDOW_MS),
                TimeFormat.elapsed(context, AppConfig.OVERTIME_LIMIT_MS)));
        section(body, R.string.rule_credit, context.getString(R.string.rule_credit_body));
        section(body, R.string.rule_limit, context.getString(R.string.rule_limit_body,
                AppConfig.VIOLATIONS_PER_SUSPENSION, TimeFormat.remaining(context, AppConfig.SUSPENSION_UNIT_MS)));
        for (int i = 1; i <= 3; i++) {
            int count = i * AppConfig.VIOLATIONS_PER_SUSPENSION;
            line(body, context.getString(R.string.rule_limit_step, count,
                    TimeFormat.remaining(context, UserRepository.suspensionFor(count))), 14, 8, true);
        }
        Button done = new com.google.android.material.button.MaterialButton(context);
        done.setText(R.string.rules_done);
        done.setOnClickListener(v -> sheet.dismiss());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = pad;
        body.addView(done, lp);
        sheet.setContentView(scroll);
        sheet.setOnShowListener(d -> sheet.getBehavior().setState(
                com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED));
        sheet.show();
    }

    private static void section(LinearLayout body, int label, String text) {
        line(body, body.getContext().getString(label), 17, 22, true);
        line(body, text, 15, 6, false);
    }

    private static void line(LinearLayout body, String text, int size, int margin, boolean bold) {
        TextView view = new TextView(body.getContext());
        view.setText(text);
        view.setTextSize(size);
        view.setPadding(0, Math.round(margin * view.getResources().getDisplayMetrics().density), 0, 0);
        view.setLineSpacing(0, 1.24f);
        view.setTextColor(body.getContext().getColor(bold ? R.color.brand : R.color.text_sub));
        if (bold) view.setTypeface(view.getResources().getFont(R.font.pretendard), Typeface.BOLD);
        body.addView(view);
    }
}
