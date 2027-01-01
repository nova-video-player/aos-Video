// Copyright 2026 Courville Software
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

package com.archos.mediacenter.video.player;

import android.app.Application;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.media.AudioDeviceCallback;
import android.view.WindowManager;
import org.mockito.ArgumentCaptor;
import android.net.Uri;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceHolder;
import android.view.Display;
import android.view.View;
import android.view.Window;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.widget.CheckBox;
import android.widget.Toast;
import androidx.preference.PreferenceManager;
import androidx.appcompat.app.AppCompatActivity;

import org.robolectric.RuntimeEnvironment;

import com.archos.mediacenter.video.CustomApplication;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.player.tvmenu.AudioDelayTVPicker;
import com.archos.medialib.AvosMediaPlayer;
import com.archos.medialib.IMediaPlayer;
import com.archos.medialib.MediaMetadata;
import com.archos.mediacenter.video.utils.CodecDiscovery;
import com.archos.mediacenter.video.utils.VideoMetadata;
import com.archos.mediacenter.video.utils.VideoPreferencesCommon;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, manifest = Config.NONE, sdk = 30)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlaybackRouteRecoveryTest {
    private Player player;
    private IMediaPlayer media;
    private Handler handler;
    private Runnable prepared;
    private Runnable refresh;
    private MockedStatic<CustomApplication> application;

    @Before
    public void setUp() throws Exception {
        // Run the real recovery methods without constructing the native renderer.
        player = mock(Player.class, CALLS_REAL_METHODS);
        media = mock(IMediaPlayer.class);
        handler = new Handler(Looper.getMainLooper());
        prepared = mock(Runnable.class);
        refresh = mock(Runnable.class);
        set("mHandler", handler);
        set("mPreparedAsync", prepared);
        set("mRefreshRateCheckerAsync", refresh);
        set("mMediaPlayer", media);
        set("mUri", Uri.parse("file:///video.mkv"));
        set("mSurfaceHolder", mock(SurfaceHolder.class));
        set("mCurrentState", 5); // PLAYING
        set("mTargetState", 5);
        set("mMetadataReady", true);
        set("mHasAudio", true);
        set("mSessionPrepared", true);
        set("mAudioOutputSignature", "HDMI-A");
        application = mockStatic(CustomApplication.class);
        application.when(CustomApplication::getAudioOutputSignature).thenReturn("HDMI-A");
    }

    @After
    public void tearDown() {
        application.close();
    }

    @Test
    public void webSubtitleNameIsPrivateToAvosAndPreservesExplicitHeaders() throws Exception {
        Uri uri = Uri.parse("https://example.org/Movie%20%2B%201.mkv?token=a/b");
        AvosMediaPlayer avos = mock(AvosMediaPlayer.class);
        Map<String, String> headers = Map.of("User-Agent", "Test");
        assertTrue(player.setSourceIfCurrent(avos, 0, uri, headers));
        verify(avos).setDataSource(null, uri, Map.of("User-Agent", "Test", "extra_name", "Movie + 1.mkv"));
        Map<String, String> explicit = Map.of("extra_name", "Alternative.mkv");
        assertTrue(player.setSourceIfCurrent(avos, 0, uri, explicit));
        verify(avos).setDataSource(null, uri, explicit);
        assertTrue(player.setSourceIfCurrent(media, 0, uri, headers));
        verify(media).setDataSource(null, uri, headers);
    }

    @Test
    public void lateSubtitleCopyDuringPrepareOnlyRefreshesTheCurrentPlayer() throws Exception {
        set("mCurrentState", 1); // PREPARING
        set("mHasAudio", false);
        set("mContext", RuntimeEnvironment.getApplication());
        set("mResumeCtx", mock(Player.class.getDeclaredField("mResumeCtx").getType()));
        player.checkSubtitles();
        player.checkSubtitles();
        player.onPrepared(mock(IMediaPlayer.class));
        verify(media, never()).checkSubtitles();
        try (MockedStatic<CodecDiscovery> ignored = mockStatic(CodecDiscovery.class)) {
            player.onPrepared(media);
        }
        verify(media).checkSubtitles();
        assertEquals(false, get("mPendingSubtitleCheck"));
    }

    @Test
    public void surfaceLossDuringSourceSetupDefersReleaseAndRejectsLateCompletion() throws Exception {
        Uri uri = Uri.parse("content://provider/movie");
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        doAnswer(call -> {
            started.countDown();
            assertTrue(resume.await(5, TimeUnit.SECONDS));
            return null;
        }).when(media).setDataSource(null, uri);
        set("mCurrentState", 1); // PREPARING
        FutureTask<Boolean> source = new FutureTask<>(() -> player.setSourceIfCurrent(media, 0, uri, null));
        new Thread(source).start();
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS));
            player.surfaceDestroyed((SurfaceHolder) get("mSurfaceHolder"));
            assertNull(get("mMediaPlayer"));
            verify(media, never()).release();
            assertFalse(player.setSourceIfCurrent(media, 0, uri, null));
        } finally {
            resume.countDown();
        }
        assertFalse(source.get(5, TimeUnit.SECONDS));
        verify(media).release();
        verify(media, never()).prepareAsync();
    }

    @Test
    public void completedSourceIsReleasedSynchronouslyOnSurfaceLoss() throws Exception {
        set("mCurrentState", 1); // PREPARING
        assertTrue(player.setSourceIfCurrent(media, 0, Uri.parse("content://provider/movie"), null));
        player.surfaceDestroyed((SurfaceHolder) get("mSurfaceHolder"));
        verify(media).release();
    }

    @Test
    public void exitCancelsPendingWorkAndRejectsRecoveryWithoutReleasingSurface() throws Exception {
        set("mOpenGeneration", 7);
        handler.postDelayed(prepared, 100);
        handler.postDelayed(refresh, 100);

        player.beginPlaybackExit();
        player.beginPlaybackExit();
        player.onAudioOutputChanged();
        player.onAudioBecomingNoisy();
        player.onPrepared(media);
        player.start(PlayerController.STATE_NORMAL);
        player.openVideo();
        player.setVideoURI(Uri.parse("file:///late-source.mkv"), null);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));

        assertEquals(8, get("mOpenGeneration"));
        assertEquals(5, get("mTargetState"));
        assertSame(media, get("mMediaPlayer"));
        verifyNoInteractions(media, prepared, refresh);
        application.verifyNoInteractions();
    }

    @Test
    public void unchangedCapabilitiesDoNotReopenActivePlayer() {
        player.onAudioOutputChanged();
        verifyNoInteractions(media);
        verify(player, never()).openVideo();
    }

    @Test
    public void filmSpeedRecognizesOnlyFilmRatesOn50Hz() {
        assertEquals(25025f / 24000, Player.filmSpeedFactor(24000, 1001, 50f), 1e-7f);
        assertEquals(25f / 24, Player.filmSpeedFactor(24, 1, 50f), 1e-7f);
        assertEquals(1f, Player.filmSpeedFactor(25, 1, 50f), 0);
        assertEquals(1f, Player.filmSpeedFactor(24000, 1001, 59.94f), 0);
        assertEquals(1f, Player.filmSpeedFactor(24, 1, 24f), 0);
        assertEquals(1f, Player.filmSpeedFactor(24, 0, 50f), 0);
    }

    @Test
    public void filmSpeedModeRequestsSameResolution50HzAndFallsBackToOrdinaryMatching() throws Exception {
        var mode = Display.Mode.class.getDeclaredConstructor(int.class, int.class, int.class, float.class);
        Display.Mode current = mode.newInstance(1, 3840, 2160, 60f);
        Display.Mode film = mode.newInstance(2, 3840, 2160, 24f);
        Display.Mode lowerResolution = mode.newInstance(3, 1920, 1080, 50f);
        Display.Mode fifty = mode.newInstance(4, 3840, 2160, 50f);
        Display.Mode[] supported = {current, film, lowerResolution, fifty};
        assertEquals(4, Player.preferredFilmModeId(24, 1, current, supported, 2));
        assertEquals(4, Player.preferredFilmModeId(24000, 1001, fifty, supported, 2));
        assertEquals(2, Player.preferredFilmModeId(24, 1, current, new Display.Mode[]{film, lowerResolution}, 2));
        assertEquals(1, Player.preferredFilmModeId(30, 1, current, supported, 1));
    }

    @Test
    public void selectRefreshModeIdMaximizesGlitchesIndependentlyOfModeOrder() throws Exception {
        var mode = Display.Mode.class.getDeclaredConstructor(int.class, int.class, int.class, float.class);
        Display.Mode current = mode.newInstance(1, 3840, 2160, 60f);
        Display.Mode hz120 = mode.newInstance(2, 3840, 2160, 120f);
        Display.Mode hz90 = mode.newInstance(3, 3840, 2160, 90f);
        Display.Mode hz240 = mode.newInstance(4, 3840, 2160, 240f);
        Display.Mode hz100 = mode.newInstance(5, 3840, 2160, 100f);

        // Descending order [120, 60] for 25fps: 60Hz (g=10010) must beat 120Hz (g=5005)
        assertEquals(1, Player.selectRefreshModeId(25f, current, new Display.Mode[]{hz120, current}));
        // Descending order [100, 60] for 24fps: 60Hz (g=12012) must beat 100Hz (g=4004)
        assertEquals(1, Player.selectRefreshModeId(24f, current, new Display.Mode[]{hz100, current}));
        // Tie-breaking for 25fps (60/90/240 all g=10010): highest refresh rate (240Hz) wins in any order
        assertEquals(4, Player.selectRefreshModeId(25f, current, new Display.Mode[]{current, hz90, hz240}));
        assertEquals(4, Player.selectRefreshModeId(25f, current, new Display.Mode[]{hz240, hz90, current}));
    }

    @Test
    public void selectRefreshModeIdHandlesSymmetricToleranceAndSubFpsFallback() throws Exception {
        var mode = Display.Mode.class.getDeclaredConstructor(int.class, int.class, int.class, float.class);
        Display.Mode current = mode.newInstance(1, 3840, 2160, 60f);
        Display.Mode hz47951 = mode.newInstance(2, 3840, 2160, 47999f / 1001f); // 1 below 2x 24000/1001
        Display.Mode hz23975 = mode.newInstance(3, 3840, 2160, 23999f / 1001f); // 1 below 1x 24000/1001
        Display.Mode hz24 = mode.newInstance(4, 3840, 2160, 24f);
        Display.Mode hz50 = mode.newInstance(5, 3840, 2160, 50f);
        Display.Mode hz30 = mode.newInstance(6, 3840, 2160, 30f);
        Display.Mode hz120OtherRes = mode.newInstance(7, 1920, 1080, 120f);

        float film23976 = 24000f / 1001f;
        // Symmetric tolerance catches rounding just below 2x and 1x multiples
        assertEquals(2, Player.selectRefreshModeId(film23976, current, new Display.Mode[]{current, hz23975, hz47951}));
        assertEquals(3, Player.selectRefreshModeId(film23976, current, new Display.Mode[]{current, hz23975}));
        // 24.0Hz is 24 units off from 23.976fps (> tolerance 10), so 60Hz (g=11940) beats 24Hz (g=24)
        assertEquals(1, Player.selectRefreshModeId(film23976, current, new Display.Mode[]{hz24, current}));
        // Fallback when all same-resolution modes < fps (60fps on {24, 30, 50}Hz): picks highest (50Hz), ignores other res
        assertEquals(5, Player.selectRefreshModeId(60f, hz24, new Display.Mode[]{hz24, hz30, hz50, hz120OtherRes}));
    }

    @Test
    public void filmSpeedFollowsActualModeAndPreservesUserMultiplier() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        set("mContext", context);
        var prefs = PreferenceManager.getDefaultSharedPreferences(context);
        prefs.edit().putString("force_audio_passthrough_multiple", "0")
                .putString(VideoPreferencesCommon.KEY_AUDIO_SPEED_MODE, VideoPreferencesCommon.AUDIO_SPEED_MODE_DISABLED)
                .putFloat("save_audio_speed_setting_pref_key", 1.5f).apply();
        set("mFilmSpeedPreferences", prefs);
        set("mFilmSpeedFactor", 1f);
        var resume = field("mResumeCtx").getType().getDeclaredConstructor(Player.class);
        resume.setAccessible(true);
        set("mResumeCtx", resume.newInstance(player));
        player.setAvSpeed(1f);
        var data = mock(MediaMetadata.class);
        int track = IMediaPlayer.METADATA_KEY_VIDEO_TRACK;
        when(data.has(anyInt())).thenReturn(true);
        when(data.getInt(IMediaPlayer.METADATA_KEY_NB_VIDEO_TRACK)).thenReturn(1);
        when(data.getInt(track + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_FPS_RATE)).thenReturn(24000);
        when(data.getInt(track + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_FPS_SCALE)).thenReturn(1001);
        when(data.getBoolean(track + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_CONSTANT_FPS)).thenReturn(true);
        var metadata = new VideoMetadata();
        metadata.setData(data);
        set("mVideoMetadata", metadata);
        Display display = observeDisplay();
        changeMode(display, 2, 50f);
        var listener = mock(Player.Listener.class);
        set("mPlayerListener", listener);
        int output = IMediaPlayer.MEDIA_INFO_AUDIO_OUTPUT_COMPRESSED;
        player.onInfo(media, output, 0); // Default off, even on a 50 Hz display.
        verify(media, only()).setAvSpeed(1f);
        when(data.getBoolean(track + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_CONSTANT_FPS)).thenReturn(false);
        metadata.setData(data);
        prefs.edit().putString(VideoPreferencesCommon.KEY_ACTIVATE_REFRESHRATE_SWITCH,
                VideoPreferencesCommon.REFRESH_RATE_FILM_50HZ).apply();
        player.observePlaybackDisplay(); // Unknown/variable frame rate.
        verify(media, only()).setAvSpeed(1f);
        when(data.getBoolean(track + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_CONSTANT_FPS)).thenReturn(true);
        metadata.setData(data);
        player.observePlaybackDisplay();
        float factor = 25025f / 24000;
        verify(media).setAvSpeed(factor);
        assertFalse(player.isFilmSpeedAdapted());
        player.onInfo(media, IMediaPlayer.MEDIA_INFO_AUDIO_SPEED_APPLIED, 1043);
        assertTrue(player.isFilmSpeedAdapted());
        assertFalse(VideoPreferencesCommon.isAudioSpeedEnabled(prefs));
        changeMode(display, 3, 60f);
        player.observePlaybackDisplay();
        verify(media, times(2)).setAvSpeed(1f);
        assertFalse(player.isFilmSpeedAdapted());
        assertEquals(1.5f, prefs.getFloat("save_audio_speed_setting_pref_key", 0), 0);

        prefs.edit().putString(VideoPreferencesCommon.KEY_AUDIO_SPEED_MODE,
                VideoPreferencesCommon.AUDIO_SPEED_MODE_ATEMPO).apply();
        changeMode(display, 2, 50f);
        player.observePlaybackDisplay();
        verify(media, times(2)).setAvSpeed(factor);
        player.setAvSpeed(1.25f);
        verify(media).setAvSpeed(1.25f * factor);
        player.onInfo(media, IMediaPlayer.MEDIA_INFO_AUDIO_SPEED_APPLIED, 1303);
        verify(listener, never()).onAudioSpeedApplied(anyFloat());

        changeMode(display, 3, 24f);
        player.observePlaybackDisplay();
        verify(media).setAvSpeed(1.25f);
        assertFalse(player.isFilmSpeedAdapted());
        player.onInfo(media, IMediaPlayer.MEDIA_INFO_AUDIO_SPEED_APPLIED, 1250);
        verify(listener).onAudioSpeedApplied(1.25f);

        player.onInfo(media, output, 2000); // AC3 recoding
        changeMode(display, 2, 50f);
        player.observePlaybackDisplay();
        player.onInfo(media, output, 1); // direct passthrough
        verify(media, times(1)).setAvSpeed(1.25f * factor);
        player.onInfo(media, output, 0);
        verify(media, times(2)).setAvSpeed(1.25f * factor);
        prefs.edit().putString(VideoPreferencesCommon.KEY_ACTIVATE_REFRESHRATE_SWITCH, "1").apply();
        player.observePlaybackDisplay();
        verify(media, times(2)).setAvSpeed(1.25f);
    }

    @Test
    public void ac3RecodeUsesOnlyTheFilmRatioOnConfirmed50Hz() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        set("mContext", context);
        var prefs = PreferenceManager.getDefaultSharedPreferences(context);
        prefs.edit().putString("force_audio_passthrough_multiple", "3")
                .putString(VideoPreferencesCommon.KEY_AUDIO_SPEED_MODE, VideoPreferencesCommon.AUDIO_SPEED_MODE_DISABLED)
                .putString(VideoPreferencesCommon.KEY_ACTIVATE_REFRESHRATE_SWITCH,
                        VideoPreferencesCommon.REFRESH_RATE_FILM_50HZ).apply();
        set("mFilmSpeedPreferences", prefs);
        set("mFilmSpeedFactor", 1f);
        var resume = field("mResumeCtx").getType().getDeclaredConstructor(Player.class);
        resume.setAccessible(true);
        set("mResumeCtx", resume.newInstance(player));
        player.setAvSpeed(1f);
        clearInvocations(media);
        var data = mock(MediaMetadata.class);
        int track = IMediaPlayer.METADATA_KEY_VIDEO_TRACK;
        when(data.has(anyInt())).thenReturn(true);
        when(data.getInt(IMediaPlayer.METADATA_KEY_NB_VIDEO_TRACK)).thenReturn(1);
        when(data.getInt(track + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_FPS_RATE)).thenReturn(24000);
        when(data.getInt(track + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_FPS_SCALE)).thenReturn(1001);
        when(data.getBoolean(track + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_CONSTANT_FPS)).thenReturn(true);
        var metadata = new VideoMetadata();
        metadata.setData(data);
        set("mVideoMetadata", metadata);
        Display display = observeDisplay();
        changeMode(display, 2, 50f);
        int output = IMediaPlayer.MEDIA_INFO_AUDIO_OUTPUT_COMPRESSED;
        for (String mode : new String[]{"0", "1", "2"}) {
            prefs.edit().putString(VideoPreferencesCommon.KEY_ACTIVATE_REFRESHRATE_SWITCH, mode).apply();
            player.onInfo(media, output, 2000);
            player.observePlaybackDisplay();
            assertFalse(player.isFilmSpeedAdapted());
            player.onInfo(media, output, 1);
        }
        verifyNoInteractions(media);
        prefs.edit().putString(VideoPreferencesCommon.KEY_ACTIVATE_REFRESHRATE_SWITCH,
                VideoPreferencesCommon.REFRESH_RATE_FILM_50HZ).apply();
        player.observePlaybackDisplay();
        player.onInfo(media, output, 1);
        player.onInfo(media, output, 0);
        verifyNoInteractions(media);
        player.onInfo(media, output, 2000);
        player.onInfo(media, output, 2000);
        verify(media, only()).setAvSpeed(25025f / 24000);
        player.onInfo(media, IMediaPlayer.MEDIA_INFO_AUDIO_SPEED_APPLIED, 1043);
        assertTrue(player.isFilmSpeedAdapted());
        changeMode(display, 3, 60f);
        player.observePlaybackDisplay();
        verify(media).setAvSpeed(1f);
        assertFalse(player.isFilmSpeedAdapted());
        when(data.getInt(track + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_FPS_SCALE)).thenReturn(1000);
        metadata.setData(data);
        changeMode(display, 2, 50f);
        player.observePlaybackDisplay();
        verify(media).setAvSpeed(25f / 24);
        player.onInfo(media, output, 1);
        verify(media, times(2)).setAvSpeed(1f);
    }

    @Test
    public void positiveAudioDelayFollowsOpenedSinkWithPassthroughConfigured() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        set("mContext", context);
        application.when(CustomApplication::isPassthroughSupported).thenReturn(true);
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putString("force_audio_passthrough_multiple", "2").apply();
        var resume = field("mResumeCtx").getType().getDeclaredConstructor(Player.class);
        resume.setAccessible(true);
        set("mResumeCtx", resume.newInstance(player));
        player.setAvDelay(-100); // +100 ms in the picker
        verify(media).setAvDelay(0);

        int output = IMediaPlayer.MEDIA_INFO_AUDIO_OUTPUT_COMPRESSED;
        player.onInfo(media, output, 0);
        assertEquals(Integer.MAX_VALUE, player.getMaxPositiveAudioDelay());
        verify(media).setAvDelay(-100);
        player.onInfo(media, output, 0); // repeated sink start preserves the applied hold
        verify(media, times(1)).setAvDelay(-100);

        player.onInfo(media, output, 1);
        assertEquals(0, player.getMaxPositiveAudioDelay());
        verify(media, times(2)).setAvDelay(0);
        player.onInfo(mock(IMediaPlayer.class), output, 0);
        assertEquals(0, player.getMaxPositiveAudioDelay());
        player.onInfo(media, output, 0);
        verify(media, times(2)).setAvDelay(-100);

        player.setAvDelay(-2500);
        player.onInfo(media, output, 2000);
        assertEquals(2000, player.getMaxPositiveAudioDelay());
        verify(media).setAvDelay(-2000);
        player.setAvDelay(200);
        verify(media).setAvDelay(200); // delaying video still works
        player.setAvDelay(-2500);
        player.onInfo(media, output, 0);
        verify(media, times(2)).setAvDelay(-2500);
    }

    @Test
    public void audioDelayPickerTracksFallbackAndPreservesSavedPcmDelay() {
        var controller = Robolectric.buildActivity(AppCompatActivity.class);
        controller.get().setTheme(androidx.appcompat.R.style.Theme_AppCompat_Light_NoActionBar);
        AppCompatActivity activity = controller.setup().get();
        var prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        String key = activity.getString(R.string.save_delay_setting_pref_key);
        prefs.edit().putInt(key, 100).apply();
        var callback = mock(AudioDelayPickerDialogInterface.OnAudioDelayChangeListener.class);
        var dialog = new AudioDelayPickerDialog(activity, callback, 100);
        dialog.setStep(20);
        dialog.setOutputDelay(-1, 0, 0);
        dialog.show();
        shadowOf(Looper.getMainLooper()).idle();
        CheckBox remember = dialog.findViewById(R.id.save_setting);
        assertTrue(remember.isChecked());
        View plus = dialog.findViewById(R.id.plus);
        assertFalse(plus.isEnabled());
        dialog.setOutputDelay(-1, Integer.MAX_VALUE, 100);
        assertTrue(plus.isEnabled());
        plus.performClick();
        // Change output before the debounced edit reaches the player.
        dialog.setOutputDelay(-1, 0, 0);
        verify(callback).onAudioDelayChange(any(), eq(120));
        assertFalse(plus.isEnabled());
        dialog.setOutputDelay(-1, 2000, 2100);
        assertFalse(plus.isEnabled());
        dialog.setOutputDelay(-1, 2000, 1980);
        assertTrue(plus.isEnabled());
        dialog.dismiss();
        assertEquals(120, prefs.getInt(key, 0));
        verifyNoMoreInteractions(callback);
        controller.pause().stop().destroy();
    }

    @Test
    public void audioDelayPickerOnTvEnablesRightOnlyWhenOutputAllowsIt() {
        AudioDelayTVPicker picker = (AudioDelayTVPicker) LayoutInflater.from(RuntimeEnvironment.getApplication())
                .inflate(R.layout.audio_delay_tv_picker, null);
        var callback = mock(AudioDelayPickerAbstract.OnAudioDelayChangedListener.class);
        picker.setStep(10);
        picker.init(0, callback);
        picker.setOutputDelay(60000, 0, 0);
        View right = picker.findViewById(R.id.image_next);
        KeyEvent press = new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT);
        picker.onKeyDown(press.getKeyCode(), press);
        assertEquals(0, picker.getDelay());
        assertEquals(View.INVISIBLE, right.getVisibility());
        picker.setOutputDelay(60000, Integer.MAX_VALUE, 0);
        assertEquals(View.VISIBLE, right.getVisibility());
        picker.onKeyDown(press.getKeyCode(), press);
        assertEquals(10, picker.getDelay());
        picker.setOutputDelay(60000, 0, 0);
        verify(callback).onAudioDelayChanged(picker, 10);
        assertEquals(0, picker.getDelay());
        assertEquals(View.INVISIBLE, right.getVisibility());
        picker.setOutputDelay(60000, 2000, 1990);
        picker.onKeyDown(press.getKeyCode(), press);
        assertEquals(2000, picker.getDelay());
        assertEquals(View.INVISIBLE, right.getVisibility());
    }

    @Test
    public void noisyEventStillPausesAnActiveSession() throws Exception {
        player.onAudioBecomingNoisy();
        verify(media).pause();
        assertEquals(6, get("mTargetState")); // PAUSED
    }

    @Test
    public void changedCapabilitiesPreservePlayingIntentAndPosition() throws Exception {
        assertRouteRecoveryPreservesTransport(5);
    }

    @Test
    public void changedCapabilitiesPreserveUserPauseAndPosition() throws Exception {
        assertRouteRecoveryPreservesTransport(6); // PAUSED
    }

    @Test
    public void lateHdmiDisconnectAfterRefreshTimeoutPreservesPlayback() throws Exception {
        AudioManager audio = hdmiOutputs();
        startRefreshCheck();
        // Reproduce #2035: startup wait expires, then HDMI switches after start().
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertEquals(3, get("mCurrentState"));
        set("mFocusGranted", true);
        player.start(PlayerController.STATE_NORMAL);
        when(audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)).thenReturn(new AudioDeviceInfo[0]);
        player.onAudioBecomingNoisy();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1300));
        verify(media, never()).pause();
        doReturn(outputs(AudioDeviceInfo.TYPE_HDMI)).when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        verify(media, never()).pause();
        assertEquals(5, get("mTargetState"));
    }

    @Test
    public void actualHdmiUnplugDuringSwitchPausesAfterBoundedWait() throws Exception {
        AudioManager audio = hdmiOutputs();
        player.beginHdmiSwitch();
        when(audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)).thenReturn(new AudioDeviceInfo[0]);
        player.onAudioBecomingNoisy();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        verify(media, never()).pause();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        verify(media).pause();
        assertEquals(6, get("mTargetState"));
    }

    @Test
    public void explicitPauseCancelsDeferredNoisyCheck() throws Exception {
        hdmiOutputs();
        player.beginHdmiSwitch();
        player.onAudioBecomingNoisy();
        player.pause(PlayerController.STATE_NORMAL);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6));
        verify(media).pause();
        verify(media, never()).start();
        assertEquals(6, get("mTargetState"));
    }

    @Test
    public void exitingCancelsDeferredNoisyCheck() throws Exception {
        AudioManager audio = hdmiOutputs();
        player.beginHdmiSwitch();
        player.onAudioBecomingNoisy();
        player.beginPlaybackExit();
        when(audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)).thenReturn(new AudioDeviceInfo[0]);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6));
        verifyNoInteractions(media);
    }

    @Test
    public void repeatedModeRequestsAndNoisyEventsCannotExtendWindow() throws Exception {
        AudioManager audio = hdmiOutputs();
        player.beginHdmiSwitch();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        player.beginHdmiSwitch();
        when(audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)).thenReturn(new AudioDeviceInfo[0]);
        player.onAudioBecomingNoisy();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
        player.onAudioBecomingNoisy();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
        verify(media).pause();
    }

    @Test
    public void expiredSwitchCannotExcuseANewNoisyEvent() throws Exception {
        hdmiOutputs();
        player.beginHdmiSwitch();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
        player.onAudioBecomingNoisy();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        verify(media).pause();
    }

    @Test
    public void headphonesKeepNormalUnplugHandlingEvenWithHdmiConnected() throws Exception {
        AudioManager audio = hdmiOutputs();
        doReturn(outputs(AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
                .when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        player.beginHdmiSwitch();
        doReturn(outputs(AudioDeviceInfo.TYPE_HDMI)).when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        player.onAudioBecomingNoisy();
        verify(media).pause();
    }

    private DisplayManager.DisplayListener startDisplayListener() throws Exception {
        Context context = mock(Context.class);
        DisplayManager manager = mock(DisplayManager.class);
        when(context.getSystemService(Context.DISPLAY_SERVICE)).thenReturn(manager);
        set("mContext", context);
        java.lang.reflect.Method start = Player.class.getDeclaredMethod("startHdmiObservation");
        start.setAccessible(true);
        start.invoke(player);
        ArgumentCaptor<DisplayManager.DisplayListener> listener =
                ArgumentCaptor.forClass(DisplayManager.DisplayListener.class);
        verify(manager).registerDisplayListener(listener.capture(), same(handler));
        return listener.getValue();
    }

    @Test
    public void matchingDisplayCallbackConfirmsBeforeFirstPollOnlyOnce() throws Exception {
        Display display = startRefreshCheck();
        DisplayManager.DisplayListener listener = startDisplayListener();
        long deadline = (long) get("mHdmiSwitchDeadline");
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(35));
        changeMode(display, 19, 24000f / 1001);
        listener.onDisplayChanged(99);
        shadowOf(Looper.getMainLooper()).idle();
        verifyNoInteractions(prepared);
        listener.onDisplayChanged(0);
        shadowOf(Looper.getMainLooper()).idle();
        verify(prepared, only()).run();
        assertEquals(deadline, get("mHdmiSwitchDeadline"));
        assertEquals("23.98Hz", Player.getRefreshRate());
        listener.onDisplayChanged(0);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        verify(prepared, only()).run();
        verify((Window) get("mWindow")).setAttributes(any());
    }

    @Test
    public void intermediateModeDoesNotAdvanceOrPostponeTheOriginalPoll() throws Exception {
        Display display = startRefreshCheck();
        DisplayManager.DisplayListener listener = startDisplayListener();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        changeMode(display, 3, 50f);
        listener.onDisplayChanged(0);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(99));
        verifyNoInteractions(prepared);
        changeMode(display, 19, 24000f / 1001);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1));
        verify(prepared, only()).run();
    }

    @Test
    public void defaultDisplayDuringDetachmentCannotMoveTheNextPoll() throws Exception {
        Display display = startRefreshCheck();
        DisplayManager.DisplayListener listener = startDisplayListener();
        Window window = (Window) get("mWindow");
        WindowManager manager = mock(WindowManager.class);
        when(window.getWindowManager()).thenReturn(manager);
        when(manager.getDefaultDisplay()).thenReturn(display);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120));
        when(window.getDecorView().getDisplay()).thenReturn(null);
        changeMode(display, 19, 24000f / 1001);
        listener.onDisplayChanged(0);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(79));
        verifyNoInteractions(prepared);
        when(window.getDecorView().getDisplay()).thenReturn(display);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1));
        verify(prepared, only()).run();
    }

    @Test
    public void lateVideoSizeCompletesPreparationOnceAfterRefreshConfirmation() throws Exception {
        Display display = startRefreshCheck();
        player.onVideoSizeChanged(media, 0, 0);
        changeMode(display, 19, 24000f / 1001);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250));
        assertEquals(3, get("mCurrentState"));
        player.onVideoSizeChanged(mock(IMediaPlayer.class), 1920, 1080);
        player.onVideoSizeChanged(media, 1920, 0);
        shadowOf(Looper.getMainLooper()).idle();
        verifyNoInteractions(prepared);
        player.onVideoSizeChanged(media, 1920, 1080);
        shadowOf(Looper.getMainLooper()).idle();
        verify(prepared, only()).run();
        player.onVideoSizeChanged(media, 1280, 720);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        verify(prepared, only()).run();
    }

    @Test
    public void missingVideoSizeKeepsFallbackAndExitCancelsIt() throws Exception {
        set("mCurrentState", 2);
        player.checkRefreshRate();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(999));
        verifyNoInteractions(prepared);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1));
        verify(prepared, only()).run();
        set("mCurrentState", 2);
        player.checkRefreshRate();
        player.beginPlaybackExit();
        set("mSurfaceController", mock(SurfaceController.class));
        player.onVideoSizeChanged(media, 1280, 720);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        verify(prepared, only()).run();
    }

    @Test
    public void finalRefreshCheckAcceptsCompletedModeSwitch() throws Exception {
        Display display = startRefreshCheck();
        Window window = (Window) get("mWindow");
        long deadline = (long) get("mHdmiSwitchDeadline");
        try (MockedStatic<Toast> toasts = mockStatic(Toast.class)) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(999));
            assertEquals(2, get("mCurrentState"));
            changeMode(display, 19, 24000f / 1001);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1));
            verify(window).setAttributes(any());
            assertEquals(deadline, get("mHdmiSwitchDeadline"));
            assertEquals(3, get("mCurrentState")); // REFRESH_PREPARED
            assertEquals("23.98Hz", Player.getRefreshRate());
            verify(prepared, only()).run();
            toasts.verifyNoInteractions();
        }
    }

    @Test
    @Config(sdk = 24)
    public void confirmedSwitchContinuesAtFirstPollAndLateChangesUpdateInfo() throws Exception {
        Display display = startRefreshCheck();
        Window window = (Window) get("mWindow");
        changeMode(display, 19, 24000f / 1001);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
        verify(window).setAttributes(any());
        verify(prepared, only()).run();
        assertEquals("23.98Hz", Player.getRefreshRate());
        changeMode(display, 1, 60f);
        player.observePlaybackDisplay();
        assertEquals("60.0Hz", Player.getRefreshRate());
    }

    @Test
    public void ignoredRequestTimesOutAfterOneSecondAndLateSuccessUpdatesInfo() throws Exception {
        Display display = startRefreshCheck();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(999));
        verifyNoInteractions(prepared);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1));
        verify(prepared, only()).run();
        assertEquals("60.0Hz", Player.getRefreshRate());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        verify((Window) get("mWindow")).setAttributes(any());
        changeMode(display, 19, 24000f / 1001);
        player.observePlaybackDisplay();
        assertEquals("23.98Hz", Player.getRefreshRate());
        verify(media, never()).start();
    }

    @Test
    public void detachedDisplayCannotBlockPreparation() throws Exception {
        startRefreshCheck();
        Window window = (Window) get("mWindow");
        when(window.getDecorView().getDisplay()).thenReturn(null);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        verify(window).setAttributes(any());
        verify(prepared, only()).run();
    }

    @Test
    public void changingDisplaysEndsTheWaitForTheOriginalDisplay() throws Exception {
        Display display = startRefreshCheck();
        when(display.getDisplayId()).thenReturn(1);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
        verify((Window) get("mWindow")).setAttributes(any());
        verify(prepared, only()).run();
    }

    @Test
    public void refreshTimeoutRespectsFocusLossDuringPreparation() throws Exception {
        startRefreshCheck();
        set("mSessionPrepared", false);
        player.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        verify((Window) get("mWindow")).setAttributes(any());
        verify(prepared, only()).run();
        verify(media, never()).start();
    }

    @Test
    public void externalModeChangeIsReportedWithoutAnotherRequest() throws Exception {
        Display display = startRefreshCheck();
        changeMode(display, 3, 50f);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        verify((Window) get("mWindow")).setAttributes(any());
        verify(prepared, only()).run();
        assertEquals("50.0Hz", Player.getRefreshRate());
    }

    @Test
    public void exitDuringSwitchCancelsVerificationAndPreparation() throws Exception {
        startRefreshCheck();
        player.beginPlaybackExit();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        verify((Window) get("mWindow")).setAttributes(any());
        verifyNoInteractions(prepared);
    }

    @Test
    public void externalDisplayChangeBeforeNoisyPreservesPlayback() throws Exception {
        AudioManager audio = hdmiOutputs();
        Display display = observeDisplay();
        changeMode(display, 2, 24f);
        player.observePlaybackDisplay();
        doReturn(outputs()).when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        player.onAudioBecomingNoisy();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        doReturn(outputs(AudioDeviceInfo.TYPE_HDMI)).when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        verify(media, never()).pause();
        verify(media, never()).start();
        assertEquals(5, get("mTargetState"));
    }

    @Test
    public void noisyBeforeExternalDisplayChangeWaitsForSlowHdmiReturn() throws Exception {
        AudioManager audio = hdmiOutputs();
        Display display = observeDisplay();
        doReturn(outputs()).when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        player.updateHdmiOutputs(); // Device callback can precede the broadcast too.
        player.onAudioBecomingNoisy();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        changeMode(display, 2, 24f);
        player.observePlaybackDisplay();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        verify(media, never()).pause();
        doReturn(outputs(AudioDeviceInfo.TYPE_HDMI)).when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250));
        verify(media, never()).pause();
        assertEquals(5, get("mTargetState"));
    }

    @Test
    public void hdmiReturnWithoutDisplayChangeStillPauses() throws Exception {
        AudioManager audio = hdmiOutputs();
        observeDisplay();
        doReturn(outputs()).when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        player.onAudioBecomingNoisy();
        doReturn(outputs(AudioDeviceInfo.TYPE_HDMI)).when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        verify(media).pause();
    }

    @Test
    public void unrelatedDisplayNotificationDoesNotConfirmSwitch() throws Exception {
        hdmiOutputs();
        observeDisplay();
        player.onAudioBecomingNoisy();
        player.observePlaybackDisplay(); // Brightness/state changed, mode did not.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        verify(media).pause();
    }

    @Test
    public void repeatedExternalChangesCannotExtendPendingDeadline() throws Exception {
        AudioManager audio = hdmiOutputs();
        Display display = observeDisplay();
        player.onAudioBecomingNoisy();
        long started = android.os.SystemClock.uptimeMillis();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        changeMode(display, 2, 24f);
        player.observePlaybackDisplay();
        doReturn(outputs()).when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        player.updateHdmiOutputs();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        changeMode(display, 3, 25f);
        player.observePlaybackDisplay();
        player.onAudioBecomingNoisy();
        assertEquals(started + 5000, get("mHdmiSwitchDeadline"));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        verify(media).pause();
    }

    @Test
    public void privateOutputDisconnectDuringProtectedSwitchPausesImmediately() throws Exception {
        AudioManager audio = hdmiOutputs();
        player.beginHdmiSwitch();
        doReturn(outputs(AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
                .when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        player.updateHdmiOutputs();
        doReturn(outputs(AudioDeviceInfo.TYPE_HDMI)).when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        player.updateHdmiOutputs();
        player.onAudioBecomingNoisy();
        verify(media).pause();
    }

    @Test
    public void delayedModeChangeAfterExplicitPauseCannotResumeOrArmRecovery() throws Exception {
        hdmiOutputs();
        Display display = observeDisplay();
        player.onAudioBecomingNoisy();
        player.pause(PlayerController.STATE_NORMAL);
        changeMode(display, 2, 24f);
        player.observePlaybackDisplay();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6));
        verify(media).pause();
        verify(media, never()).start();
        assertEquals(0L, get("mHdmiSwitchDeadline"));
    }

    @Test
    public void queueTransitionKeepsFocusUntilSessionEnds() throws Exception {
        AudioManager audio = mock(AudioManager.class);
        android.media.AudioFocusRequest request = mock(android.media.AudioFocusRequest.class);
        set("mAudioManager", audio);
        set("mAudioFocusRequest", request);
        set("mFocusGranted", true);
        set("mResumeCtx", mock(Player.class.getDeclaredField("mResumeCtx").getType()));

        player.stopPlayback(true);
        verify(media).release();
        verifyNoInteractions(audio);
        assertEquals(true, get("mFocusGranted"));

        player.stopPlayback();
        verify(audio).abandonAudioFocusRequest(request);
        assertEquals(false, get("mFocusGranted"));
    }

    @Test
    public void transientFocusLossBetweenEpisodesWaitsForGain() throws Exception {
        set("mUri", null);
        set("mHasAudio", false);
        set("mSessionPrepared", false);
        set("mTargetState", 0);
        set("mFocusListener", mock(AudioManager.OnAudioFocusChangeListener.class));
        player.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);

        set("mHasAudio", true);
        set("mSessionPrepared", true);
        player.startAfterPrepare();
        verify(media, never()).start();
        player.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        verify(media).start();
    }

    @Test
    public void permanentLossBetweenEpisodesRequiresExplicitPlay() throws Exception {
        set("mUri", null);
        set("mHasAudio", false);
        set("mSessionPrepared", false);
        player.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS);
        set("mSessionPrepared", true);
        set("mHasAudio", true);
        player.startAfterPrepare();
        verify(media, never()).start();
        assertTrue(player.isPauseRequested());
    }

    @Test
    public void focusSuspensionIsNotUndoneByHdmiRecovery() throws Exception {
        hdmiOutputs();
        player.beginHdmiSwitch();
        player.onAudioBecomingNoisy();
        set("mFocusSuspended", true);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6));
        verifyNoInteractions(media);
        assertEquals(0L, get("mHdmiSwitchDeadline"));
    }

    @Test
    public void silentVideoIgnoresNoisyEvent() throws Exception {
        hdmiOutputs();
        set("mHasAudio", false);
        player.onAudioBecomingNoisy();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6));
        verifyNoInteractions(media);
    }

    @Test
    @Config(sdk = 23)
    public void externalSwitchWorksOnApi23() throws Exception {
        externalDisplayChangeBeforeNoisyPreservesPlayback();
    }

    @Test
    public void windowDisplayIsObservedBeforeDecorAttachment() throws Exception {
        hdmiOutputs();
        Window window = mock(Window.class);
        WindowManager manager = mock(WindowManager.class);
        View decor = mock(View.class);
        Display display = mock(Display.class);
        when(window.getDecorView()).thenReturn(decor);
        when(window.getWindowManager()).thenReturn(manager);
        when(manager.getDefaultDisplay()).thenReturn(display);
        changeMode(display, 1, 60f);
        player.setWindow(window);
        changeMode(display, 2, 24f);
        player.onAudioBecomingNoisy();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        verify(media, never()).pause();
        assertEquals(true, get("mHdmiSwitchConfirmed"));
    }

    @Test
    public void callbacksFollowOnlyPlaybackDisplayAndAreUnregisteredOnRelease() throws Exception {
        AudioManager audio = hdmiOutputs();
        Display display = observeDisplay();
        DisplayManager.DisplayListener displayListener = startDisplayListener();
        DisplayManager manager = (DisplayManager) get("mDisplayManager");
        ArgumentCaptor<AudioDeviceCallback> audioListener = ArgumentCaptor.forClass(AudioDeviceCallback.class);
        verify(audio).registerAudioDeviceCallback(audioListener.capture(), same(handler));
        changeMode(display, 2, 24f);
        displayListener.onDisplayChanged(99);
        assertEquals(0L, get("mHdmiSwitchDeadline"));
        displayListener.onDisplayChanged(0);
        assertEquals(true, get("mHdmiSwitchConfirmed"));
        doReturn(outputs()).when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        audioListener.getValue().onAudioDevicesRemoved(outputs(AudioDeviceInfo.TYPE_HDMI));
        assertEquals(false, get("mHdmiOnlyOutput"));
        doNothing().when(player).stopPlayback(); // Avoid unrelated native teardown in this harness.
        player.releasePlayer();
        player.releasePlayer();
        verify(manager).unregisterDisplayListener(displayListener);
        verify(audio).unregisterAudioDeviceCallback(audioListener.getValue());
    }

    private Display observeDisplay() throws Exception {
        Window window = mock(Window.class);
        View decor = mock(View.class);
        Display display = mock(Display.class);
        when(window.getDecorView()).thenReturn(decor);
        when(decor.getDisplay()).thenReturn(display);
        when(display.getDisplayId()).thenReturn(0);
        changeMode(display, 1, 60f);
        set("mWindow", window);
        player.observePlaybackDisplay();
        return display;
    }

    private void changeMode(Display display, int modeId, float rate) throws Exception {
        Display.Mode mode = Display.Mode.class.getDeclaredConstructor(int.class, int.class, int.class, float.class)
                .newInstance(modeId, 1920, 1080, rate);
        when(display.getMode()).thenReturn(mode);
        when(display.getRefreshRate()).thenReturn(rate);
    }

    private Display startRefreshCheck() throws Exception {
        if (get("mAudioManager") == null) hdmiOutputs();
        Display display = observeDisplay();
        Window window = (Window) get("mWindow");
        when(window.getAttributes()).thenReturn(new WindowManager.LayoutParams());
        Display.Mode target = Display.Mode.class.getDeclaredConstructor(int.class, int.class, int.class, float.class)
                .newInstance(19, 1920, 1080, 24000f / 1001);
        Display.Mode current = display.getMode();
        when(display.getSupportedModes()).thenReturn(new Display.Mode[]{current, target});
        set("mContext", RuntimeEnvironment.getApplication());
        set("mRefreshRateCheckerAsync", (Runnable) player::checkRefreshRate);
        set("mCurrentState", 2); // PREPARED
        set("mVideoWidth", 1280);
        set("mVideoHeight", 544);
        set("mSurfaceController", mock(SurfaceController.class));
        player.requestDisplayMode(display, null, 24000f / 1001);
        assertEquals(19, window.getAttributes().preferredDisplayModeId);
        player.checkRefreshRate();
        return display;
    }

    private AudioManager hdmiOutputs() throws Exception {
        AudioManager audio = mock(AudioManager.class);
        doReturn(outputs(AudioDeviceInfo.TYPE_HDMI)).when(audio).getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        set("mAudioManager", audio);
        player.updateHdmiOutputs();
        return audio;
    }

    private AudioDeviceInfo[] outputs(int... types) {
        AudioDeviceInfo[] outputs = new AudioDeviceInfo[types.length];
        for (int i = 0; i < types.length; i++) {
            outputs[i] = mock(AudioDeviceInfo.class);
            when(outputs[i].getType()).thenReturn(types[i]);
        }
        return outputs;
    }

    private void assertRouteRecoveryPreservesTransport(int target) throws Exception {
        set("mTargetState", target);
        set("mCurrentState", target);
        when(media.getCurrentPosition()).thenReturn(12_345);
        doNothing().when(player).openVideo();
        application.when(CustomApplication::getAudioOutputSignature).thenReturn("HDMI-B");

        player.onAudioOutputChanged();

        verify(media).release();
        verify(player).openVideo();
        assertEquals(target, get("mTargetState"));
        assertEquals(12_345, get("mStopPosition"));
        assertEquals(true, get("mRestoringSession"));
        assertEquals(false, get("mMetadataReady"));

        // A second route notification during replacement preparation must wait for metadata.
        IMediaPlayer replacement = mock(IMediaPlayer.class);
        set("mMediaPlayer", replacement);
        set("mCurrentState", 1); // PREPARING
        application.when(CustomApplication::getAudioOutputSignature).thenReturn("HDMI-C");
        player.onAudioOutputChanged();
        verifyNoInteractions(replacement);
        verify(player, times(1)).openVideo();
    }

    private void set(String name, Object value) throws Exception {
        field(name).set(player, value);
    }

    private Object get(String name) throws Exception {
        return field(name).get(player);
    }

    private Field field(String name) throws Exception {
        Field field = Player.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
