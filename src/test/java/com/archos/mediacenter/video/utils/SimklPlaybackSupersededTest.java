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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.app.Activity;
import android.app.Application;
import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.OperationApplicationException;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;

import com.archos.environment.ArchosUtils;
import com.archos.mediacenter.utils.simkl.Simkl;
import com.archos.mediacenter.utils.simkl.SimklSyncQueue;
import com.archos.mediacenter.utils.videodb.VideoDbInfo;
import com.archos.mediacenter.video.player.PlayerService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class SimklPlaybackSupersededTest {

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
    public void playerServiceDoesNotReportSimklWatchedWhenIndexedSessionSupersededAtEof() throws Exception {
        PlayerService service = new PlayerService();
        VideoDbInfo info = new VideoDbInfo(Uri.parse("file:///movies/superseded.mkv"));
        info.id = 42L;
        info.scraperMovieId = "912";
        info.duration = 100000;

        Field videoInfoField = PlayerService.class.getDeclaredField("mVideoInfo");
        videoInfoField.setAccessible(true);
        videoInfoField.set(service, info);

        Field sessionField = PlayerService.class.getDeclaredField("mPlaybackSession");
        sessionField.setAccessible(true);
        Object session = sessionField.get(service);
        Field completedField = session.getClass().getDeclaredField("completed");
        completedField.setAccessible(true);
        Field watchedField = session.getClass().getDeclaredField("watched");
        watchedField.setAccessible(true);
        Field supersededField = session.getClass().getDeclaredField("watchSuperseded");
        supersededField.setAccessible(true);

        Method isSimklWatched = PlayerService.class.getDeclaredMethod("isSimklWatched", boolean.class);
        isSimklWatched.setAccessible(true);

        completedField.setBoolean(session, true);
        watchedField.setBoolean(session, false);
        supersededField.setBoolean(session, true);
        assertFalse((Boolean) isSimklWatched.invoke(service, true));

        watchedField.setBoolean(session, true);
        supersededField.setBoolean(session, false);
        assertTrue((Boolean) isSimklWatched.invoke(service, true));
    }

    @Test
    public void externalPlayerSendsPauseInsteadOfStopWhenRecordRejectsUpdate() throws Exception {
        ContentResolver mockResolver = mock(ContentResolver.class);
        when(mockResolver.applyBatch(anyString(), any()))
                .thenThrow(new OperationApplicationException("watch_revision changed"));

        Context context = new ContextWrapper(app) {
            @Override
            public Context getApplicationContext() {
                return this;
            }

            @Override
            public ContentResolver getContentResolver() {
                return mockResolver;
            }
        };

        VideoDbInfo info = new VideoDbInfo(Uri.parse("file:///movies/ext_superseded.mkv"));
        info.id = 43L;
        info.isShow = false;
        info.scraperMovieId = "913";
        info.duration = 120000;
        info.watchRevision = 100L;
        info.watchSession = "old-session";

        server.enqueue(new MockResponse().setResponseCode(200).setBody("{}"));

        ExternalPlayerResultListener listener = ExternalPlayerResultListener.getInstance();
        listener.init(context, Uri.parse("file:///movies/ext_superseded.mkv"),
                Uri.parse("file:///movies/ext_superseded.mkv"), info);

        Intent result = new Intent();
        result.putExtra(ExternalPlayerResultListener.ExternalPositionExtra.JUSTPLAYER_RESULT_EXTRA_duration, 120000);
        result.putExtra(ExternalPlayerResultListener.ExternalPositionExtra.JUSTPLAYER_RESULT_EXTRA_position, 120000);
        result.putExtra(ExternalPlayerResultListener.ExternalPositionExtra.JUSTPLAYER_RESULT_EXTRA_end_by, "playback_completion");

        listener.onActivityResult(1, Activity.RESULT_OK, result);
        Simkl.awaitPendingTasksForTests();

        assertEquals(1, server.getRequestCount());
        RecordedRequest req = server.takeRequest();
        assertEquals("/scrobble/pause", req.getRequestUrl().encodedPath());
        assertTrue(SimklSyncQueue.getInstance(app).getPendingActionsForAccount("alice").isEmpty());
    }
}
