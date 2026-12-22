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

import static com.archos.mediacenter.video.utils.VideoPreferencesCommon.KEY_AUDIO_DECODER_CHOICE;
import static com.archos.mediacenter.video.utils.VideoPreferencesCommon.KEY_AUDIO_SPEED_MODE;
import static com.archos.mediacenter.video.utils.VideoPreferencesCommon.KEY_ENABLE_DYNAMIC_AUDIO_DELAY;
import static com.archos.mediacenter.video.utils.VideoPreferencesCommon.KEY_FORCE_AUDIO_PASSTHROUGH;

import android.content.SharedPreferences;
import android.os.Build;

import com.archos.mediacenter.video.CustomApplication;

import java.util.HashSet;
import java.util.Set;

/** Output capabilities and the preference dependencies shared by Classic and Compose. */
public final class AudioSettings {
    public static final String MODE = "force_audio_passthrough_multiple";
    public static final String SPATIAL = "player_spatialization_enabled";
    public static final String DOWNMIX_TV = "enable_downmix_androidtv";
    public static final String DISABLE_DOWNMIX = "disable_downmix";

    public final boolean passthrough;
    public final boolean spatial;
    private final boolean manual;
    private final boolean system;
    private final boolean recode;

    public AudioSettings(boolean passthrough, boolean manual, boolean system, boolean recode, boolean spatial) {
        this.passthrough = passthrough;
        this.manual = manual;
        this.system = system;
        this.recode = recode;
        this.spatial = spatial;
    }

    public static AudioSettings current() {
        int caps = Build.VERSION.SDK_INT >= 32 && CustomApplication.getApplication() != null
                ? CustomApplication.getSpatializerCapabilities() : 0;
        boolean spatial = (caps & CodecDiscovery.SPATIALIZER_CAP_SUPPORTED) != 0
                && (caps & CodecDiscovery.SPATIALIZER_CAP_AVAILABLE) != 0
                && (caps & (CodecDiscovery.SPATIALIZER_CAP_CAN_SPATIALIZE_5_1
                        | CodecDiscovery.SPATIALIZER_CAP_CAN_SPATIALIZE_7_1)) != 0;
        return new AudioSettings(CustomApplication.isPassthroughSupported(),
                CustomApplication.isIecEncapsulationCapable() && CustomApplication.isPassthroughModeSupported(1),
                CustomApplication.isPassthroughModeSupported(2),
                CustomApplication.isPassthroughModeSupported(3), spatial);
    }

    public boolean supports(String mode) {
        if ("0".equals(mode)) return true;
        if (!passthrough) return false;
        switch (mode) {
            case "1": return manual;
            case "2": return system;
            case "3": return recode;
            default: return false;
        }
    }

    public static String savedMode(SharedPreferences prefs) {
        String mode = prefs.getString(MODE, null);
        if (mode == null || "-1".equals(mode)) {
            return prefs.getBoolean("force_audio_passthrough", false) ? "1" : "0";
        }
        return mode;
    }

    /** Preserve inactive preferences so changing output restores the user's previous choices. */
    public Set<String> disabledKeys(SharedPreferences prefs) {
        Set<String> disabled = new HashSet<>();
        String mode = savedMode(prefs);
        boolean encoded = !"0".equals(mode) && supports(mode);
        if (!passthrough) disabled.add(MODE);
        if (!encoded) disabled.add(KEY_FORCE_AUDIO_PASSTHROUGH);
        if (encoded) {
            disabled.add(KEY_AUDIO_DECODER_CHOICE);
            disabled.add(KEY_ENABLE_DYNAMIC_AUDIO_DELAY);
        }
        if (encoded || "2".equals(prefs.getString(KEY_AUDIO_DECODER_CHOICE, "1"))) {
            disabled.add(KEY_AUDIO_SPEED_MODE);
        }
        if (encoded || !spatial) disabled.add(SPATIAL);
        if (encoded || (spatial && prefs.getBoolean(SPATIAL, false))) {
            disabled.add(DOWNMIX_TV);
            disabled.add(DISABLE_DOWNMIX);
        }
        return disabled;
    }
}
