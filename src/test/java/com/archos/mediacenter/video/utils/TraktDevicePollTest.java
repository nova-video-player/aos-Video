// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.utils;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Looper;

import com.archos.mediacenter.utils.trakt.Trakt;
import com.archos.mediacenter.video.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class TraktDevicePollTest {
    private final Trakt.deviceCode code = new Trakt.deviceCode();
    private final TraktDevicePoll.Callback callback = mock(TraktDevicePoll.Callback.class);
    private final ExecutorService worker = mock(ExecutorService.class);
    private final TraktDevicePoll poll = new TraktDevicePoll(worker, callback);
    private MockedStatic<Trakt> trakt;

    @Before
    public void setUp() {
        code.device_code = "test-code";
        code.expires_in = 60;
        code.interval = 2;
        trakt = mockStatic(Trakt.class);
        // Keep the worker deterministic while advancing the main looper's clock.
        doAnswer(call -> {
            call.getArgument(0, Runnable.class).run();
            return null;
        }).when(worker).execute(any(Runnable.class));
    }

    @After
    public void tearDown() {
        poll.cancel();
        trakt.close();
    }

    private static void advance(int seconds) {
        shadowOf(Looper.getMainLooper()).idleFor(seconds, TimeUnit.SECONDS);
    }

    @Test
    public void rateLimitSlowsDownSubsequentPendingPollsUntilSuccess() {
        Trakt.accessToken token = new Trakt.accessToken();
        trakt.when(() -> Trakt.pollDeviceCode(code.device_code))
                .thenThrow(new Trakt.DeviceCodePollError(429)).thenReturn(null).thenReturn(token);
        poll.start(code);
        advance(8);
        trakt.verify(() -> Trakt.pollDeviceCode(code.device_code), times(1));
        advance(7);
        trakt.verify(() -> Trakt.pollDeviceCode(code.device_code), times(2));
        verifyNoInteractions(callback);
        advance(1);
        verify(callback).complete(token, 0);
        advance(60);
        verifyNoMoreInteractions(callback);
    }

    @Test
    public void invalidIntervalDefaultsToFiveSecondsAndDenialStopsPolling() {
        code.interval = 0;
        trakt.when(() -> Trakt.pollDeviceCode(code.device_code))
                .thenThrow(new Trakt.DeviceCodePollError(418));
        poll.start(code);
        advance(4);
        trakt.verifyNoInteractions();
        advance(1);
        verify(callback).complete(null, R.string.trakt_device_auth_denied);
        advance(60);
        trakt.verify(() -> Trakt.pollDeviceCode(code.device_code), times(1));
    }

    @Test
    public void expiredCodeStopsBeforeLocalDeadline() {
        trakt.when(() -> Trakt.pollDeviceCode(code.device_code))
                .thenThrow(new Trakt.DeviceCodePollError(410));
        poll.start(code);
        advance(2);
        verify(callback).complete(null, R.string.trakt_device_auth_timeout);
    }

    @Test
    public void networkFailureIsNotPendingApproval() {
        trakt.when(() -> Trakt.pollDeviceCode(code.device_code)).thenThrow(new IOException());
        poll.start(code);
        advance(2);
        verify(callback).complete(null, R.string.trakt_device_auth_unavailable);
    }

    @Test
    public void timeoutWhileRequestIsInFlightIgnoresLateToken() {
        Runnable[] request = new Runnable[1];
        doAnswer(call -> {
            request[0] = call.getArgument(0);
            return null;
        }).when(worker).execute(any(Runnable.class));
        trakt.when(() -> Trakt.pollDeviceCode(code.device_code)).thenReturn(new Trakt.accessToken());
        poll.start(code);
        advance(60);
        verify(callback).complete(null, R.string.trakt_device_auth_timeout);
        request[0].run();
        advance(1);
        verifyNoMoreInteractions(callback);
    }

    @Test
    public void cancellationWhilePollingDiscardsToken() {
        trakt.when(() -> Trakt.pollDeviceCode(code.device_code)).thenAnswer(call -> {
            poll.cancel();
            return new Trakt.accessToken();
        });
        poll.start(code);
        advance(60);
        verify(worker).shutdownNow();
        verifyNoInteractions(callback);
    }
}
