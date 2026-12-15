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
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;

public class SubtitleLinkTest {

    private static final String SRT = "1\r\n00:00:01,000 --> 00:00:02,000\r\nHello\r\n";

    private static String extension(String url, String content) {
        return new SubtitleLink(url, null)
                .extension(content.getBytes(StandardCharsets.UTF_8), null, null);
    }

    @Test
    public void tellsTheFormatFromTheContent() {
        assertEquals("srt", extension("http://a.com/get?id=5", SRT));
        assertEquals("vtt", extension("http://a.com/s.srt", "WEBVTT\n\n00:01.000 --> 00:02.000\nHi"));
        assertEquals("vtt", extension("http://a.com/s", "\ufeffWEBVTT\n"));
        assertEquals("ass", extension("http://a.com/s", "[Script Info]\nTitle: x\n[V4+ Styles]\n"));
        assertEquals("ssa", extension("http://a.com/s", "[Script Info]\n[V4 Styles]\n"));
        assertEquals("smi", extension("http://a.com/s", "<SAMI>\n<BODY>"));
        assertEquals("sub", extension("http://a.com/s", "{1}{25}Hello"));
        assertEquals("srt", new SubtitleLink("http://a.com/s", null)
                .extension(SRT.getBytes(StandardCharsets.UTF_16), null, null));
    }

    @Test
    public void rejectsWhatIsNotASubtitleFile() {
        assertNull(extension("http://a.com/s.srt", "<!DOCTYPE html><html>Not found</html>"));
        assertNull(extension("http://a.com/s.srt", "  <html><body>403</body></html>"));
        assertNull(extension("http://a.com/s.srt", "{\"error\":\"expired\"}"));
        assertNull(extension("http://a.com/s.srt", "#EXTM3U\n"));
        assertNull(extension("http://a.com/s.srt", "\u0000\u0001binary"));
        assertNull(extension("http://a.com/s.srt", ""));
        assertNull(extension("http://a.com/page", "just some text"));
    }

    @Test
    public void trustsTheNameForOtherFormats() {
        assertEquals("sub", extension("http://a.com/film.sub?x=1", "00:00:01.00,00:00:02.00\nHi"));
        assertEquals("mpl", new SubtitleLink("http://a.com/dl", null).extension(
                "text".getBytes(StandardCharsets.UTF_8), "attachment; filename=\"a.mpl\"", null));
    }

    @Test
    public void findsTheLanguage() {
        assertEquals("en", new SubtitleLink("http://a.com/film.en.srt?k=a.b", null).language(null, null));
        assertEquals("fre", new SubtitleLink("http://a.com/film.fre.srt", null).language(null, null));
        assertEquals("fr", new SubtitleLink("http://a.com/dl", "French").language(null, null));
        assertEquals("de", new SubtitleLink("http://a.com/dl", null)
                .language("attachment; filename=film.de.srt", null));
        assertNull(new SubtitleLink("http://a.com/film.the.end.srt", "Commentary").language(null, null));
        assertNull(new SubtitleLink("http://a.com/film.srt", null).language(null, null));
    }

    @Test
    public void readsTheNameFoundAfterRedirections() {
        SubtitleLink link = new SubtitleLink("http://a.com/dl?id=1", null);
        assertEquals("de", link.language(null, "http://b.com/film.de.srt?k=1"));
    }

    @Test
    public void onlyAcceptsWebAddresses() {
        assertEquals("https://a.com/s.srt", SubtitleLink.normalize("a.com/s.srt"));
        assertNull(SubtitleLink.normalize("file:///data/data/x"));
        assertNull(SubtitleLink.normalize("smb://host/s.srt"));
        assertNull(SubtitleLink.normalize("s.srt"));
    }

    @Test
    public void namesFilesAfterTheVideoAndTheLinks() {
        SubtitleLink link = new SubtitleLink("http://a.com/s.srt", null);
        String stem = SubtitleLink.stem("http://a.com/v?x=1", Collections.singletonList(link));
        assertTrue(stem.matches("nova-link-[0-9a-f]{16}"));
        assertEquals(stem, SubtitleLink.stem("http://a.com/v?x=1", Collections.singletonList(link)));
        assertNotEquals(stem, SubtitleLink.stem("http://a.com/v?x=2", Collections.singletonList(link)));
        assertNotEquals(stem, SubtitleLink.stem("http://a.com/v?x=1", Arrays.asList(link, link)));
    }
}
