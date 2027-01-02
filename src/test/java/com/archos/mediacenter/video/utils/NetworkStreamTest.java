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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class NetworkStreamTest {

    @Test
    public void readsHeadersAfterPipe() {
        NetworkStream stream = NetworkStream.parse(
                "http://a.com/live.m3u8|User-Agent=My%20TV&Referer=http://b.com/", "", "", "");
        assertEquals("http://a.com/live.m3u8", stream.url);
        assertEquals("My TV", stream.userAgent);
        assertEquals("http://b.com/", stream.referer);
    }

    @Test
    public void keepsOtherPipesAndPrefersTypedHeaders() {
        assertEquals("http://a.com/v?x=1|2", NetworkStream.parse("http://a.com/v?x=1|2", "", "", "").url);
        assertEquals("typed", NetworkStream.parse("a.com/v|user-agent=other", "", "typed", "").userAgent);
    }

    @Test
    public void headersCannotHoldLineBreaks() {
        NetworkStream stream = NetworkStream.parse("http://a.com/v|User-Agent=a%0d%0aX: 1", "", "", "");
        assertEquals("a X: 1", stream.userAgent);
    }

    @Test
    public void survivesSerialization() {
        NetworkStream stream = new NetworkStream("http://a.com/v?a=1&b=%20+", "Ch\u00e4nnel\t1", "UA/1.0", "",
                "http://a.com/v.en.srt?t=1&u=2", 42000);
        NetworkStream copy = NetworkStream.deserialize(stream.serialize());
        assertEquals(stream.url, copy.url);
        assertEquals("Ch\u00e4nnel 1", copy.name);
        assertEquals("UA/1.0", copy.userAgent);
        assertEquals(42000, copy.position);
        assertNull(NetworkStream.deserialize(""));
        assertNull(NetworkStream.deserialize("http://a.com/v"));
        assertEquals(stream.subtitles, copy.subtitles);
    }

    @Test
    public void parsesPlaylist() {
        List<M3uPlaylist.Channel> channels = M3uPlaylist.parse("\ufeff#EXTM3U\r\n"
                + "#EXTINF:-1 tvg-id=\"a\" group-title=\"News, local\",First, channel\r\n"
                + "#EXTVLCOPT:http-user-agent=VLC\r\n"
                + "http://a.com/1.ts\r\n"
                + "#EXTINF:-1,Second\r\n"
                + "streams/2.m3u8|Referer=http://b.com/\r\n"
                + "file:///sdcard/x.mp4\r\n", "http://a.com/lists/all.m3u");
        assertEquals(2, channels.size());
        assertEquals("First, channel", channels.get(0).stream.name);
        assertEquals("News, local", channels.get(0).group);
        assertEquals("VLC", channels.get(0).stream.userAgent);
        assertEquals("http://a.com/lists/streams/2.m3u8", channels.get(1).stream.url);
        assertEquals("http://b.com/", channels.get(1).stream.referer);
        assertEquals("", channels.get(1).stream.userAgent);
        assertEquals("", channels.get(1).group);
    }

    @Test
    public void hlsIsNotAChannelList() {
        assertNull(M3uPlaylist.parse("#EXTM3U\n#EXT-X-VERSION:3\n#EXTINF:6,\na.ts\n",
                "http://a.com/i.m3u8"));
    }

    @Test
    public void recognizesPlaylistUrls() {
        assertTrue(M3uPlaylist.looksLikePlaylist("http://a.com/all.M3U?token=1"));
        assertTrue(M3uPlaylist.looksLikePlaylist("http://a.com/get.php?u=1&type=m3u_plus"));
        assertFalse(M3uPlaylist.looksLikePlaylist("http://a.com/index.m3u8"));
        assertFalse(M3uPlaylist.looksLikePlaylist("rtsp://a.com/all.m3u"));
    }

    @Test
    public void historyIsRecentFirstAndKeepsPositions() {
        List<NetworkStream> history = Arrays.asList(new NetworkStream("http://a"),
                new NetworkStream("http://b", "", "", "", "", 30000));
        List<NetworkStream> result =
                NetworkStreamHistory.withEntry(history, new NetworkStream("http://b", "B", "", "", "", 0));
        assertEquals(2, result.size());
        assertEquals("B", result.get(0).name);
        assertEquals(30000, result.get(0).position);

        List<NetworkStream> full = new ArrayList<>();
        for (int i = 0; i < NetworkStreamHistory.MAX_ENTRIES; i++) full.add(new NetworkStream("http://u" + i));
        result = NetworkStreamHistory.withEntry(full, new NetworkStream("http://new"));
        assertEquals(NetworkStreamHistory.MAX_ENTRIES, result.size());
        assertEquals("http://new", result.get(0).url);
    }

    @Test
    public void onlyResumesInTheMiddle() {
        assertEquals(0, NetworkStreamHistory.resumePosition(5000, 600000));
        assertEquals(60000, NetworkStreamHistory.resumePosition(60000, 600000));
        assertEquals(0, NetworkStreamHistory.resumePosition(595000, 600000));
    }

    @Test
    public void readsEntriesSavedWithoutSubtitles() {
        NetworkStream old = NetworkStream.deserialize("http%3A%2F%2Fa.com%2Fv\tName\t\t\t42000");
        assertEquals("http://a.com/v", old.url);
        assertEquals(42000, old.position);
        assertEquals("", old.subtitles);
    }

    @Test
    public void refererHasNeitherPasswordNorFragment() {
        assertEquals("https://site.com/page?a=1",
                NetworkStream.parse("http://a.com/v", "", "", "https://user:secret@site.com/page?a=1#frag").referer);
        assertEquals("http://site.com:8080/",
                NetworkStream.parse("http://a.com/v|Referer=http://me@site.com:8080/", "", "", "").referer);
        // an @ outside of the host is not a password
        assertEquals("http://site.com/a@b", NetworkStream.parse("http://a.com/v", "", "", "http://site.com/a@b").referer);
    }

    @Test
    public void refererSavedEarlierWithPasswordIsCleanedWhenRead() {
        String line = "http%3A%2F%2Fa.com%2Fv\t\t\thttp%3A%2F%2Fu%3Ap%40site.com%2F\t0";
        NetworkStream stream = NetworkStream.deserialize(line);
        assertEquals("http://site.com/", stream.referer);
        assertFalse(stream.serialize().contains("p%40"));
    }

    @Test
    public void aSharedTextWithHeadersIsParsedLikeTheDialog() {
        NetworkStream stream = NetworkStream.fromSharedText(
                "Channel: http://a.com/live.m3u8|User-Agent=Player%2F1.0&Referer=http://user:secret@site.com/p#x");
        assertEquals("http://a.com/live.m3u8", stream.url);
        assertEquals("Player/1.0", stream.userAgent);
        assertEquals("http://site.com/p", stream.referer);
    }

    @Test
    public void theHeadersOfASharedTextAreNotPartOfTheUrl() {
        assertEquals("http://a.com/v.mp4",
                NetworkStreamUrl.extractFromText("http://a.com/v.mp4|Referer=http://site.com/"));
        assertEquals("http://a.com/v.mp4", NetworkStream.fromSharedText("see (http://a.com/v.mp4).").url);
        assertNull(NetworkStream.fromSharedText("no address here"));
        assertNull(NetworkStream.fromSharedText(null));
    }

    @Test
    public void aSharedTextWithPasswordInTheUrlIsNotKeptInTheHistory() {
        NetworkStream stream = NetworkStream.fromSharedText("rtsp://user:secret@cam.local/stream|Referer=http://x.com/");
        assertEquals("rtsp://user:secret@cam.local/stream", stream.url);
        assertTrue(NetworkStreamUrl.hasPassword(stream.url));
    }
}
