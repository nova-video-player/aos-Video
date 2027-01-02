// Copyright 2017 Archos SA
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

import com.archos.filecorelibrary.ProfileStorage;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Environment;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import android.view.MenuItem;
import android.view.View;

import com.archos.mediacenter.video.R;

public class VideoPreferencesActivity extends AppCompatActivity
        implements PreferenceFragmentCompat.OnPreferenceStartScreenCallback {

	final public static String ALLOW_3RD_PARTY_PLAYER = "allow_3rd_party_player";
	final public static boolean ALLOW_3RD_PARTY_PLAYER_DEFAULT = false;
    private SharedPreferences.OnSharedPreferenceChangeListener mThemeChangeListener;

    final public static String FOLDER_BROWSING_DEFAULT_FOLDER = ProfileStorage.name("folder_browsing_default_folder");
    final public static String FOLDER_BROWSING_DEFAULT_FOLDER_DEFAULT = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES).getPath();
    public final static int    FOLDER_PICKER_REQUEST_CODE=2;
    public static final String EXTRA_LAUNCH_INAPP_PURCHASE = "extra_launch_inapp_purchase";

    @Override
    public void onCreate(Bundle savedInstanceState) {
        ThemeManager themeManager = ThemeManager.getInstance(this);
        if (themeManager.isBlackTheme()) {
            setTheme(R.style.ArchosThemeBlack);
        } else {
            setTheme(R.style.ArchosThemeBlue);
        }
        super.onCreate(savedInstanceState);
        themeManager.applyWindowTheme(this);
        setContentView(R.layout.preferences_video);
        final View container = findViewById(R.id.preferencesFragment);
        final View actionBarContainer = getWindow().getDecorView().findViewById(androidx.appcompat.R.id.action_bar_container);
        final int[] lastInsets = new int[4];
        final Runnable updateContainerPadding = () -> {
            if (container == null) return;
            int actionBarOverlap = 0;
            if (actionBarContainer != null && actionBarContainer.getVisibility() == View.VISIBLE) {
                int[] abLoc = new int[2];
                int[] containerLoc = new int[2];
                actionBarContainer.getLocationInWindow(abLoc);
                container.getLocationInWindow(containerLoc);
                actionBarOverlap = Math.max(0, (abLoc[1] + actionBarContainer.getHeight()) - containerLoc[1]);
            }
            int paddingTop = Math.max(lastInsets[1], actionBarOverlap);
            if (container.getPaddingLeft() != lastInsets[0]
                    || container.getPaddingTop() != paddingTop
                    || container.getPaddingRight() != lastInsets[2]
                    || container.getPaddingBottom() != lastInsets[3]) {
                container.setPadding(lastInsets[0], paddingTop, lastInsets[2], lastInsets[3]);
            }
        };
        if (container != null) {
            MiscUtils.applySystemWindowInsets(container, true, (v, left, top, right, bottom) -> {
                lastInsets[0] = left;
                lastInsets[1] = top;
                lastInsets[2] = right;
                lastInsets[3] = bottom;
                updateContainerPadding.run();
            });
        }
        if (actionBarContainer != null) {
            actionBarContainer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                    updateContainerPadding.run());
        }
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.preferencesFragment, new VideoPreferencesFragment())
                    .commit();
        }
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setHomeButtonEnabled(true);
        }

        mThemeChangeListener = new SharedPreferences.OnSharedPreferenceChangeListener() {
            @Override
            public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
                if (VideoPreferencesCommon.KEY_APP_THEME.equals(key)) {
                    recreate();
                }
            }
        };
        ThemeManager.getInstance(this).registerThemeChangeListener(mThemeChangeListener);
    }

    public void videoPreferenceOsClick(View v) {
        //remove because not appropriate links displayed
        //WebUtils.openWebLink(this,"https://www.opensubtitles.org");
    }
    public void videoPreferenceTmdbClick(View v) {
        // Breaks AndroidTV acceptance: text is cut on edges
        //WebUtils.openWebLink(this,"https://www.themoviedb.org");
    }
    public void videoPreferenceTvdbClick(View v) {
        // Breaks AndroidTV acceptance: contains non fullscreen ads
        //WebUtils.openWebLink(this,"https://thetvdb.com");
    }
    public void videoPreferenceTraktClick(View v) {
        WebUtils.openWebLink(this,"https://trakt.tv/");
    }
    @Override
    public boolean onPreferenceStartScreen(PreferenceFragmentCompat caller, PreferenceScreen pref) {
        VideoPreferencesFragment fragment = new VideoPreferencesFragment();
        Bundle args = new Bundle(1);
        args.putString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT, pref.getKey());
        fragment.setArguments(args);
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.preferencesFragment, fragment)
                .addToBackStack(pref.getKey())
                .commit();
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            if (getSupportFragmentManager().getBackStackEntryCount() > 0) {
                getSupportFragmentManager().popBackStack();
            } else {
                finish();
            }
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        if (mThemeChangeListener != null) {
            ThemeManager.getInstance(this).unregisterThemeChangeListener(mThemeChangeListener);
        }
        super.onDestroy();
    }

}
