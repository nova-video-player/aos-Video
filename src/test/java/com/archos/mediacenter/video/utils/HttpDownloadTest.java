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

import org.junit.Test;

import java.net.URL;

public class HttpDownloadTest {

    @Test
    public void originIsSchemeHostAndPort() throws Exception {
        assertEquals("http://a.com:80", HttpDownload.origin(new URL("http://A.com/x")));
        assertEquals("https://a.com:443", HttpDownload.origin(new URL("https://a.com:443/x?y")));
        assertEquals(HttpDownload.origin(new URL("http://u:p@a.com/x")), HttpDownload.origin(new URL("http://a.com/y")));
    }

    @Test
    public void anotherSchemeOrPortIsAnotherOrigin() throws Exception {
        URL page = new URL("https://a.com/x");
        // credentials do not follow a redirection to plain http, nor to another port or host
        assertNotEquals(HttpDownload.origin(page), HttpDownload.origin(new URL("http://a.com/x")));
        assertNotEquals(HttpDownload.origin(page), HttpDownload.origin(new URL("https://a.com:8443/x")));
        assertNotEquals(HttpDownload.origin(page), HttpDownload.origin(new URL("https://cdn.a.com/x")));
    }

    @Test
    public void aVideoOnAnotherProtocolHasAnOriginNoHttpAddressHas() {
        // subtitles linked to an rtsp video used to end in a MalformedURLException
        String video = HttpDownload.origin("rtsp://user:pw@cam.local:8554/stream");
        assertEquals("rtsp://cam.local:8554", video);
        assertNotEquals(video, HttpDownload.origin("http://cam.local:8554/sub.srt"));
        assertNotEquals(video, HttpDownload.origin("https://cam.local/sub.srt"));
    }

    @Test
    public void originOfAddressesThatAreNotOnTheWeb() {
        assertEquals("udp://239.1.1.1:1234", HttpDownload.origin("udp://239.1.1.1:1234"));
        assertEquals("http://[::1]:8080", HttpDownload.origin("http://[::1]:8080/x"));
        assertEquals(null, HttpDownload.origin("no scheme"));
        assertEquals(null, HttpDownload.origin("http:///path"));
        assertEquals(null, HttpDownload.origin((String) null));
    }
}
