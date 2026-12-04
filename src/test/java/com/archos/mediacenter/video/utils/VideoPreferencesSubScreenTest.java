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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mockStatic;

import android.app.Application;
import android.content.SharedPreferences;

import androidx.preference.Preference;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;
import androidx.test.core.app.ApplicationProvider;

import com.archos.environment.ArchosUtils;
import com.archos.mediacenter.video.CustomApplication;
import com.archos.mediacenter.video.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class VideoPreferencesSubScreenTest {

    private static final String[] ALL_SUBSCREEN_KEYS = new String[] {
            VideoPreferencesCommon.KEY_VIDEO_CATEGORY,
            VideoPreferencesCommon.KEY_AUDIO_CATEGORY,
            VideoPreferencesCommon.KEY_SUBTITLES_CATEGORY,
            VideoPreferencesCommon.KEY_USER_INTERFACE_CATEGORY,
            VideoPreferencesCommon.KEY_LEANBACK_UI_CATEGORY,
            VideoPreferencesCommon.KEY_TRAKT_CATEGORY,
            VideoPreferencesCommon.KEY_SIMKL_CATEGORY,
            VideoPreferencesCommon.KEY_NETSHARE_CATEGORY,
            VideoPreferencesCommon.KEY_SCRAPER_CATEGORY,
            VideoPreferencesCommon.KEY_STORAGE_CATEGORY,
            VideoPreferencesCommon.KEY_TORRENT_CATEGORY,
            VideoPreferencesCommon.KEY_ABOUT_CATEGORY
    };

    @Test
    public void allSubScreensNavigateUpdateTitleAndPopBackToRoot() {
        Application app = ApplicationProvider.getApplicationContext();
        ArchosUtils.setGlobalContext(app);

        try (MockedStatic<CustomApplication> application = mockStatic(CustomApplication.class);
             ActivityController<VideoPreferencesActivity> controller = Robolectric.buildActivity(VideoPreferencesActivity.class)) {
            application.when(CustomApplication::getAppContext).thenReturn(app);
            controller.setup();

            VideoPreferencesActivity activity = controller.get();
            VideoPreferencesFragment rootFragment = (VideoPreferencesFragment) activity
                    .getSupportFragmentManager().findFragmentById(R.id.preferencesFragment);
            assertNotNull(rootFragment);
            assertEquals(app.getString(R.string.preferences), activity.getTitle().toString());

            // Regular preferences quit row is hidden by default
            Preference quitAdv = rootFragment.findPreference(VideoPreferencesCommon.KEY_ADVANCED_VIDEO_QUIT);
            assertNotNull(quitAdv);
            assertFalse(quitAdv.isVisible());

            for (String key : ALL_SUBSCREEN_KEYS) {
                VideoPreferencesFragment currentRoot = (VideoPreferencesFragment) activity
                        .getSupportFragmentManager().findFragmentById(R.id.preferencesFragment);
                PreferenceScreen subScreen = currentRoot.findPreference(key);
                assertNotNull("Missing root PreferenceScreen for key=" + key, subScreen);
                CharSequence expectedTitle = subScreen.getTitle();
                assertNotNull("Missing title for key=" + key, expectedTitle);

                assertTrue(activity.onPreferenceStartScreen(currentRoot, subScreen));
                activity.getSupportFragmentManager().executePendingTransactions();

                VideoPreferencesFragment subFragment = (VideoPreferencesFragment) activity
                        .getSupportFragmentManager().findFragmentById(R.id.preferencesFragment);
                assertNotNull(subFragment);
                assertEquals(expectedTitle.toString(), activity.getTitle().toString());
                assertTrue("Subscreen should have preferences for key=" + key,
                        subFragment.getPreferenceScreen().getPreferenceCount() > 0);

                // Verify activity launchers are plain Preferences, not PreferenceScreens
                if (VideoPreferencesCommon.KEY_NETSHARE_CATEGORY.equals(key)) {
                    Preference shareFolders = subFragment.findPreference(VideoPreferencesCommon.KEY_SHARED_FOLDERS);
                    assertNotNull(shareFolders);
                    assertFalse(shareFolders instanceof PreferenceScreen);
                } else if (VideoPreferencesCommon.KEY_ABOUT_CATEGORY.equals(key)) {
                    Preference licences = subFragment.findPreference(VideoPreferencesCommon.KEY_LICENCES);
                    assertNotNull(licences);
                    assertFalse(licences instanceof PreferenceScreen);
                }

                // Pop back to root and confirm title restores
                activity.getSupportFragmentManager().popBackStackImmediate();
                assertEquals(app.getString(R.string.preferences), activity.getTitle().toString());
            }
        }
    }

    @Test
    public void advancedModeToggleUpdatesRootQuitRowVisibility() {
        Application app = ApplicationProvider.getApplicationContext();
        ArchosUtils.setGlobalContext(app);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(app);
        prefs.edit().putBoolean(VideoPreferencesCommon.KEY_ADVANCED_VIDEO_ENABLED, true).apply();

        try (MockedStatic<CustomApplication> application = mockStatic(CustomApplication.class);
             ActivityController<VideoPreferencesActivity> controller = Robolectric.buildActivity(VideoPreferencesActivity.class)) {
            application.when(CustomApplication::getAppContext).thenReturn(app);
            controller.setup();

            VideoPreferencesActivity activity = controller.get();
            VideoPreferencesFragment rootFragment = (VideoPreferencesFragment) activity
                    .getSupportFragmentManager().findFragmentById(R.id.preferencesFragment);
            Preference quitAdv = rootFragment.findPreference(VideoPreferencesCommon.KEY_ADVANCED_VIDEO_QUIT);
            assertNotNull(quitAdv);
            assertTrue(quitAdv.isVisible());

            quitAdv.performClick();
            assertFalse(prefs.getBoolean(VideoPreferencesCommon.KEY_ADVANCED_VIDEO_ENABLED, true));
            assertFalse(quitAdv.isVisible());
        }
    }
}
