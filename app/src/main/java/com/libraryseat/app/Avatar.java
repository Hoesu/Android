package com.libraryseat.app;

import android.graphics.Bitmap;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.libraryseat.app.data.PhotoRepository;

import java.util.Locale;

/**
 * 동그라미 프로필 (view_avatar.xml): 사진이 있으면 사진, 없으면 이름 첫 글자.
 * 내 프로필의 상태 카드, 랭킹 시상대, 랭킹 4위 이하 줄에서 쓴다.
 */
public final class Avatar {

    private Avatar() {
    }

    public static void bind(TextView letter, ImageView photo, String name, @Nullable String photoData) {
        letter.setText(name.isEmpty() ? "" : name.substring(0, 1).toUpperCase(Locale.ROOT));
        Bitmap bitmap = PhotoRepository.decode(photoData);
        if (bitmap != null) {
            photo.setImageBitmap(bitmap);
            photo.setVisibility(View.VISIBLE);
        } else {
            photo.setImageDrawable(null);
            photo.setVisibility(View.GONE);
        }
    }
}
