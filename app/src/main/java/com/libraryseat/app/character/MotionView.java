package com.libraryseat.app.character;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.util.Log;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 캐릭터 그림을 보여주는 ImageView. 움직이는 그림(chi_*.webp)은 반복 재생한다. (윤지현)
 *
 * - 같은 그림을 다시 요청하면 무시한다: 시간 표시가 갱신될 때 모션이 처음부터 다시 시작되지 않게.
 * - 움직이는 그림은 파일이 커서, 여는 일(디코딩)을 백그라운드 스레드에서 한 뒤 화면 스레드에서 넣는다.
 *   (메인 스레드에서 열면 그림이 바뀔 때 화면이 잠깐 멈출 수 있다)
 * - 화면에 보일 때만 재생하고, 안 보이면 멈춘다 (배터리 절약).
 */
public final class MotionView extends AppCompatImageView {

    /** 움직이는 그림을 여는 백그라운드 스레드 (앱 전체에서 하나) */
    private static final ExecutorService DECODER = Executors.newSingleThreadExecutor();

    /** 마지막으로 요청한 그림. 디코딩이 끝났을 때 그사이 다른 그림이 요청됐으면 버린다 */
    private int requested;
    private boolean visible;

    public MotionView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void play(@DrawableRes int id) {
        if (requested == id) return;
        requested = id;

        Resources res = getResources();
        if (!res.getResourceEntryName(id).startsWith("chi_")) {
            // 일반 그림(임시 그림, 지현이 넣은 character_* 등)은 바로 표시
            update(false);
            setImageResource(id);
            return;
        }

        DECODER.execute(() -> {
            Drawable decoded = decode(res, id);
            post(() -> {
                if (requested != id) return; // 그사이 다른 그림이 요청됨
                update(false);
                if (decoded != null) setImageDrawable(decoded);
                else setImageResource(id);
                update(visible);
            });
        });
    }

    /** 백그라운드 스레드에서 호출: 움직이는 그림을 연다 (실패하면 null) */
    @Nullable
    private static Drawable decode(Resources res, @DrawableRes int id) {
        try {
            return ImageDecoder.decodeDrawable(ImageDecoder.createSource(res, id));
        } catch (IOException e) {
            Log.w("MotionView", "Character decode failed: " + id, e);
            return null;
        }
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        visible = isVisible;
        update(isVisible);
    }

    @Override
    protected void onDetachedFromWindow() {
        visible = false;
        update(false);
        super.onDetachedFromWindow();
    }

    /** 움직이는 그림이면 재생 / 멈춤 */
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
