package com.archos.mediacenter.video.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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
    public void detectsPasswords() {
        assertTrue(NetworkStreamUrl.hasPassword("ftp://user:secret@host/v"));
        assertFalse(NetworkStreamUrl.hasPassword("ftp://user@host/v"));
        assertFalse(NetworkStreamUrl.hasPassword("http://host:80/a@b:c"));
    }

    @Test
    public void historyIsRecentFirstWithoutDuplicates() {
        assertEquals(Arrays.asList("b", "a", "c"),
                NetworkStreamHistory.withEntry(Arrays.asList("a", "b", "c"), "b"));
        List<String> full = new ArrayList<>();
        for (int i = 0; i < NetworkStreamHistory.MAX_ENTRIES; i++) full.add("u" + i);
        List<String> result = NetworkStreamHistory.withEntry(full, "new");
        assertEquals(NetworkStreamHistory.MAX_ENTRIES, result.size());
        assertEquals("new", result.get(0));
    }
}
