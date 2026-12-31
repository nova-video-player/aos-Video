// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mockStatic;

import android.app.Application;

import com.archos.mediacenter.video.CustomApplication;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class OpenSubtitlesApiHelperTest {
    @Test
    public void loginRejectsNullTokensAndAcceptsValidResponses() throws Exception {
        try (MockWebServer server = new MockWebServer();
             MockedStatic<CustomApplication> app = mockStatic(CustomApplication.class)) {
            app.when(CustomApplication::getNovaShortVersion).thenReturn("test");
            OpenSubtitlesApiHelper.getInstance();
            server.enqueue(new MockResponse().setBody("{\"token\":null}"));
            server.enqueue(new MockResponse().setBody("{\"token\":\"sample\"}"));
            server.enqueue(new MockResponse().setBody("{}"));
            String local = server.url("/").toString();
            OpenSubtitlesApiHelper.setBaseUrl(local);
            assertFalse(OpenSubtitlesApiHelper.login("test", "user", "fixture"));
            assertFalse(OpenSubtitlesApiHelper.isAuthenticated());
            assertTrue(OpenSubtitlesApiHelper.login("test", "user", "fixture"));
            assertEquals("sample", OpenSubtitlesApiHelper.getAuthToken());
            OpenSubtitlesApiHelper.setBaseUrl(local);
            OpenSubtitlesApiHelper.logout();
        }
    }
}
