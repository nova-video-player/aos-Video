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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class HlsPlaylistTest {

    private static String master(String... variants) {
        StringBuilder playlist = new StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n");
        for (int i = 0; i < variants.length; i++) {
            playlist.append("#EXT-X-STREAM-INF:").append(variants[i]).append("\nv")
                    .append(i).append(".m3u8\n");
        }
        return playlist.toString();
    }

    private static List<String> labels(String playlist) {
        return HlsPlaylist.labels(HlsPlaylist.parse(playlist));
    }

    @Test
    public void listsTheBestQualityFirst() {
        assertEquals(Arrays.asList("1080p", "720p", "240p"), labels(master(
                "BANDWIDTH=500000,RESOLUTION=426x240",
                "BANDWIDTH=6100000,RESOLUTION=1920x1080",
                "BANDWIDTH=3100000,RESOLUTION=1280x720")));
    }

    @Test
    public void readsCommasInsideQuotedValues() {
        List<HlsPlaylist.Variant> variants = HlsPlaylist.parse(master(
                "PROGRAM-ID=1,CODECS=\"mp4a.40.2,avc1.64001f\",BANDWIDTH=3100000,"
                        + "RESOLUTION=1280x720,AVERAGE-BANDWIDTH=2000000"));
        assertEquals(1, variants.size());
        assertEquals(720, variants.get(0).height);
        assertEquals(3100000, variants.get(0).bandwidth);
        assertEquals("H.264", variants.get(0).codec);
    }

    @Test
    public void toldApartByBitrateAtTheSameHeight() {
        assertEquals(Arrays.asList("720p · 3.0 Mbps", "720p · 800 kbps", "360p"),
                labels(master("BANDWIDTH=800000,RESOLUTION=1280x720",
                        "BANDWIDTH=3000000,RESOLUTION=1280x720",
                        "BANDWIDTH=400000,RESOLUTION=640x360")));
    }

    @Test
    public void namesTheCodecsWhenTheyDiffer() {
        assertEquals(Arrays.asList("1080p HEVC", "1080p H.264"), labels(master(
                "BANDWIDTH=6000000,RESOLUTION=1920x1080,CODECS=\"avc1.640028\"",
                "BANDWIDTH=8000000,RESOLUTION=1920x1080,CODECS=\"hvc1.2.4.L123\"")));
    }

    @Test
    public void listsRedundantCopiesOnce() {
        assertEquals(1, HlsPlaylist.parse(master("BANDWIDTH=3100000,RESOLUTION=1280x720",
                "BANDWIDTH=3100000,RESOLUTION=1280x720")).size());
    }

    @Test
    public void leavesOutAudioOnlyVariants() {
        assertEquals(Collections.singletonList("240p"), labels(master(
                "BANDWIDTH=64000,CODECS=\"mp4a.40.2\"",
                "BANDWIDTH=500000,RESOLUTION=426x240,CODECS=\"avc1.42c015,mp4a.40.2\"")));
    }

    @Test
    public void usesTheBitrateWhenTheSizeIsUnknown() {
        assertEquals(Arrays.asList("3.1 Mbps", "500 kbps"),
                labels(master("BANDWIDTH=500000", "BANDWIDTH=3100000")));
    }

    @Test
    public void readsWindowsLineEndingsAndAByteOrderMark() {
        String playlist = "\uFEFF" + master("BANDWIDTH=500000,RESOLUTION=426x240")
                .replace("\n", "\r\n");
        assertEquals(1, HlsPlaylist.parse(playlist).size());
    }

    @Test
    public void findsNothingOutsideAMasterPlaylist() {
        assertTrue(HlsPlaylist.parse("#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\na.ts\n")
                .isEmpty());
        assertTrue(HlsPlaylist.parse("<html>#EXT-X-STREAM-INF:BANDWIDTH=1\nx").isEmpty());
        assertTrue(HlsPlaylist.parse("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\n").isEmpty());
        assertTrue(HlsPlaylist.parse(master("RESOLUTION=426x240", "BANDWIDTH=abc")).isEmpty());
        assertTrue(HlsPlaylist.parse(null).isEmpty());
    }

    @Test
    public void recognizesHlsAddresses() {
        assertTrue(HlsPlaylist.looksLikeHls("http://a.com/x/Master.M3U8?token=1", null));
        assertTrue(HlsPlaylist.looksLikeHls("http://a.com/get?file=x.m3u8", null));
        assertTrue(HlsPlaylist.looksLikeHls("http://a.com/play", "application/vnd.apple.mpegurl"));
        assertTrue(HlsPlaylist.looksLikeHls("http://a.com/play", "application/x-mpegURL"));
        assertFalse(HlsPlaylist.looksLikeHls("http://a.com/movie.mp4", "video/mp4"));
    }

    @Test
    public void addsNoOptionByDefault() {
        assertNull(StreamQualities.options(null, StreamQualities.DEFAULT_MAX_HEIGHT, null));
        Map<String, String> headers = Collections.singletonMap("Referer", "http://a.com/");
        assertSame(headers, StreamQualities.options(headers,
                StreamQualities.DEFAULT_MAX_HEIGHT, null));
    }

    @Test
    public void tellsTheEngineWhatToPlay() {
        Map<String, String> headers = Collections.singletonMap("Referer", "http://a.com/");
        Map<String, String> limited = StreamQualities.options(headers, 0, null);
        assertEquals("0", limited.get("extra_hls_max_height"));
        assertEquals("http://a.com/", limited.get("Referer"));
        assertFalse(limited.containsKey("extra_hls_bandwidth"));

        HlsPlaylist.Variant picked =
                HlsPlaylist.parse(master("BANDWIDTH=3100000,RESOLUTION=1280x720")).get(0);
        Map<String, String> options = StreamQualities.options(null,
                StreamQualities.DEFAULT_MAX_HEIGHT, picked);
        assertEquals("3100000", options.get("extra_hls_bandwidth"));
        assertEquals("720", options.get("extra_hls_height"));
    }
}
