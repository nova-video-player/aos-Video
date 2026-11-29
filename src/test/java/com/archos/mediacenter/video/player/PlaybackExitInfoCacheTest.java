// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.player;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Application;
import android.net.Uri;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, manifest = Config.NONE, sdk = 23)
public class PlaybackExitInfoCacheTest {

    @Before
    public void setUp() {
        PlaybackExitInfoCache.put(null);
    }

    @After
    public void tearDown() {
        PlaybackExitInfoCache.put(null);
    }

    private static Uri uri(String name) {
        return Uri.parse("smb://server/share/" + name + ".mkv");
    }

    private static PlaybackExitInfo snapshot(long videoId, Uri uri, int positionMs) {
        return new PlaybackExitInfo(videoId, uri, positionMs, 0, false);
    }

    @Test
    public void knownPlayerIdentityTakesPrecedenceOverDisplayedFallback() {
        PlaybackExitInfoCache.put(snapshot(1, uri("a"), 1000));

        assertNull(PlaybackExitInfoCache.take(2, uri("b"), 1, uri("a")));
        assertNull(PlaybackExitInfoCache.take(1, uri("a")));
    }

    @Test
    public void fallbackIsUsedOnlyWhenBothPlayerIdentityPartsAreUnavailable() {
        PlaybackExitInfoCache.put(snapshot(1, uri("a"), 1000));

        assertNotNull(PlaybackExitInfoCache.take(-1, null, 1, uri("a")));
    }

    @Test
    public void fallbackIsIgnoredWhenOnePlayerIdentityPartIsAvailable() {
        PlaybackExitInfoCache.put(snapshot(1, uri("a"), 1000));

        assertNull(PlaybackExitInfoCache.take(-1, uri("b"), 1, uri("a")));
    }

    @Test
    public void fallbackMismatchClearsTheSnapshot() {
        PlaybackExitInfoCache.put(snapshot(1, uri("a"), 1000));

        assertNull(PlaybackExitInfoCache.take(-1, null, 2, uri("b")));
        assertNull(PlaybackExitInfoCache.take(1, uri("a")));
    }

    @Test
    public void playerMismatchClearsTheSnapshot() {
        PlaybackExitInfoCache.put(snapshot(1, uri("a"), 1000));

        assertNull(PlaybackExitInfoCache.take(2, uri("b")));
        assertNull(PlaybackExitInfoCache.take(1, uri("a")));
    }
}
