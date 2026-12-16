package com.libraryseat.app.character;

import androidx.annotation.ArrayRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;

import com.libraryseat.app.R;

/**
 * 캐릭터 모드 4단계와 모드별 이미지·평상시 대사 (기획서 v0.5, 4-7).
 *
 * 최근 5회 이용 중 위반으로 끝난 횟수로 정한다.
 *   0~1회 천사 / 2회 의심 / 3회 잔소리 / 4~5회 악마
 * 이용 정지 중이면 기록과 상관없이 무조건 악마.
 * 무단 자리 비움·시간 초과 중에는 모드는 그대로 두고, 화난 대사(char_idle_away 등)만 나온다.
 *
 * TODO(지현): 이미지는 res/drawable의 character_angel / suspicious / nagging / devil 파일을 같은 이름으로 교체.
 *             모드별 평상시 대사는 res/values/character.xml의 char_idle_no_seat_* / char_idle_using_*.
 *             판정 기준을 바꾸고 싶으면 of() 메서드만 고치면 된다.
 */
public enum CharacterMood {
    ANGEL(R.drawable.character_angel, R.string.mood_angel,
            R.array.char_idle_no_seat, R.array.char_idle_using),
    SUSPICIOUS(R.drawable.character_suspicious, R.string.mood_suspicious,
            R.array.char_idle_no_seat_suspicious, R.array.char_idle_using_suspicious),
    NAGGING(R.drawable.character_nagging, R.string.mood_nagging,
            R.array.char_idle_no_seat_nagging, R.array.char_idle_using_nagging),
    DEVIL(R.drawable.character_devil, R.string.mood_devil,
            R.array.char_idle_no_seat_devil, R.array.char_idle_using_devil);

    /** 모드 판정에 쓰는 최근 이용 횟수 */
    public static final int RECENT_COUNT = 5;

    @DrawableRes
    public final int image;
    /** 모드 이름 (천사 / 의심 / 잔소리 / 악마) */
    @StringRes
    public final int label;
    /** 좌석이 없을 때 / 사용 중일 때 평상시 대사 */
    @ArrayRes
    public final int idleNoSeatLines;
    @ArrayRes
    public final int idleUsingLines;

    CharacterMood(@DrawableRes int image, @StringRes int label,
                  @ArrayRes int idleNoSeatLines, @ArrayRes int idleUsingLines) {
        this.image = image;
        this.label = label;
        this.idleNoSeatLines = idleNoSeatLines;
        this.idleUsingLines = idleUsingLines;
    }

    /**
     * @param suspended        이용 정지 중인지 (정지 중이면 무조건 악마)
     * @param recentViolations 최근 5회 이용 중 위반으로 끝난 횟수
     */
    public static CharacterMood of(boolean suspended, int recentViolations) {
        if (suspended) return DEVIL;
        if (recentViolations <= 1) return ANGEL;
        if (recentViolations == 2) return SUSPICIOUS;
        if (recentViolations == 3) return NAGGING;
        return DEVIL;
    }
}
