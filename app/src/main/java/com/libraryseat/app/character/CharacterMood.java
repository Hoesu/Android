package com.libraryseat.app.character;

import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;

import com.libraryseat.app.R;

/**
 * 캐릭터 모드 4단계 (기획서 v0.5, 4-7).
 *
 * 최근 5회 이용 중 위반으로 끝난 횟수로 정한다.
 *   0~1회 천사 / 2회 의심 / 3회 잔소리 / 4~5회 악마
 * 이용 정지 중이면 기록과 상관없이 무조건 악마.
 * 모드 이름은 사용자 화면에 표시하지 않는다. (그림과 말투로만 드러난다)
 *
 * key는 리소스 이름에 쓰인다: 그림 character_{key}, 모드별 대사 char_{상황}_{key} (Mascot 참고)
 * TODO(지현): 판정 기준을 바꾸고 싶으면 of() 메서드만 고치면 된다.
 */
public enum CharacterMood {
    ANGEL("angel", R.drawable.character_angel, R.string.mood_angel),
    SUSPICIOUS("suspicious", R.drawable.character_suspicious, R.string.mood_suspicious),
    NAGGING("nagging", R.drawable.character_nagging, R.string.mood_nagging),
    DEVIL("devil", R.drawable.character_devil, R.string.mood_devil);

    /** 모드 판정에 쓰는 최근 이용 횟수 */
    public static final int RECENT_COUNT = 5;

    public final String key;
    /** 모드 기본 그림 (상황 전용 그림이 없을 때) */
    @DrawableRes
    public final int image;
    /** 모드 이름. 캐릭터 미리보기 화면(팀 확인용)에서만 쓴다 */
    @StringRes
    public final int label;

    CharacterMood(String key, @DrawableRes int image, @StringRes int label) {
        this.key = key;
        this.image = image;
        this.label = label;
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
