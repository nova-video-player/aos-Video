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

package com.archos.mediacenter.video.utils;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Parcelable;

import androidx.fragment.app.FragmentActivity;

import com.archos.mediacenter.video.player.PlayerActivity;

import java.util.Map;

/** Opening of streams chosen in the dialogs or received from other apps. */
public final class NetworkStreams {

    private NetworkStreams() {}

    /** Remembers the stream, then plays it or shows its channels if it is a playlist. */
    public static void open(FragmentActivity activity, NetworkStream stream) {
        NetworkStreamHistory.add(activity, stream);
        if (M3uPlaylist.looksLikePlaylist(stream.url)) {
            NetworkPlaylistDialog.show(activity, stream);
        } else {
            play(activity, stream);
        }
    }

    /** Plays in the Nova player, resuming where a remembered stream was left. */
    static void play(Context context, NetworkStream stream) {
        // explicit intent: an implicit ACTION_VIEW on a web link ends up in the browser
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(stream.url));
        intent.setClass(context, PlayerActivity.class);
        if (!stream.name.isEmpty()) intent.putExtra(Intent.EXTRA_TITLE, stream.name);
        Map<String, String> headers = stream.headers();
        if (!headers.isEmpty()) intent.putExtra(HttpHeaders.EXTRA, HttpHeaders.toBundle(headers));
        if (!stream.subtitles.isEmpty()) {
            intent.putExtra(LinkedSubtitles.EXTRA_SUBS,
                    new Parcelable[] {Uri.parse(stream.subtitles)});
        }
        LaunchExtras.bind(intent);
        NetworkStream known = NetworkStreamHistory.find(context, stream.url);
        if (known != null && known.position > 0) intent.putExtra("position", known.position);
        context.startActivity(intent);
    }
}
