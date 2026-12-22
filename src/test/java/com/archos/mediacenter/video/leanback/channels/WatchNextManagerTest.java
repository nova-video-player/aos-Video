// Copyright 2026 Courville Software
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

package com.archos.mediacenter.video.leanback.channels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.net.Uri;

import androidx.tvprovider.media.tv.TvContractCompat;

import com.archos.mediacenter.video.leanback.channels.WatchNextManager.Artwork;
import com.archos.mediacenter.video.leanback.channels.WatchNextManager.DiffPlan;
import com.archos.mediacenter.video.leanback.channels.WatchNextManager.ExistingProgram;
import com.archos.mediacenter.video.leanback.channels.WatchNextManager.WatchNextItem;
import com.archos.mediacenter.video.player.PlayerActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class WatchNextManagerTest {

    @Test
    public void eligibleContinueWatching_acceptsInProgressMovie() {
        assertTrue(WatchNextManager.isEligibleContinueWatching(
                120_000, 7_200_000, 0, 0));
    }

    @Test
    public void eligibleContinueWatching_acceptsAnyStartedVideo() {
        // Aligned with VLC: no minimum watch time, 30 seconds into a 2-hour movie is eligible.
        assertTrue(WatchNextManager.isEligibleContinueWatching(
                30_000, 7_200_000, 0, 0));
        assertTrue(WatchNextManager.isEligibleContinueWatching(
                1_000, 7_200_000, 0, 0));
        // Unknown duration stays eligible.
        assertTrue(WatchNextManager.isEligibleContinueWatching(
                30_000, 0, 0, 0));
    }

    @Test
    public void eligibleContinueWatching_rejectsShortClipsAndUnstarted() {
        assertFalse(WatchNextManager.isEligibleContinueWatching(
                5_000, WatchNextManager.MIN_DURATION_MS, 0, 0));
        assertFalse(WatchNextManager.isEligibleContinueWatching(
                0, 7_200_000, 0, 0));
    }

    @Test
    public void eligibleContinueWatching_rejectsWatchedAndCompleted() {
        assertFalse(WatchNextManager.isEligibleContinueWatching(
                120_000, 7_200_000, 0, 1));
        assertFalse(WatchNextManager.isEligibleContinueWatching(
                PlayerActivity.LAST_POSITION_END, 7_200_000, 0, 0));
        // >= 90% fallback threshold
        assertFalse(WatchNextManager.isEligibleContinueWatching(
                6_500_000, 7_200_000, 0, 0));
        // Credits reached
        assertFalse(WatchNextManager.isEligibleContinueWatching(
                6_000_000, 7_200_000, 5_900_000, 0));
    }

    @Test
    public void eligibleContinueWatching_acceptsTraktUnmarkState() {
        // TRAKT_DB_UNMARK = 2 is set when a user manually marks a video unwatched while Trakt sync is pending.
        assertTrue(WatchNextManager.isEligibleContinueWatching(
                120_000, 7_200_000, 0, 2));
    }

    @Test
    public void secondsToUtcMillis_convertsEpochSeconds() {
        assertEquals(1_700_000_000_000L, WatchNextManager.secondsToUtcMillis(1_700_000_000L));
        assertEquals(0L, WatchNextManager.secondsToUtcMillis(0L));
        assertEquals(0L, WatchNextManager.secondsToUtcMillis(-1L));
    }

    @Test
    public void computeNextEpisodeCutoffSeconds_appliesSixtyDayWindow() {
        long now = 1_700_000_000L;
        assertEquals(now - WatchNextManager.NEXT_EPISODE_MAX_AGE_SECONDS,
                WatchNextManager.computeNextEpisodeCutoffSeconds(now));
        assertEquals(1L, WatchNextManager.computeNextEpisodeCutoffSeconds(100L));
    }

    @Test
    public void buildContentId_keepsPathAndStripsCredentials() {
        assertEquals("/storage/emulated/0/Movies/a.mkv",
                WatchNextManager.buildContentId("/storage/emulated/0/Movies/a.mkv"));
        assertEquals("smb://nas/share/a.mkv", WatchNextManager.buildContentId("smb://nas/share/a.mkv"));
        assertEquals("smb://nas:445/share/a.mkv",
                WatchNextManager.buildContentId("smb://user:secret@nas:445/share/a.mkv"));
        assertEquals(null, WatchNextManager.buildContentId(""));
        assertEquals(null, WatchNextManager.buildContentId(null));
    }

    @Test
    public void computeDiff_updatesWhenContentIdMissing() {
        WatchNextItem desired = item(1L, "video:1", 1000L, 120_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://1");
        ExistingProgram legacyRow = new ExistingProgram(
                10L, "video:1", true, 1000L, 120_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://1",
                "content://example/backdrop/1", null);

        DiffPlan plan = WatchNextManager.computeDiff(
                Collections.singletonList(legacyRow), Collections.singletonList(desired));

        assertEquals(1, plan.toUpdate.size());
        assertEquals(10L, plan.toUpdate.get(0).programId);
    }

    @Test
    public void internalProviderId_groupsEpisodesByShowId() {
        assertEquals("show:42", WatchNextManager.buildInternalProviderId(1001L, true, 42L));
        assertEquals("video:1001", WatchNextManager.buildInternalProviderId(1001L, true, 0L));
        assertEquals("video:55", WatchNextManager.buildInternalProviderId(55L, false, 0L));
    }

    @Test
    public void resolveArtwork_prefersEpisodeStillThenBackdropThenPosterThenThumbnailThenFallback() {
        Context context = RuntimeEnvironment.getApplication();
        Artwork episodeStill = WatchNextManager.resolveArtwork(context, true, 99L, true, 20L, 40L, 50L);
        assertEquals(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9, episodeStill.aspectRatio);
        assertEquals(TvArtworkProvider.Source.EPISODE_STILL.uri(context, 99), episodeStill.uri);

        Artwork showBackdrop = WatchNextManager.resolveArtwork(context, true, 99L, false, 20L, 40L, 50L);
        assertEquals(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9, showBackdrop.aspectRatio);
        assertEquals(TvArtworkProvider.Source.SHOW_BACKDROP.uri(context, 40), showBackdrop.uri);

        Artwork movieBackdrop = WatchNextManager.resolveArtwork(context, false, -1L, false, 20L, 30L, 50L);
        assertEquals(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9, movieBackdrop.aspectRatio);
        assertEquals(TvArtworkProvider.Source.MOVIE_BACKDROP.uri(context, 30), movieBackdrop.uri);

        Artwork moviePoster = WatchNextManager.resolveArtwork(context, false, -1L, false, 20L, 0L, 50L);
        assertEquals(TvContractCompat.PreviewPrograms.ASPECT_RATIO_MOVIE_POSTER, moviePoster.aspectRatio);
        assertEquals(TvArtworkProvider.Source.MOVIE_POSTER.uri(context, 20), moviePoster.uri);

        Artwork videoThumbnail = WatchNextManager.resolveArtwork(context, false, -1L, false, 0L, 0L, 77L);
        assertEquals(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9, videoThumbnail.aspectRatio);
        assertEquals(TvArtworkProvider.Source.THUMBNAIL.uri(context, 77), videoThumbnail.uri);

        Artwork fallback = WatchNextManager.resolveArtwork(context, false, -1L, false, 0L, 0L, -1L);
        assertEquals(TvContractCompat.PreviewPrograms.ASPECT_RATIO_MOVIE_POSTER, fallback.aspectRatio);
        assertEquals(Uri.parse("android.resource://" + context.getPackageName() + "/drawable/empty_poster"), fallback.uri);
    }

    @Test
    public void computeDiff_insertsUpdatesDeletesAndRespectsDismissal() {
        WatchNextItem unchangedItem = item(1L, "video:1", 1000L, 120_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://1");
        WatchNextItem updatedItem = item(2L, "video:2", 2000L, 240_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://2");
        WatchNextItem newItem = item(3L, "video:3", 3000L, 180_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://3");
        WatchNextItem dismissedUnchanged = item(4L, "video:4", 4000L, 120_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://4");
        WatchNextItem dismissedReplayed = item(5L, "video:5", 5500L, 300_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://5");

        ExistingProgram existingUnchanged = new ExistingProgram(
                10L, "video:1", true, 1000L, 120_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://1",
                "content://example/backdrop/1", "file:///video/1");
        ExistingProgram existingStalePos = new ExistingProgram(
                20L, "video:2", true, 1500L, 100_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://2",
                "content://example/backdrop/2", "file:///video/2");
        ExistingProgram existingRemoved = new ExistingProgram(
                99L, "video:99", true, 900L, 60_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://99",
                "content://example/backdrop/99", "file:///video/99");
        ExistingProgram existingDismissed = new ExistingProgram(
                40L, "video:4", false, 4000L, 120_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://4",
                "content://example/backdrop/4", "file:///video/4");
        ExistingProgram existingDismissedOld = new ExistingProgram(
                50L, "video:5", false, 5000L, 120_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://5",
                "content://example/backdrop/5", "file:///video/5");

        DiffPlan plan = WatchNextManager.computeDiff(
                Arrays.asList(existingUnchanged, existingStalePos, existingRemoved,
                        existingDismissed, existingDismissedOld),
                Arrays.asList(unchangedItem, updatedItem, newItem, dismissedUnchanged, dismissedReplayed));

        assertEquals(Arrays.asList(99L, 50L), plan.toDelete);
        assertEquals(1, plan.toUpdate.size());
        assertEquals(20L, plan.toUpdate.get(0).programId);
        assertEquals("video:2", plan.toUpdate.get(0).item.internalProviderId);
        assertEquals(2, plan.toInsert.size());
        assertEquals("video:3", plan.toInsert.get(0).internalProviderId);
        assertEquals("video:5", plan.toInsert.get(1).internalProviderId);
    }

    @Test
    public void computeDiff_updatesWhenArtworkChanges() {
        WatchNextItem desired = item(1L, "show:7", 2000L, 120_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://ep1");
        ExistingProgram existingOldArt = new ExistingProgram(
                10L, "show:7", true, 2000L, 120_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://ep1",
                "content://example/old-backdrop/7", "file:///video/7");

        DiffPlan plan = WatchNextManager.computeDiff(
                Collections.singletonList(existingOldArt),
                Collections.singletonList(desired));

        assertTrue(plan.toDelete.isEmpty());
        assertTrue(plan.toInsert.isEmpty());
        assertEquals(1, plan.toUpdate.size());
        assertEquals(10L, plan.toUpdate.get(0).programId);
    }

    @Test
    public void computeDiff_deletesDuplicateExistingRows() {
        WatchNextItem desired = item(1L, "show:7", 2000L, 120_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://ep1");
        ExistingProgram first = new ExistingProgram(
                10L, "show:7", true, 2000L, 120_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://ep1",
                "content://example/backdrop/1", "file:///video/1");
        ExistingProgram dup = new ExistingProgram(
                11L, "show:7", true, 1500L, 60_000,
                TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, "intent://ep1",
                "content://example/backdrop/1", "file:///video/1");

        DiffPlan plan = WatchNextManager.computeDiff(
                Arrays.asList(first, dup),
                Collections.singletonList(desired));

        assertEquals(Collections.singletonList(11L), plan.toDelete);
        assertTrue(plan.toUpdate.isEmpty());
        assertTrue(plan.toInsert.isEmpty());
    }

    private static WatchNextItem item(long videoId, String providerId, long engagementMs,
                                      int positionMs, int watchNextType, String intentUri) {
        return new WatchNextItem(
                videoId,
                providerId,
                TvContractCompat.WatchNextPrograms.TYPE_MOVIE,
                watchNextType,
                "Title " + videoId,
                null,
                -1,
                -1,
                "2024",
                7.5f,
                "Plot",
                positionMs,
                positionMs,
                7_200_000,
                0L,
                engagementMs,
                0,
                Uri.parse("content://example/backdrop/" + videoId),
                TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9,
                intentUri,
                "file:///video/" + videoId
        );
    }
}
