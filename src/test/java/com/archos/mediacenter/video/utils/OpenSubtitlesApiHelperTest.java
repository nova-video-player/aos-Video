// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mockStatic;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import com.archos.mediacenter.video.CustomApplication;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.IOException;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class OpenSubtitlesApiHelperTest {
    @Test
    public void verificationLeavesActiveSessionAndSavedAccountAloneUntilAccepted() throws Exception {
        SharedPreferences account = RuntimeEnvironment.getApplication()
                .getSharedPreferences(OpenSubtitlesApiHelper.OS_PREFS_NAME, Context.MODE_PRIVATE);
        try (MockWebServer server = new MockWebServer();
             MockedStatic<CustomApplication> app = mockStatic(CustomApplication.class)) {
            app.when(CustomApplication::getNovaShortVersion).thenReturn("test");
            OpenSubtitlesApiHelper.getInstance();
            OpenSubtitlesApiHelper.setBaseUrl(server.url("/").toString());
            server.enqueue(new MockResponse().setBody("{\"token\":\"first\"}"));
            server.enqueue(new MockResponse().setResponseCode(401));
            server.enqueue(new MockResponse().setResponseCode(429));
            server.enqueue(new MockResponse().setResponseCode(503));
            server.enqueue(new MockResponse().setBody("{}"));
            server.enqueue(new MockResponse().setBody("{\"token\":\"next\"}"));
            server.enqueue(new MockResponse().setBody("{}"));
            assertTrue(OpenSubtitlesApiHelper.login("test", "first", "fixture"));
            OpenSubtitlesApiHelper.saveVerifiedAccount(account, "first", "fixture");
            assertNull(OpenSubtitlesApiHelper.verifyLogin("test", "new", "wrong"));
            for (int i = 0; i < 3; i++) {
                assertThrows(IOException.class,
                        () -> OpenSubtitlesApiHelper.verifyLogin("test", "new", "fixture"));
            }
            OpenSubtitlesApiHelper.VerifiedLogin verified = OpenSubtitlesApiHelper.verifyLogin("test", "new", "fixture");
            assertEquals("first", OpenSubtitlesApiHelper.getAuthToken());
            assertTrue(OpenSubtitlesApiHelper.isAuthenticated());
            assertEquals("first", account.getString(OpenSubtitlesApiHelper.OPENSUBTITLES_USERNAME, null));
            verified.activate();
            OpenSubtitlesApiHelper.saveVerifiedAccount(account, "new", "fixture");
            assertEquals("next", OpenSubtitlesApiHelper.getAuthToken());
            assertEquals("new", account.getString(OpenSubtitlesApiHelper.OPENSUBTITLES_USERNAME, null));
            OpenSubtitlesApiHelper.logout();
        } finally {
            account.edit().clear().apply();
            OpenSubtitlesApiHelper.setBaseUrl("https://api.opensubtitles.com/api/v1/");
        }
    }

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
        } finally {
            OpenSubtitlesApiHelper.setBaseUrl("https://api.opensubtitles.com/api/v1/");
        }
    }
}
