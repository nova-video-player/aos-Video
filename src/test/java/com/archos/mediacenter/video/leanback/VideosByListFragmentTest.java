// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.leanback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.database.Cursor;
import android.os.Looper;
import android.widget.ListView;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentActivity;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.HeaderItem;
import androidx.leanback.widget.ListRow;

import com.archos.environment.ArchosUtils;
import com.archos.mediaprovider.video.VideoProvider;
import com.archos.mediaprovider.video.VideoStore;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class VideosByListFragmentTest {

    @Test
    public void deleteTargetsTheListShownInTheDialog() {
        Robolectric.setupContentProvider(VideoProvider.class, VideoStore.AUTHORITY);
        ArchosUtils.setGlobalContext(RuntimeEnvironment.getApplication());
        ContentResolver resolver = RuntimeEnvironment.getApplication().getContentResolver();
        resolver.delete(VideoStore.List.LIST_CONTENT_URI, null, null);
        long selected = insertList(resolver, "Selected");
        long other = insertList(resolver, "Other");
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).get();
        activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat);
        ArrayObjectAdapter rows = new ArrayObjectAdapter();
        rows.add(row(selected, "Selected"));
        rows.add(row(other, "Other"));
        VideosByListFragment fragment = spy(new VideosByListFragment());
        doReturn(activity).when(fragment).getActivity();
        doReturn(rows).when(fragment).getRowsAdapter();

        fragment.showDeleteDialog();
        // the lists are reloaded in another order while the dialog is open
        rows.clear();
        rows.add(row(other, "Other"));
        rows.add(row(selected, "Selected"));
        ListView names = ((AlertDialog) ShadowDialog.getLatestDialog()).getListView();
        assertEquals("Selected", names.getAdapter().getItem(0));
        names.performItemClick(null, 0, 0);
        shadowOf(Looper.getMainLooper()).idle();

        try (Cursor cursor = resolver.query(VideoStore.List.LIST_CONTENT_URI,
                new String[] { VideoStore.List.Columns.ID }, null, null, null)) {
            assertEquals(1, cursor.getCount());
            assertTrue(cursor.moveToFirst());
            assertEquals(other, cursor.getLong(0));
        }
    }

    private static ListRow row(long id, String name) {
        return new ListRow(id, new HeaderItem(name), new ArrayObjectAdapter());
    }

    private static long insertList(ContentResolver resolver, String title) {
        return ContentUris.parseId(resolver.insert(VideoStore.List.LIST_CONTENT_URI,
                new VideoStore.List.ListObj(title, -1, VideoStore.List.SyncStatus.STATUS_NOT_SYNC)
                        .toContentValues()));
    }
}
