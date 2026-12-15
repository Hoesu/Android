package com.libraryseat.app.character;

import android.content.Context;
import android.view.View;

import androidx.annotation.ArrayRes;

import com.libraryseat.app.databinding.ViewCharacterBinding;

import java.util.Random;

/**
 * 화면에 캐릭터(이미지 + 말풍선)를 표시하는 도우미.
 * 대사는 res/values/character.xml의 string-array에서 무작위로 하나를 고른다.
 * (같은 상황에서도 매번 다른 말을 하게 하려면 배열에 대사를 여러 줄 넣으면 된다)
 */
public final class Mascot {

    private static final Random RANDOM = new Random();

    private Mascot() {
    }

    /** 대사 배열에서 하나를 무작위로 고른다 (빈칸 채우기 전 원본) */
    public static String pick(Context ctx, @ArrayRes int lines) {
        String[] all = ctx.getResources().getStringArray(lines);
        return all.length == 0 ? "" : all[RANDOM.nextInt(all.length)];
    }

    /** 대사 원본의 %1$s 등에 값을 채워 넣는다 */
    public static String fill(String template, Object... formatArgs) {
        return formatArgs.length == 0 ? template : String.format(template, formatArgs);
    }

    /** 대사 배열에서 하나를 무작위로 골라 빈칸까지 채운다 */
    public static String line(Context ctx, @ArrayRes int lines, Object... formatArgs) {
        return fill(pick(ctx, lines), formatArgs);
    }

    /** 캐릭터 영역(view_character.xml)에 기분에 맞는 이미지와 대사를 표시한다 */
    public static void show(ViewCharacterBinding view, CharacterMood mood, String line) {
        view.getRoot().setVisibility(View.VISIBLE);
        view.ivCharacter.setImageResource(mood.image);
        view.tvLine.setText(line);
    }

    public static void show(ViewCharacterBinding view, CharacterMood mood, @ArrayRes int lines,
                            Object... formatArgs) {
        show(view, mood, line(view.getRoot().getContext(), lines, formatArgs));
    }
}
