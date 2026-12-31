// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.leanback.overlay;

import static org.junit.Assert.assertFalse;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.view.View;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.utils.ActiveOperationMonitor;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class ScannerAndScraperProgressTest {
    @Test
    public void onePollPerSecondOnlyWhileResumed() {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup();
             MockedStatic<ActiveOperationMonitor> monitor = mockStatic(ActiveOperationMonitor.class)) {
            Activity activity = controller.get();
            View overlay = activity.getLayoutInflater().inflate(R.layout.leanback_overlay, null);
            ScannerAndScraperProgress progress = new ScannerAndScraperProgress(activity, overlay);
            assertFalse(progress.mRepeatHandler.hasMessages(0));
            progress.resume();
            progress.resume();
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS);
            monitor.verify(() -> ActiveOperationMonitor.updateKeepScreenOn(activity), times(2));
            progress.pause();
            assertFalse(progress.mRepeatHandler.hasMessages(0));
            progress.resume();
            progress.destroy();
            assertFalse(progress.mRepeatHandler.hasMessages(0));
        }
    }
}
