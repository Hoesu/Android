package com.libraryseat.app.character;

import android.view.View;
import android.view.animation.OvershootInterpolator;

import com.libraryseat.app.R;
import com.libraryseat.app.databinding.ViewCharacterLargeBinding;

/**
 * 큰 캐릭터 영역(NFC 태그 화면)의 말풍선 연출.
 * 대사가 나올 때마다 말풍선이 꼬리 쪽에서 "툭" 튀어나온다. 강아지 그림은 움직이지 않는다.
 */
public final class CharacterReaction {

    private CharacterReaction() {
    }

    /** 말풍선과 강아지가 한 덩어리로 보이게: 강아지는 말풍선 아래 남는 높이만큼만 (처음 한 번 연결) */
    static void fit(ViewCharacterLargeBinding v) {
        View root = v.getRoot();
        if (root.getTag(R.id.tag_reaction_fit) != null) return;
        root.setTag(R.id.tag_reaction_fit, Boolean.TRUE);
        root.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            int avail = (b - t) - root.getPaddingTop() - root.getPaddingBottom()
                    - v.tvLine.getHeight() - v.ivTail.getHeight();
            if (avail > 0 && v.ivCharacter.getMaxHeight() != avail) {
                v.ivCharacter.setMaxHeight(avail);
                v.ivCharacter.post(v.ivCharacter::requestLayout);
            }
        });
    }

    /** 대사가 바뀔 때 한 번 재생 */
    static void play(ViewCharacterLargeBinding v) {
        View bubble = v.tvLine;
        View tail = v.ivTail;
        // 크기가 정해진 뒤에 기준점(아래 가운데)을 잡는다
        v.getRoot().post(() -> {
            bubble.setPivotX(bubble.getWidth() / 2f);
            bubble.setPivotY(bubble.getHeight());
            bubble.setScaleX(0.4f);
            bubble.setScaleY(0.4f);
            bubble.setAlpha(0f);
            bubble.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(320)
                    .setInterpolator(new OvershootInterpolator(2.4f)).start();
            tail.setAlpha(0f);
            tail.animate().alpha(1f).setStartDelay(140).setDuration(160).start();
        });
    }
}
