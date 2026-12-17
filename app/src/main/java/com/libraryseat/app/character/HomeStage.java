package com.libraryseat.app.character;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.Matrix;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;

/**
 * 홈 캐릭터 카드 안의 '생활 공간'.
 * 배경(열람실)은 고정된 별도 이미지이고, 캐릭터만 행동별 위치·크기로 배치하고 움직인다.
 *
 * - 같은 그림·행동이면 다시 그리지 않는다 (Firebase 갱신·남은 시간 갱신으로 연출이 끊기지 않게)
 * - 행동이 바뀌면 부드럽게 페이드
 * - 평상시: 미세한 호흡 + 아주 작은 몸 흔들림. 낮잠: 느린 호흡 + 작은 z
 * - 화면이 안 보이면(pause) 애니메이션을 멈추고, 돌아오면(resume) 한 번만 다시 시작한다
 * 코드 기반 애니메이션(수업 범위 밖): ObjectAnimator로 크기·회전·투명도만 바꾼다. 이미지는 그대로다.
 */
public final class HomeStage {
    private static final long FADE_OUT_MS = 180;
    private static final long FADE_IN_MS = 320;

    private final FrameLayout stage;
    private final ImageView room;
    private final ImageView character;
    private final ImageView tail;
    private final TextView zzz;
    private final float dp;

    @Nullable private String shownKey;
    private DailyLife.Action placed = DailyLife.Action.BASE;
    private boolean daily;
    private boolean resumed;
    @Nullable private Animator idle;
    @Nullable private Animator snore;
    private int stageW, stageH;

    public HomeStage(FrameLayout stage, ImageView room, ImageView character, ImageView tail, TextView zzz) {
        this.stage = stage;
        this.room = room;
        this.character = character;
        this.tail = tail;
        this.zzz = zzz;
        dp = stage.getResources().getDisplayMetrics().density;
        stage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l == stageW && b - t == stageH) return;
            place();
            if (idle != null) restartIdle(); // 크기가 바뀌면 z 위치도 다시 잡는다
        });
    }

    /**
     * 홈을 그릴 때마다 부른다. 바뀐 것이 없으면 아무것도 하지 않는다.
     * @param roomRes 열람실 배경 (0이면 숨김 → 카드의 기존 배경)
     */
    public void show(@DrawableRes int image, DailyLife.Action action, boolean dailyScene,
                     @DrawableRes int roomRes, ColorStateList tailTint) {
        tail.setImageTintList(tailTint);
        if (roomRes != 0) room.setImageResource(roomRes);
        room.setVisibility(roomRes != 0 ? View.VISIBLE : View.GONE);

        String key = image + ":" + action + ":" + dailyScene;
        if (key.equals(shownKey)) return;
        boolean first = shownKey == null;
        shownKey = key;
        Runnable apply = () -> {
            character.setImageResource(image);
            placed = action;
            daily = dailyScene;
            place();
            restartIdle();
        };
        if (first) {
            apply.run();
            return;
        }
        // 행동 전환: 부드럽게 사라졌다가 새 자리에서 나타난다
        stopIdle();
        character.animate().cancel();
        character.animate().alpha(0f).setDuration(FADE_OUT_MS).withEndAction(() -> {
            apply.run();
            character.animate().alpha(1f).setDuration(FADE_IN_MS).start();
        }).start();
    }

    public void resume() {
        resumed = true;
        restartIdle();
    }

    public void pause() {
        resumed = false;
        stopIdle();
    }

    /** 배경 원본 크기 (bg_library.png). 배치 좌표의 기준 */
    private static final float ROOM_W = 1086f, ROOM_H = 1448f;
    private static final float SRC = 1024f;

    /**
     * 배경을 바닥(아래)에 맞춰 무대를 꽉 채우고, 캐릭터를 행동별 위치·크기로 놓는다.
     * 캐릭터는 실제로 그려진 부분이 무대 밖으로 나가지 않게 밀어 넣는다.
     */
    private void place() {
        stageW = stage.getWidth();
        stageH = stage.getHeight();
        if (stageW == 0 || stageH == 0) return;

        // 배경: 가로·세로 중 큰 쪽 배율로 채우고, 아래(바닥)에 맞춘다. 남는 위쪽 벽만 잘린다
        float s = Math.max(stageW / ROOM_W, stageH / ROOM_H);
        float roomX = (stageW - ROOM_W * s) / 2f;
        float roomY = stageH - ROOM_H * s;
        Matrix matrix = new Matrix();
        matrix.setScale(s, s);
        matrix.postTranslate(roomX, roomY);
        room.setImageMatrix(matrix);

        int size, left, top;
        float headX;
        if (placed == DailyLife.Action.BASE) {
            // 기존 기본 자세: 예전처럼 무대 가운데에 꽉 맞춘다
            size = Math.min(stageW, stageH);
            left = (stageW - size) / 2;
            top = (stageH - size) / 2;
            headX = left + size / 2f;
        } else {
            DailyLife.Action a = placed;
            // 기존 기본 자세와 같은 크기 기준 (행동마다 강아지 크기가 달라 보이지 않게)
            size = Math.round(Math.min(stageW, stageH) * a.width);
            float k = size / SRC;
            // 몸 중심을 x에, 실제 아랫선을 feet에 맞춘다
            left = Math.round(roomX + a.x * ROOM_W * s - (a.l + a.r) / 2f * k);
            top = Math.round(roomY + a.feet * ROOM_H * s - a.b * k);
            // 그려진 부분이 무대 밖으로 나가지 않게
            left = clamp(left, Math.round(-a.l * k), Math.round(stageW - a.r * k));
            top = clamp(top, Math.round(-a.t * k), Math.round(stageH - a.b * k));
            headX = left + (a.l + a.r) / 2f * k;
        }

        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) character.getLayoutParams();
        if (lp.width != size || lp.height != size || lp.leftMargin != left || lp.topMargin != top) {
            lp.width = size;
            lp.height = size;
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.leftMargin = left;
            lp.topMargin = top;
            lp.bottomMargin = 0;
            character.setLayoutParams(lp);
        }
        // 호흡은 발끝을 기준으로
        float k = size / SRC;
        character.setPivotX(size / 2f);
        character.setPivotY(placed == DailyLife.Action.BASE ? size : placed.b * k);

        // 말풍선 꼬리를 캐릭터 몸 중심 위쪽으로 (말풍선 모서리 안쪽에서만)
        int tailW = tail.getWidth() > 0 ? tail.getWidth() : Math.round(26 * dp);
        float margin = 24 * dp;
        tail.setTranslationX(Math.max(margin, Math.min(headX - tailW / 2f, stageW - tailW - margin)));

        // 낮잠 z는 머리 위 (낮잠 그림은 머리가 왼쪽)
        zzz.setTranslationX(left + size * .30f);
        zzz.setTranslationY(top + size * .24f);
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(v, Math.max(min, max)));
    }

    private void restartIdle() {
        stopIdle();
        if (!resumed || !daily) return;
        boolean sleeping = placed == DailyLife.Action.SLEEPING;
        // 미세한 호흡 (낮잠은 더 느리고 조금 깊게)
        ObjectAnimator breath = ObjectAnimator.ofPropertyValuesHolder(character,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, sleeping ? 1.015f : 1.01f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, sleeping ? 1.035f : 1.022f));
        breath.setDuration(sleeping ? 3200 : 1900);
        loop(breath);
        if (sleeping) {
            idle = breath;
            snore = snore();
        } else {
            // 가벼운 몸 움직임: 좌우로 아주 조금
            ObjectAnimator sway = ObjectAnimator.ofFloat(character, View.ROTATION, -1.2f, 1.2f);
            sway.setDuration(4200);
            loop(sway);
            AnimatorSet set = new AnimatorSet();
            set.playTogether(breath, sway);
            idle = set;
        }
        idle.start();
    }

    /** 작은 z 하나가 천천히 떠오르며 사라진다 (말풍선의 "Zzz..."와 겹쳐 보이지 않게 한 글자만) */
    private Animator snore() {
        zzz.setVisibility(View.VISIBLE);
        float startY = zzz.getTranslationY();
        ValueAnimator up = ValueAnimator.ofFloat(0f, 1f);
        up.setDuration(3000);
        up.setRepeatCount(ValueAnimator.INFINITE);
        up.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            zzz.setTranslationY(startY - t * 28 * dp);
            zzz.setAlpha(t < .3f ? t / .3f * .75f : .75f * (1 - (t - .3f) / .7f));
        });
        up.start();
        return up;
    }

    private void stopIdle() {
        if (idle != null) idle.cancel();
        if (snore != null) snore.cancel();
        idle = null;
        snore = null;
        zzz.setVisibility(View.GONE);
        character.setScaleX(1f);
        character.setScaleY(1f);
        character.setRotation(0f);
        if (stageW > 0) place(); // z 위치 원래대로
    }

    private static void loop(ValueAnimator animator) {
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setRepeatMode(ValueAnimator.REVERSE);
        animator.setInterpolator(new AccelerateDecelerateInterpolator());
    }
}
