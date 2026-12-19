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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class AudioTracksTest {

    @Test
    public void listsHlsRenditionsWithAPlaylistOnce() {
        List<AudioTracks.Track> tracks = AudioTracks.parse("#EXTM3U\n"
                + "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"English\",LANGUAGE=\"en\",DEFAULT=YES,URI=\"en.m3u8\"\n"
                + "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"b\",NAME=\"English\",LANGUAGE=\"en\",URI=\"en2.m3u8\"\n"
                + "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"Muxed\",LANGUAGE=\"fr\"\n"
                + "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"Deutsch\",LANGUAGE=\"de\",URI=\"de.m3u8\"\n"
                + "#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"s\",NAME=\"English\",LANGUAGE=\"en\",URI=\"s.m3u8\"\n");
        assertEquals(2, tracks.size());
        assertEquals("English", tracks.get(0).label);
        assertEquals("de", tracks.get(1).language);
    }

    @Test
    public void listsOneDashTrackPerLanguage() {
        List<AudioTracks.Track> tracks = AudioTracks.parse("<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\"><Period>"
                + "<AdaptationSet contentType=\"video\"><Representation id=\"v\" bandwidth=\"1\"/></AdaptationSet>"
                + "<AdaptationSet contentType=\"audio\" lang=\"en\"><Representation id=\"a\" bandwidth=\"1\"/></AdaptationSet>"
                + "<AdaptationSet mimeType=\"audio/mp4\" lang=\"es\"><Label>Castellano</Label><Representation id=\"b\" bandwidth=\"1\"/></AdaptationSet>"
                + "<AdaptationSet contentType=\"audio\" lang=\"en\"><Representation id=\"c\" bandwidth=\"1\"/></AdaptationSet>"
                + "</Period></MPD>");
        assertEquals(2, tracks.size());
        assertEquals("en", tracks.get(0).language);
        assertEquals("Castellano", tracks.get(1).label);
    }

    @Test
    public void nothingForOtherTextsAndTheOptionIsOnlySentForAChoice() {
        assertTrue(AudioTracks.parse("<html/>").isEmpty());
        assertTrue(AudioTracks.parse(null).isEmpty());
        assertEquals(null, StreamQualities.options(null, StreamQualities.DEFAULT_MAX_HEIGHT, null, 0));
        assertEquals("2", StreamQualities.options(null, StreamQualities.DEFAULT_MAX_HEIGHT, null, 2)
                .get("extra_audio_track"));
    }
}
