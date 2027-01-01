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

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PlayerBackendTest {

    @Test
    public void missingOrUnknownValuesKeepAvos() {
        assertEquals(PlayerBackend.AVOS, PlayerBackend.fromPreference(null));
        assertEquals(PlayerBackend.AVOS, PlayerBackend.fromPreference(""));
        assertEquals(PlayerBackend.AVOS, PlayerBackend.fromPreference("mpv"));
        assertEquals(PlayerBackend.AVOS, PlayerBackend.fromPreference("EXOPLAYER2"));
    }

    @Test
    public void knownValuesRoundTrip() {
        for (PlayerBackend backend : PlayerBackend.values()) {
            assertEquals(backend, PlayerBackend.fromPreference(backend.value()));
        }
        assertEquals(PlayerBackend.EXOPLAYER, PlayerBackend.fromPreference(" exoplayer "));
    }

    @Test
    public void preferenceKeyMatchesTheSettingsScreen() {
        // res/xml/preferences_video.xml uses android:key="player_backend"
        assertEquals("player_backend", PlayerBackend.PREF_KEY);
    }
}
