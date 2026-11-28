// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Application;
import android.content.Context;
import android.net.Uri;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, manifest = Config.NONE, sdk = 23)
public class VideoZoomStoreTest {

    private Context mContext;

    @Before
    public void setUp() {
        mContext = RuntimeEnvironment.getApplication();
        PrivateMode.setActive(mContext, false);
    }

    @After
    public void tearDown() {
        PrivateMode.setActive(mContext, false);
    }

    private static Uri uri(int i) {
        return Uri.parse("smb://server/share/movie" + i + ".mkv");
    }

    @Test
    public void savesFormatWithZoomPerVideo() {
        VideoZoomStore.save(mContext, uri(1), SurfaceController.VideoFormat.FORCE43, 134);
        VideoZoomStore.Entry entry = VideoZoomStore.get(mContext, uri(1));
        assertNotNull(entry);
        assertEquals(SurfaceController.VideoFormat.FORCE43, entry.format);
        assertEquals(134, entry.zoomPercent);
        assertNull(VideoZoomStore.get(mContext, uri(2)));
    }

    @Test
    public void defaultZoomRemovesEntry() {
        VideoZoomStore.save(mContext, uri(1), SurfaceController.VideoFormat.FORCE43, 134);
        VideoZoomStore.save(mContext, uri(1), SurfaceController.VideoFormat.FORCE43, SurfaceController.ZOOM_DEFAULT_PERCENT);
        assertNull(VideoZoomStore.get(mContext, uri(1)));
    }

    @Test
    public void privateModeNeitherReadsNorWrites() {
        VideoZoomStore.save(mContext, uri(1), SurfaceController.VideoFormat.ORIGINAL, 120);
        PrivateMode.setActive(mContext, true);
        assertNull(VideoZoomStore.get(mContext, uri(1)));
        VideoZoomStore.save(mContext, uri(2), SurfaceController.VideoFormat.ORIGINAL, 120);
        PrivateMode.setActive(mContext, false);
        assertNotNull(VideoZoomStore.get(mContext, uri(1)));
        assertNull(VideoZoomStore.get(mContext, uri(2)));
    }

    @Test
    public void capDropsLeastRecentlyUsed() throws InterruptedException {
        for (int i = 0; i < 201; i++) {
            VideoZoomStore.save(mContext, uri(i), SurfaceController.VideoFormat.ORIGINAL, 110);
            if (i == 0) Thread.sleep(2); // uri(0) strictly oldest
        }
        assertNull(VideoZoomStore.get(mContext, uri(0)));
        assertNotNull(VideoZoomStore.get(mContext, uri(1)));
        assertNotNull(VideoZoomStore.get(mContext, uri(200)));
    }
}
