package com.libraryseat.app.character;

import android.app.Activity;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.core.content.ContextCompat;

import com.libraryseat.app.R;

import java.util.Random;

/**
 * 체크인 성공 연출 (듀오링고처럼 한 번만 재생):
 * 1) 강아지가 통 튀어 들어오고 → 2) 화면 쪽으로 성큼 다가와 → 3) "쪽!" 하고 하트가 터진 뒤 → 4) onDone (다음 화면으로 쉭).
 *
 * 화면 위에 덮개(FrameLayout)를 코드로 만들어 얹으므로 레이아웃 파일은 필요 없다. 화면을 누르면 바로 끝난다.
 * 그림은 Mascot 규칙 그대로(Scene.CHECKIN): drawable에 character_checkin(.png/.webp)을 넣으면 그 그림을 쓴다.
 */
public final class CheckInCelebration {

    /** 각 단계 길이 (ms) */
    private static final long FADE_IN = 180;
    private static final long JUMP_IN = 420;
    private static final long APPROACH = 480;
    private static final long KISS = 700;
    /** 강아지 얼굴이 그림의 어디쯤에 있는지 (위에서부터 비율): 다가올 때 얼굴을 기준으로 커진다 */
    private static final float FACE_Y = 0.32f;

    private CheckInCelebration() {
    }

    /**
     * @param caption 아래에 보여줄 한 줄 (예: "A-01 · 16:54까지")
     * @param onDone  연출이 끝나면 (또는 화면을 누르면) 한 번 호출
     */
    public static void play(Activity activity, @DrawableRes int image, String caption, Runnable onDone) {
        ViewGroup root = activity.findViewById(android.R.id.content);
        float dp = activity.getResources().getDisplayMetrics().density;

        FrameLayout overlay = new FrameLayout(activity);
        overlay.setBackgroundColor(ContextCompat.getColor(activity, R.color.app_bg));
        overlay.setClickable(true);
        overlay.setAlpha(0f);
        root.addView(overlay, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // 강아지
        int size = Math.round(Math.min(root.getWidth(), root.getHeight()) * 0.72f);
        MotionView dog = new MotionView(activity, null);
        dog.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        dog.play(image);
        dog.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        overlay.addView(dog, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));

        // 하트가 터지는 자리 (강아지 위에 겹침)
        FrameLayout burst = new FrameLayout(activity);
        overlay.addView(burst, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        TextView kiss = text(activity, activity.getString(R.string.celebrate_kiss), 64, R.color.kiss);
        kiss.setAlpha(0f);
        FrameLayout.LayoutParams kissLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        kissLp.topMargin = Math.round(-size * 0.42f);
        overlay.addView(kiss, kissLp);

        TextView captionView = text(activity, caption, 20, R.color.text_main);
        captionView.setAlpha(0f);
        FrameLayout.LayoutParams capLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        capLp.bottomMargin = Math.round(72 * dp);
        overlay.addView(captionView, capLp);

        // 화면을 누르면 바로 끝
        boolean[] done = {false};
        Runnable finish = () -> {
            if (done[0]) return;
            done[0] = true;
            onDone.run();
        };
        overlay.setOnClickListener(v -> finish.run());

        // 1) 덮개가 나타나고 강아지가 아래에서 통 튀어 들어온다
        overlay.animate().alpha(1f).setDuration(FADE_IN).start();
        dog.setPivotX(size / 2f);
        dog.setPivotY(size * FACE_Y);
        dog.setScaleX(0.4f);
        dog.setScaleY(0.4f);
        dog.setTranslationY(size * 0.6f);
        dog.setAlpha(0f);
        dog.animate().scaleX(1f).scaleY(1f).translationY(0f).alpha(1f)
                .setStartDelay(FADE_IN).setDuration(JUMP_IN)
                .setInterpolator(new OvershootInterpolator(1.6f))
                .withEndAction(() ->
                        // 2) 화면 쪽으로 성큼 다가온다 (얼굴이 화면을 가득 채우게)
                        dog.animate().scaleX(2.5f).scaleY(2.5f).translationY(size * 0.12f)
                                .setStartDelay(120).setDuration(APPROACH)
                                .setInterpolator(new AccelerateInterpolator(1.4f))
                                .withEndAction(() -> kiss(dog, kiss, burst, captionView, dp, finish))
                                .start())
                .start();
    }

    /** 3) 쪽! 화면에 닿듯 한 번 눌렸다 튕기고, 하트가 사방으로 터진다 */
    private static void kiss(MotionView dog, TextView kiss, FrameLayout burst, TextView caption,
                             float dp, Runnable finish) {
        dog.animate().scaleX(2.38f).scaleY(2.62f).setStartDelay(0).setDuration(90)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> dog.animate().scaleX(2.5f).scaleY(2.5f).setDuration(160)
                        .setInterpolator(new OvershootInterpolator(3f)).withEndAction(null).start())
                .start();

        kiss.setScaleX(0.2f);
        kiss.setScaleY(0.2f);
        kiss.setRotation(-14f);
        kiss.animate().alpha(1f).scaleX(1f).scaleY(1f).rotation(-8f).setDuration(260)
                .setInterpolator(new OvershootInterpolator(2.5f)).start();

        caption.setTranslationY(16 * dp);
        caption.animate().alpha(1f).translationY(0f).setStartDelay(120).setDuration(300).start();

        Random random = new Random();
        int count = 10;
        for (int i = 0; i < count; i++) {
            TextView heart = text(burst.getContext(), "♥", 22 + random.nextInt(18), R.color.kiss);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
            lp.topMargin = Math.round(-60 * dp);
            burst.addView(heart, lp);
            double angle = 2 * Math.PI * i / count + random.nextDouble() * 0.4;
            float distance = (130 + random.nextInt(90)) * dp;
            heart.setScaleX(0.3f);
            heart.setScaleY(0.3f);
            heart.animate()
                    .translationX((float) Math.cos(angle) * distance)
                    .translationY((float) Math.sin(angle) * distance - 40 * dp)
                    .scaleX(1f).scaleY(1f).rotation(random.nextInt(60) - 30)
                    .setDuration(KISS).setInterpolator(new DecelerateInterpolator(1.6f))
                    .withEndAction(() -> heart.animate().alpha(0f).setDuration(200).start())
                    .start();
        }

        // 4) 잠깐 머문 뒤 다음 화면으로
        burst.postDelayed(finish, KISS + 250);
    }

    private static TextView text(android.content.Context ctx, String s, int sp, int colorRes) {
        TextView tv = new TextView(ctx);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(ContextCompat.getColor(ctx, colorRes));
        tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        tv.setShadowLayer(0, 0, 0, Color.TRANSPARENT);
        tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return tv;
    }
}
