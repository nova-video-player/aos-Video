// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.browser.loader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ContentResolver;
import android.database.Cursor;

import com.archos.mediaprovider.video.VideoProvider;
import com.archos.mediaprovider.video.VideoStore;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class ListsLoaderTest {

    @Test
    public void listsPendingDeletionAreHidden() {
        Application app = RuntimeEnvironment.getApplication();
        Robolectric.setupContentProvider(VideoProvider.class, VideoStore.AUTHORITY);
        ContentResolver resolver = app.getContentResolver();
        resolver.delete(VideoStore.List.LIST_CONTENT_URI, null, null);
        resolver.insert(VideoStore.List.LIST_CONTENT_URI, new VideoStore.List.ListObj("Kept", 1,
                VideoStore.List.SyncStatus.STATUS_OK).toContentValues());
        resolver.insert(VideoStore.List.LIST_CONTENT_URI, new VideoStore.List.ListObj("Deleted", 2,
                VideoStore.List.SyncStatus.STATUS_DELETED).toContentValues());

        try (Cursor cursor = new ListsLoader(app).loadInBackground()) {
            assertEquals(1, cursor.getCount());
            assertTrue(cursor.moveToFirst());
            assertEquals("Kept", cursor.getString(
                    cursor.getColumnIndexOrThrow(VideoStore.List.Columns.TITLE)));
        }
    }
}
