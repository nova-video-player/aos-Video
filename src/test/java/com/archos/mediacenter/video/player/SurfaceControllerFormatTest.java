// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.view.SurfaceView;
import android.view.TextureView;
import android.widget.FrameLayout;

import com.archos.mediacenter.video.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, manifest = Config.NONE, sdk = 23)
public class SurfaceControllerFormatTest {

    private SurfaceController mController;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout root = new FrameLayout(context);
        SurfaceView surface = new SurfaceView(context);
        surface.setId(R.id.surface_view);
        TextureView effect = new TextureView(context);
        effect.setId(R.id.gl_surface_view);
        root.addView(surface);
        root.addView(effect);
        mController = new SurfaceController(root);
    }

    // The per-video restore runs before the video size is known: in portrait the format set used
    // once the size arrives (video much wider than the screen) must hold the restored format too.
    @Test
    public void restoredFormatSurvivesTheVideoSizeInPortrait() {
        mController.setScreenSize(1080, 2400);
        mController.restoreVideoState(SurfaceController.VideoFormat.FORCE43, 134, 100, 100);
        mController.setVideoSize(1920, 1080, 1.0);
        assertEquals(SurfaceController.VideoFormat.FORCE43, mController.getCurrentVideoFormat());
        assertEquals(134, mController.getZoomPercent());
    }

    @Test
    public void restoredFormatSurvivesTheVideoSizeInLandscape() {
        mController.setScreenSize(2400, 1080);
        mController.restoreVideoState(SurfaceController.VideoFormat.FORCE169, 110, 100, 100);
        mController.setVideoSize(1920, 1080, 1.0);
        assertEquals(SurfaceController.VideoFormat.FORCE169, mController.getCurrentVideoFormat());
    }

    @Test
    public void restoreAndResetCoverTheStretch() {
        mController.setScreenSize(2400, 1080);
        mController.restoreVideoState(SurfaceController.VideoFormat.ORIGINAL, 100, 100, 134);
        assertEquals(134, mController.getStretchHeightPercent());
        assertTrue(mController.isPictureAdjusted());
        mController.resetPictureSize();
        assertEquals(100, mController.getStretchHeightPercent());
        assertFalse(mController.isPictureAdjusted());
    }

    // While stretched, the first format button press only resets, keeping the format.
    @Test
    public void formatButtonFirstCancelsTheStretch() {
        mController.setScreenSize(2400, 1080);
        mController.restoreVideoState(SurfaceController.VideoFormat.FORCE43, 100, 110, 100);
        mController.switchVideoFormat();
        assertEquals(SurfaceController.VideoFormat.FORCE43, mController.getCurrentVideoFormat());
        assertFalse(mController.isPictureAdjusted());
        mController.switchVideoFormat();
        assertEquals(SurfaceController.VideoFormat.FORCE169, mController.getCurrentVideoFormat());
    }

    @Test
    public void stretchIsClampedLikeTheZoom() {
        mController.setStretchPercent(10, 500);
        assertEquals(SurfaceController.ZOOM_MIN_PERCENT, mController.getStretchWidthPercent());
        assertEquals(SurfaceController.ZOOM_MAX_PERCENT, mController.getStretchHeightPercent());
    }

    // AUTO (Optimized) only exists in the set used for videos much wider than the screen.
    @Test
    public void restoredOptimizedFallsBackToOriginalWhereUnavailable() {
        mController.setScreenSize(2400, 1080);
        mController.restoreVideoState(SurfaceController.VideoFormat.AUTO, 120, 100, 100);
        mController.setVideoSize(1920, 1080, 1.0);
        assertEquals(SurfaceController.VideoFormat.ORIGINAL, mController.getCurrentVideoFormat());
        mController.setScreenSize(1080, 2400);
        assertEquals(SurfaceController.VideoFormat.AUTO, mController.getCurrentVideoFormat());
    }
}
