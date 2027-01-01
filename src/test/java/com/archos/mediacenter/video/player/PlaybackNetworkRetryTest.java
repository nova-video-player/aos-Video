package com.archos.mediacenter.video.player;

import android.app.Application;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.preference.PreferenceManager;

import com.archos.mediacenter.utils.MediaUtils;
import com.archos.mediacenter.video.browser.subtitlesmanager.SubtitleManager;
import com.archos.mediacenter.video.utils.VideoMetadata;
import com.archos.medialib.IMediaPlayer;
import com.archos.mediaprovider.video.PlaybackScanGate;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, manifest = Config.NONE, sdk = 30)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlaybackNetworkRetryTest {
    @Test
    public void networkPlaybackStartsWithoutWaitingForSidecars() throws Exception {
        checkSubtitleWait("smb://server/share/movie.mkv", 0);
        checkSubtitleWait("sftp://server/share/movie.mkv", 0);
        checkSubtitleWait("https://server/movie.mkv", 0);
    }

    @Test
    public void existingSidecarsAndRecycledUpnpNamesKeepTheirGracePeriod() throws Exception {
        PlayerService service = Robolectric.buildService(PlayerService.class).get();
        File cached = new File(MediaUtils.getSubsDir(service), "movie.en.srt");
        assertTrue(cached.createNewFile());
        try {
            checkSubtitleWait("smb://server/share/movie.mkv", 350);
            checkSubtitleWait("smb://server/share/movie2.mkv", 0);
            checkSubtitleWait("upnp://server/123", 350);
        } finally {
            cached.delete();
        }
    }

    @Test
    public void localPlaybackRetainsItsSubtitleWait() throws Exception {
        checkSubtitleWait("file:///storage/movie.mkv", 5000);
    }

    private void checkSubtitleWait(String source, long expectedMs) throws Exception {
        PlayerService service = Robolectric.buildService(PlayerService.class).get();
        Player player = mock(Player.class);
        Handler handler = mock(Handler.class);
        CountDownLatch subtitles = mock(CountDownLatch.class);
        when(subtitles.getCount()).thenReturn(1L);
        Uri uri = Uri.parse(source);
        set(service, "mPlayer", player);
        set(service, "mHandler", handler);
        set(service, "mUri", uri);
        set(service, "mStreamingUri", uri);
        set(service, "mTorrentFilePosition", -1);
        set(service, "mIsPreparingSubs", true);
        set(service, "mSubtitlesReadyLatch", subtitles);

        Method open = PlayerService.class.getDeclaredMethod("onStreamingUriOK");
        open.setAccessible(true);
        open.invoke(service);

        ArgumentCaptor<Runnable> start = ArgumentCaptor.forClass(Runnable.class);
        verify(handler, timeout(2000)).post(start.capture());
        if (expectedMs == 0) verify(subtitles, never()).await(anyLong(), any());
        else verify(subtitles).await(expectedMs, TimeUnit.MILLISECONDS);
        start.getValue().run();
        verify(player).setVideoURI(uri, null);
    }

    @Test
    public void emptyHttpLookupDoesNotRescanDuringPlayback() throws Exception {
        PlayerService service = Robolectric.buildService(PlayerService.class).get();
        Player player = mock(Player.class);
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(403));
            server.start();
            Uri video = Uri.parse(server.url("/Empty.mkv").toString());
            set(service, "mPlayer", player);
            set(service, "mUri", video);
            set(service, "mStreamingUri", video);
            Method prepare = PlayerService.class.getDeclaredMethod("prepareSubs");
            prepare.setAccessible(true);
            prepare.invoke(service);
            CountDownLatch ready = (CountDownLatch) get(service, "mSubtitlesReadyLatch");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (ready.getCount() != 0 && System.nanoTime() < deadline) {
                Thread.sleep(10);
                shadowOf(Looper.getMainLooper()).idle();
            }
            assertEquals(1, server.getRequestCount());
            assertEquals(0, ready.getCount());
            assertNull(get(service, "mSubtitlePrefetch"));
            verify(player, never()).checkSubtitles();
        }
    }

    @Test
    public void lateSubtitleCopyCannotRefreshAReopenedRemoteVideo() throws Exception {
        PlayerService service = Robolectric.buildService(PlayerService.class).get();
        Uri video = Uri.parse("webdav://example.org/Movie.mkv");
        Player player = mock(Player.class);
        set(service, "mPlayer", player);
        set(service, "mUri", video);
        set(service, "mStreamingUri", video);
        Method prepare = PlayerService.class.getDeclaredMethod("prepareSubs");
        prepare.setAccessible(true);
        List<SubtitleManager.Listener> listeners = new ArrayList<>();
        SubtitleManager.cacheProcessedMetadata(video, new VideoMetadata());
        try (MockedConstruction<SubtitleManager> managers = mockConstruction(SubtitleManager.class,
                (manager, context) -> listeners.add((SubtitleManager.Listener) context.arguments().get(1)))) {
            prepare.invoke(service);
            // Startup timed out and playback of the same URI has been requested again.
            set(service, "mIsPreparingSubs", false);
            prepare.invoke(service);
            verify(managers.constructed().get(0)).abort();
            CountDownLatch current = (CountDownLatch) get(service, "mSubtitlesReadyLatch");
            listeners.get(0).onSuccess(video);
            verifyNoInteractions(player);
            assertEquals(1, current.getCount());
            listeners.get(1).onSuccess(video);
            verify(player).checkSubtitles();
            assertEquals(0, current.getCount());
        } finally {
            SubtitleManager.invalidateCache(video);
        }
    }

    @Test
    public void onlySourceAndEncodingErrorsCanSwitchCopies() {
        assertTrue(PlayerService.canTryAnotherCopy(IMediaPlayer.MEDIA_ERROR_VE_CONNECTION_ERROR, 0));
        assertTrue(PlayerService.canTryAnotherCopy(IMediaPlayer.MEDIA_ERROR_VE_VIDEO_NOT_SUPPORTED, 0));
        assertTrue(PlayerService.canTryAnotherCopy(MediaPlayer.MEDIA_ERROR_UNKNOWN, MediaPlayer.MEDIA_ERROR_IO));
        assertFalse(PlayerService.canTryAnotherCopy(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0));
        assertFalse(PlayerService.canTryAnotherCopy(IMediaPlayer.MEDIA_ERROR_VE_USER_ABORT, 0));
        assertFalse(PlayerService.canTryAnotherCopy(MediaPlayer.MEDIA_ERROR_SERVER_DIED, MediaPlayer.MEDIA_ERROR_IO));
    }

    @Test
    public void exhaustedCopiesDeliverOneTerminalErrorToTheFrontend() throws Exception {
        PlayerService service = Robolectric.buildService(PlayerService.class).get();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(service);
        prefs.edit().putInt("pref_play_mode_int_key", 4).apply();
        set(service, "mPreferences", prefs);
        set(service, "mPlayMode", 4);
        set(service, "mIntent", new Intent(Intent.ACTION_VIEW));
        PlayerService.PlayerFrontend frontend = mock(PlayerService.PlayerFrontend.class);
        set(service, "mPlayerFrontend", frontend);
        Uri lastCopy = Uri.parse("content://library/episodes/7");
        set(service, "mNextBingeCopy", new UpdateNextTask.Result(lastCopy, 7));
        int error = IMediaPlayer.MEDIA_ERROR_VE_FILE_ERROR;
        when(frontend.onError(error, 0, "last copy failed")).thenReturn(true);

        assertTrue(service.onError(error, 0, "first copy failed"));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        assertTrue(PlaybackScanGate.isPaused());
        verify(frontend).setUri(lastCopy, lastCopy);
        verify(frontend, never()).onError(anyInt(), anyInt(), any());
        assertTrue(service.onError(error, 0, "last copy failed"));
        verify(frontend).onError(error, 0, "last copy failed");
        verify(frontend, never()).onCompletion();
        assertEquals(PlayerService.PlayerState.STOPPED, service.mPlayerState);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        assertFalse(PlaybackScanGate.isPaused());
    }

    @Test
    public void scansWaitThroughPreparationAndPauseUntilTheLastPlayerStops() throws Exception {
        PlayerService service = Robolectric.buildService(PlayerService.class).get();
        set(service, "mPreferences", PreferenceManager.getDefaultSharedPreferences(service));
        Intent start = new Intent(Intent.ACTION_VIEW, Uri.parse("content://library/episodes/7"))
                .putExtra("id", 7);
        service.onStart(start);
        assertTrue(PlaybackScanGate.isPaused());
        service.onPause(PlayerController.STATE_OTHER);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
        assertTrue(PlaybackScanGate.isPaused());

        service.stopAndSaveVideoState();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertTrue(PlaybackScanGate.isPaused());
        PlayerService replacement = Robolectric.buildService(PlayerService.class).get();
        set(replacement, "mPreferences", PreferenceManager.getDefaultSharedPreferences(replacement));
        replacement.onStart(start);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertTrue(PlaybackScanGate.isPaused());
        replacement.stopAndSaveVideoState();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        assertFalse(PlaybackScanGate.isPaused());
    }

    @Test
    public void failedSeekRetriesLatestTargetAfterPlayerTeardown() throws Exception {
        PlayerService service = new PlayerService();
        Player player = mock(Player.class);
        PlayerService.PlayerFrontend frontend = mock(PlayerService.PlayerFrontend.class);
        set(service, "mPlayer", player);
        set(service, "mPlayerFrontend", frontend);
        Object session = get(service, "mPlaybackSession");
        set(session, "lastKnownPositionMs", 726_809);

        service.onSeekStart(731_892);
        service.onSeekStart(806_892);
        verify(frontend).onSeekStart(806_892);
        // onError has already released the native player and cleared its URI.
        when(player.isInPlaybackState()).thenReturn(false);
        when(player.hasSuspendedPosition()).thenReturn(false);

        assertEquals(806_892, service.prepareRetryFromCurrentPosition());
        assertEquals(806_892, get(session, "selectedStartPositionMs"));
        assertEquals(PlayerService.ResumeSource.LIVE, get(session, "selectedSource"));
        verify(player, never()).getCurrentPosition();
    }

    @Test
    public void retryReopensSourceAndRetainsLivePositionAfterFrontendPause() throws Exception {
        PlayerService service = new PlayerService();
        Player player = mock(Player.class);
        Handler handler = spy(new Handler(Looper.getMainLooper()));
        Uri uri = Uri.parse("sftp://server/video.mp4");
        CountDownLatch subtitles = new CountDownLatch(1);
        set(service, "mPlayer", player);
        set(service, "mHandler", handler);
        set(service, "mStreamingUri", uri);
        set(service, "mIsPreparingSubs", true);
        set(service, "mSubtitlesReadyLatch", subtitles);
        when(player.hasSuspendedPosition()).thenReturn(true);
        when(player.getCurrentPosition()).thenReturn(428_941);
        Object session = get(service, "mPlaybackSession");
        set(session, "startPositionApplied", true);

        assertEquals(428_941, service.prepareRetryFromCurrentPosition());
        // PlayerActivity.stop() pauses the frontend before requesting the reopen.
        service.setPlayOnResume(false);
        service.mPlayerState = PlayerService.PlayerState.PAUSED;
        service.retryPlayback();

        assertTrue(service.isPlayOnResume());
        assertEquals(PlayerService.PlayerState.PREPARING, service.mPlayerState);
        assertEquals(PlayerService.ResumeSource.LIVE, get(session, "selectedSource"));
        assertEquals(428_941, get(session, "selectedStartPositionMs"));
        assertEquals(false, get(session, "startPositionApplied"));
        verify(player, never()).setVideoURI(any(), any());

        subtitles.countDown();
        verify(handler, timeout(2000)).post(any(Runnable.class));
        shadowOf(Looper.getMainLooper()).idle();
        verify(player).setVideoURI(uri, null);
        assertTrue(PlaybackScanGate.isPaused());
        service.stopAndSaveVideoState();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        assertFalse(PlaybackScanGate.isPaused());
    }

    private static Object get(Object object, String name) throws Exception {
        return field(object, name).get(object);
    }

    private static void set(Object object, String name, Object value) throws Exception {
        field(object, name).set(object, value);
    }

    private static Field field(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
