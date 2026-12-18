package com.libraryseat.app.character;

import com.libraryseat.app.R;

import java.util.EnumMap;
import java.util.Random;

/** NFC 화면을 다시 열면 같은 상황의 직전 그림을 제외하고 고른다. */
final class TagPoses {
    private final EnumMap<Scene, Integer> previous = new EnumMap<>(Scene.class);
    private final Random random = new Random();

    int pick(Scene scene, CharacterMood mood, int original) {
        boolean friendly = mood == CharacterMood.ANGEL;
        switch (scene) {
            case CHOOSE_HOURS:
            case CHOOSE_ACTION:
                return choose(scene, original, mood.image,
                        friendly ? R.drawable.chi_waiting : R.drawable.chi_wide_side);
            case CHECKIN:
            case COME_BACK:
                return friendly
                        ? choose(scene, original, R.drawable.chi_joy, R.drawable.chi_applause)
                        : choose(scene, original, mood.image, R.drawable.chi_wide_side);
            case EXTEND:
                return choose(scene, original, R.drawable.chi_sunglasses,
                        friendly ? R.drawable.chi_applause : mood.image);
            case CHECK_OUT:
                return choose(scene, original, R.drawable.chi_gratitude, R.drawable.chi_applause);
            case GO_OUT:
                return choose(scene, original, R.drawable.chi_waiting, R.drawable.chi_sad);
            case ALREADY_HAVE_SEAT:
                return choose(scene, original, R.drawable.chi_wide_side, R.drawable.chi_shocked);
            case SEAT_TAKEN:
                return choose(scene, original, R.drawable.character_suspended, R.drawable.chi_wide_glare);
            case ERROR:
                return choose(scene, original, R.drawable.chi_shocked, R.drawable.chi_sad);
            default:
                return original;
        }
    }

    private int choose(Scene scene, int... options) {
        Integer last = previous.get(scene);
        int count = options.length;
        for (int i = 0; last != null && i < count; i++) {
            if (options[i] == last) {
                options[i] = options[--count];
                break;
            }
        }
        int next = options[random.nextInt(count)];
        previous.put(scene, next);
        return next;
    }
}
