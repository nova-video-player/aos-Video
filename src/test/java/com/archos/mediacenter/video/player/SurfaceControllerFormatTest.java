// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.player;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

import android.app.Application;
import android.content.Context;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;

import com.archos.mediacenter.video.R;
import com.archos.medialib.IMediaPlayer;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, manifest = Config.NONE, sdk = 30)
public class SurfaceControllerFormatTest {

    private SurfaceController mController;
    private FrameLayout root;
    private TextureView subtitle;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        root = new FrameLayout(context);
        SurfaceView surface = new SurfaceView(context);
        surface.setId(R.id.surface_view);
        TextureView effect = new TextureView(context);
        effect.setId(R.id.gl_surface_view);
        subtitle = new TextureView(context);
        subtitle.setId(R.id.gl_subtitle_view);
        for (View view : new View[]{surface, effect, subtitle}) {
            root.addView(view, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        }
        mController = new SurfaceController(root);
    }

    private void checkVideoBox(int screenW, int screenH, int expectedTop, int cropHeight) {
        root.measure(View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, screenW, screenH);
        View video = mController.getView();
        assertEquals(expectedTop, video.getTop() - subtitle.getTop());
        mController.setVideoBoxListener((x, y, w, h, topCropCanvasHeight, originalFourThree) -> {
            assertEquals(video.getLeft() - subtitle.getLeft(), x);
            assertEquals(expectedTop, y);
            assertEquals(video.getWidth(), w);
            assertEquals(video.getHeight(), h);
            assertEquals(cropHeight, topCropCanvasHeight);
        });
        // The listener replays cached geometry immediately. Remove it before the next layout.
        mController.setVideoBoxListener(null);
    }

    @Test
    public void measuredSurfacesFollowGeometryAcrossLayoutChanges() throws Exception {
        mController.setMediaPlayer(mock(IMediaPlayer.class));
        // Reuse the controller across rows so a leaked orientation, crop, or margin is observable.
        for (SurfaceGeometryTest.Example row : SurfaceGeometryTest.examples()) {
            SurfaceGeometry.Display d = row.display();
            SurfaceGeometry.Picture p = row.picture();
            mController.mFullScreenWithCutout = d.allowCutout();
            mController.mCutBothSidesX = d.mirrorCutout();
            mController.setCutoutMetrics(d.left(), d.top(), d.right(), d.bottom());
            mController.setScreenSize(d.width(), d.height());
            mController.setVideoSize(p.width(), p.height(), p.pixelAspect());
            mController.restoreVideoState(p.format(), p.zoom(), p.stretchWidth(), p.stretchHeight());
            mController.setProjectorMode(row.projector());
            for (boolean glVideo : new boolean[]{false, true}) {
                mController.setGLSupportEnabled(glVideo);
                for (int category : new int[]{SurfaceController.SUBTITLE_CATEGORY_PLAIN_TEXT,
                        SurfaceController.SUBTITLE_CATEGORY_GFX, SurfaceController.SUBTITLE_CATEGORY_ASS}) {
                    mController.setSubtitleLayoutMode(category, row.bars());
                    checkMeasuredExample(row);
                }
            }
        }
    }

    @Test
    public void originalFourThreeUsesTheVideoSurfaceWithinTheCutoutPolicy() {
        mController.setMediaPlayer(mock(IMediaPlayer.class));
        mController.setScreenSize(1080, 2400);
        mController.setCutoutMetrics(80, 60, 0, 0);
        mController.setVideoSize(1440, 1080, 1);
        mController.setVideoFormat(SurfaceController.VideoFormat.ORIGINAL);
        // Portrait: 1000 usable pixels across, hence a 750-pixel-high picture.
        checkVideoBox(1080, 2400, 855, 0);
        assertEquals(1000, subtitle.getWidth());
        assertEquals(750, mController.getView().getHeight());
        assertEquals(80, subtitle.getLeft());

        boolean[] original = {false};
        mController.setVideoBoxListener((x, y, w, h, cropHeight, originalFourThree) ->
                original[0] = originalFourThree);
        assertTrue(original[0]); // Late listener replay.
        mController.mFullScreenWithCutout = true;
        mController.updateSurface();
        assertTrue(original[0]);
        assertEquals(810, mController.getView().getLayoutParams().height);
        mController.setScreenSize(2400, 1080);
        mController.mFullScreenWithCutout = false;
        mController.setCutoutMetrics(100, 0, 0, 0);
        assertTrue(original[0]);
        assertEquals(1440, mController.getView().getLayoutParams().width);
        mController.setZoomPercent(99);
        assertFalse(original[0]);
        mController.resetPictureSize();
        assertTrue(original[0]);
        mController.setVideoFormat(SurfaceController.VideoFormat.FORCE43);
        assertFalse(original[0]); // Same box, different placement policy.
        mController.setVideoFormat(SurfaceController.VideoFormat.ORIGINAL);
        mController.setStretchPercent(110, 100);
        assertFalse(original[0]);
        mController.resetPictureSize();
        mController.setVideoSize(1920, 1080, 1);
        assertFalse(original[0]);
    }

    private void checkMeasuredExample(SurfaceGeometryTest.Example row) {
        root.measure(View.MeasureSpec.makeMeasureSpec(row.display().width(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(row.display().height(), View.MeasureSpec.EXACTLY));
        root.layout(0, 0, row.display().width(), row.display().height());
        View video = mController.getView();
        assertArrayEquals(row.name() + " video", row.video(),
                new int[]{video.getLeft(), video.getTop(), video.getWidth(), video.getHeight()});
        assertArrayEquals(row.name() + " subtitle", row.subtitle(),
                new int[]{subtitle.getLeft(), subtitle.getTop(), subtitle.getWidth(), subtitle.getHeight()});
        // Check the measured views so centering the whole overlay on the display by
        // mistake is caught even if the native video box compensates for that offset.
        assertEquals(row.name() + " horizontal reading center",
                video.getLeft() + video.getWidth() / 2.0,
                subtitle.getLeft() + subtitle.getWidth() / 2.0, 0.5);
        int[] reported = new int[6];
        mController.setVideoBoxListener((x, y, w, h, cropHeight, original) -> {
            reported[0] = x;
            reported[1] = y;
            reported[2] = w;
            reported[3] = h;
            reported[4] = cropHeight;
            reported[5] = original ? 1 : 0;
        });
        mController.setVideoBoxListener(null);
        assertArrayEquals(row.name() + " native box", new int[]{video.getLeft() - subtitle.getLeft(),
                video.getTop() - subtitle.getTop(), video.getWidth(), video.getHeight(),
                row.nativeHints()[1], row.nativeHints()[0]}, reported);
    }

    @Test
    public void projectorAndCenteredVideoReportTheirActualOrigin() {
        mController.setMediaPlayer(mock(IMediaPlayer.class));
        mController.setScreenSize(1920, 1080);
        mController.setVideoSize(718, 576, 16.0 / 15);
        mController.setVideoFormat(SurfaceController.VideoFormat.FORCE239);
        checkVideoBox(1920, 1080, 138, 0);
        mController.setProjectorMode(true);
        checkVideoBox(1920, 1080, 0, 0);
        assertEquals(1080, subtitle.getHeight());
        mController.setSubtitleLayoutMode(SurfaceController.SUBTITLE_CATEGORY_ASS, false);
        checkVideoBox(1920, 1080, 0, 0);
        assertEquals(0, subtitle.getTop());
        assertEquals(803, subtitle.getHeight());
        mController.setGLSupportEnabled(true);
        checkVideoBox(1920, 1080, 0, 0);
        mController.setProjectorMode(false);
        checkVideoBox(1920, 1080, 0, 0);
        assertEquals(138, subtitle.getTop());
    }

    @Test
    public void projectorCropKeepsTheVisibleSubtitleCanvasAtTheTop() {
        mController.setMediaPlayer(mock(IMediaPlayer.class));
        mController.setScreenSize(1920, 1080);
        mController.setVideoSize(1440, 1080, 1);
        mController.setVideoFormat(SurfaceController.VideoFormat.FILL);
        checkVideoBox(1920, 1080, -180, 0);
        mController.setProjectorMode(true);
        checkVideoBox(1920, 1080, 0, 1080);
        assertEquals(1080, subtitle.getHeight());
        mController.setProjectorMode(false);
        checkVideoBox(1920, 1080, -180, 0);
    }

    @Test
    public void projectorKeepsCutoutMarginAndHorizontalCrop() {
        mController.setMediaPlayer(mock(IMediaPlayer.class));
        mController.setScreenSize(1080, 1920);
        mController.setVideoSize(1920, 1080, 1);
        mController.setCutoutMetrics(0, 80, 0, 0);
        mController.setProjectorMode(true);
        mController.setVideoFormat(SurfaceController.VideoFormat.ORIGINAL);
        checkVideoBox(1080, 1920, 40, 0);
        mController.setVideoFormat(SurfaceController.VideoFormat.FILL);
        checkVideoBox(1080, 1920, 0, 0);
        assertTrue(mController.getVideoBoxLeft() < 0);
        assertEquals(1080, subtitle.getWidth());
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
