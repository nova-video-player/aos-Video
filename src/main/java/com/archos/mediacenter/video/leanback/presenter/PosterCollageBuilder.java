package com.archos.mediacenter.video.leanback.presenter;

import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

import java.util.ArrayList;
import java.util.List;

/** Builds a portrait collage from the active library, off the UI thread. */
public final class PosterCollageBuilder {
    // Snapshot only the paths. The loader owns the cursor and may replace it during decoding.
    public static List<String> coverPaths(Cursor cursor, String column) {
        List<String> paths = new ArrayList<>();
        int index = cursor.getColumnIndex(column);
        if (index < 0) return paths;
        int previous = cursor.getPosition();
        try {
            for (int i = 0; i < 32 && cursor.moveToPosition(i); i++) {
                String path = cursor.getString(index);
                if (path != null && !path.isEmpty() && !paths.contains(path)) paths.add(path);
            }
        } finally {
            cursor.moveToPosition(previous);
        }
        return paths;
    }

    public static Bitmap build(List<String> paths) {
        List<Bitmap> posters = new ArrayList<>();
        for (String path : paths) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, options);
            options.inJustDecodeBounds = false;
            options.inSampleSize = 1;
            while (options.outWidth / options.inSampleSize > 256 ||
                    options.outHeight / options.inSampleSize > 384) options.inSampleSize *= 2;
            Bitmap bitmap = BitmapFactory.decodeFile(path, options);
            if (bitmap != null) posters.add(bitmap);
            if (posters.size() == 16) break;
        }
        if (posters.isEmpty()) return null;
        // Each cell has the same 2:3 aspect ratio as an ordinary poster.
        Bitmap collage = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(collage);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        for (int i = 0; i < 16; i++) {
            Bitmap poster = posters.get(i % posters.size());
            int width = poster.getWidth(), height = poster.getHeight();
            int cropWidth = Math.min(width, height * 2 / 3);
            int cropHeight = Math.min(height, width * 3 / 2);
            if (cropWidth == 0 || cropHeight == 0) continue;
            Rect source = new Rect((width - cropWidth) / 2, (height - cropHeight) / 2,
                    (width + cropWidth) / 2, (height + cropHeight) / 2);
            Rect target = new Rect((i % 4) * 100, (i / 4) * 150, (i % 4 + 1) * 100, (i / 4 + 1) * 150);
            canvas.drawBitmap(poster, source, target, paint);
        }
        for (Bitmap poster : posters) poster.recycle();
        return collage;
    }
}
