package com.libraryseat.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** 원본 얼굴의 1254px 좌표계에서 앞발과 눈꺼풀만 따로 움직인다. */
final class PuppyIntroView extends View {
    private final Bitmap face = BitmapFactory.decodeResource(getResources(), R.drawable.launch_face);
    private final Bitmap paw;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF pawBounds = new RectF(-220, -229, 220, 211);
    private final Path lid = new Path();
    private final Paint title = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path lettering = new Path();
    private float titleSize;
    private final String name = getResources().getString(R.string.app_name);
    private final ValueAnimator clock = ValueAnimator.ofInt(0, 2800);
    private int time;

    PuppyIntroView(Context context) {
        super(context);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 2;
        paw = BitmapFactory.decodeResource(getResources(), R.drawable.launch_paw, options);
        setBackgroundResource(R.color.launch_navy);
        title.setTypeface(getResources().getFont(R.font.jua));
        title.setStrokeJoin(Paint.Join.ROUND);
        title.setLetterSpacing(.075f);
        setContentDescription(name);
    }

    void play(Runnable done) {
        clock.setDuration(2800);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> {
            time = (int) a.getAnimatedValue();
            invalidate();
        });
        clock.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                done.run();
            }
        });
        clock.start();
    }

    @Override protected void onDetachedFromWindow() {
        clock.removeAllListeners();
        clock.cancel();
        super.onDetachedFromWindow();
    }

    private float progress(int start, int duration) {
        float t = Math.max(0f, Math.min(1f, (time - start) / (float) duration));
        return t * t * (3 - 2 * t);
    }

    @Override protected void onDraw(Canvas canvas) {
        float width = getWidth() - getPaddingLeft() - getPaddingRight();
        float height = getHeight() - getPaddingBottom();
        float available = height - getPaddingTop();
        float scale = Math.min(width * .75f / 1164, available * .68f / 1100);
        if (scale <= 0) return;
        float space = available - 1100 * scale;
        float size = Math.min(width * .226f, space * .63f);
        if (titleSize != size) {
            titleSize = size;
            title.setTextSize(size);
            title.setStyle(Paint.Style.FILL_AND_STROKE);
            title.setStrokeWidth(size * .038f);
            Path glyphs = new Path();
            title.getTextPath(name, 0, name.length(), -title.measureText(name) / 2, 0, glyphs);
            title.getFillPath(glyphs, lettering);
            title.setStyle(Paint.Style.FILL);
        }
        float x = getPaddingLeft() + width / 2;
        float y = getPaddingTop() + space * .53f - (title.ascent() + title.descent()) / 2;
        // 아래 테두리에만 반사광을 남기고, 글자 안쪽으로 갈수록 그림자를 옅게 한다.
        canvas.save();
        canvas.translate(x, y + size * .018f);
        title.setColor(0xff435b78);
        canvas.drawPath(lettering, title);
        canvas.translate(0, -size * .018f);
        title.setColor(0xff010714);
        canvas.drawPath(lettering, title);
        canvas.clipPath(lettering);
        canvas.translate(0, size * .026f);
        title.setColor(0xff040d1c);
        canvas.drawPath(lettering, title);
        canvas.translate(0, size * .022f);
        title.setColor(0xff091629);
        canvas.drawPath(lettering, title);
        canvas.restore();
        canvas.save();
        canvas.translate(getPaddingLeft() + width / 2, height - 116 * scale);
        canvas.scale(scale, scale);
        canvas.translate(-627, 0);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff263b56);
        canvas.drawRect(-width / scale, 0, width / scale + 1254, getHeight() / scale, paint);

        // 얼굴은 아래쪽 받침 뒤에서 올라오고 앞발은 받침을 덮는다.
        canvas.save();
        canvas.clipRect(0, -960, 1254, 0);
        canvas.translate(0, -955 + 760 * (1 - progress(500, 810)));
        canvas.drawBitmap(face, 0, 0, paint);
        float blink = progress(1760, 95) - progress(1900, 135);
        if (blink > 0) {
            drawLid(canvas, blink);
            canvas.scale(-1, 1, 627, 0);
            drawLid(canvas, blink);
        }
        canvas.restore();
        drawPaw(canvas, 391, 60, 1);
        drawPaw(canvas, 863, 180, -1);
        canvas.restore();
        canvas.drawColor(Math.round(255 * progress(2530, 270)) << 24 | 0x182941);
    }

    private void drawPaw(Canvas canvas, int x, int start, int direction) {
        canvas.save();
        canvas.translate(x, 270 * (1 - progress(start, 330)) - 28 * (1 - progress(start + 330, 145)));
        canvas.scale(direction, 1);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawBitmap(paw, null, pawBounds, paint);
        canvas.restore();
    }

    private void drawLid(Canvas canvas, float blink) {
        canvas.save();
        canvas.clipRect(296, 540, 510, 540 + 154 * blink);
        lid.reset();
        lid.moveTo(299, 624);
        lid.cubicTo(318, 531, 452, 528, 509, 642);
        lid.cubicTo(429, 721, 326, 711, 299, 624);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xfff8c7a7);
        canvas.drawPath(lid, paint);
        lid.reset();
        lid.moveTo(307, 613);
        lid.quadTo(385, 683, 496, 630);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(10);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xff392016);
        canvas.drawPath(lid, paint);
        canvas.restore();
    }
}
