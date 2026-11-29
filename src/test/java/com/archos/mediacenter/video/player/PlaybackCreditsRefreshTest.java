// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.player;

import android.app.Application;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;

import androidx.preference.PreferenceManager;

import com.archos.environment.ArchosUtils;
import com.archos.mediacenter.utils.introdb.IntroSegments;
import com.archos.mediacenter.utils.videodb.VideoDbInfo;
import com.archos.mediaprovider.VideoDb;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
import static org.robolectric.util.ReflectionHelpers.getField;
import static org.robolectric.util.ReflectionHelpers.setField;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class PlaybackCreditsRefreshTest {
    @Test public void introOnlyRefreshKeepsLateCreditsAndInfoMarksAtTheBoundary() {
        Application app = RuntimeEnvironment.getApplication();
        ArchosUtils.setGlobalContext(app);
        SQLiteDatabase db = VideoDb.get(app);
        db.execSQL("INSERT INTO files(_id,remote_id,_data,media_type,volume_hidden,duration,provider_credits_ms,"
                + "provider_duration_ms) VALUES(71,71,'/episode.mp4',3,0,100000,96000,100000)");
        VideoDbInfo file = VideoDbInfo.fromId(app.getContentResolver(), 71);
        file.isShow = true;

        PlayerService service = Robolectric.buildService(PlayerService.class).get();
        Player player = mock(Player.class);
        when(player.isInPlaybackState()).thenReturn(true);
        when(player.getDuration()).thenReturn(100_000);
        when(player.getCurrentPosition()).thenReturn(92_000);
        setField(service, "mPlayer", player);
        setField(service, "mPreferences", PreferenceManager.getDefaultSharedPreferences(app));
        setField(service, "mHandler", new Handler(Looper.getMainLooper()));
        setField(service, "mVideoInfo", file);
        setField(service, "mIntroDbFetchedUri", file.uri);
        Object session = getField(service, "mPlaybackSession");
        setField(session, "uri", file.uri);
        setField(session, "watchSession", "view");
        setField(session, "played", true);

        IntroSegments partial = new IntroSegments();
        partial.add(IntroSegments.Type.INTRO, new IntroSegments.Segment(1000L, 5000L, 0, 0, "test"));
        service.onIntroDbResult(0, file.uri, partial);
        assertEquals(96_000, service.getCreditsStartMs());
        assertFalse(service.hasRecordedWatch());
        VideoDbInfo saved = VideoDbInfo.fromId(app.getContentResolver(), 71);
        assertEquals(0, saved.traktSeen);
        assertEquals(96_000, saved.cachedCredits(100_000));

        when(player.getCurrentPosition()).thenReturn(96_000);
        assertEquals(96_000, service.getPlaybackDetailsSnapshot().getPositionMs());
        assertTrue(service.hasRecordedWatch());
        assertEquals(1, VideoDbInfo.fromId(app.getContentResolver(), 71).traktSeen);
    }
}
