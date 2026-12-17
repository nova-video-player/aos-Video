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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class StreamManifestsTest {

    private static List<String> labels(String manifest) {
        return HlsPlaylist.labels(StreamManifests.parse(manifest));
    }

    private static String mpd(String videoSet) {
        return "<?xml version=\"1.0\"?><MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" type=\"static\">"
                + "<Period>" + videoSet
                + "<AdaptationSet contentType=\"audio\"><Representation id=\"a\" bandwidth=\"96000\""
                + " codecs=\"mp4a.40.2\" mimeType=\"audio/mp4\"/></AdaptationSet></Period></MPD>";
    }

    @Test
    public void listsDashRepresentationsBestFirst() {
        assertEquals(Arrays.asList("1080p", "720p", "240p"), labels(mpd(
                "<AdaptationSet contentType=\"video\" mimeType=\"video/mp4\">"
                        + "<Representation id=\"1\" bandwidth=\"500000\" height=\"240\" codecs=\"avc1.4d4015\"/>"
                        + "<Representation id=\"2\" bandwidth=\"6000000\" height=\"1080\" codecs=\"avc1.640028\"/>"
                        + "<Representation id=\"3\" bandwidth=\"3000000\" height=\"720\" codecs=\"avc1.64001f\"/>"
                        + "</AdaptationSet>")));
    }

    @Test
    public void usesTheHeightOfTheSetAndNamesCodecs() {
        List<HlsPlaylist.Variant> variants = StreamManifests.parse(mpd(
                "<AdaptationSet mimeType=\"video/mp4\" maxHeight=\"720\" codecs=\"hvc1.1.6.L93\">"
                        + "<Representation id=\"1\" bandwidth=\"3000000\"/></AdaptationSet>"));
        assertEquals(1, variants.size());
        assertEquals(720, variants.get(0).height);
        assertEquals("HEVC", variants.get(0).codec);
    }

    @Test
    public void prefersH264OverOtherSetsAndSkipsWhatTheEngineSkips() {
        assertEquals(Arrays.asList("360p"), labels(mpd(
                "<AdaptationSet contentType=\"video\" mimeType=\"video/webm\">"
                        + "<Representation id=\"v\" bandwidth=\"900000\" height=\"1080\" codecs=\"vp09.00.10.08\"/>"
                        + "</AdaptationSet>"
                        + "<AdaptationSet contentType=\"video\" mimeType=\"video/mp4\">"
                        + "<Representation id=\"1\" bandwidth=\"800000\" height=\"360\" codecs=\"avc1.4d401e\"/>"
                        + "<Representation id=\"2\" bandwidth=\"800000\" height=\"360\" codecs=\"vp09.00.10.08\"/>"
                        + "</AdaptationSet>")));
    }

    @Test
    public void givesNothingForEncryptedOrSeveralPeriods() {
        assertTrue(StreamManifests.parse(mpd("<AdaptationSet contentType=\"video\"><ContentProtection schemeIdUri=\"x\"/>"
                + "<Representation id=\"1\" bandwidth=\"1\" height=\"240\" codecs=\"avc1.4d4015\"/></AdaptationSet>")).isEmpty());
        assertTrue(StreamManifests.parse("<MPD><Period/><Period/></MPD>").isEmpty());
    }

    @Test
    public void listsSmoothStreamingQualities() {
        String ism = "<SmoothStreamingMedia><StreamIndex Type=\"audio\"><QualityLevel Bitrate=\"96000\" FourCC=\"AACL\"/></StreamIndex>"
                + "<StreamIndex Type=\"video\"><QualityLevel Bitrate=\"2000000\" FourCC=\"H264\" MaxHeight=\"720\"/>"
                + "<QualityLevel Bitrate=\"400000\" FourCC=\"AVC1\" MaxHeight=\"240\"/>"
                + "<QualityLevel Bitrate=\"900000\" FourCC=\"WVC1\" MaxHeight=\"480\"/></StreamIndex></SmoothStreamingMedia>";
        assertEquals(Arrays.asList("720p", "240p"), labels(ism));
        assertTrue(StreamManifests.parse(ism.replace("<StreamIndex Type=\"audio\">",
                "<Protection/><StreamIndex Type=\"audio\">")).isEmpty());
    }

    @Test
    public void ignoresWhatIsNoManifest() {
        assertTrue(StreamManifests.parse(null).isEmpty());
        assertTrue(StreamManifests.parse("#EXTM3U\n").isEmpty());
        assertTrue(StreamManifests.parse("<MPD").isEmpty());
        assertTrue(StreamManifests.parse("<!DOCTYPE x [<!ENTITY a \"b\">]><MPD/>").isEmpty());
    }

    @Test
    public void recognizesManifestAddresses() {
        assertTrue(StreamManifests.looksLikeManifest("https://h/a/Stream.MPD?token=1", null));
        assertTrue(StreamManifests.looksLikeManifest("https://h/v.ism/Manifest", null));
        assertTrue(StreamManifests.looksLikeManifest("https://h/play", "application/dash+xml"));
        assertFalse(StreamManifests.looksLikeManifest("https://h/v.mp4?x=.mpd", null));
        assertFalse(StreamManifests.looksLikeManifest("https://h/v.m3u8", null));
        assertFalse(StreamManifests.looksLikeManifest(null, null));
    }
}
