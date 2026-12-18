package com.libraryseat.app.character;

import com.libraryseat.app.R;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

public class TagPosesTest {
    @Test public void returningToSameSceneSkipsLastPoseAcrossMoodChanges() {
        TagPoses poses = new TagPoses();
        for (Scene scene : new Scene[]{Scene.CHECKIN, Scene.EXTEND, Scene.GO_OUT, Scene.COME_BACK,
                Scene.CHECK_OUT, Scene.CHOOSE_ACTION, Scene.CHOOSE_HOURS, Scene.SEAT_TAKEN,
                Scene.ALREADY_HAVE_SEAT, Scene.ERROR}) {
            int last = -1;
            for (int i = 0; i < 40; i++) {
                int next = poses.pick(scene, CharacterMood.values()[i % 4], R.drawable.character_checkin);
                assertNotEquals(scene.name(), last, next);
                last = next;
            }
        }
    }

    @Test public void suspensionAndWarningsKeepTheirOwnArtwork() {
        TagPoses poses = new TagPoses();
        for (CharacterMood mood : CharacterMood.values()) {
            assertEquals(R.drawable.chi_guard, poses.pick(Scene.SUSPENDED, mood, R.drawable.chi_guard));
            assertEquals(R.drawable.chi_rage, poses.pick(Scene.EXTEND_OVERTIME, mood, R.drawable.chi_rage));
        }
    }
}
