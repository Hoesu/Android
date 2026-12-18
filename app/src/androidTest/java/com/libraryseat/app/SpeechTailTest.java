package com.libraryseat.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.libraryseat.app.character.CharacterMood;
import com.libraryseat.app.character.Scene;
import com.libraryseat.app.character.Speech;
import com.libraryseat.app.databinding.ViewCharacterLargeBinding;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SpeechTailTest {
    @Test public void noTransparentGapAtCenterOfRedTail() {
        Context context = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_Project);
        ViewCharacterLargeBinding b = ViewCharacterLargeBinding.inflate(LayoutInflater.from(context));
        View root = b.getRoot();
        root.setVisibility(View.VISIBLE);
        b.ivCharacter.setVisibility(View.GONE);
        float dp = context.getResources().getDisplayMetrics().density;
        // 톱니가 짝수 개면 가운데 꼬리가 가장 깊은 골에 닿는다.
        int width = Math.round(220 * dp);
        b.tvLine.getLayoutParams().width = width;
        for (Scene scene : new Scene[]{Scene.SUSPENDED, Scene.HOME_OVERTIME}) {
            Speech.show(b.tvLine, CharacterMood.DEVIL, scene, "테스트");
            Speech.styleTail(b.ivTail, CharacterMood.DEVIL, scene);
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            root.layout(0, 0, width, root.getMeasuredHeight());
            Bitmap image = Bitmap.createBitmap(width, root.getHeight(), Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(image));
            for (int y = b.tvLine.getBottom() - Math.round(12 * dp); y < b.ivTail.getBottom() - 3 * dp; y++) {
                assertEquals(scene + " y=" + y, 255, Color.alpha(image.getPixel(width / 2, y)));
            }
        }
        Speech.styleTail(b.ivTail, CharacterMood.ANGEL, Scene.CHECKIN);
        assertEquals(1f, b.ivTail.getScaleY(), 0f);
        assertEquals(0f, b.ivTail.getTranslationY(), 0f);
    }
}
