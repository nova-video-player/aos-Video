// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.utils.trakt;

import android.app.Application;
import android.content.ContentResolver;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.archos.environment.ArchosUtils;
import com.archos.mediacenter.utils.introdb.IntroSegments;
import com.archos.mediacenter.utils.videodb.PlaybackWatched;
import com.archos.mediacenter.utils.videodb.VideoDbInfo;
import com.archos.mediaprovider.VideoDb;
import com.archos.mediaprovider.video.VideoStore;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class PlaybackWatchedTest {
    private ContentResolver resolver;
    private VideoDbInfo file;

    @Before public void createFile() {
        Application app = RuntimeEnvironment.getApplication();
        ArchosUtils.setGlobalContext(app);
        resolver = app.getContentResolver();
        SQLiteDatabase db = VideoDb.get(app);
        db.delete("playback_watches", "file_id=71", null);
        db.delete("files", "_id=71", null);
        db.execSQL("INSERT INTO files(_id,remote_id,_data,media_type,volume_hidden,duration) "
                + "VALUES(71,71,'/movie.mp4',3,0,100000)");
        file = VideoDbInfo.fromId(resolver, 71);
        file.scraperMovieId = "42";
    }

    @Test public void usesFirstValidCreditsStartAndEpisodeOnlyOutroFallback() {
        IntroSegments segments = new IntroSegments();
        add(segments, IntroSegments.Type.OUTRO, 82_000);
        add(segments, IntroSegments.Type.PREVIEW, 70_000);
        add(segments, IntroSegments.Type.CREDITS, 100_000);
        add(segments, IntroSegments.Type.CREDITS, 0);
        assertEquals(0, PlaybackWatched.creditsStart(segments, false, 100_000));
        assertEquals(82_000, PlaybackWatched.creditsStart(segments, true, 100_000));
        add(segments, IntroSegments.Type.CREDITS, 98_000);
        add(segments, IntroSegments.Type.CREDITS, 96_000);
        assertEquals(96_000, PlaybackWatched.creditsStart(segments, true, 100_000));
    }

    private static void add(IntroSegments segments, IntroSegments.Type type, long start) {
        segments.add(type, new IntroSegments.Segment(start, null, 0, 0, "test"));
    }

    @Test public void boundaryIsInclusiveAndWorksOnEitherSideOfNinetyPercent() {
        assertFalse(PlaybackWatched.reached(83_999, 100_000, 84_000, false));
        assertTrue(PlaybackWatched.reached(84_000, 100_000, 84_000, false));
        assertFalse(PlaybackWatched.reached(92_000, 100_000, 96_000, false));
        assertTrue(PlaybackWatched.reached(96_000, -1, 96_000, false));
        assertFalse(PlaybackWatched.reached(89_999, 100_000, 0, false));
        assertTrue(PlaybackWatched.reached(90_000, 100_000, 0, false));
        assertFalse(PlaybackWatched.reached(1, 0, 0, false));
        assertTrue(PlaybackWatched.reached(-1, 0, 0, true));
        assertTrue(PlaybackWatched.reached(1_900_000_000, 2_000_000_000, 0, false));
    }

    @Test public void localOnlyWatchSurvivesReloadWithCreditsBookmark() {
        file.creditsStartMs = 84_000;
        assertTrue(PlaybackWatched.record(resolver, file, "view", 85_000, null));
        VideoDbInfo loaded = VideoDbInfo.fromId(resolver, file.id);
        assertEquals(1, loaded.traktSeen);
        assertEquals(85_000, loaded.resume);
        assertEquals(84_000, loaded.creditsStartMs);
        assertEquals(0, queued());
    }

    @Test public void queuesEachViewingOnceAndUnmarkCancelsOlderWrites() {
        file.creditsStartMs = 96_000;
        file.lastTimePlayed = 123;
        PlaybackWatched.saveProgress(resolver, file, 92, "account");
        VideoDbInfo loaded = VideoDbInfo.fromId(resolver, file.id);
        assertEquals(-92, loaded.traktResume);
        assertEquals(0, loaded.traktSeen);
        assertTrue(PlaybackWatched.record(resolver, file, "one", 96_250, "account"));
        assertTrue(PlaybackWatched.record(resolver, file, "one", 97_000, "account"));
        assertEquals(1, queued());
        assertTrue(PlaybackWatched.record(resolver, file, "two", 96_500, "account"));
        assertEquals(2, queued());
        resolver.update(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, PlaybackWatched.manualChange(false, true),
                "_id=71", null);
        assertFalse(PlaybackWatched.record(resolver, loaded, "old", 98_000, "account"));
        PlaybackWatched.saveProgress(resolver, loaded, 92, "account");
        assertEquals(0, queued());
        loaded = VideoDbInfo.fromId(resolver, file.id);
        assertEquals(-1, loaded.resume);
        assertEquals(0, loaded.traktResume);
        assertEquals(2, loaded.traktSeen);
        resolver.update(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, PlaybackWatched.manualChange(true, true),
                "_id=71", null);
        loaded = VideoDbInfo.fromId(resolver, file.id);
        assertEquals(-2, loaded.resume);
        assertEquals(0, loaded.traktSeen);
    }

    @Test public void lostHistoryResponseIsReconciledBeforeRetryAndPreservesNewerBookmark() {
        file.creditsStartMs = 84_000;
        assertTrue(PlaybackWatched.record(resolver, file, "one", 84_300, "account"));
        Trakt transport = mock(Trakt.class);
        when(transport.postPlaybackWatch(any())).thenReturn(Trakt.Result.get(Trakt.Status.ERROR_NETWORK));
        assertEquals(Trakt.Status.SUCCESS, TraktService.uploadPlaybackWatches(resolver, transport, "another-account"));
        verifyNoInteractions(transport);
        assertEquals(Trakt.Status.ERROR_NETWORK, TraktService.uploadPlaybackWatches(resolver, transport, "account"));
        assertEquals(1, queued());
        android.content.ContentValues rewind = new android.content.ContentValues();
        rewind.put("bookmark", 10_000);
        resolver.update(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, rewind, "_id=71", null);
        when(transport.findPlaybackWatch(any())).thenReturn(Trakt.Result.get(Trakt.Status.SUCCESS_ALREADY));
        assertEquals(Trakt.Status.SUCCESS, TraktService.uploadPlaybackWatches(resolver, transport, "account"));
        verify(transport, times(1)).postPlaybackWatch(any());
        assertEquals(0, queued());
        assertEquals(10_000, VideoDbInfo.fromId(resolver, 71).resume);
    }

    private int queued() {
        try (Cursor c = resolver.query(PlaybackWatched.PENDING, new String[]{"session"}, null, null, null)) {
            return c.getCount();
        }
    }
}
