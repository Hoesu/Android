package com.libraryseat.app.character;

import android.content.Context;
import android.graphics.ImageDecoder;
import android.util.Log;
import java.io.IOException;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import androidx.annotation.DrawableRes;
import androidx.appcompat.widget.AppCompatImageView;

/** 시간 표시가 갱신될 때 같은 모션을 처음부터 재생하지 않는다. */
public final class MotionView extends AppCompatImageView {
    private int current;
    private boolean visible;

    public MotionView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void play(@DrawableRes int id) {
        if (current == id) return;
        update(false);
        current = id;
        if (getResources().getResourceEntryName(id).startsWith("chi_")) {
            try {
                ImageDecoder.Source source = ImageDecoder.createSource(getResources(), id);
                setImageDrawable(ImageDecoder.decodeDrawable(source));
            } catch (IOException e) {
                Log.w("MotionView", "Character decode failed: " + id, e);
                setImageResource(id);
            }
        } else {
            setImageResource(id);
        }
        update(visible);
    }

    @Override public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        visible = isVisible;
        update(isVisible);
    }

    @Override protected void onDetachedFromWindow() {
        visible = false;
        update(false);
        super.onDetachedFromWindow();
    }

    private void update(boolean run) {
        Drawable drawable = getDrawable();
        if (drawable instanceof AnimatedImageDrawable) {
            AnimatedImageDrawable animation = (AnimatedImageDrawable) drawable;
            if (run && !animation.isRunning()) {
                animation.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                animation.start();
            } else if (!run) {
                animation.stop();
            }
        }
    }
}
