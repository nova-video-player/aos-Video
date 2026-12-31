// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.leanback.overlay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.utils.ActiveOperationMonitor;
import com.archos.mediascraper.AutoScrapeService;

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
    public void rescanShowsWhileConnectingAndClearsAfterLastUnreachableShare() {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            View overlay = activity.getLayoutInflater().inflate(R.layout.leanback_overlay, null);
            View group = overlay.findViewById(R.id.progress_group);
            TextView badge = overlay.findViewById(R.id.badge);
            ScannerAndScraperProgress progress = new ScannerAndScraperProgress(activity, overlay);
            progress.resume();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(View.GONE, group.getVisibility());

            // Unreachable shares never send a per-folder SCAN_STARTED broadcast.
            long batch = AutoScrapeService.startNetworkScanBatch(2);
            try {
                shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS);
                assertEquals(View.VISIBLE, group.getVisibility());
                assertEquals(activity.getString(R.string.badge_domain_network) + ":"
                        + activity.getString(R.string.badge_op_scan), badge.getText().toString());
                AutoScrapeService.completeNetworkScan(batch, false, false);
                shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS);
                assertEquals(View.VISIBLE, group.getVisibility());
                AutoScrapeService.completeNetworkScan(batch, false, false);
                shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS);
                assertEquals(View.GONE, group.getVisibility());
            } finally {
                AutoScrapeService.resetNetworkScanCount();
                progress.pause();
                progress.destroy();
            }
        }
    }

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
