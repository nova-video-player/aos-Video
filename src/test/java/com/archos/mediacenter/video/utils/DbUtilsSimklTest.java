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

package com.archos.mediacenter.video.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Application;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.database.MatrixCursor;
import android.net.Uri;

import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;

import com.archos.environment.ArchosUtils;
import com.archos.mediacenter.utils.simkl.Simkl;
import com.archos.mediacenter.utils.simkl.SimklSyncQueue;
import com.archos.mediacenter.video.browser.adapters.object.Collection;
import com.archos.mediacenter.video.browser.adapters.object.Movie;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class DbUtilsSimklTest {

    private Application app;
    private SharedPreferences prefs;
    private MockWebServer server;
    private ContentResolver mockResolver;
    private Context testContext;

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

        mockResolver = mock(ContentResolver.class);
        when(mockResolver.update(any(Uri.class), any(ContentValues.class), any(), any())).thenReturn(1);
        testContext = new ContextWrapper(app) {
            @Override
            public ContentResolver getContentResolver() {
                return mockResolver;
            }
        };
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
    public void markAsNotReadUpdatesLocalDbWithoutCallingSimklRemoveEndpoint() throws Exception {
        Movie movie = mock(Movie.class);
        when(movie.isIndexed()).thenReturn(true);
        when(movie.getId()).thenReturn(42L);
        when(movie.getOnlineId()).thenReturn(808L);
        when(movie.getFilePath()).thenReturn("/movies/watchlist_movie.mkv");

        DbUtils.markAsNotRead(testContext, movie);
        Simkl.awaitPendingTasksForTests();

        verify(mockResolver).update(any(Uri.class), any(ContentValues.class), any(), any());
        assertEquals(0, server.getRequestCount());
    }

    @Test
    public void syncSimklWithWatchedFalseDoesNotCallSimklRemoveEndpoint() throws Exception {
        Movie movie = mock(Movie.class);
        when(movie.getOnlineId()).thenReturn(808L);

        DbUtils.syncSimkl(testContext, movie, false);
        Simkl.awaitPendingTasksForTests();

        assertEquals(0, server.getRequestCount());
    }

    @Test
    public void markAsReadCallsSimklSyncHistory() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(201)
                .setBody("{\"added\":{\"movies\":1,\"shows\":0,\"episodes\":0}}"));

        Movie movie = mock(Movie.class);
        when(movie.isIndexed()).thenReturn(true);
        when(movie.getId()).thenReturn(42L);
        when(movie.getOnlineId()).thenReturn(808L);
        when(movie.getFilePath()).thenReturn("/movies/watchlist_movie.mkv");

        DbUtils.markAsRead(testContext, movie);
        Simkl.awaitPendingTasksForTests();

        assertEquals(1, server.getRequestCount());
        RecordedRequest req = server.takeRequest();
        assertEquals("/sync/history", req.getRequestUrl().encodedPath());
        JSONObject body = new JSONObject(req.getBody().readUtf8());
        assertEquals(808L, body.getJSONArray("movies").getJSONObject(0).getJSONObject("ids").getLong("tmdb"));
    }

    @Test
    public void markAsNotReadCollectionUpdatesLocalDbWithoutCallingSimklRemoveEndpoint() throws Exception {
        Collection collection = new Collection(7L, "Watchlist Collection", null, null, 2, 2, 2);

        DbUtils.markAsNotRead(testContext, collection);
        DbUtils.syncSimkl(testContext, collection, false);
        Simkl.awaitPendingTasksForTests();

        verify(mockResolver).update(any(Uri.class), any(ContentValues.class), any(), any());
        assertEquals(0, server.getRequestCount());
    }

    @Test
    public void markAsNotReadCancelsPendingSimklWatchedMarkAfter503() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(503));

        Movie movie = mock(Movie.class);
        when(movie.isIndexed()).thenReturn(true);
        when(movie.getId()).thenReturn(42L);
        when(movie.getOnlineId()).thenReturn(808L);
        when(movie.getFilePath()).thenReturn("/movies/watchlist_movie.mkv");

        DbUtils.markAsRead(testContext, movie);
        Simkl.awaitPendingTasksForTests();
        assertEquals(1, SimklSyncQueue.getInstance(app).getPendingActionsForAccount("alice").size());

        // Ordinary unmark cancels the queued watched mark locally without calling /sync/history/remove
        DbUtils.markAsNotRead(testContext, movie);
        Simkl.awaitPendingTasksForTests();
        assertTrue(SimklSyncQueue.getInstance(app).getPendingActionsForAccount("alice").isEmpty());
        assertEquals(1, server.getRequestCount());

        // Reconnecting and flushing must NOT send the old watched mark
        Simkl.flushPendingActions(app, prefs);
        Simkl.awaitPendingTasksForTests();
        assertEquals(1, server.getRequestCount());
    }

    @Test
    public void libraryWideMarkAsNotReadClearsPendingSimklWatchedMarks() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(503));
        Simkl.markMovieAsWatched(909L, true, prefs);
        Simkl.awaitPendingTasksForTests();
        assertEquals(1, SimklSyncQueue.getInstance(app).getPendingActionsForAccount("alice").size());

        DbUtils.markAsNotRead(testContext);
        Simkl.awaitPendingTasksForTests();
        assertTrue(SimklSyncQueue.getInstance(app).getPendingActionsForAccount("alice").isEmpty());
        assertEquals(1, server.getRequestCount());
    }

    @Test
    public void collectLocallyWatchedForSimklIncludesTraktSeenAndExcludesUnmarked() {
        MatrixCursor cursor = new MatrixCursor(new String[]{
                "ArchosMediaScraper_type",
                "m_online_id",
                "s_online_id",
                "e_season",
                "e_episode",
                "Archos_lastTimePlayed",
                "bookmark",
                "duration",
                "Archos_traktSeen",
                "credits_start_ms"
        });
        // Credits at 85%: bookmark < 90%, but ARCHOS_TRAKT_SEEN == 1 -> MUST be included
        cursor.addRow(new Object[]{11, 1001L, -1L, -1, -1, 1700000000L, 850L, 1000L, 1, 0L});
        // Explicitly unmarked locally (ARCHOS_TRAKT_SEEN == 2) even with high bookmark -> MUST be excluded
        cursor.addRow(new Object[]{11, 1002L, -1L, -1, -1, 1700000000L, 950L, 1000L, 2, 0L});
        // Fallback >= 90% with no credits and ARCHOS_TRAKT_SEEN == 0 -> MUST be included
        cursor.addRow(new Object[]{11, 1003L, -1L, -1, -1, 1700000000L, 920L, 1000L, 0, 0L});
        // Reached credits marker at 84% (stopped at 85%) -> MUST be included
        cursor.addRow(new Object[]{11, 1004L, -1L, -1, -1, 1700000000L, 850L, 1000L, 0, 840L});
        // Paused at 91% before known 95% credits marker -> MUST be excluded
        cursor.addRow(new Object[]{11, 1005L, -1L, -1, -1, 1700000000L, 910L, 1000L, 0, 950L});

        when(mockResolver.query(any(Uri.class), any(), any(), any(), any())).thenReturn(cursor);

        java.util.List<Simkl.WatchedItem> items = DbUtils.collectLocallyWatchedForSimkl(testContext);
        assertEquals(3, items.size());
        assertEquals(1001L, items.get(0).tmdbId);
        assertEquals(1003L, items.get(1).tmdbId);
        assertEquals(1004L, items.get(2).tmdbId);
    }
}
