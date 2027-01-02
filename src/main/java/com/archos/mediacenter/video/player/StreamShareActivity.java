/*
 * Copyright 2026 Courville Software
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.archos.mediacenter.video.player;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.fragment.app.FragmentActivity;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.utils.M3uPlaylist;
import com.archos.mediacenter.video.utils.NetworkPlaylistDialog;
import com.archos.mediacenter.video.utils.NetworkStream;
import com.archos.mediacenter.video.utils.NetworkStreamHistory;
import com.archos.mediacenter.video.utils.NetworkStreams;

/**
 * Transparent target of "Share" in other apps: opens the stream URL found in the shared text. It
 * only stays around while the channels of a shared playlist are shown.
 */
public class StreamShareActivity extends FragmentActivity implements NetworkPlaylistDialog.Host {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // recreated after a rotation: the playlist dialog restores itself
        if (savedInstanceState != null) return;
        // read like the address of the dialog: what follows a pipe is headers, not part of the URL
        NetworkStream shared = NetworkStream.fromSharedText(
                getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT));
        if (shared == null) {
            Toast.makeText(this, R.string.open_network_stream_no_url, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        // the remembered position and name, unless the text brings headers of its own
        NetworkStream known = NetworkStreamHistory.find(this, shared.url);
        boolean withHeaders = !shared.userAgent.isEmpty() || !shared.referer.isEmpty();
        NetworkStreams.open(this, known != null && !withHeaders ? known : shared);
        if (!M3uPlaylist.looksLikePlaylist(shared.url)) finish();
    }

    @Override
    public void onPlaylistClosed() {
        finish();
    }
}
