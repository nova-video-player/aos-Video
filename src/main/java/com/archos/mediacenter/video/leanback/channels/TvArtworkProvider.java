// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.leanback.channels;

import android.content.ContentProvider;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.ParcelFileDescriptor;
import android.util.Base64;

import com.archos.mediaprovider.video.ScraperStore;
import com.archos.mediaprovider.video.VideoStore;
import com.archos.mediascraper.MediaScraper;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.List;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Read-only image links for TV program rows, which launchers can retain across reboots. */
public class TvArtworkProvider extends ContentProvider {
    private static final int BASE64_FLAGS = Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING;

    enum Source {
        MOVIE_POSTER(ScraperStore.MoviePosters.URI.BASE, ScraperStore.MoviePosters.LARGE_FILE),
        SHOW_POSTER(ScraperStore.ShowPosters.URI.BASE, ScraperStore.ShowPosters.LARGE_FILE),
        MOVIE_BACKDROP(ScraperStore.MovieBackdrops.URI.BASE, ScraperStore.MovieBackdrops.LARGE_FILE),
        SHOW_BACKDROP(ScraperStore.ShowBackdrops.URI.BASE, ScraperStore.ShowBackdrops.LARGE_FILE),
        EPISODE_STILL(ScraperStore.Episode.URI.ID, ScraperStore.Episode.PICTURE),
        THUMBNAIL(VideoStore.Video.Thumbnails.EXTERNAL_CONTENT_URI, VideoStore.Video.Thumbnails.DATA);

        final Uri base;
        final String fileColumn;

        Source(Uri base, String fileColumn) {
            this.base = base;
            this.fileColumn = fileColumn;
        }

        Uri uri(Context context, long id) {
            String path = name() + "/" + id;
            return new Uri.Builder().scheme("content").authority(context.getPackageName() + ".tvartwork")
                    .appendEncodedPath(path).appendPath(signature(context, path)).build();
        }
    }

    public static Uri thumbnailUri(Context context, long id) {
        return Source.THUMBNAIL.uri(context, id);
    }

    static Uri posterUri(Context context, boolean show, long id) {
        if (id <= 0) {
            return Uri.parse("android.resource://" + context.getPackageName() + "/drawable/empty_poster");
        }
        return (show ? Source.SHOW_POSTER : Source.MOVIE_POSTER).uri(context, id);
    }

    // Only NOVA can mint a link for an image. Learning one from a TV card does not
    // grant a launcher access to the rest of the user's library.
    private static synchronized byte[] signingKey(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("tv_artwork", Context.MODE_PRIVATE);
        String encoded = prefs.getString("signing_key", null);
        if (encoded != null) return Base64.decode(encoded, BASE64_FLAGS);
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        if (!prefs.edit().putString("signing_key", Base64.encodeToString(key, BASE64_FLAGS)).commit()) {
            throw new IllegalStateException("Could not save TV artwork signing key");
        }
        return key;
    }

    private static String signature(Context context, String path) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingKey(context), "HmacSHA256"));
            return Base64.encodeToString(mac.doFinal(path.getBytes(StandardCharsets.UTF_8)), BASE64_FLAGS);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        Context context = getContext();
        List<String> parts = uri.getPathSegments();
        if (!"r".equals(mode) || parts.size() != 3 || context == null) {
            throw new FileNotFoundException("Invalid TV artwork request");
        }
        Source source;
        long id;
        try {
            source = Source.valueOf(parts.get(0));
            id = Long.parseLong(parts.get(1));
        } catch (IllegalArgumentException e) {
            throw new FileNotFoundException("Unknown TV artwork");
        }
        if (id <= 0 || !MessageDigest.isEqual(source.uri(context, id).toString().getBytes(StandardCharsets.UTF_8),
                uri.toString().getBytes(StandardCharsets.UTF_8))) {
            throw new FileNotFoundException("Invalid TV artwork link");
        }

        // Our internal provider is private. Resolve only the authenticated image
        // kind and ID, using our own identity and a fixed projection.
        long identity = Binder.clearCallingIdentity();
        try {
            Uri row = ContentUris.withAppendedId(source.base, id);
            String path;
            try (Cursor cursor = context.getContentResolver().query(row, new String[]{source.fileColumn},
                    null, null, null)) {
                if (cursor == null || !cursor.moveToFirst() || cursor.isNull(0)) {
                    throw new FileNotFoundException("Missing TV artwork");
                }
                path = cursor.getString(0);
            }
            File file = new File(path).getCanonicalFile();
            File parent = file.getParentFile();
            if (!(MediaScraper.getPosterDirectory(context).getCanonicalFile().equals(parent)
                    || MediaScraper.getBackdropDirectory(context).getCanonicalFile().equals(parent)
                    || MediaScraper.getPictureDirectory(context).getCanonicalFile().equals(parent)
                    || context.getDir("image_thumbs", Context.MODE_PRIVATE).getCanonicalFile().equals(parent))) {
                throw new FileNotFoundException("File outside artwork directories");
            }
            if (!file.exists()) {
                // ScraperProvider can fetch a missing poster or backdrop on first use.
                try (ParcelFileDescriptor ignored = context.getContentResolver().openFileDescriptor(row, "r")) {
                    // Open the validated file below once the fetch finishes.
                }
            }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (IOException e) {
            FileNotFoundException error = new FileNotFoundException("TV artwork unavailable");
            error.initCause(e);
            throw error;
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    @Override
    public String getType(Uri uri) {
        return "image/*";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }
}
