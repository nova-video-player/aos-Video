// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.browser.BrowserByIndexedVideos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;
import static org.robolectric.util.ReflectionHelpers.setField;

import android.app.Application;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.database.Cursor;
import android.view.MenuItem;
import android.widget.AdapterView;

import androidx.fragment.app.FragmentActivity;

import com.archos.environment.ArchosUtils;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.adapters.GroupOfMovieAdapter;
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
public class BrowserPlaylistsTest {

    @Test
    public void deleteTargetsTheListTheMenuWasOpenedOn() {
        Robolectric.setupContentProvider(VideoProvider.class, VideoStore.AUTHORITY);
        ArchosUtils.setGlobalContext(RuntimeEnvironment.getApplication());
        ContentResolver resolver = RuntimeEnvironment.getApplication().getContentResolver();
        resolver.delete(VideoStore.List.LIST_CONTENT_URI, null, null);
        long selected = insertList(resolver, "Selected");
        long other = insertList(resolver, "Other");
        BrowserPlaylists browser = spy(new BrowserPlaylists());
        doReturn(Robolectric.buildActivity(FragmentActivity.class).get()).when(browser).getActivity();
        // the lists were reloaded while the menu was open: another one took the position
        GroupOfMovieAdapter adapter = mock(GroupOfMovieAdapter.class);
        when(adapter.getItemId(0)).thenReturn(other);
        setField(browser, "mBrowserAdapter", adapter);
        MenuItem item = mock(MenuItem.class);
        when(item.getItemId()).thenReturn(R.string.delete);
        when(item.getMenuInfo()).thenReturn(
                new AdapterView.AdapterContextMenuInfo(null, 0, selected));

        browser.onContextItemSelected(item);

        try (Cursor cursor = resolver.query(VideoStore.List.LIST_CONTENT_URI,
                new String[] { VideoStore.List.Columns.ID }, null, null, null)) {
            assertEquals(1, cursor.getCount());
            assertTrue(cursor.moveToFirst());
            assertEquals(other, cursor.getLong(0));
        }
    }

    private static long insertList(ContentResolver resolver, String title) {
        return ContentUris.parseId(resolver.insert(VideoStore.List.LIST_CONTENT_URI,
                new VideoStore.List.ListObj(title, -1, VideoStore.List.SyncStatus.STATUS_NOT_SYNC)
                        .toContentValues()));
    }
}
