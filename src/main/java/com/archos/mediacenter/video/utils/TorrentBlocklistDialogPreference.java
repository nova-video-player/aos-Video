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

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.DialogInterface;
import android.content.DialogInterface.OnClickListener;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AlertDialog.Builder;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.TorrentObserverService;
import com.archos.mediacenter.video.ui.NovaProgressDialog;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


public class TorrentBlocklistDialogPreference extends Preference {
    AlertDialog od = null;

    private TorrentBlocklist activeDownload;
    NovaProgressDialog mProgress;
    private View mView;
    private String defaultBlocklist = "https://list.iblocklist.com/?list=bt_level1&fileformat=p2p&archiveformat=gz";

    private String mCurrentBlockList;

    public TorrentBlocklistDialogPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        mView = holder.itemView;
        setup();
    }

    public TorrentBlocklistDialogPreference(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
    }

    public CharSequence getSummary() {
        if ((mCurrentBlockList = getSharedPreferences().getString(getKey(), defaultBlocklist)) != null) {
            File file = getContext().getFileStreamPath(TorrentObserverService.BLOCKLIST);
            if (file.length() > 0) {
                return mCurrentBlockList;
            } else {
                return getContext().getResources().getString(R.string.blocklist_not_loaded);
            }
        }
        return "";
    }

    private void setup() {

        if ((mCurrentBlockList = getSharedPreferences().getString(getKey(), defaultBlocklist)) != null) {
            File file = getContext().getFileStreamPath(TorrentObserverService.BLOCKLIST);
            if (file.length() > 0) {
                mView.findViewById(R.id.button).setVisibility(View.VISIBLE);
            } else {
                mView.findViewById(R.id.button).setVisibility(View.GONE);
            }
        } else
            mView.findViewById(R.id.button).setVisibility(View.GONE);

        mView.findViewById(R.id.button).setOnClickListener(new View.OnClickListener() {

            @Override
            public void onClick(View v) {
                startDownload(getSharedPreferences().getString(getKey(), defaultBlocklist));
            }
        });
    }

    public boolean isDialogShowing() {
        return od != null && od.isShowing();
    }

    @Override
    public void onClick() {
        if (getOnPreferenceClickListener() == null) {

            final EditText ed = new EditText(getContext());
            ed.setText(getSharedPreferences().getString(getKey(), defaultBlocklist));
            Builder b = new Builder(getContext());
            b.setTitle(R.string.torrent_blocklist_url);

            b.setView(ed);
            b.setNegativeButton(android.R.string.cancel, null);
            b.setPositiveButton(android.R.string.ok, new OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    startDownload(ed.getText().toString().trim());
                }
            });
            od = b.create();

            od.show();
        }
    }

    private boolean isContextValid() {
        Context context = getContext();
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                break;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        if (context instanceof Activity) {
            Activity activity = (Activity) context;
            return !activity.isFinishing() && !activity.isDestroyed();
        }
        return context != null;
    }

    private void startDownload(final String url) {
        if (url == null || !isContextValid())
            return;

        if (activeDownload != null) return;
        mProgress = new NovaProgressDialog(getContext());
        mProgress.setMessage(getContext().getResources().getString(R.string.loading));
        mProgress.setIndeterminate(true);
        mProgress.setCancelable(true);
        mProgress.setCanceledOnTouchOutside(false);

        TorrentBlocklist download = new TorrentBlocklist(getContext(), getSharedPreferences());
        mProgress.setOnCancelListener(dialog -> cancelDownload());
        try {
            mProgress.show();
        } catch (Exception e) {
            return;
        }
        activeDownload = download;
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Handler handler = new Handler(Looper.getMainLooper());
        executor.execute(() -> {
            int result = download.download(url);
            handler.post(() -> {
                if (activeDownload != download) return;
                activeDownload = null;
                if (!isContextValid()) return;
                mProgress.dismiss();
                if (result == R.string.blocklist_success) {
                    notifyChanged();
                    Toast.makeText(getContext(), result, Toast.LENGTH_SHORT).show();
                } else {
                    showErrorDialog(getContext().getString(result));
                }
            });
        });
        executor.shutdown();
    }

    private void cancelDownload() {
        if (activeDownload != null) {
            activeDownload.cancel();
            activeDownload = null;
        }
    }

    @Override
    public void onDetached() {
        cancelDownload();
        if (mProgress != null && mProgress.isShowing()) mProgress.dismiss();
        super.onDetached();
    }

    private void showErrorDialog(String message) {
        if (!isContextValid()) {
            return;
        }
        try {
            new AlertDialog.Builder(getContext())
                    .setTitle(R.string.error_listing)
                    .setMessage(message)
                    .create().show();
        } catch (Exception e) {
            // ignore window manager exceptions if activity state changed asynchronously
        }
    }

}
