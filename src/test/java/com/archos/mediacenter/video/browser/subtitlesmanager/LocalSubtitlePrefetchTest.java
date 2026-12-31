// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.archos.mediacenter.video.browser.subtitlesmanager;

import android.net.Uri;
import android.os.Looper;

import com.archos.filecorelibrary.MetaFile2;
import com.archos.mediacenter.utils.MediaUtils;
import com.archos.mediacenter.video.utils.VideoUtils;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertThrows;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = android.app.Application.class)
public class LocalSubtitlePrefetchTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void audioDiscoveryIncludesFilesBeyondSixteen() throws Exception {
        Uri video = Uri.fromFile(folder.newFile("Movie.mkv"));
        for (int i = 0; i < 20; i++) folder.newFile("Movie.track" + i + ".ac3");
        assertEquals(20, ExternalAudio.find(video).size());
    }

    @Test
    public void identicalTaggedTracksKeepLanguageAndStableCopyNumbers() throws Exception {
        Uri video = Uri.fromFile(folder.newFile("Show.S03E01.mkv"));
        for (String language : Arrays.asList("ru", "en", "fr")) {
            folder.newFolder(language);
            folder.newFile(language + "/Show.S03E01.forced.srt");
        }
        folder.newFolder("Subs", "en");
        folder.newFile("Subs/en/Show.S03E01.forced.srt");
        List<MetaFile2> subs = SubtitleManager.getSubtitleList(video);
        Map<String, MetaFile2> targets = SubtitleManager.cacheTargets("Show.S03E01", subs);
        assertEquals(new HashSet<>(Arrays.asList("Show.S03E01.ru.forced.srt", "Show.S03E01.en.forced.srt",
                "Show.S03E01.fr.forced.srt", "Show.S03E01.en.forced.2.srt")), targets.keySet());
        Collections.reverse(subs);
        assertEquals(targets, SubtitleManager.cacheTargets("Show.S03E01", subs));
    }

    @Test
    public void externalAudioUsesTheEpisodeStemAndShortLabels() throws Exception {
        Uri video = Uri.fromFile(folder.newFile("Show.S01E01.mkv"));
        folder.newFolder("en");
        folder.newFile("en/Show.S01E01.ac3");
        folder.newFile("en/Show.S01E02.ac3");
        folder.newFile("Show.S01E01.Part2.mkv");
        folder.newFile("en/Show.S01E01.Part2.eng.ac3");
        folder.newFile("en/English.ac3");
        folder.newFile("SHOW.S01E01.commentary.mka");
        folder.newFile("Show.S01E01.eng.ac3");
        folder.newFile("Show.S01E010.ac3");

        assertEquals(new HashSet<>(Arrays.asList("en", "commentary", "eng")),
                new HashSet<>(ExternalAudio.find(video).values()));
        assertEquals(3, ExternalAudio.find(video).size());
    }

    @Test
    public void languageFoldersKeepSameNamedTracksSeparateAndStayWithinTheEpisode() throws Exception {
        Uri video = Uri.fromFile(folder.newFile("Show.S01E01.mkv"));
        folder.newFile("Show.S01E02.mkv");
        folder.newFolder("ru");
        folder.newFolder("Subs", "en");
        folder.newFile("ru/Show.S01E01.srt");
        folder.newFile("Subs/en/Show.S01E01.srt");
        folder.newFile("Subs/en/Show.S01E02.srt");
        folder.newFile("Subs/en/en.srt");

        List<MetaFile2> subs = SubtitleManager.getSubtitleList(video);
        assertEquals(2, subs.size());
        assertEquals(new HashSet<>(Arrays.asList("Show.S01E01.ru.srt", "Show.S01E01.en.srt")),
                SubtitleManager.cacheTargets("Show.S01E01", subs).keySet());
    }

    @Test
    public void onlyNestedFilesNeedPrefetchForEitherLocalUriForm() throws Exception {
        File video = folder.newFile("Clip one.mp4");
        folder.newFile("Clip one.sami");
        folder.newFolder("Subs");
        folder.newFile("Subs/en.srt");
        for (Uri uri : new Uri[]{Uri.parse(video.getAbsolutePath()), Uri.fromFile(video)}) {
            List<MetaFile2> prefetch = SubtitleManager.getSubtitleListExcludingFirstLevelSubs(uri);
            assertEquals(1, prefetch.size());
            assertEquals("en.srt", prefetch.get(0).getName());
            assertEquals(2, SubtitleManager.getSubtitleList(uri).size());
        }
    }

    @Test
    @Config(sdk = 28)
    public void discoveryAllowsLabelsButDeletionRequiresAnOwnedSubtitle() throws Exception {
        File video = folder.newFile("Film 1.mkv");
        File exact = folder.newFile("Film 1.srt");
        File tagged = folder.newFile("Film 1.sr-Latn.forced.srt");
        File descriptive = folder.newFile("Film 1 - English.srt");
        File other = folder.newFile("Film 10.srt");
        folder.newFolder("Subs");
        File shared = folder.newFile("Subs/en.srt");
        File unrelated = folder.newFile("Subs/Episode 2.srt");
        Uri uri = Uri.fromFile(video);
        assertEquals(4, SubtitleManager.getSubtitleList(uri).size());
        assertEquals(6, SubtitleManager.getSubtitleList(uri, true).size());
        SubtitleManager.deleteAssociatedSubs(uri, RuntimeEnvironment.getApplication());
        assertFalse(exact.exists());
        assertFalse(tagged.exists());
        assertTrue(descriptive.exists());
        assertTrue(other.exists());
        assertTrue(shared.exists());
        assertTrue(unrelated.exists());
    }

    @Test
    public void descriptiveAndNumberedTracksRemainDiscoverableWithoutIncludingOtherEpisodes() throws Exception {
        Uri video = Uri.fromFile(folder.newFile("Film.mkv"));
        folder.newFolder("Subs");
        List<String> wanted = Arrays.asList("Film English.srt", "Film[eng].srt", "Subs/2_English.srt",
                "Subs/English SDH.srt", "Subs/English.forced.srt", "Subs/English.eng.srt",
                "Subs/Spanish (Latin America).srt", "Subs/forced.srt", "Subs/eng.forced.srt");
        Set<String> expected = new HashSet<>();
        for (String name : wanted) expected.add(folder.newFile(name).getName());
        for (String name : new String[]{"Film2.srt", "Film 2.srt", "Film_2.srt", "Subs/OtherEpisode.srt"}) {
            folder.newFile(name);
        }
        Set<String> found = new HashSet<>();
        for (MetaFile2 file : SubtitleManager.getSubtitleList(video)) found.add(file.getName());
        assertEquals(expected, found);
        assertEquals(wanted.size() + 4, SubtitleManager.getSubtitleList(video, true).size());
    }

    @Test
    @Config(sdk = 28)
    public void videoNamedAfterLanguageDoesNotOwnNestedLanguageFile() throws Exception {
        Uri video = Uri.fromFile(folder.newFile("fr.mkv"));
        File sibling = folder.newFile("fr.srt");
        folder.newFolder("Subs");
        File shared = folder.newFile("Subs/fr.srt");
        SubtitleManager.deleteAssociatedSubs(video, RuntimeEnvironment.getApplication());
        assertTrue(shared.exists());
        assertFalse(sibling.exists());
    }

    @Test
    public void legacyCacheIsReadOnlyWhenNoCurrentTrackOrLiteralSiblingConflicts() throws Exception {
        Uri video = Uri.fromFile(folder.newFile("My Film.mkv"));
        android.app.Application context = RuntimeEnvironment.getApplication();
        File cache = MediaUtils.getSubsDir(context);
        File legacy = new File(cache, "My+Film.en.srt");
        assertTrue(legacy.createNewFile());
        SubtitleManager manager = new SubtitleManager(context, null);
        assertEquals("My+Film.en.srt", manager.listLocalAndRemotesSubtitles(video, true).get(0).mFile.getName());
        Uri literal = Uri.fromFile(folder.newFile("My+Film.mkv"));
        assertTrue(manager.listLocalAndRemotesSubtitles(video, true).isEmpty());
        assertEquals(1, manager.listLocalAndRemotesSubtitles(literal, true).size());
        assertTrue(legacy.exists());
    }

    @Test
    public void upnpPreservesTrackLabelsWhenTranslatingToTheStreamName() throws Exception {
        android.app.Application context = RuntimeEnvironment.getApplication();
        File cache = MediaUtils.getSubsDir(context);
        List<String> labels = Arrays.asList(".1", ".English", ".en.forced", " - French", "[eng]");
        for (String label : labels) {
            Files.write(new File(cache, "Movie" + label + ".srt").toPath(), label.getBytes(StandardCharsets.UTF_8));
        }
        Files.write(new File(cache, "Movie2.en.srt").toPath(), new byte[]{1});
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(403));
            server.start();
            AtomicInteger callbacks = new AtomicInteger();
            SubtitleManager manager = new SubtitleManager(context, new SubtitleManager.Listener() {
                @Override public void onSuccess(Uri uri) { callbacks.incrementAndGet(); }
                @Override public void onAbort() { throw new AssertionError(); }
                @Override public void onError(Uri uri, Exception e) { throw new AssertionError(e); }
                @Override public void onNoSubtitlesFound(Uri uri) { throw new AssertionError(); }
            });
            manager.preFetchHTTPSubtitlesAndPrepareUpnpSubs(Uri.parse("upnp://host/Movie.mkv"),
                    Uri.parse(server.url("/123.mkv").toString()));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (callbacks.get() == 0 && System.nanoTime() < deadline) {
                Thread.sleep(10);
                shadowOf(Looper.getMainLooper()).idle();
            }
            assertEquals(1, callbacks.get());
            assertEquals(labels.size(), SubtitleManager.getPreFetchedListOfSubs().size());
            for (String label : labels) {
                assertArrayEquals(label.getBytes(StandardCharsets.UTF_8),
                        Files.readAllBytes(new File(cache, "123" + label + ".srt").toPath()));
            }
        }
    }

    private static List<String> prefetchUpnp(String title, Uri stream, Map<String, String> advertised) throws Exception {
        AtomicInteger callbacks = new AtomicInteger();
        SubtitleManager manager = new SubtitleManager(RuntimeEnvironment.getApplication(), new SubtitleManager.Listener() {
            @Override public void onSuccess(Uri uri) { callbacks.incrementAndGet(); }
            @Override public void onAbort() { throw new AssertionError(); }
            @Override public void onError(Uri uri, Exception e) { throw new AssertionError(e); }
            @Override public void onNoSubtitlesFound(Uri uri) { throw new AssertionError(); }
        }) {
            @Override Map<String, String> findAdvertisedSubs(Uri video, Uri source) { return advertised; }
        };
        manager.preFetchHTTPSubtitlesAndPrepareUpnpSubs(Uri.parse("upnp://1/0/" + title), stream);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (callbacks.get() == 0 && System.nanoTime() < deadline) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(1, callbacks.get());
        return SubtitleManager.getPreFetchedListOfSubs();
    }

    @Test
    public void upnpUsesAdvertisedSubtitleInsteadOfGuessing() throws Exception {
        File cache = MediaUtils.getSubsDir(RuntimeEnvironment.getApplication());
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setHeader("Content-Type", "smi/caption").setBody("cue"));
            server.start();
            assertEquals(Collections.singletonList(new File(cache, "3057.srt").getPath()),
                    prefetchUpnp("Movie", Uri.parse(server.url("/MediaItems/3057.mkv").toString()),
                            Collections.singletonMap(server.url("/Captions/3057.srt").toString(), "srt")));
            assertEquals("/Captions/3057.srt", server.takeRequest(1, TimeUnit.SECONDS).getPath());
            assertEquals(1, server.getRequestCount());
            assertArrayEquals("cue".getBytes(StandardCharsets.UTF_8),
                    Files.readAllBytes(new File(cache, "3057.srt").toPath()));
        }
    }

    @Test
    public void upnpStillGuessesWhenNothingUsableIsAdvertised() throws Exception {
        File cache = MediaUtils.getSubsDir(RuntimeEnvironment.getApplication());
        try (MockWebServer server = new MockWebServer()) {
            server.setDispatcher(new okhttp3.mockwebserver.Dispatcher() {
                @Override public MockResponse dispatch(okhttp3.mockwebserver.RecordedRequest request) {
                    return "/media/77.srt".equals(request.getPath()) ? new MockResponse().setBody("guessed")
                            : new MockResponse().setResponseCode(404);
                }
            });
            server.start();
            Uri stream = Uri.parse(server.url("/media/77.mkv").toString());
            File target = new File(cache, "77.srt");
            for (Map<String, String> advertised : Arrays.asList(Collections.<String, String>emptyMap(),
                    Collections.singletonMap(server.url("/missing/77.srt").toString(), "srt"))) {
                assertEquals(Collections.singletonList(target.getPath()), prefetchUpnp("Movie", stream, advertised));
                assertArrayEquals("guessed".getBytes(StandardCharsets.UTF_8), Files.readAllBytes(target.toPath()));
                assertTrue(target.delete());
            }
        }
    }

    @Test
    public void upnpKeepsUserSubtitleAndDropsOneFromAReusedStreamNumber() throws Exception {
        File cache = MediaUtils.getSubsDir(RuntimeEnvironment.getApplication());
        Files.write(new File(cache, "Movie.srt").toPath(), new byte[]{1});
        Files.write(new File(cache, "3057.srt").toPath(), new byte[]{2});
        Files.write(new File(cache, "3057.eng.srt").toPath(), new byte[]{3});
        try (MockWebServer server = new MockWebServer()) {
            // The server has nothing for the second video and returns it for any extension.
            server.setDispatcher(new okhttp3.mockwebserver.Dispatcher() {
                @Override public MockResponse dispatch(okhttp3.mockwebserver.RecordedRequest request) {
                    return request.getPath().startsWith("/Captions/") ? new MockResponse().setBody("cue")
                            : new MockResponse().setHeader("Content-Type", "video/x-matroska").setBody("video");
                }
            });
            server.start();
            Uri stream = Uri.parse(server.url("/MediaItems/3057.mkv").toString());
            assertEquals(2, prefetchUpnp("Movie", stream,
                    Collections.singletonMap(server.url("/Captions/3057.srt").toString(), "srt")).size());
            assertArrayEquals(new byte[]{1}, Files.readAllBytes(new File(cache, "3057.srt").toPath()));
            assertTrue(new File(cache, "3057.2.srt").exists());

            assertTrue(prefetchUpnp("Other", stream, Collections.emptyMap()).isEmpty());
            assertFalse(new File(cache, "3057.srt").exists());
            assertFalse(new File(cache, "3057.2.srt").exists());
            assertTrue(new File(cache, "3057.eng.srt").exists());
            assertTrue(new File(cache, "Movie.srt").exists());
        }
    }

    @Test
    public void directHttpCanFinishAfterPlaybackStartupTimeout() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setHeadersDelay(6, TimeUnit.SECONDS).setBody("late cue"));
            server.enqueue(new MockResponse().setResponseCode(403));
            server.start();
            List<String> files = new ArrayList<>();
            new SubtitleCache().fetchHttp(Uri.parse(server.url("/Slow.mkv").toString()), folder.getRoot(), files);
            File target = new File(folder.getRoot(), "Slow.srt");
            assertEquals(Collections.singletonList(target.getPath()), files);
            assertArrayEquals("late cue".getBytes(StandardCharsets.UTF_8), Files.readAllBytes(target.toPath()));
        }
    }

    @Test
    public void detailsAcceptCompoundTagsWithoutConfusingSpacesWithPlus() throws Exception {
        Uri video = Uri.fromFile(folder.newFile("A B.mkv"));
        android.app.Application context = RuntimeEnvironment.getApplication();
        File cache = MediaUtils.getSubsDir(context);
        for (String name : new String[]{"A B.en.forced.srt", "A B.sr-Latn.srt", "A+B.srt", "A B.Episode 2.srt"}) {
            assertTrue(new File(cache, name).createNewFile());
        }
        assertEquals(2, new SubtitleManager(context, null).listLocalAndRemotesSubtitles(video, true).size());
    }

    @Test
    public void webNamesAreDecodedOnceAndCannotEscapeTheCache() {
        for (String scheme : new String[]{"http", "https"}) {
            String dir = scheme + "://example.org/a%20b/";
            for (String name : new String[]{"A B", "A+B", "A%20B", "Đorđe #1", "Two  spaces"}) {
                Uri uri = Uri.parse(dir + Uri.encode(name) + ".mkv?auth=x/y#part/2");
                assertEquals(name + ".mkv", VideoUtils.httpVideoName(uri));
            }
            for (String path : new String[]{"", "a/", "%2e%2e", "x%2Fy", "x%5Cy", "%00", "%0A"}) {
                assertNull(VideoUtils.httpVideoName(Uri.parse(dir + path)));
            }
        }
        assertNull(VideoUtils.httpVideoName(Uri.parse("webdav://example.org/a%20b.mkv")));
    }

    @Test
    public void httpFetchEscapesOnlyOnceAndDoesNotForwardVideoQuery() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setChunkedBody("cue", 2));
            server.enqueue(new MockResponse().setResponseCode(403));
            server.start();
            Uri video = Uri.parse(server.url("/") + "a%20b/A%20+%20%2520.mp4?token=private/path#fragment");
            List<String> files = new ArrayList<>();
            new SubtitleCache().fetchHttp(video, folder.getRoot(), files);
            assertEquals("/a%20b/A%20%2B%20%2520.srt", server.takeRequest(1, TimeUnit.SECONDS).getPath());
            File target = new File(folder.getRoot(), "A + %20.srt");
            assertEquals(Collections.singletonList(target.getPath()), files);
            assertArrayEquals("cue".getBytes(StandardCharsets.UTF_8), Files.readAllBytes(target.toPath()));
        }
    }

    @Test
    public void explicitSiblingWinsOverGenericLanguageRegardlessOfListingOrder() throws Exception {
        Uri video = Uri.fromFile(folder.newFile("Movie.mkv"));
        folder.newFile("Movie.en.srt");
        folder.newFolder("Subs");
        folder.newFile("Subs/en.srt");
        List<MetaFile2> subs = SubtitleManager.getSubtitleList(video);
        assertEquals(2, subs.size());
        for (int i = 0; i < 2; i++) {
            Map<String, MetaFile2> targets = SubtitleManager.cacheTargets("Movie", subs);
            assertEquals(2, targets.size());
            assertEquals("en.srt", targets.get("Movie.en.2.srt").getName());
            assertEquals("Movie.en.srt", targets.get("Movie.en.srt").getName());
            Collections.reverse(subs);
        }
    }

    @Test
    public void truncatedCancelledAndFailedWritesKeepThePreviousCacheFile() throws Exception {
        File target = folder.newFile("Movie.srt");
        byte[] before = {1, 2, 3};
        byte[] after = {4, 5};
        Files.write(target.toPath(), before);
        SubtitleCache cache = new SubtitleCache();
        assertThrows(IOException.class, () -> cache.save(target, new ByteArrayInputStream(after), 3, 10));
        assertThrows(IOException.class, () -> cache.save(target, new ByteArrayInputStream(after), -1, 2));
        assertThrows(IOException.class, () -> cache.save(target, new ByteArrayInputStream(after) {
            @Override public void close() throws IOException { throw new IOException("close failed"); }
        }, 2, 10));
        cache.cancel();
        assertThrows(IOException.class, () -> cache.save(target, new ByteArrayInputStream(after), 2, 10));
        assertArrayEquals(before, Files.readAllBytes(target.toPath()));
        assertEquals(1, folder.getRoot().list().length);
        new SubtitleCache().save(target, new ByteArrayInputStream(after), 2, 10);
        assertArrayEquals(after, Files.readAllBytes(target.toPath()));
    }
}
