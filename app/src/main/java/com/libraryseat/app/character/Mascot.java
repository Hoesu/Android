package com.libraryseat.app.character;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;

import com.libraryseat.app.R;
import com.libraryseat.app.AppConfig;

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
 *     3) 상황별 정적 그림 또는 모드 기본 그림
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
        if (Speech.urgent(scene)) return "char_" + scene.key;
        String specific = "char_" + scene.key + "_" + mood.key;
        if (find(ctx, specific, "array") != 0) return specific;
        return "char_" + scene.key;
    }

    /** 이 상황·모드에 쓸 그림 이름 */
    public static String imageName(Context ctx, CharacterMood mood, Scene scene) {
        return ctx.getResources().getResourceEntryName(image(ctx, mood, scene));
    }

    @DrawableRes
    public static int image(Context ctx, CharacterMood mood, Scene scene) {
        return image(ctx, mood, scene, 0, scene == Scene.RANK_TOP ? 2 : 0);
    }

    @DrawableRes
    public static int image(Context ctx, CharacterMood mood, Scene scene, long elapsed, int rank) {
        if (Speech.urgent(scene)) return R.drawable.chi_rage;
        // 이용 정지 홈 · NFC 이용 거부: 교도관 치와와 (기존 character_suspended보다 먼저)
        if (scene == Scene.HOME_SUSPENDED || scene == Scene.SUSPENDED) return R.drawable.chi_guard;
        String key = "character_" + scene.key;
        int id = find(ctx, key + "_" + mood.key, "drawable");
        if (id == 0) id = find(ctx, key, "drawable");
        return id != 0 ? id : fallbackImage(mood, scene, elapsed, rank);
    }

    @DrawableRes
    static int fallbackImage(CharacterMood mood, Scene scene, long elapsed, int rank) {
        switch (scene) {
            case WELCOME: case CHECKIN: case COME_BACK: return R.drawable.chi_joy;
            case CHECK_OUT: return R.drawable.chi_gratitude;
            case EXTEND: case RANK_NORMAL: return R.drawable.chi_applause;
            case RANK_TOP:
                if (rank == 1) return R.drawable.chi_rank_gold;
                if (rank == 3) return R.drawable.chi_rank_bronze;
                return R.drawable.chi_rank_silver;
            case MORNING: case SUSPENDED: case HOME_SUSPENDED: case IDLE_SUSPENDED:
                return R.drawable.chi_suspended;
            case GO_OUT: case HOME_OUT: case IDLE_OUT:
                if (elapsed >= AppConfig.OUT_ALERT_TIMES[2]) return R.drawable.chi_howl;
                if (elapsed >= AppConfig.OUT_ALERT_TIMES[1]) return R.drawable.chi_sad;
                return R.drawable.chi_waiting;
            case SEAT_TAKEN: case ALREADY_HAVE_SEAT: case ERROR: return R.drawable.chi_shocked;
            case HOME_USING: case IDLE_USING:
                if (mood == CharacterMood.ANGEL) return R.drawable.chi_peace;
                return mood.image;
            default: return mood.image;
        }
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
        if (scene == Scene.RANK_TOP && formatArgs.length > 0) {
            String rank = String.valueOf(formatArgs[0]);
            int id = "1".equals(rank) ? R.array.char_rank_first
                    : "3".equals(rank) ? R.array.char_rank_third : R.array.char_rank_top;
            String[] lines = ctx.getResources().getStringArray(id);
            return fill(lines[RANDOM.nextInt(lines.length)], formatArgs);
        }
        return fill(pick(ctx, mood, scene), formatArgs);
    }

    // ===== 화면에 표시 =====

    /** 캐릭터 영역(view_character.xml)에 상황·모드에 맞는 그림과 대사를 표시한다 */
    public static void show(ViewCharacterBinding view, CharacterMood mood, Scene scene,
                            Object... formatArgs) {
        Context ctx = view.getRoot().getContext();
        int rank = scene == Scene.RANK_TOP && formatArgs.length > 0 && formatArgs[0] instanceof Number
                ? ((Number) formatArgs[0]).intValue() : 0;
        apply(view.getRoot(), view.ivCharacter, view.tvLine, null, scene, mood,
                image(ctx, mood, scene, 0, rank), line(ctx, mood, scene, formatArgs));
    }

    /** 대사를 직접 정해서 표시 (이미 골라 둔 대사를 다시 쓸 때) */
    public static void showLine(ViewCharacterBinding view, CharacterMood mood, Scene scene, String line) {
        showLine(view, mood, scene, line, 0);
    }

    public static void showLine(ViewCharacterBinding view, CharacterMood mood, Scene scene,
                                String line, long elapsed) {
        int rank = scene == Scene.RANK_TOP ? 2 : 0;
        apply(view.getRoot(), view.ivCharacter, view.tvLine, null, scene, mood,
                image(view.getRoot().getContext(), mood, scene, elapsed, rank), line);
    }

    /** 큰 캐릭터 영역(view_character_large.xml: 말풍선 + 큰 그림)에 표시 */
    public static void show(ViewCharacterLargeBinding view, CharacterMood mood, Scene scene,
                            Object... formatArgs) {
        Context ctx = view.getRoot().getContext();
        int pose = view.ivCharacter.pose(scene, mood, image(ctx, mood, scene));
        apply(view.getRoot(), view.ivCharacter, view.tvLine, view.ivTail, scene, mood, pose,
                line(ctx, mood, scene, formatArgs));
    }

    /** NFC 선택 화면의 표정만 바꾼다. 좌석 상태와 성공 판정은 그대로 둔다. */
    public static void showRelief(ViewCharacterLargeBinding view, CharacterMood mood) {
        int line;
        switch (mood) {
            case SUSPICIOUS: line = R.string.relief_suspicious; break;
            case NAGGING: line = R.string.relief_nagging; break;
            case DEVIL: line = R.string.relief_devil; break;
            default: line = R.string.relief_angel;
        }
        apply(view.getRoot(), view.ivCharacter, view.tvLine, view.ivTail, Scene.CHOOSE_ACTION,
                mood, R.drawable.chi_peace, view.getRoot().getContext().getString(line));
    }

    /** 그림과 대사를 넣고, 악마 모드면 말풍선을 붉은색으로 (윤지현 시안) */
    private static void apply(View root, ImageView iv, TextView tv, @Nullable ImageView tail, Scene scene,
                              CharacterMood mood, @DrawableRes int image, String line) {
        root.setVisibility(View.VISIBLE);
        iv.setImageResource(image);
        CharacterMotion.forScene(iv, scene);
        Speech.show(tv, mood, scene, line);
        if (tail != null) Speech.styleTail(tail, mood, scene);
    }
}
