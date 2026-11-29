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

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import android.view.MenuItem;
import android.view.View;

import com.archos.mediacenter.video.R;

public class VideoPreferencesLicencesActivity extends AppCompatActivity {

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
        setContentView(R.layout.preferences_licences);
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
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setHomeButtonEnabled(true);
        }
    }
    
    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
