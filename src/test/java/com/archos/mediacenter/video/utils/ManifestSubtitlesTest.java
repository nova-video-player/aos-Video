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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ManifestSubtitlesTest {

    @Test
    public void hlsSubtitleRenditionsBecomeLinks() {
        List<SubtitleLink> links = ManifestSubtitles.parse("#EXTM3U\n"
                + "#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"s\",NAME=\"English\",LANGUAGE=\"en\",URI=\"subs/en.m3u8\"\n"
                + "#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"s\",NAME=\"Forced\",LANGUAGE=\"fr\",FORCED=YES,URI=\"fr.m3u8\"\n"
                + "#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"s\",NAME=\"Br\",LANGUAGE=\"pt-BR\",URI=\"/pt.m3u8\"\n"
                + "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"x\",URI=\"a.m3u8\"\n",
                "http://h/v/master.m3u8");
        assertEquals(2, links.size());
        assertEquals("http://h/v/subs/en.m3u8", links.get(0).url);
        assertEquals("en", links.get(0).label);
        assertEquals("http://h/pt.m3u8", links.get(1).url);
        assertEquals("pt", links.get(1).label);
    }

    @Test
    public void dashTextFilesBecomeLinksButSegmentedOnesDoNot() {
        List<SubtitleLink> links = ManifestSubtitles.parse("<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\">"
                + "<BaseURL>media/</BaseURL><Period>"
                + "<AdaptationSet contentType=\"text\" lang=\"es\" mimeType=\"text/vtt\"><Representation id=\"t\" bandwidth=\"1\">"
                + "<BaseURL>es.vtt</BaseURL></Representation></AdaptationSet>"
                + "<AdaptationSet contentType=\"text\" lang=\"en\"><Representation id=\"u\" mimeType=\"application/mp4\" codecs=\"stpp\">"
                + "<SegmentTemplate media=\"s$Number$.m4s\"/></Representation></AdaptationSet>"
                + "<AdaptationSet contentType=\"text\" lang=\"de\"><Representation id=\"d\"><BaseURL>de.ttml</BaseURL></Representation></AdaptationSet>"
                + "</Period></MPD>", "http://h/a/m.mpd");
        assertEquals(1, links.size());
        assertEquals("http://h/a/media/es.vtt", links.get(0).url);
        assertEquals("es", links.get(0).label);
    }

    @Test
    public void joinsSegmentsWithoutRepeatedCues() {
        Map<String, String> files = new HashMap<>();
        files.put("http://h/s/0.vtt", "WEBVTT\nX-TIMESTAMP-MAP=MPEGTS:900000,LOCAL:00:00:00.000\n\n00:00:01.000 --> 00:00:05.000\nHello\n\n00:00:09.000 --> 00:00:12.000\nSpans\n");
        files.put("http://h/s/1.vtt", "WEBVTT\r\n\r\n00:00:09.000 --> 00:00:12.000\r\nSpans\r\n\r\n00:00:13.000 --> 00:00:14.000\r\nBye\r\n");
        files.put("http://h/s/3.vtt", "WEBVTT\n\n00:00:20.000 --> 00:00:21.000\nLate\n");
        byte[] merged = HlsSubtitles.merge("#EXTM3U\n#EXTINF:6,\n0.vtt\n#EXTINF:6,\n1.vtt\n#EXTINF:6,\nmissing.vtt\n#EXTINF:6,\n3.vtt\n#EXT-X-ENDLIST\n",
                "http://h/s/p.m3u8", url -> {
                    String body = files.get(url);
                    if (body == null) throw new IOException("404");
                    return body.getBytes(StandardCharsets.UTF_8);
                });
        assertNotNull(merged);
        String text = new String(merged, StandardCharsets.UTF_8);
        assertTrue(text.startsWith("WEBVTT\n\n00:00:01.000"));
        assertEquals(1, text.split("Spans", -1).length - 1);
        assertTrue(text.contains("Bye") && text.contains("Late"));
        assertEquals(null, HlsSubtitles.merge("#EXTM3U\n0.vtt\n", "http://h/p.m3u8", url -> { throw new IOException(); }));
        assertTrue(HlsSubtitles.isPlaylist("#EXTM3U\n".getBytes(StandardCharsets.UTF_8)));
        assertTrue(!HlsSubtitles.isPlaylist("WEBVTT".getBytes(StandardCharsets.UTF_8)));
    }
}
