// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mockStatic;

import android.app.Application;
import android.content.SharedPreferences;

import androidx.preference.ListPreference;
import androidx.preference.MultiSelectListPreference;
import androidx.preference.PreferenceManager;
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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class SubtitleLanguagePreferencesTest {

    @Test
    public void downloadMigratesStoredAliasesWithoutOpeningSettings() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(
                ApplicationProvider.getApplicationContext());
        prefs.edit().putStringSet("languages_list",
                Set.of("iw", "he", "en", "in", "ji", "pt-br", "zh-tw", "pt", "zh")).apply();

        ArrayList<String> query = SubtitlesDownloaderActivity2.getSubLangValue(prefs);
        Set<String> expected = Set.of("he", "en", "id", "yi", "pt-br", "zh-tw", "pt-pt", "zh-cn");
        assertEquals(expected.size(), query.size());
        assertEquals(expected, new HashSet<>(query));
        assertEquals(expected, prefs.getStringSet("languages_list", null));
    }

    @Test
    public void hebrewDefaultIsSavedForFirstDownload() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(
                ApplicationProvider.getApplicationContext());
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("he-IL"));
            assertEquals("he", SubtitlesDownloaderActivity2.getSubLangValue(prefs).get(0));
            assertEquals(Set.of("he"), prefs.getStringSet("languages_list", null));
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    public void subtitleSettingsSelectHebrewForLegacyPreferences() {
        Application app = ApplicationProvider.getApplicationContext();
        ArchosUtils.setGlobalContext(app);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(app);
        prefs.edit().putString("favSubLang", "iw")
                .putStringSet("languages_list", Set.of("iw", "en")).apply();

        Locale original = Locale.getDefault();
        try (MockedStatic<CustomApplication> application = mockStatic(CustomApplication.class);
             ActivityController<VideoPreferencesActivity> controller = Robolectric.buildActivity(VideoPreferencesActivity.class)) {
            application.when(CustomApplication::getAppContext).thenReturn(app);
            controller.setup();
            VideoPreferencesActivity activity = controller.get();
            VideoPreferencesFragment root = (VideoPreferencesFragment) activity
                    .getSupportFragmentManager().findFragmentById(R.id.preferencesFragment);
            Locale.setDefault(Locale.forLanguageTag("he-IL"));
            assertTrue(activity.onPreferenceStartScreen(root,
                    root.findPreference(VideoPreferencesCommon.KEY_SUBTITLES_CATEGORY)));
            activity.getSupportFragmentManager().executePendingTransactions();
            VideoPreferencesFragment screen = (VideoPreferencesFragment) activity
                    .getSupportFragmentManager().findFragmentById(R.id.preferencesFragment);
            ListPreference favorite = screen.findPreference("favSubLang");
            MultiSelectListPreference downloads = screen.findPreference("languages_list");
            assertEquals("he", favorite.getEntryValues()[0]);
            assertEquals("he", favorite.getValue());
            assertEquals(Set.of("he", "en"), downloads.getValues());
            assertEquals(downloads.getValues(), prefs.getStringSet("languages_list", null));
        } finally {
            Locale.setDefault(original);
        }
    }
}
