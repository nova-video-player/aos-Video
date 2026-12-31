// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.leanback.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Application;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.fragment.app.Fragment;
import androidx.leanback.widget.Action;
import androidx.leanback.widget.DetailsOverviewRow;

import com.archos.environment.ArchosUtils;
import com.archos.mediacenter.video.CustomApplication;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.adapters.object.Episode;
import com.archos.mediacenter.video.browser.adapters.object.NonIndexedVideo;
import com.archos.mediacenter.video.info.VideoIndexing;
import com.archos.mediacenter.video.player.PrivateMode;
import com.archos.mediacenter.video.player.PlaybackExitInfo;
import com.archos.mediacenter.video.player.PlaybackExitInfoCache;
import com.archos.mediacenter.video.utils.PlayUtils;
import com.archos.mediaprovider.VideoDb;
import com.archos.mediaprovider.video.SingleVideoIndexer;
import com.archos.mediaprovider.video.VideoStore;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongConsumer;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33, qualifiers = "land-television-xhdpi")
public class VideoDetailsPlaybackReturnTest {
    private final Episode first = episode(1);
    private final Episode second = episode(2);

    private static Episode episode(int number) {
        Uri poster = Uri.parse("android.resource://org.courville.nova/" + R.drawable.filetype_new_video);
        return new Episode(number, number, 1, number, "Episode " + number, 0, 0, null, null,
                "Show", "/show/episode-" + number + ".mkv", null, poster, 100_000, -1, 0, 0,
                false, false, false, false, number, 0, 0, 0, null, null, null, null, -1, 1, 0);
    }

    @Before
    public void initializeProvidersOnMainThread() {
        Application app = RuntimeEnvironment.getApplication();
        ArchosUtils.setGlobalContext(app);
        VideoDb.getHolder(app).get();
        app.getContentResolver().acquireContentProviderClient(VideoStore.AUTHORITY).close();
        app.getContentResolver().acquireContentProviderClient(app.getPackageName() + ".com.squareup.picasso").close();
    }

    @After
    public void clearPlaybackState() {
        PlaybackExitInfoCache.put(null);
        CustomApplication.resetLastVideoPlayed();
    }

    @Test
    public void unindexedSftpVideoOffersGetInfoUnlessPrivate() {
        Application app = RuntimeEnvironment.getApplication();
        NonIndexedVideo video = new NonIndexedVideo("sftp://server/Movies/Film.mkv");
        VideoActionAdapter adapter = new VideoActionAdapter(app, video, false, false, false, null, false);
        assertNotNull(adapter.lookup(VideoActionAdapter.ACTION_SCRAP));
        assertNotNull(adapter.lookup(VideoActionAdapter.ACTION_INDEX));
        try {
            PrivateMode.setActive(app, true);
            adapter = new VideoActionAdapter(app, video, false, false, false, null, false);
            assertNull(adapter.lookup(VideoActionAdapter.ACTION_SCRAP));
        } finally {
            PrivateMode.setActive(app, false);
        }
    }

    @Test
    public void getInfoWaitsForLibraryIdAndIgnoresResultsAfterSwitchingVideo() {
        Application app = RuntimeEnvironment.getApplication();
        Fragment screen = mock(Fragment.class);
        when(screen.requireContext()).thenReturn(app);
        when(screen.isResumed()).thenReturn(true);
        NonIndexedVideo video = new NonIndexedVideo("sftp://server/Movies/First.mkv");
        VideoIndexing indexing = new VideoIndexing();
        AtomicReference<LongConsumer> result = new AtomicReference<>();
        try (MockedStatic<SingleVideoIndexer> requests = mockStatic(SingleVideoIndexer.class)) {
            requests.when(() -> SingleVideoIndexer.request(eq(app), eq(video.getFileUri()), eq(true), any()))
                    .thenAnswer(call -> { result.set(call.getArgument(3)); return null; });
            indexing.onOpen(screen, video);
            indexing.onOpen(screen, video);
            requests.verify(() -> SingleVideoIndexer.request(app, video.getFileUri(), false, null));
            Intent search = new Intent();
            indexing.getInfo(screen, video, search);
            verify(screen, never()).startActivity(search);
            result.get().accept(42);
            verify(screen).startActivity(search);
            assertEquals(42, search.getLongExtra(VideoIndexing.EXTRA_VIDEO_ID, -1));

            Intent stale = new Intent();
            indexing.getInfo(screen, video, stale);
            indexing.onOpen(screen, new NonIndexedVideo("sftp://server/Movies/Second.mkv"));
            result.get().accept(42);
            verify(screen, never()).startActivity(stale);
        }
    }

    @Test
    public void restoredPlaybackReturnShowsResumeWithNoGlobalPlayerIdentity() {
        Bundle saved = new Bundle();
        try (ActivityController<VideoDetailsActivity> original = open(null);
             MockedStatic<PlayUtils> player = mockStatic(PlayUtils.class)) {
            details(original).mOnActionClickedListener.onActionClicked(new Action(VideoActionAdapter.ACTION_NEXT_EPISODE));
            details(original).mOnActionClickedListener.onActionClicked(new Action(VideoActionAdapter.ACTION_PLAY));
            original.pause().saveInstanceState(saved);
        }
        try (ActivityController<VideoDetailsActivity> restored = open(saved)) {
            // Android can resume the recreated details behind the player before Back.
            restored.pause();
            cacheEarlyExit(second);
            restored.resume();
            DetailsOverviewRow row = (DetailsOverviewRow) details(restored).getAdapter().get(0);
            assertEquals(second.getId(), ((Episode) row.getItem()).getId());
            assertEquals(VideoActionAdapter.ACTION_RESUME, firstAction(restored));
        }
    }

    @Test
    public void freshLaunchIgnoresCachedProgressForTheSameEpisode() {
        cacheEarlyExit(first);
        try (ActivityController<VideoDetailsActivity> fresh = open(null)) {
            assertEquals(VideoActionAdapter.ACTION_PLAY, firstAction(fresh));
        }
    }

    @Test
    public void nextActionFollowsThisViewingEvenWhenEpisodeAlreadyWatched() {
        first.setDuration(100_000);
        first.setCreditsStartMs(96_000);
        first.setResumeMs(92_000);
        VideoActionAdapter adapter = new VideoActionAdapter(RuntimeEnvironment.getApplication(),
                first, false, false, false, second, true);
        assertEquals(VideoActionAdapter.ACTION_RESUME, ((Action) adapter.get(0)).getId());
        first.setResumeMs(96_000);
        adapter.update(first, false, false, false, second, true);
        assertEquals(VideoActionAdapter.ACTION_NEXT_EPISODE, ((Action) adapter.get(0)).getId());
        first.markPlaybackWatched();
        first.setResumeMs(10_000);
        adapter.update(first, false, false, false, second, true);
        assertEquals(VideoActionAdapter.ACTION_RESUME, ((Action) adapter.get(0)).getId());
    }

    private void cacheEarlyExit(Episode episode) {
        CustomApplication.resetLastVideoPlayed();
        PlaybackExitInfoCache.put(new PlaybackExitInfo(episode.getId(), episode.getFileUri(), 20_000, 100_000, false));
    }

    private ActivityController<VideoDetailsActivity> open(Bundle saved) {
        Application app = RuntimeEnvironment.getApplication();
        Intent intent = new Intent(app, VideoDetailsActivity.class)
                .putExtra(VideoDetailsFragment.EXTRA_VIDEO, first)
                .putExtra(VideoDetailsFragment.EXTRA_NEXT_EPISODE, second)
                .putExtra(VideoDetailsFragment.EXTRA_HAS_SHARED_ELEMENT, false);
        return Robolectric.buildActivity(VideoDetailsActivity.class, intent).create(saved).start().resume();
    }

    private static VideoDetailsFragment details(ActivityController<VideoDetailsActivity> activity) {
        return (VideoDetailsFragment) activity.get().getSupportFragmentManager().findFragmentById(R.id.main_browse_fragment);
    }

    private static long firstAction(ActivityController<VideoDetailsActivity> activity) {
        DetailsOverviewRow row = (DetailsOverviewRow) details(activity).getAdapter().get(0);
        return ((Action) row.getActionsAdapter().get(0)).getId();
    }
}
