package com.libraryseat.app.character;

import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import com.libraryseat.app.R;

/** 화면에 보이는 대사 한 개의 스타일과 재생 상태. 과거 기록과 현재 위반을 분리한다. */
public final class Speech implements View.OnAttachStateChangeListener {
    private enum Tone {
        ANGEL(0xfffff4df, 0xff432e23, 22, R.font.jua, 400),
        SUSPICIOUS(0xffe6effa, 0xff253d5d, 12, R.font.pretendard_variable, 500),
        NAGGING(0xffffdfbf, 0xff50200e, 4, R.font.pretendard_variable, 800),
        DEVIL(0xffa42032, Color.WHITE, 0, R.font.gungsuh, 400),
        RAGE(0xff420811, 0xfffff4e5, 0, R.font.gungsuh, 400);

        final int fill, ink, radius, font, weight;
        Tone(int fill, int ink, int radius, int font, int weight) {
            this.fill = fill;
            this.ink = ink;
            this.radius = radius;
            this.font = font;
            this.weight = weight;
        }

        int toothDepthDp() {
            return this == RAGE ? 10 : this == DEVIL ? 7 : 0;
        }
    }

    public static boolean urgent(Scene scene) {
        switch (scene) {
            case HOME_AWAY: case HOME_OVERTIME: case IDLE_AWAY: case IDLE_OVERTIME:
            case CHOOSE_ACTION_AWAY: case CHOOSE_ACTION_OVERTIME: case EXTEND_OVERTIME:
                return true;
            default: return false;
        }
    }

    private static Tone tone(CharacterMood mood, Scene scene) {
        if (urgent(scene)) return Tone.RAGE;
        switch (mood) {
            case SUSPICIOUS: return Tone.SUSPICIOUS;
            case NAGGING: return Tone.NAGGING;
            case DEVIL: return Tone.DEVIL;
            default: return Tone.ANGEL;
        }
    }

    public static void styleTail(ImageView tail, CharacterMood mood, Scene scene) {
        Tone style = tone(mood, scene);
        tail.setImageTintList(ColorStateList.valueOf(style.fill));
        // 꼬리 끝은 그대로 두고 밑변만 톱니의 가장 깊은 곳까지 올린다.
        float extra = style.toothDepthDp() * tail.getResources().getDisplayMetrics().density;
        tail.setScaleY(1f + extra / tail.getLayoutParams().height);
        tail.setTranslationY(-extra / 2f);
    }

    private final TextView view;
    private Scene scene;
    private Tone tone;
    private String line;
    private ValueAnimator animator;
    private boolean pending;

    private Speech(TextView view) {
        this.view = view;
        view.addOnAttachStateChangeListener(this);
        view.setTag(R.id.speech_state, this);
    }

    /** 사용자가 직접 반응을 요청하면 같은 상황에서도 다음 대사 효과를 한 번 재생한다. */
    public static void replayNextLine(TextView view) {
        Speech speech = (Speech) view.getTag(R.id.speech_state);
        if (speech != null) speech.scene = null;
    }

    public static void show(TextView view, CharacterMood mood, Scene scene, String line) {
        Speech speech = (Speech) view.getTag(R.id.speech_state);
        if (speech == null) speech = new Speech(view);
        speech.bind(scene, tone(mood, scene), line);
    }

    private void bind(Scene next, Tone style, String text) {
        boolean changed = scene != next || tone != style;
        if (!changed && text.equals(line)) return;
        stop();
        line = text;
        view.setText(text);
        if (!changed) return; // 남은 시간 등 값만 바뀌면 효과를 다시 재생하지 않는다.
        scene = next;
        tone = style;
        view.setBackground(new Bubble(style, density()));
        view.setTextColor(style.ink);
        Typeface face = view.getResources().getFont(style.font);
        view.setTypeface(face);
        view.setFontVariationSettings(style.weight == 400 ? null : "'wght' " + style.weight);
        int x = Math.round(density() * (style.radius == 0 ? 23 : 16));
        int y = Math.round(density() * (style.radius == 0 ? 15 : 10));
        view.setPadding(x, y, x, y);
        pending = true;
        if (view.isAttachedToWindow()) play();
    }

    private float density() {
        return view.getResources().getDisplayMetrics().density;
    }

    private void play() {
        pending = false;
        if (!ValueAnimator.areAnimatorsEnabled() || line.isEmpty()) return;
        boolean typing = tone == Tone.SUSPICIOUS || tone == Tone.NAGGING;
        int count = line.codePointCount(0, line.length());
        animator = ValueAnimator.ofFloat(0, 1);
        animator.setInterpolator(null);
        animator.setDuration(typing ? Math.min(1350, count * (tone == Tone.NAGGING ? 19 : 56)) : 340);
        animator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            if (typing) {
                // 투명한 뒷부분도 측정해 타이핑 중 줄바꿈과 그림 위치를 고정한다.
                int end = line.offsetByCodePoints(0, Math.min(count, 1 + (int) (count * t)));
                if (end == line.length()) {
                    view.setText(line);
                } else {
                    SpannableString partial = new SpannableString(line);
                    partial.setSpan(new ForegroundColorSpan(Color.TRANSPARENT), end, line.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    view.setText(partial);
                }
            } else if (tone == Tone.ANGEL) {
                scale(1 - .14f * (1 - t) * (float) Math.cos(t * Math.PI * 3));
            } else {
                boolean rage = tone == Tone.RAGE;
                if (rage) scale(1 + .12f * (1 - t));
                view.setTranslationX(density() * (rage ? 6 : 3) * (1 - t) * (float) Math.sin(8 * Math.PI * t));
            }
        });
        animator.start();
    }

    private void scale(float factor) {
        view.setScaleX(factor);
        view.setScaleY(factor);
    }

    private void stop() {
        if (animator != null) {
            animator.cancel();
            animator.removeAllUpdateListeners();
            animator = null;
            view.setTranslationX(0);
            scale(1);
            view.setText(line);
        }
    }

    @Override public void onViewAttachedToWindow(View v) { if (pending) play(); }
    @Override public void onViewDetachedFromWindow(View v) { stop(); }

    /** 바깥쪽 여백에만 톱니를 그려서 여러 줄의 글자가 잘리지 않게 한다. */
    private static final class Bubble extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final Tone tone;
        private final float dp;
        private int opacity = 255;

        Bubble(Tone tone, float dp) {
            this.tone = tone;
            this.dp = dp;
            paint.setColor(tone.fill);
        }

        @Override protected void onBoundsChange(Rect r) {
            path.reset();
            if (tone.radius > 0) {
                float radius = tone.radius * dp;
                path.addRoundRect(r.left, r.top, r.right, r.bottom, radius, radius, Path.Direction.CW);
                return;
            }
            float inset = tone.toothDepthDp() * dp;
            path.moveTo(r.left + inset, r.top + inset);
            edge(r.width(), inset, true);
            edge(r.height(), inset, false);
            edge(-r.width(), -inset, true);
            edge(-r.height(), -inset, false);
            path.close();
        }

        private void edge(float size, float inset, boolean horizontal) {
            int n = Math.max(2, Math.round(Math.abs(size) / (22 * dp)));
            float step = (size - 2 * inset) / (2 * n);
            for (int i = 0; i < n; i++) {
                path.rLineTo(horizontal ? step : inset, horizontal ? -inset : step);
                path.rLineTo(horizontal ? step : -inset, horizontal ? inset : step);
            }
        }

        @Override public void draw(Canvas canvas) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(tone.fill);
            paint.setAlpha(opacity);
            canvas.drawPath(path, paint);
            if (tone == Tone.RAGE) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp * 2);
                paint.setColor(0xffff6067);
                paint.setAlpha(opacity);
                canvas.drawPath(path, paint);
            }
        }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public void setAlpha(int alpha) { opacity = alpha; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    }
}
