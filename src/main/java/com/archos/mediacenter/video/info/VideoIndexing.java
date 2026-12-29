// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.info;

import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.fragment.app.Fragment;

import com.archos.mediacenter.filecoreextension.UriUtils;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.adapters.object.Video;
import com.archos.mediacenter.video.player.PrivateMode;
import com.archos.mediaprovider.video.SingleVideoIndexer;

/** Per-details-screen state shared by the mobile and TV flows. */
public final class VideoIndexing {
    public static final String EXTRA_VIDEO_ID = "indexed_video_id";
    private Uri selected;
    private Intent pendingSearch;

    public static boolean canIndex(Video video) {
        return video != null && !PrivateMode.isActive() && UriUtils.isIndexable(video.getFileUri());
    }

    public void onOpen(Fragment screen, Video video) {
        Uri uri = video.getFileUri();
        if (uri == null || uri.equals(selected)) return;
        // A loader refresh (including Remove from library) is not another open.
        selected = uri;
        pendingSearch = null;
        if (!video.isIndexed() && canIndex(video)) {
            SingleVideoIndexer.request(screen.requireContext(), uri, false, null);
        }
    }

    public void getInfo(Fragment screen, Video video, Intent search) {
        if (pendingSearch != null) return;
        if (video.isIndexed()) {
            screen.startActivity(search);
            return;
        }
        if (!canIndex(video)) return;
        pendingSearch = search;
        SingleVideoIndexer.request(screen.requireContext(), video.getFileUri(), true, id -> {
            if (pendingSearch != search) return;
            pendingSearch = null;
            if (!screen.isResumed()) return;
            if (id > 0) screen.startActivity(search.putExtra(EXTRA_VIDEO_ID, id));
            else Toast.makeText(screen.requireContext(), R.string.file_access_error, Toast.LENGTH_SHORT).show();
        });
    }
}
