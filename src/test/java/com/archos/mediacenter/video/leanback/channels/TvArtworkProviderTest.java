// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.leanback.channels;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import android.app.Application;
import android.app.SearchManager;
import android.content.ContentProvider;
import android.content.ContentProviderOperation;
import android.content.ContentProviderResult;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContextWrapper;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.content.ContentValues;
import android.content.Context;
import android.media.tv.TvContract;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;

import androidx.tvprovider.media.tv.TvContractCompat;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.leanback.search.VideoSearchProvider;
import com.archos.mediaprovider.VideoDb;
import com.archos.mediaprovider.video.VideoOpenHelper;
import com.archos.mediaprovider.video.ScraperStore;
import com.archos.mediaprovider.video.VideoProvider;
import com.archos.mediaprovider.video.VideoStore;
import com.archos.mediascraper.MediaScraper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class TvArtworkProviderTest {
    private Context context;
    private TvArtworkProvider provider;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        Robolectric.setupContentProvider(VideoProvider.class, VideoStore.AUTHORITY);
        provider = Robolectric.setupContentProvider(TvArtworkProvider.class, context.getPackageName() + ".tvartwork");
    }

    private Uri publishThumbnail(File file) {
        ContentValues values = new ContentValues();
        values.put(VideoStore.Video.Thumbnails.DATA, file.getPath());
        Uri row = context.getContentResolver().insert(VideoStore.Video.Thumbnails.EXTERNAL_CONTENT_URI, values);
        return TvArtworkProvider.Source.THUMBNAIL.uri(context, ContentUris.parseId(row));
    }

    @Test
    public void publishedThumbnailOpensReadOnly() throws Exception {
        File image = new File(context.getDir("image_thumbs", Context.MODE_PRIVATE), "test.jpg");
        byte[] expected = { 12, 34, 56 };
        try (FileOutputStream stream = new FileOutputStream(image)) {
            stream.write(expected);
        }
        Uri link = publishThumbnail(image);
        try (InputStream stream = new ParcelFileDescriptor.AutoCloseInputStream(provider.openFile(link, "r"))) {
            byte[] actual = new byte[expected.length];
            assertEquals(actual.length, stream.read(actual));
            assertArrayEquals(expected, actual);
        }
        assertThrows(FileNotFoundException.class, () -> provider.openFile(link, "rw"));
        Uri wrongSignature = link.buildUpon().path("/THUMBNAIL/" + link.getPathSegments().get(1) + "/invalid").build();
        assertThrows(FileNotFoundException.class, () -> provider.openFile(wrongSignature, "r"));
    }

    @Test
    public void searchSuggestionForVideoWithoutPosterOpensItsThumbnail() throws Exception {
        long videoId = 321;
        ContentValues video = new ContentValues();
        video.put(VideoStore.MediaColumns._ID, videoId);
        video.put(VideoStore.MediaColumns.TITLE, "Thumbnail search fixture");
        video.put(VideoStore.MediaColumns.DATA, "/movies/thumbnail-search.mp4");
        video.put(MediaStore.Files.FileColumns.MEDIA_TYPE, MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO);
        VideoDb.getHolder(context).get().insertOrThrow(VideoOpenHelper.FILES_TABLE_NAME, null, video);
        File file = File.createTempFile("search", ".jpg", context.getDir("image_thumbs", Context.MODE_PRIVATE));
        try (FileOutputStream stream = new FileOutputStream(file)) {
            stream.write(42);
        }
        ContentValues thumbnail = new ContentValues();
        thumbnail.put(VideoStore.Video.Thumbnails.DATA, file.getPath());
        thumbnail.put(VideoStore.Video.Thumbnails.VIDEO_ID, videoId);
        context.getContentResolver().insert(VideoStore.Video.Thumbnails.EXTERNAL_CONTENT_URI, thumbnail);

        String authority = context.getString(R.string.tv_search_authority);
        Robolectric.setupContentProvider(VideoSearchProvider.class, authority);
        Uri suggestions = Uri.parse("content://" + authority + "/" + SearchManager.SUGGEST_URI_PATH_QUERY);
        try (Cursor rows = context.getContentResolver().query(suggestions, null, null,
                new String[]{"Thumbnail search fixture"}, null)) {
            assertEquals(1, rows.getCount());
            rows.moveToFirst();
            assertEquals(videoId, rows.getLong(rows.getColumnIndexOrThrow(SearchManager.SUGGEST_COLUMN_INTENT_DATA_ID)));
            Uri image = Uri.parse(rows.getString(rows.getColumnIndexOrThrow(SearchManager.SUGGEST_COLUMN_RESULT_CARD_IMAGE)));
            assertEquals(context.getPackageName() + ".tvartwork", image.getAuthority());
            try (InputStream stream = context.getContentResolver().openInputStream(image)) {
                assertEquals(42, stream.read());
            }
        }
    }

    @Test
    public void publishedMoviePosterReadsTheScraperImage() throws Exception {
        Robolectric.setupContentProvider(VideoProvider.class, ScraperStore.AUTHORITY);
        File file = File.createTempFile("poster", ".jpg", MediaScraper.getPosterDirectory(context));
        try (FileOutputStream stream = new FileOutputStream(file)) {
            stream.write(42);
        }
        ContentValues values = new ContentValues();
        values.put(ScraperStore.MoviePosters.LARGE_FILE, file.getPath());
        Uri row = context.getContentResolver().insert(ScraperStore.MoviePosters.URI.BASE, values);
        Uri link = TvArtworkProvider.posterUri(context, false, ContentUris.parseId(row));
        try (InputStream stream = new ParcelFileDescriptor.AutoCloseInputStream(provider.openFile(link, "r"))) {
            assertEquals(42, stream.read());
        }
    }

    @Test
    public void signatureIsStableAndBoundToTheSpecificImage() {
        Uri first = TvArtworkProvider.Source.MOVIE_POSTER.uri(context, 1);
        Uri second = TvArtworkProvider.Source.MOVIE_POSTER.uri(context, 2);
        assertEquals(first, TvArtworkProvider.Source.MOVIE_POSTER.uri(context, 1));
        assertNotEquals(first.getLastPathSegment(), second.getLastPathSegment());
        Uri altered = second.buildUpon().path("/MOVIE_POSTER/2/" + first.getLastPathSegment()).build();
        assertThrows(FileNotFoundException.class, () -> provider.openFile(altered, "r"));
    }

    @Test
    public void upgradeUpdatesOnlyArtworkOnOwnedLegacyProgramRows() throws Exception {
        ContentResolver resolver = mock(ContentResolver.class);
        Context upgradeContext = new ContextWrapper(context) {
            @Override
            public ContentResolver getContentResolver() {
                return resolver;
            }
        };
        String poster = TvContract.Programs.COLUMN_POSTER_ART_URI;
        String[] columns = {"_id", TvContractCompat.PreviewPrograms.COLUMN_PACKAGE_NAME, poster};
        for (Uri table : new Uri[]{TvContractCompat.PreviewPrograms.CONTENT_URI,
                TvContractCompat.WatchNextPrograms.CONTENT_URI}) {
            ContentProvider tv = mock(ContentProvider.class);
            MatrixCursor rows = new MatrixCursor(columns);
            Uri old = Uri.parse(ScraperStore.MoviePosters.URI.BASE + "/110/42");
            Uri current = TvArtworkProvider.posterUri(context, false, 42);
            rows.addRow(new Object[]{17, context.getPackageName(), old.toString()});
            rows.addRow(new Object[]{18, context.getPackageName(), current.toString()});
            rows.addRow(new Object[]{19, "other.app", old.toString()});
            rows.addRow(new Object[]{20, context.getPackageName(), VideoStore.Video.Thumbnails.EXTERNAL_CONTENT_URI + "/0"});
            rows.addRow(new Object[]{21, context.getPackageName(), old.toString()});
            when(resolver.query(eq(table), any(String[].class), isNull(), isNull(), isNull())).thenReturn(rows);
            when(tv.query(any(Uri.class), any(String[].class), isNull(), isNull(), isNull())).thenAnswer(call -> {
                Uri row = call.getArgument(0);
                MatrixCursor live = new MatrixCursor(new String[]{poster});
                long id = ContentUris.parseId(row);
                // Row 21 received newer artwork after the initial query.
                String stored = id == 20 ? VideoStore.Video.Thumbnails.EXTERNAL_CONTENT_URI + "/0" : old.toString();
                live.addRow(new String[]{id == 21 ? current.toString() : stored});
                return live;
            });
            when(resolver.applyBatch(eq(table.getAuthority()), any())).thenAnswer(call -> {
                ArrayList<ContentProviderOperation> operations = call.getArgument(1);
                ContentProviderResult[] results = new ContentProviderResult[operations.size()];
                for (int i = 0; i < operations.size(); i++) {
                    results[i] = operations.get(i).apply(tv, results, i);
                }
                return results;
            });

            TvArtworkUpgradeReceiver.migrate(upgradeContext, table);

            verify(resolver).query(eq(table), any(String[].class), isNull(), isNull(), isNull());
            ContentValues expected = new ContentValues();
            expected.put(poster, current.toString());
            verify(tv).update(ContentUris.withAppendedId(table, 17), expected, null, null);
            ContentValues fallback = new ContentValues();
            fallback.put(poster, TvArtworkProvider.posterUri(context, false, 0).toString());
            verify(tv).update(ContentUris.withAppendedId(table, 20), fallback, null, null);
            verify(tv, times(2)).update(any(Uri.class), any(ContentValues.class), isNull(), isNull());
            verify(resolver, times(3)).applyBatch(eq(table.getAuthority()), any());
            verifyNoMoreInteractions(resolver);
            clearInvocations(resolver);
        }
    }

    @Test
    public void storedPathMustBelongToAnArtworkDirectory() throws Exception {
        Uri link = publishThumbnail(File.createTempFile("outside", ".jpg", context.getCacheDir()));
        assertThrows(FileNotFoundException.class, () -> provider.openFile(link, "r"));
    }
}
