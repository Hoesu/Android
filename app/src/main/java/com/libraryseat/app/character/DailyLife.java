package com.libraryseat.app.character;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.libraryseat.app.AppConfig;
import com.libraryseat.app.R;
import com.libraryseat.app.data.DemoAccount;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 홈 치와와의 일상 행동 (독서·낮잠·커피·간식·휴대폰·기지개·물 주기 + 기존 기본 자세).
 *
 * - 30분(AppConfig.DAILY_ACTION_MS)마다 직전 행동을 빼고 무작위로 바꾼다.
 * - 고른 행동과 시각은 휴대폰(SharedPreferences)에만 저장한다. 앱을 다시 켜도 유지되고, Firebase에는 쓰지 않는다.
 * - 백그라운드 작업은 없다. 홈을 그릴 때 지난 시간을 확인해서 바꾼다.
 * - 체험 계정은 DemoAccount 메모리에만 저장해서 실제 사용자의 선택에 영향을 주지 않는다.
 * - 외출·자리 비움·시간 초과·정지처럼 따로 보여 줄 상황에는 쓰지 않는다 (applies()).
 */
public final class DailyLife {
    private static final String PREFS = "daily_life";

    /**
     * 행동별 이미지·대사·배치. 여기 숫자만 고치면 배치가 바뀐다.
     *
     * 배치는 열람실 배경(bg_library, 1086×1448) 좌표 기준 비율이다. 배경은 바닥에 맞춰 놓이므로
     * 휴대폰 화면 비율이 달라도 바닥·책장 위치와 캐릭터의 관계가 유지된다.
     * - x: 캐릭터 몸 중심의 가로 위치 (0 왼쪽 ~ 1 오른쪽)
     * - feet: 발끝(그림의 실제 아랫선)이 닿는 세로 위치. 바닥선은 약 0.70, 맨 아래가 1.0
     * - width: 캐릭터 크기. 1 = 기존 기본 자세와 같은 크기 (모든 PNG가 같은 비율로 그려져 있어 강아지 크기가 맞는다)
     * - l, t, r, b: PNG 안에서 실제로 그려진 부분 (1024px 기준). 투명 여백 때문에 떠 보이지 않게 쓴다
     *
     * 이미지가 없으면 fallback(기존 캐릭터 이미지)을 임시로 쓴다.
     */
    public enum Action {
        BASE(null, 0, 0, 0, 0, 0, 0, 0, 0, 0),                                // 기존 기본 자세 (기존 배치)
        READING("character_home_using", R.drawable.character_home_using, R.string.daily_reading,
                .42f, .80f, 1f, 230, 27, 794, 912),                             // 책장 옆 책상
        SLEEPING("chi_sleeping", R.drawable.chi_peace, R.string.daily_sleeping,
                .70f, .97f, 1f, 102, 316, 868, 735),                            // 바닥 오른쪽 구석
        COFFEE("chi_coffee", R.drawable.chi_gratitude, R.string.daily_coffee,
                .70f, .92f, 1f, 189, 84, 869, 918),                             // 오른쪽 중하단
        SNACK("chi_snack", R.drawable.chi_joy, R.string.daily_snack,
                .42f, .97f, 1f, 181, 106, 842, 915),                            // 바닥 왼쪽 (책장 앞)
        PHONE("chi_phone", R.drawable.chi_suspicious, R.string.daily_phone,
                .56f, .97f, 1f, 106, 239, 938, 773),                            // 가운데에서 살짝 오른쪽
        STRETCH("chi_stretch", R.drawable.chi_applause, R.string.daily_stretch,
                .52f, .95f, 1f, 52, 269, 958, 752),                             // 넓은 바닥 가운데
        WATERING("chi_watering", R.drawable.chi_waiting, R.string.daily_watering,
                .74f, .92f, 1f, 151, 120, 784, 908);                            // 오른쪽 구석

        @Nullable final String file;
        @DrawableRes final int fallback;
        @StringRes final int line;
        final float x, feet, width;
        final int l, t, r, b;

        Action(@Nullable String file, @DrawableRes int fallback, @StringRes int line,
               float x, float feet, float width, int l, int t, int r, int b) {
            this.file = file;
            this.fallback = fallback;
            this.line = line;
            this.x = x;
            this.feet = feet;
            this.width = width;
            this.l = l;
            this.t = t;
            this.r = r;
            this.b = b;
        }
    }

    private static final Random RANDOM = new Random();

    private DailyLife() {
    }

    /** 일상 행동을 보여 줄 상황인지 (좌석 없음 / 정상 이용 중). 그 외 특수 상황은 기존 표현 우선 */
    public static boolean applies(Scene home) {
        return home == Scene.HOME_NO_SEAT || home == Scene.HOME_USING;
    }

    /**
     * 지금 보여 줄 행동. 마지막 선택에서 30분이 지났으면 직전 행동을 빼고 새로 고른다.
     * @param baseIsReading 기존 기본 자세가 독서 이미지와 같은 상황이면 true (독서를 따로 뽑지 않는다)
     */
    public static Action current(Context ctx, String studentId, @Nullable DemoAccount demo,
                                 boolean baseIsReading, long now) {
        String saved = demo != null ? demo.dailyAction : prefs(ctx).getString("action_" + studentId, null);
        long at = demo != null ? demo.dailyPickedAt : prefs(ctx).getLong("at_" + studentId, 0);
        Action last = parse(saved);
        // 시계가 거꾸로 간 경우(now < at)도 새로 고른다
        if (last != null && now >= at && now - at < AppConfig.DAILY_ACTION_MS) return last;
        Action next = pick(last, baseIsReading);
        save(ctx, studentId, demo, next, now);
        return next;
    }

    /** 체험 계정 테스트: 30분을 기다리지 않고 바로 바꾼다 (target이 null이면 무작위) */
    public static void force(DemoAccount demo, @Nullable Action target, boolean baseIsReading, long now) {
        Action next = target != null ? target : pick(parse(demo.dailyAction), baseIsReading);
        demo.dailyAction = next.name();
        demo.dailyPickedAt = now;
    }

    /** 기존 기본 자세 + 일상 행동 7종을 같은 확률로. 직전 행동은 제외 */
    static Action pick(@Nullable Action previous, boolean baseIsReading) {
        List<Action> candidates = new ArrayList<>();
        for (Action a : Action.values()) {
            if (a == previous) continue;
            // 기본 자세가 곧 독서 그림이면 같은 그림이 두 번 뽑힐 확률을 갖지 않게 독서를 뺀다
            if (baseIsReading && a == Action.READING) continue;
            if (baseIsReading && previous == Action.READING && a == Action.BASE) continue;
            candidates.add(a);
        }
        return candidates.get(RANDOM.nextInt(candidates.size()));
    }

    /** 행동 그림. 기본 자세면 기존 상황·성격별 그림 그대로 */
    @DrawableRes
    public static int image(Context ctx, Action action, @DrawableRes int baseImage) {
        if (action == Action.BASE || action.file == null) return baseImage;
        int id = ctx.getResources().getIdentifier(action.file, "drawable", ctx.getPackageName());
        return id != 0 ? id : action.fallback;
    }

    /**
     * 말풍선 대사. 기본 자세는 기존 대사, 일상 행동이면 천사·의심은 행동 대사, 잔소리·악마는 기존 대사
     */
    public static String line(Context ctx, Action action, CharacterMood mood, String baseLine) {
        if (action == Action.BASE) return baseLine;
        if (mood == CharacterMood.ANGEL || mood == CharacterMood.SUSPICIOUS) return ctx.getString(action.line);
        return baseLine;
    }

    /** 공통 열람실 배경. 아직 없으면 0 (카드의 기존 네이비 배경을 그대로 쓴다) */
    @DrawableRes
    public static int room(Context ctx) {
        return ctx.getResources().getIdentifier("bg_library", "drawable", ctx.getPackageName());
    }

    /** 홈 말풍선 꼬리 색 (말풍선과 같은 색) */
    public static ColorStateList tailTint(CharacterMood mood, Scene scene) {
        return Speech.tint(mood, scene);
    }

    @Nullable
    private static Action parse(@Nullable String name) {
        if (name == null) return null;
        try {
            return Action.valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void save(Context ctx, String studentId, @Nullable DemoAccount demo, Action action, long now) {
        if (demo != null) {
            demo.dailyAction = action.name();
            demo.dailyPickedAt = now;
            return;
        }
        prefs(ctx).edit().putString("action_" + studentId, action.name()).putLong("at_" + studentId, now).apply();
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
