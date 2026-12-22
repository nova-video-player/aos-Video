// Copyright 2017 Archos SA
// Copyright 2020 Courville Software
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

import android.content.Context;
import android.text.InputType;
import android.util.AttributeSet;
import android.view.View;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.archos.mediacenter.video.R;

public class TorrentBlocklistDialogPreference extends Preference {
    private AlertDialog dialog;

    public TorrentBlocklistDialogPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public TorrentBlocklistDialogPreference(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
    }

    @Override
    public CharSequence getSummary() {
        return TorrentBlocklist.loaded(getContext()) ? TorrentBlocklist.url(getSharedPreferences())
                : getContext().getString(R.string.blocklist_not_loaded);
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        View refresh = holder.itemView.findViewById(R.id.button);
        refresh.setVisibility(TorrentBlocklist.loaded(getContext()) ? View.VISIBLE : View.GONE);
        refresh.setOnClickListener(v -> refresh(TorrentBlocklist.url(getSharedPreferences())));
    }

    public boolean isDialogShowing() {
        return dialog != null && dialog.isShowing();
    }

    @Override
    public void onClick() {
        if (getOnPreferenceClickListener() != null || isDialogShowing()) return;
        EditText url = new EditText(getContext());
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setText(TorrentBlocklist.url(getSharedPreferences()));
        dialog = new AlertDialog.Builder(getContext())
                .setTitle(R.string.torrent_blocklist_url)
                .setView(url)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, which) -> refresh(url.getText().toString()))
                .show();
    }

    private void refresh(String url) {
        TorrentBlocklist.refresh(getContext(), url, this::notifyChanged);
    }
}
