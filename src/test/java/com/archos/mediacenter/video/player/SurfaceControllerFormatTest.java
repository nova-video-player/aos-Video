// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.player;

import static org.junit.Assert.assertEquals;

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
        mController.restoreVideoState(SurfaceController.VideoFormat.FORCE43, 134);
        mController.setVideoSize(1920, 1080, 1.0);
        assertEquals(SurfaceController.VideoFormat.FORCE43, mController.getCurrentVideoFormat());
        assertEquals(134, mController.getZoomPercent());
    }

    @Test
    public void restoredFormatSurvivesTheVideoSizeInLandscape() {
        mController.setScreenSize(2400, 1080);
        mController.restoreVideoState(SurfaceController.VideoFormat.FORCE169, 110);
        mController.setVideoSize(1920, 1080, 1.0);
        assertEquals(SurfaceController.VideoFormat.FORCE169, mController.getCurrentVideoFormat());
    }

    // AUTO (Optimized) only exists in the set used for videos much wider than the screen.
    @Test
    public void restoredOptimizedFallsBackToOriginalWhereUnavailable() {
        mController.setScreenSize(2400, 1080);
        mController.restoreVideoState(SurfaceController.VideoFormat.AUTO, 120);
        mController.setVideoSize(1920, 1080, 1.0);
        assertEquals(SurfaceController.VideoFormat.ORIGINAL, mController.getCurrentVideoFormat());
        mController.setScreenSize(1080, 2400);
        assertEquals(SurfaceController.VideoFormat.AUTO, mController.getCurrentVideoFormat());
    }
}
