// Copyright 2027 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.browser.subtitlesmanager;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;

import com.archos.filecorelibrary.FileEditor;
import com.archos.filecorelibrary.FileEditorFactory;
import com.archos.filecorelibrary.FileUtils;
import com.archos.filecorelibrary.MetaFile2;
import com.archos.filecorelibrary.RawLister;
import com.archos.mediacenter.filecoreextension.upnp2.RawListerFactoryWithUpnp;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = android.app.Application.class)
public class RemoteSubtitleListingTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final Uri video = Uri.parse("smb://nas/share/Film.mkv");
    private final RawLister parent = mock(RawLister.class);
    private final RawLister nested = mock(RawLister.class);
    private final FileEditor editor = mock(FileEditor.class);
    private MockedStatic<RawListerFactoryWithUpnp> listings;
    private MockedStatic<FileEditorFactory> editors;
    private Context context;

    @Before
    public void setUp() throws Exception {
        context = RuntimeEnvironment.getApplication();
        listings = mockStatic(RawListerFactoryWithUpnp.class);
        listings.when(() -> RawListerFactoryWithUpnp.getRawListerForUrl(any())).thenAnswer(call -> {
            Uri uri = call.getArgument(0);
            if (FileUtils.isLocal(uri)) return call.callRealMethod();
            return "Subs".equals(uri.getLastPathSegment()) ? nested : parent;
        });
        editors = mockStatic(FileEditorFactory.class);
        editors.when(() -> FileEditorFactory.getFileEditorForUrl(any(), any())).thenReturn(editor);
        when(editor.getInputStream()).thenAnswer(call -> new ByteArrayInputStream(new byte[]{1, 2}));
    }

    @After
    public void tearDown() {
        SubtitleManager.invalidateCache(video);
        editors.close();
        listings.close();
    }

    private MetaFile2 entry(String path, long length) {
        MetaFile2 file = mock(MetaFile2.class);
        Uri uri = Uri.parse("smb://nas/share/" + path);
        when(file.getUri()).thenReturn(uri);
        when(file.getName()).thenReturn(uri.getLastPathSegment());
        when(file.isDirectory()).thenReturn(length < 0);
        when(file.getExtension()).thenCallRealMethod();
        when(file.length()).thenReturn(length);
        return file;
    }

    private List<SubtitleManager.SubtitleFile> details() {
        return new SubtitleManager(context, null).listLocalAndRemotesSubtitles(video, true);
    }

    private List<String> play(Uri uri) throws Exception {
        List<String> files = new ArrayList<>();
        new SubtitleManager(context, null).prefetchFiles(uri, folder.getRoot(), files, true);
        return files;
    }

    @Test
    public void playbackJoinsAnInProgressDetailsListing() throws Exception {
        checkOverlappingScan(ScanResult.MATCH);
    }

    @Test
    public void stalledDetailsScanFallsBackAndCannotRepopulateCache() throws Exception {
        checkOverlappingScan(ScanResult.STALL);
    }

    @Test
    public void invalidationDuringScanForcesFreshPlaybackListing() throws Exception {
        checkOverlappingScan(ScanResult.INVALIDATE);
    }

    private enum ScanResult { MATCH, STALL, INVALIDATE }

    private void checkOverlappingScan(ScanResult result) throws Exception {
        CountDownLatch listing = new CountDownLatch(1);
        CountDownLatch playing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        MetaFile2 match = entry("Film.srt", 2);
        RawLister inProgress = mock(RawLister.class);
        when(inProgress.getFileList()).thenAnswer(call -> {
            listing.countDown();
            assertTrue(playing.await(5, TimeUnit.SECONDS));
            // Return during the handoff, or stay blocked until playback has fallen back.
            release.await(result == ScanResult.STALL ? 5000 : 40, TimeUnit.MILLISECONDS);
            if (result == ScanResult.INVALIDATE) SubtitleManager.invalidateCache(video);
            return Collections.singletonList(match);
        });
        when(parent.getFileList()).thenReturn(Collections.emptyList());
        FutureTask<?> task = new FutureTask<>(() -> {
            // Static mocks only apply on the thread that installed them.
            try (MockedStatic<RawListerFactoryWithUpnp> worker = mockStatic(RawListerFactoryWithUpnp.class)) {
                worker.when(() -> RawListerFactoryWithUpnp.getRawListerForUrl(any())).thenAnswer(call ->
                        FileUtils.isLocal(call.getArgument(0)) ? call.callRealMethod() : inProgress);
                return details();
            }
        });
        new Thread(task, "SubtitleDetailsTest").start();
        int freshListings = result == ScanResult.MATCH ? 0 : 1;
        try {
            assertTrue(listing.await(5, TimeUnit.SECONDS));
            playing.countDown();
            assertEquals(result == ScanResult.MATCH ? 1 : 0, play(video).size());
            verify(parent, times(freshListings)).getFileList();
        } finally {
            release.countDown();
            task.get(5, TimeUnit.SECONDS);
        }
        assertTrue(play(video).isEmpty());
        verify(parent, times(freshListings + 1)).getFileList();
    }

    @Test
    public void reusesRawMatchesOnceButAlwaysCopiesFreshBytes() throws Exception {
        MetaFile2 directory = entry("Subs", -1);
        MetaFile2 index = entry("Film.idx", 2);
        MetaFile2 subtitle = entry("Subs/fr.srt", 2);
        when(parent.getFileList()).thenReturn(Arrays.asList(directory, index));
        when(nested.getFileList()).thenReturn(Collections.singletonList(subtitle));
        assertEquals(1, details().size());
        assertEquals(2, play(video).size());
        verify(parent).getFileList();
        verify(nested).getFileList();
        assertTrue(new File(folder.getRoot(), "Film.idx").isFile());
        when(editor.getInputStream()).thenAnswer(call -> new ByteArrayInputStream(new byte[]{3, 4}));
        play(video);
        verify(parent, times(2)).getFileList();
        verify(nested, times(2)).getFileList();
        assertArrayEquals(new byte[]{3, 4}, Files.readAllBytes(new File(folder.getRoot(), "Film.fr.srt").toPath()));
    }

    @Test
    public void emptyListingExpiresAndNeverCrossesServers() throws Exception {
        when(parent.getFileList()).thenReturn(Collections.emptyList());
        details();
        play(Uri.parse("smb://other/share/Film.mkv"));
        play(video);
        verify(parent, times(2)).getFileList();
        details();
        SystemClock.sleep(5001);
        play(video);
        verify(parent, times(4)).getFileList();
    }

    @Test
    public void invalidatedOrExpiredMatchesAreListedAgain() throws Exception {
        MetaFile2 subtitle = entry("Film.srt", 2);
        when(parent.getFileList()).thenReturn(Collections.singletonList(subtitle));
        details();
        SubtitleManager.invalidateCache(video);
        play(video);
        details();
        SystemClock.sleep(30001);
        play(video);
        verify(parent, times(4)).getFileList();
    }

    @Test
    public void incompleteNestedScanCannotHideSubtitles() throws Exception {
        MetaFile2 directory = entry("Subs", -1);
        MetaFile2 subtitle = entry("Subs/fr.srt", 2);
        when(parent.getFileList()).thenReturn(Collections.singletonList(directory));
        when(nested.getFileList()).thenThrow(new IOException()).thenReturn(Collections.singletonList(subtitle));
        assertTrue(details().isEmpty());
        assertEquals(1, play(video).size());
        verify(nested, times(2)).getFileList();
    }

    @Test
    public void staleSizeTriggersOneFreshListingAndRetry() throws Exception {
        MetaFile2 old = entry("Film.srt", 1);
        MetaFile2 current = entry("Film.srt", 2);
        when(parent.getFileList()).thenReturn(Collections.singletonList(old)).thenReturn(Collections.singletonList(current));
        details();
        assertEquals(1, play(video).size());
        verify(parent, times(2)).getFileList();
        verify(editor, times(2)).getInputStream();
    }
}
