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

/**
 * Which engine decodes and renders audio/video. Subtitles are always handled by the avos
 * subtitle engine, whatever backend is selected here.
 *
 * Kept free of Android classes so the selection logic can be unit tested on a plain JVM.
 */
public enum PlayerBackend {
    /** Historic default: avos (or the Android MediaPlayer when "dec_choice" asks for it). */
    AVOS("avos"),
    /** AndroidX Media3 ExoPlayer for audio and video only. */
    EXOPLAYER("exoplayer");

    /** SharedPreferences key, also used in res/xml/preferences_video.xml. */
    public static final String PREF_KEY = "player_backend";

    private final String mValue;

    PlayerBackend(String value) {
        mValue = value;
    }

    /** Value stored in the preference. */
    public String value() {
        return mValue;
    }

    /** Unknown, empty or missing values select the historic default so upgrades are inert. */
    public static PlayerBackend fromPreference(String value) {
        if (value != null) {
            for (PlayerBackend backend : values()) {
                if (backend.mValue.equals(value.trim())) return backend;
            }
        }
        return AVOS;
    }
}
