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

package com.archos.mediacenter.video.leanback.settings;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceScreen;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.leanback.preference.LeanbackPreferenceFragmentCompat;
import androidx.leanback.preference.LeanbackSettingsFragmentCompat;
import androidx.leanback.widget.BaseGridView;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import com.archos.mediacenter.video.CustomApplication;
import com.archos.mediacenter.video.utils.ThemeManager;
import com.archos.mediacenter.video.utils.VideoPreferencesCommon;

public class VideoSettingsFragment extends LeanbackSettingsFragmentCompat {

    private PrefsFragment mPrefsFragment;
    private SharedPreferences.OnSharedPreferenceChangeListener mThemeChangeListener;

    @Override
    public void onPreferenceStartInitialScreen() {
        // Modern TV can open an unmigrated section directly. Classic callers omit the root.
        startScreen(requireActivity().getIntent().getStringExtra(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT));
    }

    @Override
    public boolean onPreferenceStartFragment(PreferenceFragmentCompat caller, Preference pref) {
        return false;
    }

    @Override
    public boolean onPreferenceStartScreen(PreferenceFragmentCompat caller, PreferenceScreen pref) {
        startScreen(pref.getKey());
        return true;
    }

    private void startScreen(String rootKey) {
        mPrefsFragment = new PrefsFragment();
        if (rootKey != null) {
            Bundle args = new Bundle(1);
            args.putString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT, rootKey);
            mPrefsFragment.setArguments(args);
        }
        startPreferenceFragment(mPrefsFragment);
    }

    @Override
    public void onViewCreated(android.view.View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // Note: Don't apply window theme for leanback preferences
        // The activity uses MyLeanbackTheme.Preferences which has translucent window
        // Applying a background would break the overlay appearance

        // Set up theme change listener - MainActivityLeanback will handle the window theme update
        mThemeChangeListener = (sharedPreferences, key) -> {
            if (VideoPreferencesCommon.KEY_APP_THEME.equals(key) && getActivity() != null) {
                // Signal to parent that theme changed - it will update its window
                getActivity().setResult(VideoPreferencesCommon.ACTIVITY_RESULT_THEME_CHANGED);
            }
        };
        PreferenceManager.getDefaultSharedPreferences(requireContext())
                .registerOnSharedPreferenceChangeListener(mThemeChangeListener);
    }

    @Override
    public void onDestroyView() {
        // Unregister theme change listener
        if (mThemeChangeListener != null) {
            PreferenceManager.getDefaultSharedPreferences(requireContext())
                    .unregisterOnSharedPreferenceChangeListener(mThemeChangeListener);
        }
        super.onDestroyView();
    }

    public static class PrefsFragment extends LeanbackPreferenceFragmentCompat {

        private VideoPreferencesCommon mPreferencesCommon = new VideoPreferencesCommon(this);

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            mPreferencesCommon.onCreatePreferences(savedInstanceState, rootKey);
        }

        @Override
        public void onViewCreated(android.view.View view, Bundle savedInstanceState) {
            super.onViewCreated(view, savedInstanceState);
            // Apply theme background color to the preference list (RecyclerView)
            // This colors only the right-side content area, not the entire window
            final RecyclerView list = getListView();
            if (list != null) {
                list.setBackgroundColor(ThemeManager.getInstance(requireContext()).getLeanbackBackgroundColor());
            }
            // Note: Header color is now handled by the theme (MyLeanbackTheme.Preferences.Black)

            // Fix for #1898: on phones (touch input), tapping a row never gives it Android
            // view focus, so the leanback GridLayoutManager has no focused child to anchor
            // its scroll position to and snaps back to the top on the next layout pass
            // (e.g. after a CheckBoxPreference toggle). On Android TV this does not happen
            // since dpad navigation always keeps a row focused. Requesting focus on the
            // touched row restores that anchor without affecting dpad navigation.
            if (list != null) {
                list.addOnItemTouchListener(new RecyclerView.OnItemTouchListener() {
                    @Override
                    public boolean onInterceptTouchEvent(RecyclerView recyclerView, MotionEvent event) {
                        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                            View child = recyclerView.findChildViewUnder(event.getX(), event.getY());
                            if (child != null && !child.hasFocus()) child.requestFocus();
                        }
                        return false;
                    }

                    @Override
                    public void onTouchEvent(RecyclerView recyclerView, MotionEvent event) {}

                    @Override
                    public void onRequestDisallowInterceptTouchEvent(boolean disallowIntercept) {}
                });
            }

            if (list instanceof BaseGridView) {
                final BaseGridView gridView = (BaseGridView) list;
                // Prevent Leanback VerticalGridView from scrolling and bouncing back when
                // pressing DPAD_DOWN / DPAD_UP into trailing non-selectable (greyed-out) rows,
                // and smoothly jump over intermediate non-selectable rows to the next selectable one.
                gridView.setOnKeyInterceptListener(event -> {
                    if (event.getAction() != KeyEvent.ACTION_DOWN) {
                        return false;
                    }
                    final int direction;
                    if (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN) {
                        direction = 1;
                    } else if (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_UP) {
                        direction = -1;
                    } else {
                        return false;
                    }
                    View focused = gridView.getFocusedChild();
                    if (focused == null) {
                        return false;
                    }
                    int currentPos = gridView.getChildAdapterPosition(focused);
                    RecyclerView.Adapter<?> adapter = gridView.getAdapter();
                    if (currentPos == RecyclerView.NO_POSITION || adapter == null) {
                        return false;
                    }
                    List<Preference> visiblePrefs = getVisiblePreferences();
                    if (visiblePrefs.size() != adapter.getItemCount()) {
                        return false;
                    }
                    int nextPos = -1;
                    for (int i = currentPos + direction; i >= 0 && i < visiblePrefs.size(); i += direction) {
                        Preference p = visiblePrefs.get(i);
                        if (p.isSelectable() && p.isEnabled()) {
                            nextPos = i;
                            break;
                        }
                    }
                    if (nextPos == -1) {
                        // No selectable preference in this direction: consume key to prevent bounce
                        return true;
                    }
                    if (nextPos != currentPos + direction) {
                        // Skip over one or more disabled/non-selectable rows directly to nextPos
                        gridView.setSelectedPositionSmooth(nextPos);
                        return true;
                    }
                    return false;
                });
            }
        }

        private List<Preference> getVisiblePreferences() {
            List<Preference> result = new ArrayList<>();
            PreferenceScreen screen = getPreferenceScreen();
            if (screen != null) {
                collectVisiblePreferences(screen, result);
            }
            return result;
        }

        private void collectVisiblePreferences(PreferenceGroup group, List<Preference> out) {
            int count = group.getPreferenceCount();
            for (int i = 0; i < count; i++) {
                Preference pref = group.getPreference(i);
                if (!pref.isVisible()) {
                    continue;
                }
                out.add(pref);
                if (pref instanceof PreferenceGroup && !(pref instanceof PreferenceScreen)) {
                    collectVisiblePreferences((PreferenceGroup) pref, out);
                }
            }
        }

        @Override
        public void onResume() {
            super.onResume();
            mPreferencesCommon.onResume();
        }

        @Override
        public void onDestroy() {
            mPreferencesCommon.onDestroy();
            super.onDestroy();
        }

        @Override
        public void onSaveInstanceState(Bundle outState) {
            super.onSaveInstanceState(outState);
            mPreferencesCommon.onSaveInstanceState(outState);
        }

    }
}
