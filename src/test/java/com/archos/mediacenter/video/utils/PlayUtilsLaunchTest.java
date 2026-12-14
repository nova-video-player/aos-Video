// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.utils;

import android.app.Application;
import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.player.ExternalPlayerService;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class PlayUtilsLaunchTest {
    @Test
    @Config(sdk = {28, 34})
    public void deniedLaunchForResultStopsServiceAndShowsError() {
        Context context = ApplicationProvider.getApplicationContext();
        Intent intent = new Intent(Intent.ACTION_VIEW);
        ExternalPlayerWithResultStarter starter = mock(ExternalPlayerWithResultStarter.class);
        doThrow(new SecurityException("resolver is not exported")).when(starter).startActivityWithResultListener(intent);

        try (MockedStatic<ExternalPlayerService> service = mockStatic(ExternalPlayerService.class)) {
            PlayUtils.launchPlayerActivity(context, intent, starter);
            service.verify(() -> ExternalPlayerService.startService(context));
            service.verify(() -> ExternalPlayerService.stopService(context));
        }
        assertEquals(context.getString(R.string.no_application_to_open_file), ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void deniedDirectLaunchShowsError() {
        Context context = spy((Context) ApplicationProvider.getApplicationContext());
        Intent intent = new Intent(Intent.ACTION_VIEW);
        doThrow(new SecurityException("resolver is not exported")).when(context).startActivity(intent);
        try (MockedStatic<ExternalPlayerService> service = mockStatic(ExternalPlayerService.class)) {
            PlayUtils.launchPlayerActivity(context, intent, null);
            service.verifyNoInteractions();
        }
        assertEquals(context.getString(R.string.no_application_to_open_file), ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void successfulLaunchForResultKeepsServiceUntilPlayerReturns() {
        Context context = ApplicationProvider.getApplicationContext();
        ExternalPlayerWithResultStarter starter = mock(ExternalPlayerWithResultStarter.class);
        Intent intent = new Intent(Intent.ACTION_VIEW);
        try (MockedStatic<ExternalPlayerService> service = mockStatic(ExternalPlayerService.class)) {
            PlayUtils.launchPlayerActivity(context, intent, starter);
            verify(starter).startActivityWithResultListener(intent);
            service.verify(() -> ExternalPlayerService.startService(context));
            service.verify(() -> ExternalPlayerService.stopService(context), never());
        }
    }
}
