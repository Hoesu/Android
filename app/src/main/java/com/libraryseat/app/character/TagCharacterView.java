package com.libraryseat.app.character;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import androidx.annotation.DrawableRes;
import androidx.appcompat.widget.AppCompatImageView;

import com.libraryseat.app.R;

/** NFC 화면에서 투명 여백을 빼고 강아지의 머리부터 발끝까지를 기준으로 배율을 맞춘다. */
public final class TagCharacterView extends AppCompatImageView {
    private static final TagPoses POSES = new TagPoses();
    private Scene currentScene;
    private CharacterMood currentMood;
    private int currentPose;
    private final Matrix placement = new Matrix();
    private int artwork;

    public TagCharacterView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    int pose(Scene scene, CharacterMood mood, int original) {
        if (scene != currentScene || mood != currentMood) {
            currentScene = scene;
            currentMood = mood;
            currentPose = POSES.pick(scene, mood, original);
        }
        return currentPose;
    }

    @Override public void setImageResource(@DrawableRes int id) {
        super.setImageResource(id);
        if (artwork != id) {
            artwork = id;
            // 같은 해상도의 PNG로 바뀌어도 소품과 머리 위치는 달라진다.
            requestLayout();
        }
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        Drawable image = getDrawable();
        TagArtwork art = geometry(artwork);
        if (image == null || art == null || image.getIntrinsicHeight() <= 0) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        int width = MeasureSpec.getSize(widthSpec);
        int available = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                ? Integer.MAX_VALUE : MeasureSpec.getSize(heightSpec);
        float scale = art.scale(width, available);
        int height = resolveSize((int) Math.ceil(art.height() * scale), heightSpec);
        setMeasuredDimension(width, height);
        float pixelScale = scale * TagArtwork.SOURCE / image.getIntrinsicHeight();
        placement.setScale(pixelScale, pixelScale);
        placement.postTranslate((width - image.getIntrinsicWidth() * pixelScale) / 2f, -art.top * scale);
        setImageMatrix(placement);
    }

    private static TagArtwork geometry(int id) {
        if (id == R.drawable.chi_sunglasses) return TagArtwork.SUNGLASSES;
        if (id == R.drawable.chi_wide_glare || id == R.drawable.chi_wide_side) return TagArtwork.CLOSE_UP;
        if (id == R.drawable.chi_waiting) return TagArtwork.WAITING;
        if (id == R.drawable.chi_gratitude) return TagArtwork.BOW;
        if (id == R.drawable.chi_joy || id == R.drawable.chi_applause || id == R.drawable.chi_sad
                || id == R.drawable.chi_sulking || id == R.drawable.chi_suspicious
                || id == R.drawable.chi_angry || id == R.drawable.chi_base) return TagArtwork.STANDING;
        if (id == R.drawable.character_check_out) return TagArtwork.CHECK_OUT;
        if (id == R.drawable.character_checkin) return TagArtwork.CHECK_IN;
        if (id == R.drawable.character_choose_hours) return TagArtwork.HOURS;
        if (id == R.drawable.character_choose_action) return TagArtwork.ACTION;
        if (id == R.drawable.character_go_out) return TagArtwork.OUT;
        if (id == R.drawable.character_come_back) return TagArtwork.BACK;
        if (id == R.drawable.character_extend) return TagArtwork.EXTEND;
        if (id == R.drawable.character_already_have_seat) return TagArtwork.OCCUPIED;
        if (id == R.drawable.character_seat_taken) return TagArtwork.TAKEN;
        if (id == R.drawable.character_suspended) return TagArtwork.SUSPENDED;
        if (id == R.drawable.chi_guard) return TagArtwork.GUARD;
        if (id == R.drawable.character_error) return TagArtwork.ERROR;
        if (id == R.drawable.chi_peace) return TagArtwork.RELIEF;
        if (id == R.drawable.chi_rage) return TagArtwork.RAGE;
        if (id == R.drawable.chi_shocked) return TagArtwork.OVERTIME;
        return null;
    }
}
