package com.libraryseat.app;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.data.DemoAccount;

import java.util.Random;

/**
 * 사건 한 건에 대한 용서 요청 상태 (확률형 용서).
 *
 * - 사건 번호는 재판과 같은 위반 사건 ID(이용 기록 키)를 쓴다.
 * - 최초 요청 때의 캐릭터 성격으로 시도별 성공 확률을 고정하고, 사건당 최대 3회 (3회째는 무조건 성공).
 * - 휴대폰(SharedPreferences)에만 저장한다. 위반 횟수·정지 기간·캐릭터 성격 판정에는 아무 영향이 없다.
 * - 체험 계정은 DemoAccount 메모리에만 저장한다.
 * - 나중에 전과 기록 화면에서도 load() → plead()로 같은 사건의 용서 요청을 이어 갈 수 있다.
 *
 * 시도 횟수·확률·성격 이름은 화면에 절대 표시하지 않는다.
 */
public final class Forgiveness {
    private static final String PREFS = "forgiveness";
    static final int MAX_ATTEMPTS = 3;

    /**
     * 성격별 시도 1·2·3회째 성공 확률(%). 첫 요청은 성격과 상관없이 95% 확률로 거절한다.
     * 천사 5/95/100, 의심 5/75/100, 잔소리 5/50/100, 악마 5/30/100
     */
    private static int chance(CharacterMood mood, int attempt) {
        int[] table;
        switch (mood) {
            case SUSPICIOUS: table = new int[]{5, 75, 100}; break;
            case NAGGING: table = new int[]{5, 50, 100}; break;
            case DEVIL: table = new int[]{5, 30, 100}; break;
            default: table = new int[]{5, 95, 100}; break;
        }
        return table[Math.min(attempt, MAX_ATTEMPTS - 1)];
    }

    public enum Result { REJECTED, FORGIVEN, SAVE_FAILED }

    private final String studentId;
    private final String key;
    @Nullable private final DemoAccount demo;
    /** 최초 요청 때 고정한 성격 (아직 요청 전이면 null) */
    @Nullable private CharacterMood mood;
    private int attempts;
    private boolean forgiven;

    private Forgiveness(String studentId, String key, @Nullable DemoAccount demo) {
        this.studentId = studentId;
        this.key = key;
        this.demo = demo;
    }

    /** 저장된 상태를 읽는다. 저장값 형식: "성격|시도 횟수|성공 여부" */
    public static Forgiveness load(Context ctx, String studentId, String key, @Nullable DemoAccount demo) {
        Forgiveness f = new Forgiveness(studentId, key, demo);
        String saved = demo != null ? demo.pleas.get(key) : prefs(ctx).getString(prefKey(studentId, key), null);
        if (saved != null) {
            String[] parts = saved.split("\\|");
            try {
                f.mood = CharacterMood.valueOf(parts[0]);
                f.attempts = Integer.parseInt(parts[1]);
                f.forgiven = Boolean.parseBoolean(parts[2]);
            } catch (RuntimeException e) {
                f.mood = null; // 깨진 값이면 처음 상태로 본다
                f.attempts = 0;
                f.forgiven = false;
            }
        }
        return f;
    }

    public boolean forgiven() {
        return forgiven;
    }

    /**
     * 용서를 한 번 요청한다. 결과를 먼저 저장하고, 저장에 성공했을 때만 상태를 바꾼다.
     *
     * @param current 지금 캐릭터 성격 (이 사건의 첫 요청일 때만 기준으로 고정된다)
     */
    public Result plead(Context ctx, CharacterMood current, Random random) {
        if (forgiven) return Result.FORGIVEN;
        CharacterMood fixed = mood != null ? mood : current;
        int next = attempts + 1;
        boolean success = next >= MAX_ATTEMPTS || random.nextInt(100) < chance(fixed, attempts);
        String value = fixed.name() + "|" + next + "|" + success;
        if (demo != null) {
            demo.pleas.put(key, value);
        } else if (!prefs(ctx).edit().putString(prefKey(studentId, key), value).commit()) {
            // commit()은 디스크에 쓴 결과를 돌려준다. 실패하면 아무것도 바뀌지 않은 것으로 처리
            return Result.SAVE_FAILED;
        }
        mood = fixed;
        attempts = next;
        forgiven = success;
        return success ? Result.FORGIVEN : Result.REJECTED;
    }

    private static String prefKey(String studentId, String key) {
        return studentId + "/" + key;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
