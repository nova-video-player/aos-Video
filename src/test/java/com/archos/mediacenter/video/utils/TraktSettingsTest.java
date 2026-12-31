// Copyright 2026 Courville Software
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.archos.mediacenter.video.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mockStatic;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.UiModeManager;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import androidx.preference.CheckBoxPreference;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;
import androidx.test.core.app.ApplicationProvider;

import com.archos.environment.ArchosUtils;
import com.archos.mediacenter.video.CustomApplication;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.utils.trakt.Trakt;
import com.archos.mediacenter.utils.trakt.TraktService;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class TraktSettingsTest {
    @Test
    public void chromeOsUsesDeviceCodeEvenInNormalUiMode() {
        Application app = ApplicationProvider.getApplicationContext();
        shadowOf(app.getSystemService(UiModeManager.class)).setCurrentModeType(Configuration.UI_MODE_TYPE_NORMAL);
        shadowOf(app.getPackageManager()).setSystemFeature("org.chromium.arc.device_management", true);

        assertTrue(TraktDeviceAuthActivity.shouldUseDeviceCode(app));
    }

    @Test
    public void androidTvUsesDeviceCodeAndPhonesUseBrowser() {
        Application app = ApplicationProvider.getApplicationContext();
        UiModeManager uiMode = app.getSystemService(UiModeManager.class);
        shadowOf(uiMode).setCurrentModeType(Configuration.UI_MODE_TYPE_TELEVISION);
        assertTrue(TraktDeviceAuthActivity.shouldUseDeviceCode(app));

        shadowOf(uiMode).setCurrentModeType(Configuration.UI_MODE_TYPE_NORMAL);
        assertFalse(TraktDeviceAuthActivity.shouldUseDeviceCode(app));
    }

    @Test
    public void rotatingTokensWithSettingsOpenPreservesSyncState() {
        Application app = ApplicationProvider.getApplicationContext();
        ArchosUtils.setGlobalContext(app);
        Trakt.initApiKeys(app);
        SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(app);
        String timestamp = TraktService.PREFERENCE_TRAKT_LAST_TIME_SYNC_TO_DB_PROGRESS;
        pref.edit().putString(Trakt.KEY_TRAKT_ACCESS_TOKEN, "first")
                .putString("trakt_refresh_token", "refresh").putLong(timestamp, 123L).apply();

        try (MockedStatic<CustomApplication> application = mockStatic(CustomApplication.class);
             ActivityController<VideoPreferencesActivity> activity = Robolectric.buildActivity(VideoPreferencesActivity.class)) {
            application.when(CustomApplication::getAppContext).thenReturn(app);
            openTraktSettings(app, activity);
            pref.edit().putString(Trakt.KEY_TRAKT_ACCESS_TOKEN, "rotated")
                    .putString("trakt_refresh_token", "rotated-refresh").apply();
            assertEquals(123L, pref.getLong(timestamp, 0));
            assertNull(shadowOf(app).getNextStartedService());
        }
    }

    @Test
    public void resumeSyncStaysDisabledAcrossVisitsWhenLiveScrobblingIsOff() {
        Application app = ApplicationProvider.getApplicationContext();
        ArchosUtils.setGlobalContext(app);
        Trakt.initApiKeys(app);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(app);
        prefs.edit().putString(Trakt.KEY_TRAKT_ACCESS_TOKEN, "fixture").apply();
        try (MockedStatic<CustomApplication> application = mockStatic(CustomApplication.class)) {
            application.when(CustomApplication::getAppContext).thenReturn(app);
            for (int visit = 0; visit < 2; visit++) {
                try (ActivityController<VideoPreferencesActivity> activity =
                             Robolectric.buildActivity(VideoPreferencesActivity.class)) {
                    VideoPreferencesFragment settings = openTraktSettings(app, activity);
                    CheckBoxPreference live = settings.findPreference(VideoPreferencesCommon.KEY_TRAKT_LIVE_SCROBBLING);
                    CheckBoxPreference resume = settings.findPreference(VideoPreferencesCommon.KEY_TRAKT_SYNC_PROGRESS);
                    if (visit == 0) {
                        assertTrue(resume.isEnabled());
                        live.performClick();
                    }
                    assertFalse(resume.isEnabled());
                    assertFalse(resume.isChecked());
                }
            }
        }
    }

    @Test
    public void manualButtonsStartTheSelectedTransferForTheSignedInAccount() {
        Application app = ApplicationProvider.getApplicationContext();
        ArchosUtils.setGlobalContext(app);
        Trakt.initApiKeys(app);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(app);
        prefs.edit().putString(Trakt.KEY_TRAKT_ACCESS_TOKEN, "token").apply();
        try (MockedStatic<CustomApplication> application = mockStatic(CustomApplication.class);
             ActivityController<VideoPreferencesActivity> activity = Robolectric.buildActivity(VideoPreferencesActivity.class)) {
            application.when(CustomApplication::getAppContext).thenReturn(app);
            VideoPreferencesFragment settings = openTraktSettings(app, activity);
            settings.findPreference("trakt_force_push").performClick();
            android.content.Intent push = shadowOf(app).getNextStartedService();
            assertTrue(push.getAction().endsWith(".FORCE_PUSH"));
            settings.findPreference("trakt_force_pull").performClick();
            android.content.Intent pull = shadowOf(app).getNextStartedService();
            assertTrue(pull.getAction().endsWith(".FORCE_PULL"));
            assertEquals(Trakt.playbackAccount(prefs), push.getStringExtra("account"));
            assertEquals(push.getStringExtra("account"), pull.getStringExtra("account"));
        }
    }

    private static VideoPreferencesFragment openTraktSettings(Application app,
            ActivityController<VideoPreferencesActivity> activity) {
        activity.setup();
        VideoPreferencesActivity screen = activity.get();
        VideoPreferencesFragment root = (VideoPreferencesFragment) screen.getSupportFragmentManager()
                .findFragmentById(R.id.preferencesFragment);
        PreferenceScreen trakt = root.findPreference(VideoPreferencesCommon.KEY_TRAKT_CATEGORY);
        screen.onPreferenceStartScreen(root, trakt);
        screen.getSupportFragmentManager().executePendingTransactions();
        assertTrue(shadowOf(app).getNextStartedService().getAction().endsWith(".SYNC"));
        assertNull(shadowOf(app).getNextStartedService());
        return (VideoPreferencesFragment) screen.getSupportFragmentManager().findFragmentById(R.id.preferencesFragment);
    }

}
