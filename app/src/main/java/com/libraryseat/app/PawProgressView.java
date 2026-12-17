package com.libraryseat.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

/** 1위 대비 착석 시간. 발바닥 양쪽에 여백을 두어 트랙과 발가락이 겹치지 않게 한다. */
public final class PawProgressView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path paw = new Path();
    private final int navy;
    private float fraction;

    public PawProgressView(Context context, AttributeSet attrs) {
        super(context, attrs);
        navy = context.getColor(R.color.brand);
        fraction = isInEditMode() ? .55f : 0f;
        paw.moveTo(-5, 4);
        paw.cubicTo(-5, 2, -2, -1, 0, -1);
        paw.cubicTo(2, -1, 5, 2, 5, 4);
        paw.cubicTo(5, 8, 2, 6, 0, 6);
        paw.cubicTo(-2, 6, -5, 8, -5, 4);
        paw.close();
        for (int side : new int[]{-1, 1}) {
            float x = side * 2.4f;
            paw.addOval(x - 1.8f, -7.5f, x + 1.8f, -2.2f, Path.Direction.CW);
            x = side * 6.1f;
            paw.addOval(x - 1.6f, -4.1f, x + 1.6f, .4f, Path.Direction.CW);
        }
    }

    public void setProgress(int percent) {
        fraction = Math.max(0, Math.min(100, percent)) / 100f;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float unit = Math.min(getHeight(), getWidth()) / 20f;
        if (unit <= 0) return;
        float width = getWidth() / unit;
        float x = 10 + (width - 20) * fraction;
        canvas.save();
        canvas.translate(0, getHeight() / 2f);
        canvas.scale(unit, unit);
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
            canvas.translate(width, 0);
            canvas.scale(-1, 1);
        }
        paint.setColor(0xffe4e0d5);
        if (x + 10 < width) canvas.drawRoundRect(x + 10, -2, width, 2, 2, 2, paint);
        paint.setColor(navy);
        if (x > 10) canvas.drawRoundRect(0, -2, x - 10, 2, 2, 2, paint);
        canvas.translate(x, 0);
        canvas.rotate(12);
        canvas.drawPath(paw, paint);
        canvas.restore();
    }
}
