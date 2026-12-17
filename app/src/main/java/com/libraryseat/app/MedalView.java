package com.libraryseat.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;

import androidx.appcompat.widget.AppCompatImageView;

/** 시상대의 부드러운 후광과 금메달 별빛. */
public final class MedalView extends AppCompatImageView {
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path star = new Path();
    private final ValueAnimator sparkle = ValueAnimator.ofFloat(0, 1);
    private int rank;
    private boolean visible;
    private float phase;

    public MedalView(Context context, AttributeSet attrs) {
        super(context, attrs);
        light.setColor(0xfffff4c6);
        star.moveTo(0, -1);
        star.quadTo(.1f, -.1f, .8f, 0);
        star.quadTo(.1f, .1f, 0, 1);
        star.quadTo(-.1f, .1f, -.8f, 0);
        star.quadTo(-.1f, -.1f, 0, -1);
        sparkle.setDuration(3600);
        sparkle.setInterpolator(null);
        sparkle.setRepeatCount(ValueAnimator.INFINITE);
        sparkle.addUpdateListener(a -> {
            phase = a.getAnimatedFraction();
            invalidate();
        });
    }

    public void setRank(int rank) {
        this.rank = rank;
        int color = rank == 1 ? 0xbaffcf57 : rank == 2 ? 0x88cfe6ff : 0x88ffab80;
        glow.setShader(new RadialGradient(0, 0, 1, color, color & 0xffffff, Shader.TileMode.CLAMP));
        updateSparkle();
        invalidate();
    }

    @Override public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        visible = isVisible;
        updateSparkle();
    }

    private void updateSparkle() {
        if (visible && rank == 1 && ValueAnimator.areAnimatorsEnabled()) {
            if (!sparkle.isStarted()) sparkle.start();
        } else {
            sparkle.cancel();
            phase = 0;
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight());
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        if (rank > 0) {
            canvas.save();
            canvas.translate(cx, cy);
            canvas.scale(size * .5f, size * .48f);
            canvas.drawCircle(0, 0, 1, glow);
            canvas.restore();
        }
        super.onDraw(canvas);
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(size, size);
        drawStar(canvas, -.34f, -.24f, .074f, .14f);
        if (rank <= 2) drawStar(canvas, .36f, -.16f, .054f, .28f);
        if (rank == 1) drawStar(canvas, .30f, .22f, .045f, .41f);
        canvas.restore();
    }

    private void drawStar(Canvas canvas, float x, float y, float radius, float peak) {
        float pulse = rank == 1 ? Math.max(0, 1 - Math.abs(phase - peak) / .11f) : 0;
        float scale = radius * (.52f + .65f * pulse);
        light.setAlpha((int) (135 + 120 * pulse));
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(scale, scale);
        canvas.drawPath(star, light);
        canvas.restore();
    }
}
