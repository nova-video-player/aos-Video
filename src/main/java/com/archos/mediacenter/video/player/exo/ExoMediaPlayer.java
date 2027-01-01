// Copyright 2026 Pratik Patel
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

package com.archos.mediacenter.video.player.exo;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.SurfaceHolder;

import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.extractor.DefaultExtractorsFactory;

import com.archos.medialib.IMediaPlayer;
import com.archos.medialib.MediaMetadata;
import com.archos.medialib.SmbProxy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileDescriptor;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Audio/video-only {@link IMediaPlayer} on top of AndroidX Media3 ExoPlayer.
 *
 * <h3>Scope</h3>
 * This backend decodes and renders audio and video and nothing else. Text and image tracks are
 * disabled in the track selector and no subtitle track is advertised in the metadata: subtitles
 * are the business of the avos subtitle engine ({@code SubtitleEngine}), which is the single
 * subtitle route of the application. See doc/exoplayer-av-backend.md for what feeding that engine
 * from ExoPlayer requires.
 *
 * <h3>Threading</h3>
 * ExoPlayer must be used from one application thread; here that is the main thread.
 * {@code Player.openVideo()} calls {@link #setDataSource} from a worker thread (it may block on
 * network initialisation and on the SMB/SFTP proxy), so the data source setters only record state,
 * and every ExoPlayer call is marshalled to the main thread. Getters called from the main thread
 * read ExoPlayer directly; from any other thread they return values cached on the main thread.
 * Listener callbacks are always delivered on the main thread.
 *
 * <h3>Network sources</h3>
 * smb/ftp/sftp/webdav/content URIs go through {@link SmbProxy}, exactly as for AndroidMediaPlayer:
 * a loopback HTTP server backed by the FileCore library, which ExoPlayer then reads over HTTP.
 */
@OptIn(markerClass = UnstableApi.class)
public class ExoMediaPlayer implements IMediaPlayer {

    private static final Logger log = LoggerFactory.getLogger(ExoMediaPlayer.class);

    private static final String USER_AGENT = "NovaVideoPlayer";
    private static final long TICK_MS = 500;
    // android.media.MediaPlayer.MEDIA_ERROR_IO, what Player expects for source access failures.
    private static final int ANDROID_MEDIA_ERROR_IO = -1004;

    private final Context mContext;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final ExoListener mExoListener = new ExoListener();

    // ---- main thread only
    private ExoPlayer mExo;
    private Surface mOwnedSurface;
    private final List<AudioRef> mAudioRefs = new ArrayList<>();
    private boolean mReleased;
    private boolean mPrepared;
    private boolean mSeeking;
    private boolean mBuffering;
    private boolean mCompleted;
    private boolean mLooping;
    private int mVideoWidth;
    private int mVideoHeight;
    private int mLastBufferPercent = -1;
    private boolean mAvDelayWarned;

    // ---- written by the data source thread, read on the main thread
    private volatile Uri mUri;
    private volatile Map<String, String> mHeaders;
    private volatile int mStartMs;
    private volatile SmbProxy mProxy;

    // ---- cached on the main thread, readable anywhere
    private volatile ExoMediaInfo mInfo = ExoMediaInfo.EMPTY;
    private volatile boolean mInfoValid;
    private volatile int mPositionMs;
    private volatile int mDurationMs;
    private volatile boolean mPlaying;
    private volatile int mAudioSessionId;

    private OnPreparedListener mOnPrepared;
    private OnCompletionListener mOnCompletion;
    private OnInfoListener mOnInfo;
    private OnErrorListener mOnError;
    private OnBufferingUpdateListener mOnBufferingUpdate;
    private OnSeekCompleteListener mOnSeekComplete;
    private OnVideoSizeChangedListener mOnVideoSizeChanged;

    private static final class AudioRef {
        final Tracks.Group group;
        final int trackIndex;

        AudioRef(Tracks.Group group, int trackIndex) {
            this.group = group;
            this.trackIndex = trackIndex;
        }
    }

    public ExoMediaPlayer(Context context) {
        mContext = context.getApplicationContext();

        DefaultRenderersFactory renderers = new DefaultRenderersFactory(mContext)
                // No Media3 decoder extensions are bundled: platform MediaCodec only, falling back
                // to the next codec of the same type when the first one fails to initialise.
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
                .setEnableDecoderFallback(true);

        DefaultTrackSelector trackSelector = new DefaultTrackSelector(mContext);
        // Single subtitle route: ExoPlayer never loads, selects or renders text/image tracks.
        trackSelector.setParameters(trackSelector.buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_IMAGE, true));

        mExo = new ExoPlayer.Builder(mContext, renderers)
                .setTrackSelector(trackSelector)
                .setLooper(Looper.getMainLooper())
                // Player owns audio focus and "becoming noisy" handling (HDMI/private output logic).
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(), /* handleAudioFocus= */ false)
                .setHandleAudioBecomingNoisy(false)
                .build();
        mExo.setSeekParameters(SeekParameters.CLOSEST_SYNC);
        // Nova switches the display refresh rate itself; do not let Media3 fight it.
        mExo.setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF);
        mExo.addListener(mExoListener);
    }

    // ------------------------------------------------------------------ threading helpers

    private boolean onMain() {
        return Looper.myLooper() == Looper.getMainLooper();
    }

    private void runOnMain(Runnable r) {
        if (onMain()) r.run();
        else mMain.post(r);
    }

    /** Refreshes the cross-thread caches. Main thread only. */
    private void refreshCaches() {
        if (mExo == null) return;
        long pos = mExo.getCurrentPosition();
        long dur = mExo.getDuration();
        mPositionMs = pos == C.TIME_UNSET ? 0 : (int) Math.min(pos, Integer.MAX_VALUE);
        mDurationMs = dur == C.TIME_UNSET ? 0 : (int) Math.min(dur, Integer.MAX_VALUE);
        int state = mExo.getPlaybackState();
        mPlaying = mExo.getPlayWhenReady() && (state == Player.STATE_READY || state == Player.STATE_BUFFERING);
        mAudioSessionId = mExo.getAudioSessionId();
    }

    // ------------------------------------------------------------------ IMediaPlayer: surface

    @Override
    public int getType() {
        // IMediaPlayer only knows TYPE_AVOS and TYPE_ANDROID. TYPE_ANDROID makes the UI restart
        // playback to switch audio track, which ExoPlayer does live, and hides the stream info the
        // metadata below provides. Same convention as the former v7_exoplayer branch.
        return TYPE_AVOS;
    }

    @Override
    public void setDisplay(final SurfaceHolder sh) {
        runOnMain(() -> {
            if (mExo == null) return;
            releaseOwnedSurface();
            if (sh == null) mExo.clearVideoSurface();
            else mExo.setVideoSurfaceHolder(sh);
        });
    }

    /**
     * Takes ownership of {@code surface}: unlike avos or android.media.MediaPlayer, ExoPlayer
     * configures MediaCodec later, so the caller must NOT release the surface after this call.
     * It is released here on the next setSurface()/setDisplay() or on release().
     */
    @Override
    public void setSurface(final Surface surface) {
        runOnMain(() -> {
            if (mExo == null) {
                if (surface != null) surface.release();
                return;
            }
            Surface previous = mOwnedSurface;
            mOwnedSurface = surface;
            if (surface == null) mExo.clearVideoSurface();
            else mExo.setVideoSurface(surface);
            if (previous != null && previous != surface) previous.release();
        });
    }

    private void releaseOwnedSurface() {
        if (mOwnedSurface != null) {
            mOwnedSurface.release();
            mOwnedSurface = null;
        }
    }

    // ------------------------------------------------------------------ IMediaPlayer: data source

    @Override
    public void setDataSource(Context context, Uri uri) throws IOException {
        setDataSource(context, uri, null);
    }

    @Override
    public void setDataSource(Context context, Uri uri, Map<String, String> headers) throws IOException {
        if (SmbProxy.needToStream(uri.getScheme())) {
            installProxy(SmbProxy.setDataSource(uri, this, headers));
            return;
        }
        storeSource(uri, headers);
    }

    @Override
    public void setDataSource(String path) throws IOException {
        setDataSource2(path, null);
    }

    @Override
    public void setDataSource2(String path, Map<String, String> headers) throws IOException {
        Uri uri = path.startsWith("/") ? Uri.fromFile(new File(path)) : Uri.parse(path);
        if (SmbProxy.needToStream(uri.getScheme())) {
            installProxy(SmbProxy.setDataSource(uri, this, headers));
            return;
        }
        storeSource(uri, headers);
    }

    @Override
    public void setDataSource(FileDescriptor fd) throws IOException {
        throw new IOException("File descriptors are not supported by the ExoPlayer backend");
    }

    @Override
    public void setDataSource(FileDescriptor fd, long offset, long length) throws IOException {
        throw new IOException("File descriptors are not supported by the ExoPlayer backend");
    }

    private void storeSource(Uri uri, Map<String, String> headers) {
        mUri = uri;
        mHeaders = headers;
    }

    private synchronized void installProxy(SmbProxy proxy) {
        stopProxy();
        mProxy = proxy;
    }

    private synchronized void stopProxy() {
        SmbProxy proxy = mProxy;
        mProxy = null;
        if (proxy != null) proxy.stop();
    }

    @Override
    public int doesCurrentFileExists() {
        SmbProxy proxy = mProxy;
        if (proxy != null) return proxy.doesCurrentFileExists();
        Uri uri = mUri;
        if (uri != null && (uri.getScheme() == null || "file".equals(uri.getScheme())) && uri.getPath() != null) {
            return new File(uri.getPath()).exists() ? 1 : 0;
        }
        return -1;
    }

    // ------------------------------------------------------------------ IMediaPlayer: transport

    @Override
    public boolean setStartTime(int msec) {
        // Applied as the initial position of the media source in prepareAsync(), so the first
        // frame shown is already the resume point and Player needs no seek of its own.
        mStartMs = Math.max(msec, 0);
        return true;
    }

    @Override
    public void prepare() throws IOException, IllegalStateException {
        // ExoPlayer only prepares asynchronously. Callers (Player) use prepareAsync().
        prepareAsync();
    }

    @Override
    public void prepareAsync() throws IllegalStateException {
        runOnMain(() -> {
            if (mExo == null) return;
            Uri uri = mUri;
            if (uri == null) {
                fireError(MEDIA_ERROR_UNKNOWN, 0, "No data source");
                return;
            }
            mPrepared = false;
            mInfoValid = false;
            mSeeking = false;
            mBuffering = false;
            mCompleted = false;
            try {
                MediaSource source = buildMediaSource(uri, mHeaders);
                mExo.setMediaSource(source, mStartMs > 0 ? mStartMs : C.TIME_UNSET);
                mExo.prepare();
            } catch (RuntimeException e) {
                log.warn("prepareAsync failed for {}", uri, e);
                fireError(MEDIA_ERROR_UNKNOWN, 0, e.getMessage());
            }
        });
    }

    private MediaSource buildMediaSource(Uri uri, Map<String, String> headers) {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(USER_AGENT)
                .setAllowCrossProtocolRedirects(true);
        if (headers != null && !headers.isEmpty()) http.setDefaultRequestProperties(headers);
        DefaultDataSource.Factory data = new DefaultDataSource.Factory(mContext, http);
        // Constant bitrate seeking lets plain MP3/ADTS/PS streams without an index be seeked.
        DefaultExtractorsFactory extractors = new DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true);
        return new DefaultMediaSourceFactory(data, extractors).createMediaSource(MediaItem.fromUri(uri));
    }

    @Override
    public void start() throws IllegalStateException {
        runOnMain(() -> {
            if (mExo == null) return;
            mExo.setPlayWhenReady(true);
            if (mExo.getPlaybackState() == Player.STATE_ENDED) {
                mCompleted = false;
                mExo.seekToDefaultPosition();
            }
            refreshCaches();
        });
    }

    @Override
    public void pause() throws IllegalStateException {
        runOnMain(() -> {
            if (mExo == null) return;
            mExo.setPlayWhenReady(false);
            refreshCaches();
        });
    }

    @Override
    public void stop() throws IllegalStateException {
        runOnMain(() -> {
            if (mExo == null) return;
            mExo.stop();
            mPrepared = false;
            refreshCaches();
        });
    }

    @Override
    public void reset() {
        runOnMain(() -> {
            if (mExo == null) return;
            mExo.stop();
            mExo.clearMediaItems();
            mPrepared = false;
            mInfoValid = false;
            mInfo = ExoMediaInfo.EMPTY;
            mSeeking = false;
            mBuffering = false;
            mCompleted = false;
            mUri = null;
            mHeaders = null;
            mStartMs = 0;
            stopProxy();
            refreshCaches();
        });
    }

    @Override
    public void seekTo(final int msec) throws IllegalStateException {
        runOnMain(() -> {
            if (mExo == null) return;
            mSeeking = mPrepared;
            mCompleted = false;
            mExo.seekTo(Math.max(msec, 0));
            mPositionMs = Math.max(msec, 0);
        });
    }

    @Override
    public void release() {
        runOnMain(() -> {
            if (mReleased) return;
            mReleased = true;
            mMain.removeCallbacks(mTicker);
            mOnPrepared = null;
            mOnCompletion = null;
            mOnInfo = null;
            mOnError = null;
            mOnBufferingUpdate = null;
            mOnSeekComplete = null;
            mOnVideoSizeChanged = null;
            if (mExo != null) {
                mExo.removeListener(mExoListener);
                mExo.release();
                mExo = null;
            }
            releaseOwnedSurface();
            mAudioRefs.clear();
            mPlaying = false;
            // After ExoPlayer is gone, so it cannot report read errors for a closing server.
            stopProxy();
        });
    }

    // ------------------------------------------------------------------ IMediaPlayer: state

    @Override
    public boolean isPlaying() {
        if (onMain() && mExo != null) refreshCaches();
        return mPlaying;
    }

    @Override
    public int getCurrentPosition() {
        if (onMain() && mExo != null) refreshCaches();
        return mPositionMs;
    }

    @Override
    public int getDuration() {
        if (onMain() && mExo != null) refreshCaches();
        return mDurationMs;
    }

    @Override
    public int getAudioSessionId() {
        return mAudioSessionId;
    }

    @Override
    public MediaMetadata getMediaMetadata(boolean update_only, boolean apply_filter) {
        // Not available before the stream is prepared; Player copes with null.
        return mInfoValid ? new ExoMetadata(mInfo) : null;
    }

    @Override
    public void setLooping(final boolean looping) {
        runOnMain(() -> {
            mLooping = looping;
            if (mExo != null) mExo.setRepeatMode(looping ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        });
    }

    @Override
    public boolean isLooping() {
        return mLooping;
    }

    @Override
    public void setVolume(final float leftVolume, final float rightVolume) {
        runOnMain(() -> {
            if (mExo != null) mExo.setVolume(Math.max(0f, Math.min(1f, (leftVolume + rightVolume) / 2f)));
        });
    }

    // ------------------------------------------------------------------ IMediaPlayer: audio

    @Override
    public boolean setAudioTrack(final int stream) throws IllegalStateException {
        if (stream < 0 || stream >= mInfo.audio.size()) {
            runOnMain(() -> fireInfo(MEDIA_INFO_AUDIO_TRACK_FAILED, stream));
            return false;
        }
        runOnMain(() -> {
            boolean ok = false;
            if (mExo != null && stream < mAudioRefs.size()) {
                AudioRef ref = mAudioRefs.get(stream);
                try {
                    mExo.setTrackSelectionParameters(mExo.getTrackSelectionParameters().buildUpon()
                            .setOverrideForType(new TrackSelectionOverride(ref.group.getMediaTrackGroup(), ref.trackIndex))
                            .build());
                    ok = true;
                } catch (RuntimeException e) {
                    log.warn("setAudioTrack({}) failed", stream, e);
                }
            }
            fireInfo(ok ? MEDIA_INFO_AUDIO_TRACK_APPLIED : MEDIA_INFO_AUDIO_TRACK_FAILED, stream);
        });
        return true;
    }

    @Override
    public void setAvSpeed(final float speed) throws IllegalStateException {
        if (!(speed > 0f)) return;
        runOnMain(() -> {
            if (mExo == null) return;
            mExo.setPlaybackParameters(new PlaybackParameters(speed));
            fireInfo(MEDIA_INFO_AUDIO_SPEED_APPLIED, Math.round(speed * 1000f));
        });
    }

    @Override
    public void setAvDelay(int delay) throws IllegalStateException {
        // Media3 has no A/V offset control. Not silently faked: log once so it is diagnosable.
        if (delay != 0 && !mAvDelayWarned) {
            mAvDelayWarned = true;
            log.warn("setAvDelay({}) is not supported by the ExoPlayer backend", delay);
        }
    }

    @Override
    public void setAudioFilter(int n, int nightOn) throws IllegalStateException {
        // avos night mode / audio filters have no equivalent here.
    }

    @Override
    public void refreshAudioOutput() throws IllegalStateException {
        // Output routing is handled by Media3 itself.
    }

    @Override
    public void setAudioStreamType(int streamtype) {
        // Fixed to USAGE_MEDIA / CONTENT_TYPE_MOVIE at construction.
    }

    @Override
    public void setNextTrack(String path) throws IllegalStateException {
        // Gapless "next track" is an avos audio feature; not applicable to video playback here.
    }

    // ------------------------------------------------------------------ IMediaPlayer: subtitles

    @Override
    public void checkSubtitles() throws IllegalStateException {
        // Subtitles are handled by the avos subtitle engine, never by this backend.
    }

    @Override
    public boolean setSubtitleTrack(int stream) throws IllegalStateException {
        return false;
    }

    @Override
    public void setSubtitleDelay(int delay) throws IllegalStateException {
    }

    @Override
    public void setSubtitleRatio(int n, int d) throws IllegalStateException {
    }

    // ------------------------------------------------------------------ IMediaPlayer: misc

    @Override
    public void setWakeMode(Context context, int mode) {
        // Player.stayAwake() manages the screen; no WAKE_LOCK permission needed here.
    }

    @Override
    public void setScreenOnWhilePlaying(boolean screenOn) {
        // Same: Player.stayAwake().
    }

    @Override
    public void setOnPreparedListener(OnPreparedListener listener) {
        mOnPrepared = listener;
    }

    @Override
    public void setOnCompletionListener(OnCompletionListener listener) {
        mOnCompletion = listener;
    }

    @Override
    public void setOnInfoListener(OnInfoListener listener) {
        mOnInfo = listener;
    }

    @Override
    public void setOnErrorListener(OnErrorListener listener) {
        mOnError = listener;
    }

    @Override
    public void setOnBufferingUpdateListener(OnBufferingUpdateListener listener) {
        mOnBufferingUpdate = listener;
    }

    @Override
    public void setOnRelativePositionUpdateListener(OnRelativePositionUpdateListener listener) {
        // avos reports a permil position for sources of unknown duration; not produced here.
    }

    @Override
    public void setOnSeekCompleteListener(OnSeekCompleteListener listener) {
        mOnSeekComplete = listener;
    }

    @Override
    public void setOnVideoSizeChangedListener(OnVideoSizeChangedListener listener) {
        mOnVideoSizeChanged = listener;
    }

    @Override
    public void setOnNextTrackListener(OnNextTrackListener listener) {
        // See setNextTrack().
    }

    // ------------------------------------------------------------------ event dispatch (main thread)

    private void fireInfo(int what, int extra) {
        OnInfoListener l = mOnInfo;
        if (l != null) l.onInfo(this, what, extra);
    }

    private void fireError(int code, int qualifier, String message) {
        OnErrorListener l = mOnError;
        if (l != null) l.onError(this, code, qualifier, message);
    }

    private void completeSeek() {
        if (!mSeeking) return;
        mSeeking = false;
        OnSeekCompleteListener l = mOnSeekComplete;
        if (l != null) {
            l.onSeekComplete(this);
            l.onAllSeekComplete(this);
        }
    }

    private final Runnable mTicker = new Runnable() {
        @Override
        public void run() {
            if (mExo == null || mReleased) return;
            refreshCaches();
            int percent = ExoMediaInfo.clampPercent(mExo.getBufferedPercentage());
            if (percent != mLastBufferPercent) {
                mLastBufferPercent = percent;
                OnBufferingUpdateListener l = mOnBufferingUpdate;
                if (l != null) l.onBufferingUpdate(ExoMediaPlayer.this, percent);
            }
            mMain.postDelayed(this, TICK_MS);
        }
    };

    // ------------------------------------------------------------------ Media3 -> ExoMediaInfo

    /** Copies what the UI needs out of Media3. Main thread only. */
    private ExoMediaInfo buildInfo() {
        mAudioRefs.clear();
        List<ExoMediaInfo.AudioTrack> audio = new ArrayList<>();
        ExoMediaInfo.VideoTrack video = null;
        int videoW = mVideoWidth;
        int videoH = mVideoHeight;

        for (Tracks.Group group : mExo.getCurrentTracks().getGroups()) {
            int type = group.getType();
            if (type == C.TRACK_TYPE_AUDIO) {
                for (int i = 0; i < group.length; i++) {
                    Format f = group.getTrackFormat(i);
                    mAudioRefs.add(new AudioRef(group, i));
                    audio.add(new ExoMediaInfo.AudioTrack(
                            f.label,
                            ExoMediaInfo.codecName(f.sampleMimeType),
                            f.bitrate != Format.NO_VALUE ? f.bitrate : f.averageBitrate,
                            f.sampleRate,
                            ExoMediaInfo.channelLayout(f.channelCount),
                            "und".equals(f.language) ? "" : f.language,
                            dispositionOf(f.selectionFlags),
                            group.isTrackSupported(i, /* allowExceedsCapabilities= */ true),
                            group.isTrackSelected(i)));
                }
            } else if (type == C.TRACK_TYPE_VIDEO && video == null && group.length > 0) {
                int pick = 0;
                for (int i = 0; i < group.length; i++) {
                    if (group.isTrackSelected(i)) { pick = i; break; }
                }
                Format f = group.getTrackFormat(pick);
                video = new ExoMediaInfo.VideoTrack(
                        ExoMediaInfo.codecName(f.sampleMimeType),
                        f.width, f.height,
                        f.bitrate != Format.NO_VALUE ? f.bitrate : f.averageBitrate,
                        f.frameRate != Format.NO_VALUE ? f.frameRate : 0f,
                        colorTrcOf(f));
                if (videoW == 0) videoW = f.width;
                if (videoH == 0) videoH = f.height;
            }
        }

        long dur = mExo.getDuration();
        return new ExoMediaInfo(
                dur == C.TIME_UNSET ? 0 : (int) Math.min(dur, Integer.MAX_VALUE),
                videoW, videoH, video, audio,
                mExo.isCurrentMediaItemSeekable(),
                /* pausable= */ true);
    }

    private static int dispositionOf(int selectionFlags) {
        int d = 0;
        if ((selectionFlags & C.SELECTION_FLAG_DEFAULT) != 0) d |= ExoMediaInfo.DISPOSITION_DEFAULT;
        if ((selectionFlags & C.SELECTION_FLAG_FORCED) != 0) d |= ExoMediaInfo.DISPOSITION_FORCED;
        return d;
    }

    private static int colorTrcOf(Format f) {
        if (f.colorInfo == null || f.colorInfo.colorTransfer == Format.NO_VALUE) return 0;
        switch (f.colorInfo.colorTransfer) {
            case C.COLOR_TRANSFER_ST2084: return ExoMediaInfo.COLOR_TRC_SMPTE2084;
            case C.COLOR_TRANSFER_HLG: return ExoMediaInfo.COLOR_TRC_ARIB_STD_B67;
            default: return ExoMediaInfo.COLOR_TRC_BT709;
        }
    }

    /** Maps a Media3 failure onto the avos error codes Player/PlayerActivity already know how to show. */
    private void reportPlaybackError(PlaybackException e) {
        int code = e.errorCode;
        int what = MEDIA_ERROR_UNKNOWN;
        int extra = 0;
        if (code == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
                || code == PlaybackException.ERROR_CODE_DECODING_FAILED
                || code == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES
                || code == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED) {
            Format f = e instanceof ExoPlaybackException ? ((ExoPlaybackException) e).rendererFormat : null;
            boolean audio = f != null && f.sampleMimeType != null && f.sampleMimeType.startsWith("audio/");
            what = audio ? MEDIA_ERROR_VE_AUDIO_NOT_SUPPORTED : MEDIA_ERROR_VE_VIDEO_NOT_SUPPORTED;
            extra = MEDIA_ERROR_VEQ_NONE;
        } else if (code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                || code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
                || code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED) {
            what = MEDIA_ERROR_VE_FILE_ERROR;
            extra = MEDIA_ERROR_VEQ_NONE;
        } else if (code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                || code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) {
            what = MEDIA_ERROR_VE_CONNECTION_ERROR;
            extra = MEDIA_ERROR_VEQ_NONE;
        } else if (code >= PlaybackException.ERROR_CODE_IO_UNSPECIFIED && code < PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED) {
            extra = ANDROID_MEDIA_ERROR_IO; // same convention as Player's source setup failures
        }
        fireError(what, extra, e.getMessage());
    }

    // ------------------------------------------------------------------ Media3 listener

    private final class ExoListener implements Player.Listener {

        @Override
        public void onPlaybackStateChanged(int state) {
            if (mExo == null) return;
            refreshCaches();
            switch (state) {
                case Player.STATE_BUFFERING:
                    if (mPrepared && !mBuffering) {
                        mBuffering = true;
                        fireInfo(MEDIA_INFO_BUFFERING_START, 0);
                    }
                    break;
                case Player.STATE_READY:
                    if (!mPrepared) {
                        mPrepared = true;
                        mInfo = buildInfo();
                        mInfoValid = true;
                        mMain.removeCallbacks(mTicker);
                        mMain.post(mTicker);
                        OnPreparedListener l = mOnPrepared;
                        if (l != null) l.onPrepared(ExoMediaPlayer.this);
                    } else if (mBuffering) {
                        mBuffering = false;
                        fireInfo(MEDIA_INFO_BUFFERING_END, 0);
                    }
                    completeSeek();
                    break;
                case Player.STATE_ENDED:
                    if (!mCompleted) {
                        mCompleted = true;
                        OnCompletionListener l = mOnCompletion;
                        if (l != null) l.onCompletion(ExoMediaPlayer.this);
                    }
                    break;
                default:
                    break;
            }
        }

        @Override
        public void onPositionDiscontinuity(Player.PositionInfo oldPosition, Player.PositionInfo newPosition, int reason) {
            // A seek inside the buffered range never leaves STATE_READY, so no state change would
            // tell us it is done.
            if (reason == Player.DISCONTINUITY_REASON_SEEK && mExo != null
                    && mExo.getPlaybackState() == Player.STATE_READY) {
                refreshCaches();
                completeSeek();
            }
        }

        @Override
        public void onTracksChanged(Tracks tracks) {
            if (mExo == null || !mPrepared) return; // the first snapshot is taken when prepared
            mInfo = buildInfo();
            fireInfo(MEDIA_INFO_METADATA_UPDATE, 0);
        }

        @Override
        public void onVideoSizeChanged(VideoSize size) {
            if (size.width <= 0 || size.height <= 0) return;
            boolean rotated = size.unappliedRotationDegrees % 180 != 0;
            mVideoWidth = rotated ? size.height : size.width;
            mVideoHeight = rotated ? size.width : size.height;
            double aspect = ExoMediaInfo.displayAspect(size.width, size.height,
                    size.pixelWidthHeightRatio, size.unappliedRotationDegrees);
            OnVideoSizeChangedListener l = mOnVideoSizeChanged;
            if (l != null) {
                l.onVideoSizeChanged(ExoMediaPlayer.this, mVideoWidth, mVideoHeight);
                l.onVideoAspectChanged(ExoMediaPlayer.this, aspect);
            }
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            log.warn("ExoPlayer error {} ({})", error.getErrorCodeName(), error.errorCode, error);
            mMain.removeCallbacks(mTicker);
            reportPlaybackError(error);
        }
    }
}
