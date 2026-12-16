package com.libraryseat.app.character;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.libraryseat.app.R;

import com.libraryseat.app.databinding.ViewCharacterBinding;
import com.libraryseat.app.databinding.ViewCharacterLargeBinding;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * 화면에 캐릭터(그림 + 말풍선)를 표시하는 도우미.
 *
 * [그림·대사를 찾는 방법] 상황(Scene)과 모드(CharacterMood)로 리소스 이름을 만들어, 있는 것을 쓴다.
 *   대사 (res/values/character.xml의 string-array):
 *     1) char_{상황}_{모드}   예) char_checkin_devil   ← 그 모드에서만 다른 대사를 쓰고 싶을 때
 *     2) char_{상황}          예) char_checkin         ← 기본
 *   그림 (res/drawable):
 *     1) character_{상황}_{모드}   예) character_idle_away_devil
 *     2) character_{상황}          예) character_idle_away   ← 그 상황 전용 그림
 *     3) character_{모드}          예) character_devil       ← 기본 (모드 그림)
 * 그래서 파일만 추가하면 코드를 고치지 않아도 반영된다.
 *
 * 대사는 배열에서 무작위로 하나를 고르고, %1$s 같은 빈칸에 값을 채운다.
 */
public final class Mascot {

    private static final Random RANDOM = new Random();
    /** 이름 → 리소스 ID (찾은 결과를 기억해서 매번 찾지 않는다. 없으면 0) */
    private static final Map<String, Integer> CACHE = new HashMap<>();

    private Mascot() {
    }

    // ===== 리소스 찾기 =====

    /**
     * 이름으로 리소스 ID를 찾는다. 없으면 0.
     * getIdentifier는 보통 권장되지 않지만, 지현이 파일만 추가하면 바로 반영되게 하려고 일부러 사용한다.
     */
    @SuppressLint("DiscouragedApi")
    private static int find(Context ctx, String name, String type) {
        String cacheKey = type + "/" + name;
        Integer id = CACHE.get(cacheKey);
        if (id == null) {
            id = ctx.getResources().getIdentifier(name, type, ctx.getPackageName());
            CACHE.put(cacheKey, id);
        }
        return id;
    }

    /** 이 상황·모드에 쓸 대사 배열 이름 (미리보기 화면에서 어떤 항목이 쓰이는지 보여주는 용도) */
    public static String linesName(Context ctx, CharacterMood mood, Scene scene) {
        String specific = "char_" + scene.key + "_" + mood.key;
        if (find(ctx, specific, "array") != 0) return specific;
        return "char_" + scene.key;
    }

    /** 이 상황·모드에 쓸 그림 이름 */
    public static String imageName(Context ctx, CharacterMood mood, Scene scene) {
        String specific = "character_" + scene.key + "_" + mood.key;
        if (find(ctx, specific, "drawable") != 0) return specific;
        String sceneOnly = "character_" + scene.key;
        if (find(ctx, sceneOnly, "drawable") != 0) return sceneOnly;
        return "character_" + mood.key;
    }

    @DrawableRes
    public static int image(Context ctx, CharacterMood mood, Scene scene) {
        int id = find(ctx, imageName(ctx, mood, scene), "drawable");
        return id != 0 ? id : mood.image;
    }

    // ===== 대사 =====

    /** 대사 하나를 무작위로 고른다 (빈칸 채우기 전 원본). 대사가 없으면 빈 문자열 */
    public static String pick(Context ctx, CharacterMood mood, Scene scene) {
        int id = find(ctx, linesName(ctx, mood, scene), "array");
        if (id == 0) return "";
        String[] all = ctx.getResources().getStringArray(id);
        return all.length == 0 ? "" : all[RANDOM.nextInt(all.length)];
    }

    /**
     * 대사 원본의 %1$s 등에 값을 채워 넣는다.
     * 대사에 그 상황에서 쓸 수 없는 빈칸(예: 값이 하나뿐인데 %2$s)이 있어도 앱이 꺼지지 않도록, 그때는 원문을 그대로 쓴다.
     */
    public static String fill(String template, Object... formatArgs) {
        try {
            return String.format(template, formatArgs);
        } catch (java.util.IllegalFormatException e) {
            return template;
        }
    }

    /** 대사를 하나 골라 빈칸까지 채운다 (알림처럼 그림 없이 대사만 필요할 때) */
    public static String line(Context ctx, CharacterMood mood, Scene scene, Object... formatArgs) {
        return fill(pick(ctx, mood, scene), formatArgs);
    }

    // ===== 화면에 표시 =====

    /** 캐릭터 영역(view_character.xml)에 상황·모드에 맞는 그림과 대사를 표시한다 */
    public static void show(ViewCharacterBinding view, CharacterMood mood, Scene scene,
                            Object... formatArgs) {
        Context ctx = view.getRoot().getContext();
        showLine(view, mood, scene, line(ctx, mood, scene, formatArgs));
    }

    /** 대사를 직접 정해서 표시 (이미 골라 둔 대사를 다시 쓸 때) */
    public static void showLine(ViewCharacterBinding view, CharacterMood mood, Scene scene, String line) {
        apply(view.getRoot(), view.ivCharacter, view.tvLine, null, mood, scene, line);
    }

    /** 큰 캐릭터 영역(view_character_large.xml: 말풍선 + 큰 그림)에 표시 */
    public static void show(ViewCharacterLargeBinding view, CharacterMood mood, Scene scene,
                            Object... formatArgs) {
        Context ctx = view.getRoot().getContext();
        apply(view.getRoot(), view.ivCharacter, view.tvLine, view.ivTail, mood, scene,
                line(ctx, mood, scene, formatArgs));
    }

    /** 그림과 대사를 넣고, 악마 모드면 말풍선을 붉은색으로 (윤지현 시안) */
    private static void apply(View root, ImageView iv, TextView tv, @Nullable ImageView tail,
                              CharacterMood mood, Scene scene, String line) {
        Context ctx = root.getContext();
        root.setVisibility(View.VISIBLE);
        iv.setImageResource(image(ctx, mood, scene));
        tv.setText(line);

        boolean bad = mood == CharacterMood.DEVIL;
        ColorStateList bubble = bad ? ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.bubble_bad)) : null;
        tv.setBackgroundTintList(bubble);
        tv.setTextColor(ContextCompat.getColor(ctx, bad ? R.color.bubble_bad_text : R.color.bubble_text));
        if (tail != null) tail.setImageTintList(bubble);
    }
}
