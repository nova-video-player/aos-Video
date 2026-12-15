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
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NetworkStreamUrlTest {

    private static void assertUnchanged(String url) {
        assertEquals(url, NetworkStreamUrl.normalize(url));
    }

    @Test
    public void keepsStreamUrls() {
        assertUnchanged("https://example.com/live/index.m3u8?token=a%20b&x=1|2");
        assertUnchanged("http://user:secret@example.com:8080/video.mp4");
        assertUnchanged("https://example.com/manifest.mpd");
        assertUnchanged("rtsp://192.168.1.10:554/stream1");
        assertUnchanged("udp://@239.0.0.1:1234");
        assertUnchanged("udp://@:1234");
        assertUnchanged("http://[fe80::1]:8000/a.ts");
        assertUnchanged("smb://nas/share/film.mkv");
    }

    @Test
    public void fixesScheme() {
        assertEquals("https://Example.com/A.mp4", NetworkStreamUrl.normalize(" Https://Example.com/A.mp4 "));
        assertEquals("https://example.com/video.mp4", NetworkStreamUrl.normalize("example.com/video.mp4"));
        assertEquals("http://192.168.1.5/v.mp4", NetworkStreamUrl.normalize("192.168.1.5/v.mp4"));
        assertEquals("http://nas:8080/v.mp4", NetworkStreamUrl.normalize("nas:8080/v.mp4"));
        assertEquals("http://localhost/v.mp4", NetworkStreamUrl.normalize("localhost/v.mp4"));
        assertEquals("https://a.com/p?next=http://b.com", NetworkStreamUrl.normalize("a.com/p?next=http://b.com"));
    }

    @Test
    public void escapesSpaces() {
        assertEquals("http://example.com/my%20video.mp4",
                NetworkStreamUrl.normalize("http://example.com/my video.mp4"));
    }

    @Test
    public void rejectsInvalidInput() {
        for (String input : new String[] { null, "", "   ", "hello", "hello world", "htp://a.com/v",
                "file:///sdcard/v.mp4", "content://media/1", "https://", "https:///v.mp4",
                "http:/a.com/v", "http://a.com:abc/v", "http://a.com:70000/v", "http://[::1/v",
                "http://exa mple.com/v", "mailto:me@example.com", "http://a.com/\nv" }) {
            assertNull(input, NetworkStreamUrl.normalize(input));
        }
    }

    @Test
    public void extractsUrlFromSharedText() {
        assertEquals("https://example.com/v.m3u8",
                NetworkStreamUrl.extractFromText("Watch this: https://example.com/v.m3u8."));
        assertEquals("http://a.com/v.mp4",
                NetworkStreamUrl.extractFromText("title\n(http://a.com/v.mp4) more"));
        assertNull(NetworkStreamUrl.extractFromText("see example.com/v.mp4"));
        assertNull(NetworkStreamUrl.extractFromText("file:///sdcard/v.mp4"));
        assertNull(NetworkStreamUrl.extractFromText(null));
    }

    @Test
    public void keepsParenthesesBelongingToTheUrl() {
        assertEquals("http://a.com/v_(1).mp4",
                NetworkStreamUrl.extractFromText("(see http://a.com/v_(1).mp4)"));
    }

    @Test
    public void ignoresInvisibleCharactersAndFileNames() {
        assertEquals("http://a.com/v.mp4",
                NetworkStreamUrl.normalize("\u00a0\u200bhttp://a.com/v.mp4\ufeff"));
        assertNull(NetworkStreamUrl.normalize("movie.mp4"));
    }

    @Test
    public void detectsPasswords() {
        assertTrue(NetworkStreamUrl.hasPassword("ftp://user:secret@host/v"));
        assertFalse(NetworkStreamUrl.hasPassword("ftp://user@host/v"));
        assertFalse(NetworkStreamUrl.hasPassword("http://host:80/a@b:c"));
    }
}
