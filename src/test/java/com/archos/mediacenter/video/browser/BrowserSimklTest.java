// Copyright 2026 Nova Video Player Project
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.archos.mediacenter.video.browser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import android.app.Application;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.util.SparseBooleanArray;
import android.view.ContextMenu;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.PopupMenu;

import androidx.appcompat.view.ActionMode;
import androidx.fragment.app.FragmentActivity;
import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;

import com.archos.environment.ArchosUtils;
import com.archos.filecorelibrary.FileExtendedInfo;
import com.archos.mediacenter.utils.simkl.Simkl;
import com.archos.mediacenter.utils.simkl.SimklSyncQueue;
import com.archos.mediacenter.utils.trakt.Trakt;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.adapters.AdapterByVideoObjectsInterface;
import com.archos.mediacenter.video.browser.adapters.object.Movie;
import com.archos.mediacenter.video.browser.adapters.object.Video;
import com.archos.mediacenter.video.browser.tools.MultipleSelectionManager;
import com.archos.mediacenter.video.utils.DbUtils;
import com.archos.mediaprovider.VideoDb;
import com.archos.mediaprovider.video.VideoProvider;
import com.archos.mediaprovider.video.VideoStore;
import com.archos.mediascraper.BaseTags;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.List;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class BrowserSimklTest {

    private Application app;
    private SharedPreferences prefs;
    private MockWebServer server;

    @Before
    public void setUp() throws Exception {
        app = ApplicationProvider.getApplicationContext();
        ArchosUtils.setGlobalContext(app);
        prefs = PreferenceManager.getDefaultSharedPreferences(app);
        Simkl.wipe(prefs);
        SimklSyncQueue.getInstance(app).clear();

        server = new MockWebServer();
        server.start();
        Simkl.setApiBaseUrlForTests(server.url("/").toString());

        Simkl.AccessToken token = new Simkl.AccessToken();
        token.access_token = "access-1";
        token.refresh_token = "refresh-1";
        Simkl.completeSignIn(app, prefs, token);
        Simkl.setUser(prefs, "alice");
    }

    @After
    public void tearDown() throws Exception {
        Simkl.awaitPendingTasksForTests();
        Simkl.setApiBaseUrlForTests(null);
        Simkl.wipe(prefs);
        SimklSyncQueue.getInstance(app).clear();
        server.shutdown();
    }

    @Test
    public void markAsNotReadCancelsOfflineSimklWatchWithoutCallingRemove() throws Exception {
        final Movie movie = mock(Movie.class);
        when(movie.isIndexed()).thenReturn(true);
        when(movie.getId()).thenReturn(42L);
        when(movie.getOnlineId()).thenReturn(812L);
        when(movie.getFilePath()).thenReturn("/movies/classic_browser_movie.mkv");

        Browser browser = new Browser() {
            @Override protected void setupAdapter(boolean createNewAdapter) {}
            @Override protected void setupThumbnail() {}
            @Override public FileExtendedInfo.FileType getFileType(int position) { return null; }
            @Override public int getFileAndFolderSize() { return 1; }
            @Override public int getFirstFilePosition() { return 0; }
            @Override public File getFile(int position) { return null; }
            @Override public String getFilePath(int position) { return null; }
            @Override public Uri getUriFromPosition(int position) { return null; }
            @Override public void displayInfo(int position) {}
            @Override protected boolean updateDbXml(int position, UpdateDbXmlType type, int valuel) { return true; }
            @Override protected void refresh() {}
            @Override protected void syncSimkl(int position, boolean watched) {
                DbUtils.syncSimkl(mContext, movie, watched);
            }
        };
        browser.mContext = app;
        browser.mPreferences = prefs;

        server.enqueue(new MockResponse().setResponseCode(503));
        browser.markAsRead(0, true, false);
        Simkl.awaitPendingTasksForTests();
        assertEquals(1, SimklSyncQueue.getInstance(app).getPendingActionsForAccount("alice").size());

        // Classic browser context menu / multi-select unmark must cancel pending upload locally.
        browser.markAsNotRead(0, true, false);
        Simkl.awaitPendingTasksForTests();
        assertTrue(SimklSyncQueue.getInstance(app).getPendingActionsForAccount("alice").isEmpty());
        assertEquals(1, server.getRequestCount());

        Simkl.flushPendingActions(app, prefs);
        Simkl.awaitPendingTasksForTests();
        assertEquals(1, server.getRequestCount());
    }

    @Test
    public void markAsNotReadWithRealProviderRemovesMovieFromBulkUploadWhileKeepingCreditsWatchedMovie() throws Exception {
        assertFalse(Trakt.isTraktV2Enabled(app, prefs));
        Robolectric.setupContentProvider(VideoProvider.class, VideoStore.AUTHORITY);
        SQLiteDatabase db = VideoDb.get(app);
        db.beginTransaction();
        try {
            db.delete("movie", null, null);
            db.delete("files", null, null);

            insertCreditsWatchedMovie(db, 1L, 812L, "/movies/unmarked_at_credits.mkv", "Unmarked");
            insertCreditsWatchedMovie(db, 2L, 813L, "/movies/still_watched_at_credits.mkv", "Still Watched");

            // Confirm both credits-watched movies start eligible for bulk upload.
            List<Simkl.WatchedItem> before = DbUtils.collectLocallyWatchedForSimkl(app);
            assertEquals(2, before.size());

            final Movie movieToUnmark = mock(Movie.class);
            when(movieToUnmark.isIndexed()).thenReturn(true);
            when(movieToUnmark.getId()).thenReturn(1L);
            when(movieToUnmark.getOnlineId()).thenReturn(812L);
            when(movieToUnmark.getFilePath()).thenReturn("/movies/unmarked_at_credits.mkv");

            class TestVideoAdapter extends BaseAdapter implements AdapterByVideoObjectsInterface {
                @Override public int getCount() { return 1; }
                @Override public Object getItem(int position) { return movieToUnmark; }
                @Override public long getItemId(int position) { return 1L; }
                @Override public View getView(int position, View convertView, ViewGroup parent) { return null; }
                @Override public Video getVideoItem(int position) { return movieToUnmark; }
            }

            TestVideoAdapter adapter = new TestVideoAdapter();
            BrowserByVideoObjects browser = new BrowserByVideoObjects() {
                @Override protected void setupAdapter(boolean createNewAdapter) {}
                @Override protected void setupThumbnail() {}
                @Override public FileExtendedInfo.FileType getFileType(int position) { return null; }
                @Override public int getFileAndFolderSize() { return 1; }
                @Override public int getFirstFilePosition() { return 0; }
                @Override public File getFile(int position) { return null; }
                @Override public String getFilePath(int position) { return null; }
                @Override public void displayInfo(int position) {}
                @Override protected void refresh() {}
                @Override public int getEmptyMessage() { return 0; }
            };
            browser.mContext = app;
            browser.mPreferences = prefs;
            browser.mBrowserAdapter = adapter;
            browser.mAdapterByVideoObjects = adapter;

            // Queue a pending offline SIMKL mark for movie 812 via 503.
            server.enqueue(new MockResponse().setResponseCode(503));
            DbUtils.syncSimkl(app, movieToUnmark, true);
            Simkl.awaitPendingTasksForTests();
            assertEquals(1, SimklSyncQueue.getInstance(app).getPendingActionsForAccount("alice").size());

            // Unmark via the real classic BrowserByVideoObjects path with Trakt disconnected.
            browser.markAsNotRead(0, true, false);
            Simkl.awaitPendingTasksForTests();

            // Pending SIMKL mark must be canceled locally with no /sync/history/remove call.
            assertTrue(SimklSyncQueue.getInstance(app).getPendingActionsForAccount("alice").isEmpty());
            assertEquals(1, server.getRequestCount());

            // Real VideoProvider must clear bookmark, ARCHOS_TRAKT_SEEN, and ARCHOS_LAST_TIME_PLAYED.
            try (Cursor c = app.getContentResolver().query(
                    VideoStore.Video.Media.EXTERNAL_CONTENT_URI,
                    new String[]{
                            VideoStore.Video.VideoColumns.BOOKMARK,
                            VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN,
                            VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED
                    },
                    VideoStore.Video.VideoColumns._ID + " = ?",
                    new String[]{"1"},
                    null)) {
                assertTrue(c != null && c.moveToFirst());
                assertEquals(-1L, c.getLong(0));
                assertEquals(0, c.getInt(1));
                assertEquals(0L, c.getLong(2));
            }

            // Next bulk upload must drop movie 812 and keep movie 813 (still watched at credits).
            List<Simkl.WatchedItem> after = DbUtils.collectLocallyWatchedForSimkl(app);
            assertEquals(1, after.size());
            assertEquals(813L, after.get(0).tmdbId);
        } finally {
            db.endTransaction();
        }
    }

    @Test
    public void classicContextMenuAndMultiSelectOfferMarkAsNotWatchedForCreditsWatchedMovieWithoutTrakt() {
        assertFalse(Trakt.isTraktV2Enabled(app, prefs));
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).create().get();

        // Movie watched at credits: isWatched() is true (ARCHOS_TRAKT_SEEN=1) while resume != LAST_POSITION_END (-2).
        final Movie creditsWatched = mock(Movie.class);
        when(creditsWatched.isIndexed()).thenReturn(true);
        when(creditsWatched.getId()).thenReturn(10L);
        when(creditsWatched.getOnlineId()).thenReturn(910L);
        when(creditsWatched.getName()).thenReturn("Credits Movie");
        when(creditsWatched.getFilePath()).thenReturn("/movies/credits_movie.mkv");
        when(creditsWatched.getFileUri()).thenReturn(Uri.parse("file:///movies/credits_movie.mkv"));
        when(creditsWatched.getResumeMs()).thenReturn(86000);
        when(creditsWatched.isWatched()).thenReturn(true);

        class SingleMovieAdapter extends BaseAdapter implements AdapterByVideoObjectsInterface {
            @Override public int getCount() { return 1; }
            @Override public Object getItem(int position) { return creditsWatched; }
            @Override public long getItemId(int position) { return 10L; }
            @Override public View getView(int position, View convertView, ViewGroup parent) { return null; }
            @Override public Video getVideoItem(int position) { return creditsWatched; }
        }

        SingleMovieAdapter adapter = new SingleMovieAdapter();
        BrowserByVideoObjects rawBrowser = new BrowserByVideoObjects() {
            @Override protected void setupAdapter(boolean createNewAdapter) {}
            @Override protected void setupThumbnail() {}
            @Override public FileExtendedInfo.FileType getFileType(int position) { return null; }
            @Override public int getFileAndFolderSize() { return 1; }
            @Override public int getFirstFilePosition() { return 0; }
            @Override public File getFile(int position) { return null; }
            @Override public String getFilePath(int position) { return null; }
            @Override public void displayInfo(int position) {}
            @Override protected void refresh() {}
            @Override public int getEmptyMessage() { return 0; }
            @Override public boolean isItemClickable(int position) { return true; }
        };
        rawBrowser.mContext = app;
        rawBrowser.mPreferences = prefs;
        rawBrowser.mBrowserAdapter = adapter;
        rawBrowser.mAdapterByVideoObjects = adapter;
        BrowserByVideoObjects browser = spy(rawBrowser);
        when(browser.getActivity()).thenReturn(activity);

        // 1. Classic context menu must offer "Mark as not watched" (not "Mark as watched").
        ContextMenu contextMenu = mock(ContextMenu.class);
        MenuItem dummyItem = mock(MenuItem.class);
        when(contextMenu.add(org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(dummyItem);
        when(contextMenu.add(org.mockito.ArgumentMatchers.anyInt())).thenReturn(dummyItem);
        when(contextMenu.findItem(R.string.play_from_beginning)).thenReturn(dummyItem);
        AdapterView.AdapterContextMenuInfo menuInfo = new AdapterView.AdapterContextMenuInfo(new View(activity), 0, 10L);
        browser.onCreateContextMenu(contextMenu, new View(activity), menuInfo);
        org.mockito.Mockito.verify(contextMenu).add(0, R.string.mark_as_not_watched, 0, R.string.mark_as_not_watched);
        org.mockito.Mockito.verify(contextMenu, org.mockito.Mockito.never()).add(0, R.string.mark_as_watched, 0, R.string.mark_as_watched);

        // 2. Classic multi-select bar must also show "Mark as not watched" and hide "Mark as watched".
        AbsListView listView = mock(AbsListView.class);
        SparseBooleanArray checked = new SparseBooleanArray();
        checked.put(0, true);
        when(listView.getCheckedItemCount()).thenReturn(1);
        when(listView.getCount()).thenReturn(1);
        when(listView.getCheckedItemPositions()).thenReturn(checked);

        Menu actionMenu = new PopupMenu(activity, new View(activity)).getMenu();
        MultipleSelectionManager multi = new MultipleSelectionManager(browser, listView, adapter);
        multi.onCreateActionMode(mock(ActionMode.class), actionMenu);
        assertNotNull(actionMenu.findItem(R.string.mark_as_not_watched));
        assertTrue(actionMenu.findItem(R.string.mark_as_not_watched).isVisible());
        assertFalse(actionMenu.findItem(R.string.mark_as_watched).isVisible());
    }

    private static void insertCreditsWatchedMovie(SQLiteDatabase db, long id, long tmdbId, String path, String title) {
        ContentValues file = new ContentValues();
        file.put("_id", id);
        file.put("remote_id", id);
        file.put("_data", path);
        file.put("title", title);
        file.put("date_added", 1700000000L);
        file.put("media_type", 3);
        file.put("volume_hidden", 0);
        file.put("Archos_hiddenByUser", 0);
        file.put("Archos_smbserver", 0);
        file.put("duration", 100000L);
        file.put("credits_start_ms", 85000L);
        file.put("bookmark", 86000L);
        file.put("Archos_traktSeen", 1);
        file.put("Archos_lastTimePlayed", 1700000000L);
        file.put("ArchosMediaScraper_type", BaseTags.MOVIE);
        db.insertOrThrow("files", null, file);

        ContentValues movie = new ContentValues();
        movie.put("_id", id);
        movie.put("video_id", id);
        movie.put("name_movie", title);
        movie.put("m_online_id", tmdbId);
        movie.put("m_imdb_id", "tt" + tmdbId);
        movie.put("release_date_movie", "2024-01-01");
        db.insertOrThrow("movie", null, movie);
    }
}
