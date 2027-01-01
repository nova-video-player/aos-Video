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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class ExoMediaInfoTest {

    private static ExoMediaInfo.AudioTrack audio(boolean selected) {
        return new ExoMediaInfo.AudioTrack("Commentary", "AAC", 128000, 48000, "2.0", "eng", 0, true, selected);
    }

    @Test
    public void codecNamesAreReadable() {
        assertEquals("H.264", ExoMediaInfo.codecName("video/avc"));
        assertEquals("HEVC", ExoMediaInfo.codecName("VIDEO/HEVC"));
        assertEquals("E-AC3", ExoMediaInfo.codecName("audio/eac3"));
        assertEquals("TrueHD", ExoMediaInfo.codecName("audio/true-hd"));
        assertEquals("DTS-HD", ExoMediaInfo.codecName("audio/vnd.dts.hd"));
        // unknown MIME types fall back to the subtype rather than being hidden
        assertEquals("X-FOO", ExoMediaInfo.codecName("audio/x-foo"));
        assertEquals("", ExoMediaInfo.codecName(null));
    }

    @Test
    public void channelLayouts() {
        assertEquals("2.0", ExoMediaInfo.channelLayout(2));
        assertEquals("5.1", ExoMediaInfo.channelLayout(6));
        assertEquals("7.1", ExoMediaInfo.channelLayout(8));
        assertEquals("10ch", ExoMediaInfo.channelLayout(10));
        assertEquals("", ExoMediaInfo.channelLayout(0));
        assertEquals("", ExoMediaInfo.channelLayout(-1));
    }

    @Test
    public void ntscFrameRatesSnapToExactFractions() {
        assertArrayEquals(new int[] {24000, 1001}, ExoMediaInfo.frameRateFraction(23.976f));
        assertArrayEquals(new int[] {30000, 1001}, ExoMediaInfo.frameRateFraction(29.97f));
        assertArrayEquals(new int[] {60000, 1001}, ExoMediaInfo.frameRateFraction(59.94f));
        assertArrayEquals(new int[] {25000, 1000}, ExoMediaInfo.frameRateFraction(25f));
        assertArrayEquals(new int[] {24000, 1000}, ExoMediaInfo.frameRateFraction(24f));
        assertArrayEquals(new int[] {0, 1}, ExoMediaInfo.frameRateFraction(0f));
        assertArrayEquals(new int[] {0, 1}, ExoMediaInfo.frameRateFraction(-1f));
    }

    @Test
    public void displayAspectUsesPixelRatioAndRotation() {
        assertEquals(16d / 9d, ExoMediaInfo.displayAspect(1920, 1080, 1f, 0), 1e-9);
        // anamorphic DVD: 720x576 with 64:45 pixels is 16:9
        assertEquals(720d * (64d / 45d) / 576d, ExoMediaInfo.displayAspect(720, 576, 64f / 45f, 0), 1e-4);
        // an unset pixel ratio means square pixels
        assertEquals(16d / 9d, ExoMediaInfo.displayAspect(1920, 1080, 0f, 0), 1e-9);
        // a portrait video stored rotated by 90 degrees is displayed 9:16
        assertEquals(9d / 16d, ExoMediaInfo.displayAspect(1920, 1080, 1f, 90), 1e-9);
        assertEquals(9d / 16d, ExoMediaInfo.displayAspect(1920, 1080, 1f, 270), 1e-9);
        assertEquals(16d / 9d, ExoMediaInfo.displayAspect(1920, 1080, 1f, 180), 1e-9);
        assertEquals(9d / 16d, ExoMediaInfo.displayAspect(1920, 1080, 1f, -90), 1e-9);
        assertEquals(0d, ExoMediaInfo.displayAspect(0, 1080, 1f, 0), 0d);
    }

    @Test
    public void bufferPercentIsClamped() {
        assertEquals(0, ExoMediaInfo.clampPercent(-5));
        assertEquals(42, ExoMediaInfo.clampPercent(42));
        assertEquals(100, ExoMediaInfo.clampPercent(250));
    }

    @Test
    public void selectedAudioIndex() {
        List<ExoMediaInfo.AudioTrack> tracks = new ArrayList<>();
        tracks.add(audio(false));
        tracks.add(audio(true));
        ExoMediaInfo info = new ExoMediaInfo(1000, 1920, 1080, null, tracks, true, true);
        assertEquals(1, info.selectedAudioIndex());

        // nothing playable selected -> -1, which Player treats as "no audio"
        List<ExoMediaInfo.AudioTrack> none = new ArrayList<>();
        none.add(audio(false));
        assertEquals(-1, new ExoMediaInfo(1000, 0, 0, null, none, true, true).selectedAudioIndex());
        assertEquals(-1, ExoMediaInfo.EMPTY.selectedAudioIndex());
    }

    @Test
    public void unknownValuesAreNormalised() {
        ExoMediaInfo.AudioTrack a = new ExoMediaInfo.AudioTrack(null, null, -1, -1, null, null, 0, true, false);
        assertEquals("", a.name);
        assertEquals("", a.language);
        assertEquals(0, a.bitRate);
        assertEquals(0, a.sampleRate);
        ExoMediaInfo info = new ExoMediaInfo(-1, -1, -1, null, null, true, true);
        assertEquals(0, info.durationMs);
        assertEquals(0, info.audio.size());
    }
}
