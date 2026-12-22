// Copyright 2026 Nova Video Player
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

import static com.archos.mediacenter.video.utils.VideoPreferencesCommon.*;

import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Shared playback rules. Reading choices must never change playback or persist defaults. */
public final class PlaybackPreferences {
    private PlaybackPreferences() {}

    public static final List<String> REFRESH_MODES =
            Collections.unmodifiableList(Arrays.asList("0", "1", "2", REFRESH_RATE_FILM_50HZ));

    public static boolean showRefreshMode(String mode, boolean tv) {
        if ("2".equals(mode)) return Build.VERSION.SDK_INT >= 31;
        return !REFRESH_RATE_FILM_50HZ.equals(mode) || tv;
    }

    public static boolean allowFilmMode(SharedPreferences prefs) {
        return supportsPcmSpeed(prefs) || canAdaptAc3Film(prefs);
    }

    /** Preserve Classic's eight quick presses on Force software decoding. */
    public static final class AdvancedClicks {
        private int count;
        private long lastTime;

        public boolean onClick(SharedPreferences prefs) {
            long now = SystemClock.elapsedRealtime();
            if (now - lastTime > 1000) count = 0;
            lastTime = now;
            if (++count < 8) return false;
            count = 0;
            prefs.edit().putBoolean(KEY_ADVANCED_VIDEO_ENABLED, true).remove(KEY_FORCE_SW).apply();
            return true;
        }
    }

    public static void leaveAdvanced(SharedPreferences prefs) {
        prefs.edit().putBoolean(KEY_ADVANCED_VIDEO_ENABLED, false)
                .remove(KEY_DEC_CHOICE).remove(KEY_AUDIO_INTERFACE_CHOICE).apply();
    }
}
