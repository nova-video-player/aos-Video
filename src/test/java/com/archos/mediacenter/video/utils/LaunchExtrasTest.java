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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LaunchExtrasTest {

    @Test
    public void appliesToTheVideoItWasGivenFor() {
        assertTrue(LaunchExtras.applies("https://a.example/v.m3u8", "https://a.example/v.m3u8"));
    }

    @Test
    public void doesNotApplyToAnotherVideo() {
        assertFalse(LaunchExtras.applies("https://b.example/other.mp4", "https://a.example/v.m3u8"));
    }

    @Test
    public void doesNotApplyWhenNothingWasBound() {
        // an intent that was never marked gives no headers and no subtitles
        assertFalse(LaunchExtras.applies("https://a.example/v.m3u8", null));
    }

    @Test
    public void doesNotApplyWithoutAVideo() {
        assertFalse(LaunchExtras.applies(null, null));
        assertFalse(LaunchExtras.applies(null, "https://a.example/v.m3u8"));
    }
}
