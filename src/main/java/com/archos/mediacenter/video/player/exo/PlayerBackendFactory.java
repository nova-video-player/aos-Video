// Copyright 2026 Pratik Patel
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

package com.archos.mediacenter.video.player.exo;

import android.content.Context;

import androidx.preference.PreferenceManager;

import com.archos.medialib.IMediaPlayer;
import com.archos.medialib.MediaFactory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Single place that decides which {@link IMediaPlayer} implementation plays a video.
 *
 * Everything that is not explicitly switched to ExoPlayer keeps going through
 * {@link MediaFactory#createPlayer}, so avos (and the "Android MediaPlayer" decoder choice) behave
 * exactly as before.
 */
public final class PlayerBackendFactory {

    private static final Logger log = LoggerFactory.getLogger(PlayerBackendFactory.class);

    private PlayerBackendFactory() { }

    public static PlayerBackend selectedBackend(Context context) {
        return PlayerBackend.fromPreference(PreferenceManager.getDefaultSharedPreferences(context)
                .getString(PlayerBackend.PREF_KEY, null));
    }

    public static IMediaPlayer createPlayer(Context context, boolean forceSoftwareDecoding) {
        if (selectedBackend(context) == PlayerBackend.EXOPLAYER) {
            try {
                return new ExoMediaPlayer(context);
            } catch (RuntimeException | LinkageError e) {
                // A broken ExoPlayer must not leave the user unable to play anything.
                log.error("ExoPlayer backend unavailable, falling back to avos", e);
            }
        }
        return MediaFactory.createPlayer(context, forceSoftwareDecoding);
    }

    /**
     * True when the backend keeps the {@link android.view.Surface} it is given beyond the
     * setSurface() call and therefore releases it itself. avos and android.media.MediaPlayer grab
     * the native window immediately, so for them the caller releases its Surface right away.
     */
    public static boolean ownsSurface(IMediaPlayer player) {
        return player instanceof ExoMediaPlayer;
    }
}
