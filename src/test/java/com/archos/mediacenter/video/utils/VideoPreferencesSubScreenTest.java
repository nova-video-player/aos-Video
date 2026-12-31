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

import androidx.preference.CheckBoxPreference;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;
import androidx.test.core.app.ApplicationProvider;

import com.archos.environment.ArchosFeatures;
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
                if (VideoPreferencesCommon.KEY_SUBTITLES_CATEGORY.equals(key)) {
                    CheckBoxPreference hide = subFragment.findPreference(VideoPreferencesCommon.KEY_SUBTITLES_HIDE);
                    Preference language = subFragment.findPreference(VideoPreferencesCommon.KEY_SUBTITLES_FAV_LANG);
                    Preference full = subFragment.findPreference(
                            VideoPreferencesCommon.KEY_SUBTITLES_SHOW_FULL_FOR_LOCAL_AUDIO);
                    hide.setChecked(true);
                    assertFalse(language.isEnabled());
                    assertFalse(full.isEnabled());
                    hide.setChecked(false);
                    assertTrue(language.isEnabled());
                    assertTrue(full.isEnabled());
                } else if (VideoPreferencesCommon.KEY_NETSHARE_CATEGORY.equals(key)) {
                    Preference shareFolders = subFragment.findPreference(VideoPreferencesCommon.KEY_SHARED_FOLDERS);
                    assertNotNull(shareFolders);
                    assertFalse(shareFolders instanceof PreferenceScreen);
                    CheckBoxPreference smbj = subFragment.findPreference(VideoPreferencesCommon.KEY_SMBJ);
                    CheckBoxPreference smb2 = subFragment.findPreference(VideoPreferencesCommon.KEY_SMB2);
                    smbj.setChecked(true);
                    assertFalse(smb2.isEnabled());
                    smbj.setChecked(false);
                    assertTrue(smb2.isEnabled());
                    assertTrue(smb2.isChecked());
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
    public void adaptivePlaybackDefaultsToAutomaticAndFollowsTheSavedSelection() {
        Application app = ApplicationProvider.getApplicationContext();
        ArchosUtils.setGlobalContext(app);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(app);
        String key = VideoPreferencesCommon.KEY_ADAPTIVE_PLAYBACK;
        try (MockedStatic<CustomApplication> application = mockStatic(CustomApplication.class);
             ActivityController<VideoPreferencesActivity> controller = Robolectric.buildActivity(VideoPreferencesActivity.class)) {
            application.when(CustomApplication::getAppContext).thenReturn(app);
            assertEquals(0, CodecDiscovery.getAdaptivePlaybackMode());
            controller.setup();
            VideoPreferencesActivity activity = controller.get();
            var fragments = activity.getSupportFragmentManager();
            var root = (VideoPreferencesFragment) fragments.findFragmentById(R.id.preferencesFragment);
            activity.onPreferenceStartScreen(root, root.findPreference(VideoPreferencesCommon.KEY_VIDEO_CATEGORY));
            fragments.executePendingTransactions();
            var video = (VideoPreferencesFragment) fragments.findFragmentById(R.id.preferencesFragment);
            ListPreference mode = video.findPreference(key);
            assertTrue(mode.isVisible());
            assertEquals("auto", mode.getValue());
            int[] expected = {0, 1, -1};
            int[] summaries = {R.string.adaptive_playback_auto_summary, R.string.adaptive_playback_on_summary,
                    R.string.adaptive_playback_off_summary};
            for (int i = 0; i < expected.length; i++) {
                mode.setValueIndex(i);
                assertEquals(mode.getValue(), prefs.getString(key, null));
                assertEquals(expected[i], CodecDiscovery.getAdaptivePlaybackMode());
                assertEquals(app.getString(summaries[i]), mode.getSummary());
            }
            prefs.edit().putString(key, "unknown").apply();
            assertEquals(0, CodecDiscovery.getAdaptivePlaybackMode());
        }
    }

    @Test
    public void filmModeCanBeSelectedWithoutEnablingManualAudioSpeed() {
        Application app = ApplicationProvider.getApplicationContext();
        ArchosUtils.setGlobalContext(app);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(app);
        String modeKey = VideoPreferencesCommon.KEY_ACTIVATE_REFRESHRATE_SWITCH;
        String speedKey = VideoPreferencesCommon.KEY_AUDIO_SPEED_MODE;
        String preset = app.getString(R.string.save_audio_speed_setting_pref_key);
        prefs.edit().putString(modeKey, "1").putFloat(preset, 1.25f)
                .putString(speedKey, VideoPreferencesCommon.AUDIO_SPEED_MODE_DISABLED).apply();

        try (MockedStatic<CustomApplication> application = mockStatic(CustomApplication.class);
             MockedStatic<ArchosFeatures> features = mockStatic(ArchosFeatures.class);
             ActivityController<VideoPreferencesActivity> controller = Robolectric.buildActivity(VideoPreferencesActivity.class)) {
            application.when(CustomApplication::getAppContext).thenReturn(app);
            controller.setup();
            VideoPreferencesActivity activity = controller.get();
            features.when(() -> ArchosFeatures.isAndroidTV(activity)).thenReturn(true);
            var fragments = activity.getSupportFragmentManager();
            var root = (VideoPreferencesFragment) fragments.findFragmentById(R.id.preferencesFragment);
            PreferenceScreen screen = root.findPreference(modeKey);
            activity.onPreferenceStartScreen(root, screen);
            fragments.executePendingTransactions();
            var picker = (VideoPreferencesFragment) fragments.findFragmentById(R.id.preferencesFragment);
            CheckBoxPreference film = picker.findPreference("refresh_rate_mode_3");
            assertTrue(film.isVisible());
            assertFalse(film.isChecked());
            assertTrue(film.isEnabled());
            film.performClick();
            fragments.executePendingTransactions();
            assertEquals(VideoPreferencesCommon.REFRESH_RATE_FILM_50HZ, prefs.getString(modeKey, null));
            assertEquals(VideoPreferencesCommon.AUDIO_SPEED_MODE_DISABLED, prefs.getString(speedKey, null));
            assertFalse(VideoPreferencesCommon.isAudioSpeedEnabled(prefs));
            assertEquals(1.25f, prefs.getFloat(preset, 0), 0);

            activity.onPreferenceStartScreen(root, screen);
            fragments.executePendingTransactions();
            picker = (VideoPreferencesFragment) fragments.findFragmentById(R.id.preferencesFragment);
            film = picker.findPreference("refresh_rate_mode_3");
            Preference ordinary = picker.findPreference("refresh_rate_mode_1");
            assertTrue(film.isChecked());
            assertTrue(ordinary.isEnabled());

            prefs.edit().putString(speedKey, VideoPreferencesCommon.AUDIO_SPEED_MODE_ATEMPO).apply();
            assertTrue(film.isChecked());
            assertTrue(film.isEnabled());
            prefs.edit().putString(speedKey, VideoPreferencesCommon.AUDIO_SPEED_MODE_DISABLED).apply();
            String passthrough = "force_audio_passthrough_multiple";
            prefs.edit().putString(passthrough, "3").apply();
            VideoPreferencesCommon.resetPassthroughPref(prefs);
            assertTrue(film.isEnabled());
            assertFalse(VideoPreferencesCommon.isAudioSpeedEnabled(prefs));
            assertEquals(1.25f, prefs.getFloat(preset, 0), 0);
            prefs.edit().putString(VideoPreferencesCommon.KEY_AUDIO_DECODER_CHOICE, "2").apply();
            assertFalse(film.isEnabled());
            assertEquals(app.getString(R.string.film_50hz_requires_audio_speed), film.getSummary());
            prefs.edit().putString(VideoPreferencesCommon.KEY_AUDIO_DECODER_CHOICE, "1")
                    .putString(speedKey, VideoPreferencesCommon.AUDIO_SPEED_MODE_ATEMPO).apply();
            assertTrue(film.isEnabled());
            for (String mode : new String[]{"1", "2"}) {
                prefs.edit().putString(passthrough, mode).apply();
                assertFalse(film.isEnabled());
            }
            ordinary.performClick();
            fragments.executePendingTransactions();
            assertEquals("1", prefs.getString(modeKey, null));
            assertEquals(root, fragments.findFragmentById(R.id.preferencesFragment));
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
