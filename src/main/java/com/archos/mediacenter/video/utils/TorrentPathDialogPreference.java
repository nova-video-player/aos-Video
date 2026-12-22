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

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.activity.result.ActivityResultLauncher;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;
import android.util.AttributeSet;
import android.util.Log;
import android.view.View;

import java.io.File;

public class TorrentPathDialogPreference extends Preference {

    private static String TAG = "TorrentPathDialogPreference";
    private static boolean DBG = false;

    private View mView;
    private ActivityResultLauncher<Intent> mFolderPickerLauncher;

    public void setFolderPickerLauncher(ActivityResultLauncher<Intent> launcher) {
        mFolderPickerLauncher = launcher;
    }

    public TorrentPathDialogPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        if (DBG) Log.d(TAG, "TorrentPathDialogPreference");
    }

    public TorrentPathDialogPreference(Context context, AttributeSet attrs,
                                       int defStyle) {
        super(context, attrs, defStyle);
        if (DBG) Log.d(TAG, "TorrentPathDialogPreference");
    }

    public void notifyChanged(){
        super.notifyChanged();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder v) {
        super.onBindViewHolder(v);
    }

    @Override
    public void onClick() {
        if (getOnPreferenceClickListener() == null) {
            Intent i = NetworkPreferences.folderIntent(getContext());
            if (mFolderPickerLauncher != null) {
                mFolderPickerLauncher.launch(i);
            } else {
                // fallback for contexts without a registered launcher (e.g. non-fragment host)
                startActivityForResultFallback(i);
            }
        }
    }

    @SuppressWarnings("deprecation") // legacy fallback when no ActivityResultLauncher is available
    private void startActivityForResultFallback(Intent i) {
        if (getContext() instanceof Activity)
            ((Activity) getContext()).startActivityForResult(i, VideoPreferencesActivity.FOLDER_PICKER_REQUEST_CODE);
        else if (getContext() instanceof ContextWrapper)
            ((Activity) ((ContextWrapper) getContext()).getBaseContext()).startActivityForResult(i, VideoPreferencesActivity.FOLDER_PICKER_REQUEST_CODE);
    }

    public static File getDefaultDirectory(SharedPreferences pref) {
        return NetworkPreferences.downloadDirectory(pref);
    }

    @Override
    public CharSequence getSummary() {
        return getDefaultDirectory(getSharedPreferences()).getAbsolutePath();
    }
}