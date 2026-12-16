package com.libraryseat.app.character;

import android.content.Context;

/**
 * 주기적으로 다시 그리는 화면에서 대사가 계속 바뀌지 않게 해 주는 도우미.
 * 같은 상황·모드가 이어지는 동안에는 처음 고른 대사를 유지하고(시간 숫자만 갱신),
 * 상황이나 모드가 바뀌면 새로 고른다.
 */
public class SceneLine {

    private String key = null;
    private String template = "";

    public String line(Context ctx, CharacterMood mood, Scene scene, Object... args) {
        String k = scene + ":" + mood;
        if (!k.equals(key)) {
            key = k;
            template = Mascot.pick(ctx, mood, scene);
        }
        return Mascot.fill(template, args);
    }
}
