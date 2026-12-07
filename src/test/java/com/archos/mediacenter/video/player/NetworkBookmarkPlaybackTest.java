// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.player;

import android.app.Application;

import com.archos.mediacenter.utils.videodb.VideoDbInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.robolectric.util.ReflectionHelpers.setField;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class NetworkBookmarkPlaybackTest {
    @Test
    public void rewatchFromNetworkBookmarkUsesLibraryIdentityAndRemotePlaybackSettings() {
        PlayerActivity activity = Robolectric.buildActivity(PlayerActivity.class).get();
        setField(activity, "mResume", PlayerActivity.RESUME_FROM_REMOTE_POS);
        VideoDbInfo local = new VideoDbInfo("sftp://server/movie.mkv");
        local.id = 71;
        local.scraperMovieId = "1642568";
        local.traktSeen = 1;
        local.watchSession = "previous-viewing";
        local.watchRevision = 42;
        local.resume = 41_916;
        VideoDbInfo network = new VideoDbInfo(local.uri);
        network.resume = 1_021_144;
        network.bookmark = 750_000;
        network.audioTrack = 2;
        network.subtitleTrack = 1;
        network.subtitleLanguage = "en";
        network.subtitleDelay = 300;
        network.subtitleRatio = 25;

        PlayerService service = mock(PlayerService.class);
        when(service.getResumeCandidate(PlayerService.ResumeSource.LOCAL)).thenReturn(local.resume);
        when(service.getResumeCandidate(PlayerService.ResumeSource.NETWORK)).thenReturn(network.resume);
        PlayerService previousService = PlayerService.sPlayerService;
        PlayerService.sPlayerService = service;
        try {
            activity.new PlayerListener().onVideoDb(local, network);
            verify(service).setVideoInfo(local, PlayerService.ResumeSource.NETWORK);
            assertEquals("1642568", local.scraperMovieId);
            assertEquals(1, local.traktSeen);
            assertEquals("previous-viewing", local.watchSession);
            assertEquals(42, local.watchRevision);
            assertEquals(network.resume, local.resume);
            assertEquals(network.bookmark, local.bookmark);
            assertEquals(network.audioTrack, local.audioTrack);
            assertEquals(network.subtitleTrack, local.subtitleTrack);
            assertEquals(network.subtitleLanguage, local.subtitleLanguage);
            assertEquals(network.subtitleDelay, local.subtitleDelay);
            assertEquals(network.subtitleRatio, local.subtitleRatio);
        } finally {
            PlayerService.sPlayerService = previousService;
        }
    }
}
