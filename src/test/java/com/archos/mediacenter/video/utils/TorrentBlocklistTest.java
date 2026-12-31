// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.utils;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import android.app.Application;
import android.content.SharedPreferences;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.TorrentObserverService;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.GZIPOutputStream;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class TorrentBlocklistTest {
    private static final String KEY = VideoPreferencesCommon.KEY_TORRENT_BLOCKLIST;
    private static final byte[] OLD = "old:1.0.0.1-1.0.0.2".getBytes(StandardCharsets.UTF_8);
    private static final byte[] NEW = "new:1.0.0.3-1.0.0.4".getBytes(StandardCharsets.UTF_8);
    private File target;
    private SharedPreferences prefs;
    private TorrentBlocklist task;

    @Before
    public void setUp() throws IOException {
        Application app = RuntimeEnvironment.getApplication();
        target = app.getFileStreamPath(TorrentObserverService.BLOCKLIST);
        Files.write(target.toPath(), OLD);
        prefs = app.getSharedPreferences("blocklist-test", 0);
        prefs.edit().putString(KEY, "original").apply();
        task = new TorrentBlocklist(app, prefs);
    }

    private byte[] gzip() throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(data)) {
            gzip.write(NEW);
        }
        return data.toByteArray();
    }

    private void assertInstalled(String url, byte[] contents) throws IOException {
        assertEquals(url, prefs.getString(KEY, null));
        assertArrayEquals(contents, Files.readAllBytes(target.toPath()));
        assertEquals(0, target.getParentFile().list((dir, name) ->
                name.startsWith("blocklist") && name.endsWith(".tmp")).length);
    }

    @Test
    public void gzipIsDecodedBeforeReplacement() throws IOException {
        assertEquals(R.string.blocklist_success, task.install("updated", new ByteArrayInputStream(gzip())));
        assertInstalled("updated", NEW);
    }

    @Test
    public void emptyOrTruncatedDownloadPreservesPreviousFileAndUrl() throws IOException {
        assertEquals(R.string.blocklist_invalid, task.install("empty", new ByteArrayInputStream(new byte[0])));
        byte[] truncated = Arrays.copyOf(gzip(), gzip().length - 4);
        assertThrows(IOException.class, () -> task.install("bad", new ByteArrayInputStream(truncated)));
        assertInstalled("original", OLD);
    }

    @Test
    public void cancellationDuringCopyKeepsOldFile() throws IOException {
        task.install("cancelled", new ByteArrayInputStream(NEW) {
            @Override
            public int read(byte[] b, int off, int len) {
                task.cancel();
                return super.read(b, off, len);
            }
        });
        assertInstalled("original", OLD);
    }

    @Test
    public void rejectHtmlAndMissingFilesThenAcceptPlainText() throws IOException {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setHeader("Content-Type", "text/html").setBody("<html/>"));
            server.enqueue(new MockResponse().setResponseCode(404));
            server.enqueue(new MockResponse().setBody(new String(NEW, StandardCharsets.UTF_8)));
            String url = server.url("/list").toString();
            assertEquals(R.string.blocklist_invalid, task.download(url));
            assertEquals(R.string.blocklist_file_not_found, task.download(url));
            assertInstalled("original", OLD);
            assertEquals(R.string.blocklist_success, task.download(url));
            assertInstalled(url, NEW);
        }
    }
}
