package com.libraryseat.app.character;

import androidx.annotation.DrawableRes;

import com.libraryseat.app.R;
import com.libraryseat.app.data.SeatState;

/**
 * 캐릭터의 기분(천사/악마)과 이미지 (기획서 4-7).
 *
 * TODO(지현): 천사/악마 판정 규칙을 바꾸고 싶으면 of() 메서드만 고치면 된다.
 *             이미지는 res/drawable의 character_angel / character_devil 파일을 같은 이름으로 교체.
 */
public enum CharacterMood {
    ANGEL(R.drawable.character_angel),
    DEVIL(R.drawable.character_devil);

    @DrawableRes
    public final int image;

    CharacterMood(@DrawableRes int image) {
        this.image = image;
    }

    /**
     * 현재 판정 규칙: 이용 정지 중이거나, 지금 무단으로 자리를 비웠거나 사용 시간을 넘긴 상태면 악마. 그 외에는 천사.
     * (10단계에서 최근 이용 기록 기준 4단계 모드로 바뀔 예정)
     *
     * @param suspended 이용 정지 중인지
     * @param myState   내 좌석 상태 (좌석이 없으면 EMPTY)
     */
    public static CharacterMood of(boolean suspended, SeatState myState) {
        if (suspended || myState == SeatState.AWAY || myState == SeatState.OVERTIME) return DEVIL;
        return ANGEL;
    }
}
