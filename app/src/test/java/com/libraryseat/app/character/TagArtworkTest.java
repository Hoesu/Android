package com.libraryseat.app.character;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TagArtworkTest {
    @Test public void sameBodyHeightAndNoClippedArtwork() {
        for (int space : new int[]{0, 120, 280, 360, 600}) {
            int width = 320;
            float expected = TagArtwork.CHECK_IN.scale(width, space) * TagArtwork.CHECK_IN.body;
            for (TagArtwork art : TagArtwork.values()) {
                float scale = art.scale(width, space);
                assertEquals(art.name(), expected, art.body * scale, .001f);
                assertTrue(art.name(), art.height() * scale <= space + .001f);
                // 퇴실 원본만 투명한 좌우 여백이 뷰 바깥으로 나간다.
                int occupiedWidth = art == TagArtwork.CHECK_OUT ? 520 : 900;
                assertTrue(art.name(), occupiedWidth * scale <= width);
            }
        }
    }

    @Test public void fullHeightOnTypicalPhone() {
        assertEquals(256f, TagArtwork.CHECK_OUT.body * TagArtwork.CHECK_OUT.scale(320, 400), .001f);
    }
}
