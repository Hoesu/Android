package com.libraryseat.app.data;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;
import android.util.LruCache;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 프로필 사진 (Realtime DB의 photos/{학번}).
 *
 * Firebase Storage 대신 Realtime DB에 저장한다 (무료 요금제 그대로, 추가 설정 없음).
 * 그래서 사진을 작게 만든다: 가운데를 정사각형으로 잘라 160×160 JPEG로 줄이면 약 10KB.
 * 저장 형식은 JPEG 바이트를 Base64 문자열로 바꾼 것.
 */
public final class PhotoRepository {

    /** 저장할 사진 크기 (가로 = 세로, px) */
    public static final int SIZE = 160;
    private static final int JPEG_QUALITY = 80;

    public interface Callback {
        void onDone(boolean success);
    }

    /** 사진 처리(디코딩·축소)는 백그라운드에서 */
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Base64 문자열 → 화면용 Bitmap (같은 사진을 매번 다시 풀지 않게) */
    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(60);

    private PhotoRepository() {
    }

    /** 갤러리에서 고른 사진을 줄여서 저장한다. 결과는 메인 스레드로 알려 준다 */
    public static void save(ContentResolver resolver, Uri uri, String studentId, Callback cb) {
        WORKER.execute(() -> {
            String data = encode(resolver, uri);
            MAIN.post(() -> {
                if (data == null) {
                    cb.onDone(false);
                    return;
                }
                FirebaseRefs.photos().child(studentId).setValue(data)
                        .addOnCompleteListener(task -> cb.onDone(task.isSuccessful()));
            });
        });
    }

    public static void delete(String studentId, Callback cb) {
        FirebaseRefs.photos().child(studentId).removeValue()
                .addOnCompleteListener(task -> cb.onDone(task.isSuccessful()));
    }

    /** 백그라운드에서 호출: 가운데 정사각형으로 잘라 SIZE×SIZE JPEG → Base64 (실패하면 null) */
    @Nullable
    private static String encode(ContentResolver resolver, Uri uri) {
        try {
            ImageDecoder.Source source = ImageDecoder.createSource(resolver, uri);
            Bitmap full = ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
                // 메모리를 아끼려고 처음부터 작게 연다 (짧은 변이 SIZE의 2배 정도가 되게)
                int shortSide = Math.min(info.getSize().getWidth(), info.getSize().getHeight());
                decoder.setTargetSampleSize(Math.max(1, shortSide / (SIZE * 2)));
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            int side = Math.min(full.getWidth(), full.getHeight());
            Bitmap square = Bitmap.createBitmap(full,
                    (full.getWidth() - side) / 2, (full.getHeight() - side) / 2, side, side);
            Bitmap small = Bitmap.createScaledBitmap(square, SIZE, SIZE, true);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out);
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } catch (IOException | RuntimeException e) {
            Log.w("PhotoRepository", "Photo encode failed", e);
            return null;
        }
    }

    /** 저장된 문자열을 화면용 Bitmap으로 (없거나 깨졌으면 null). 작아서 화면 스레드에서 바로 풀어도 된다 */
    @Nullable
    public static Bitmap decode(@Nullable String data) {
        if (data == null || data.isEmpty()) return null;
        Bitmap cached = CACHE.get(data);
        if (cached != null) return cached;
        try {
            byte[] bytes = Base64.decode(data, Base64.NO_WRAP);
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (bitmap != null) CACHE.put(data, bitmap);
            return bitmap;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
