// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.leanback.details;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mockStatic;

import android.app.Application;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.leanback.widget.Action;
import androidx.leanback.widget.DetailsOverviewRow;

import com.archos.environment.ArchosUtils;
import com.archos.mediacenter.video.CustomApplication;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.adapters.object.Episode;
import com.archos.mediacenter.video.player.PlaybackExitInfo;
import com.archos.mediacenter.video.player.PlaybackExitInfoCache;
import com.archos.mediacenter.video.utils.PlayUtils;
import com.archos.mediaprovider.VideoDb;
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
