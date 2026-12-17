package com.libraryseat.app.character;

import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import com.libraryseat.app.R;

/**
 * 정적 PNG를 그대로 쓰는 가벼운 등장 효과 (NFC 결과·랭킹).
 * 같은 장면에서 다시 그려도 반복 재생하지 않는다. 반복 효과(하트·반짝이 등)는 없다.
 */
public final class CharacterMotion {
    private CharacterMotion() {
    }

    /** NFC 장면별 효과: 체크인·퇴실·복귀는 가벼운 기쁨, 외출·연장은 자연스러운 등장 */
    static void forScene(View character, Scene scene) {
        Object last = character.getTag(R.id.motion_scene);
        character.setTag(R.id.motion_scene, scene);
        if (scene == last) return;
        switch (scene) {
            case CHECKIN: case CHECK_OUT: case COME_BACK: joy(character); break;
            case GO_OUT: case EXTEND: appear(character); break;
            default: break;
        }
    }

    /** 가벼운 기쁨: 살짝 커졌다가 제자리로 (발끝 기준) */
    public static void joy(View v) {
        v.animate().cancel();
        v.post(() -> {
            v.setPivotX(v.getWidth() / 2f);
            v.setPivotY(v.getHeight());
            v.setScaleX(.92f);
            v.setScaleY(.92f);
            v.animate().scaleX(1f).scaleY(1f).setDuration(420)
                    .setInterpolator(new OvershootInterpolator(2.2f)).start();
        });
    }

    /** 자연스러운 등장: 아래에서 살짝 올라오며 나타난다 */
    static void appear(View v) {
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(16 * v.getResources().getDisplayMetrics().density);
        v.animate().alpha(1f).translationY(0f).setDuration(360)
                .setInterpolator(new DecelerateInterpolator()).start();
    }
}
