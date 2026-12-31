// Copyright 2026 Nova Video Player
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.leanback.overlay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.pm.PackageManager;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;

import com.archos.mediacenter.video.R;
import com.archos.mediaprovider.video.LoaderUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, qualifiers = "land-television-xhdpi")
public class OverlayTest {
    @Test
    public void activityOverlayRestoresClockAndRechecksScrapeOnResume() {
        ActivityController<FragmentActivity> controller = Robolectric.buildActivity(FragmentActivity.class);
        FragmentActivity activity = controller.get();
        shadowOf(activity.getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK, true);
        activity.setTheme(R.style.MyLeanbackTheme);
        controller.create();
        activity.setContentView(new View(activity));
        Overlay.attachToActivity(activity);
        LoaderUtils.setScrapeInProgress(true);
        try {
            controller.start().resume().visible();
            shadowOf(Looper.getMainLooper()).idle();
            View overlay = activity.findViewById(R.id.overlay_root);
            TextView clock = overlay.findViewById(R.id.clock);
            View progress = overlay.findViewById(R.id.progress_group);
            assertEquals(View.VISIBLE, clock.getVisibility());
            assertFalse(clock.getText().toString().isEmpty());
            assertEquals(View.VISIBLE, progress.getVisibility());

            controller.pause();
            assertEquals(View.GONE, overlay.getVisibility());
            LoaderUtils.setScrapeInProgress(false);
            controller.resume();
            shadowOf(Looper.getMainLooper()).idle();
            assertSame(overlay, activity.findViewById(R.id.overlay_root));
            assertEquals(View.VISIBLE, overlay.getVisibility());
            assertEquals(View.VISIBLE, clock.getVisibility());
            assertEquals(View.GONE, progress.getVisibility());
        } finally {
            LoaderUtils.setScrapeInProgress(false);
            controller.pause().stop().destroy();
        }
    }
}
