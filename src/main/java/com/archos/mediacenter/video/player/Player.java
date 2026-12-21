// Copyright 2017 Archos SA
// Copyright 2020 Courville Software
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

import android.annotation.SuppressLint;

import static com.archos.mediacenter.video.utils.CodecDiscovery.displaySupportsDoVi;
import static com.archos.mediacenter.video.utils.CodecDiscovery.displaySupportsHdr10;
import static com.archos.mediacenter.video.utils.CodecDiscovery.displaySupportsHdr10Plus;
import static com.archos.mediacenter.video.utils.CodecDiscovery.displaySupportsHdrHLG;
import static com.archos.mediacenter.video.utils.CodecDiscovery.getHdrScreenCapabilities;
import static com.archos.mediacenter.video.utils.CodecDiscovery.resetHdrCapabilities;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.hardware.display.DisplayManager;
import android.media.AudioDeviceCallback;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import androidx.preference.PreferenceManager;

import android.view.Display;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.TextureView;
import android.view.View;
import android.content.pm.ActivityInfo;
import android.view.Window;
import android.view.WindowManager;
import android.view.WindowManager.LayoutParams;

import com.archos.environment.ArchosFeatures;
import com.archos.filecorelibrary.FileUtils;
import com.archos.filecorelibrary.NetworkInitialization;
import com.archos.mediacenter.video.CustomApplication;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.utils.CodecDiscovery;
import com.archos.mediacenter.video.utils.StreamChoices;
import com.archos.mediacenter.video.utils.SubtitleFontsFolderSync;
import com.archos.mediacenter.video.utils.VideoMetadata;
import com.archos.mediacenter.video.utils.VideoPreferencesCommon;
import com.archos.mediacenter.video.utils.VideoUtils;
import com.archos.medialib.AvosMediaPlayer;
import com.archos.medialib.IMediaPlayer;
import com.archos.medialib.LibAvos;
import com.archos.medialib.MediaFactory;
import com.archos.medialib.MediaMetadata;
import com.archos.mediaprovider.ArchosMediaCommon;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.TreeSet;

import android.view.Display.Mode;
import android.widget.Toast;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Displays a video file.  The PlayerView class
 * can load images from various sources (such as resources or content
 * providers), takes care of computing its measurement from the video so that
 * it can be used in any layout manager, and provides various display options
 * such as scaling and tinting.
 */
public class Player implements IPlayerControl,
                               IMediaPlayer.OnPreparedListener,
                               IMediaPlayer.OnCompletionListener,
                               IMediaPlayer.OnInfoListener,
                               IMediaPlayer.OnErrorListener,
                               IMediaPlayer.OnBufferingUpdateListener,
                               IMediaPlayer.OnRelativePositionUpdateListener,
                               IMediaPlayer.OnSeekCompleteListener,
                               IMediaPlayer.OnVideoSizeChangedListener,
                               SurfaceHolder.Callback,
                               TextureView.SurfaceTextureListener{

    private static final Logger log = LoggerFactory.getLogger(Player.class);

    @SuppressLint("StaticFieldLeak")
    public static Player sPlayer;
    // settable by the client
    private Uri         mUri;
    private Uri         mSaveUri;
    private Map<String, String> mExtraMap;
    private int         mDuration;

    // all possible internal states
    private static final int STATE_ERROR              = -1;
    private static final int STATE_IDLE               = 0;
    private static final int STATE_PREPARING          = 1;
    private static final int STATE_PREPARED           = 2;
    private static final int STATE_REFRESH_PREPARED   = 3;
    private static final int STATE_SURFACE_PREPARED   = 4;
    private static final int STATE_PLAYING            = 5;
    private static final int STATE_PAUSED             = 6;
    private static final int STATE_PLAYBACK_COMPLETED = 7;
    
    // mCurrentState is a PlayerView object's current state.
    // mTargetState is the state that a method caller intends to reach.
    // For instance, regardless the PlayerView object's current state,
    // calling pause() intends to bring the object to a target state
    // of STATE_PAUSED.
    private int mCurrentState = STATE_IDLE;
    private int mTargetState  = STATE_IDLE;

    private static final int SCREEN_ON_FLAGS = (
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
         //| WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
         //| WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
    );

    // All the stuff we need for playing and showing a video
    private Context     mContext = null;
    private SurfaceController mSurfaceController;
    private SurfaceHolder mSurfaceHolder;
    private SurfaceTexture mVideoTexture;
    private Surface mUISurface;
    private int         mSurfaceWidth;
    private int         mSurfaceHeight;
    private IMediaPlayer mMediaPlayer;
    private IMediaPlayer mSettingSource; // guarded by this, only before surface attachment
    private volatile int mOpenGeneration;
    private boolean mSessionPrepared;
    private boolean mRestoringSession;
    private boolean mMetadataReady;
    private boolean mPendingSubtitleCheck;
    private boolean mHasAudio;
    private boolean mPlaybackEnding;
    private SurfaceTexture mDisplayTexture;
    private int mFocusEpoch;
    private AudioManager.OnAudioFocusChangeListener mFocusListener;
    private boolean mFocusGranted;
    private boolean mFocusSuspended;
    private boolean mResumeAfterFocusLoss;
    private String mAudioOutputSignature;
    private Integer mMaxPositiveAudioDelay;
    private SharedPreferences mFilmSpeedPreferences; // TV playback only
    private float mFilmSpeedFactor = 1f;
    private boolean mFilmSpeedUsed;
    private boolean mFilmSpeedConfirmed;
    private final SharedPreferences.OnSharedPreferenceChangeListener mFilmSpeedPreferenceListener = (prefs, key) -> {
        if (key == null || VideoPreferencesCommon.KEY_ACTIVATE_REFRESHRATE_SWITCH.equals(key)
                || VideoPreferencesCommon.KEY_AUDIO_SPEED_MODE.equals(key)
                || VideoPreferencesCommon.KEY_AUDIO_DECODER_CHOICE.equals(key)
                || "force_audio_passthrough_multiple".equals(key)) updateFilmSpeed();
    };

    private int         mVideoWidth;
    private int         mVideoHeight;
    private double      mVideoAspect;
    private boolean     mCanPause;
    private boolean     mCanSeekBack;
    private boolean     mCanSeekForward;
    private boolean     mIsLocalVideo;
    private boolean     mIsTorrent;
    private static final long REFRESH_POLL_MS = 200;
    private static final long REFRESH_TIMEOUT_MS = 1000;
    private RefreshRequest mRefreshRequest;

    private static final class RefreshRequest {
        final int displayId;
        final Mode target;
        final long startedAt = SystemClock.uptimeMillis();

        RefreshRequest(int displayId, Mode target) {
            this.displayId = displayId;
            this.target = target;
        }
    }

    // A mode request can finish after the startup wait and briefly remove HDMI audio.
    private static final long HDMI_SWITCH_WINDOW_MS = 5000;
    private static final long HDMI_AUDIO_SETTLE_MS = 2000;
    private long mHdmiSwitchDeadline;
    private long mHdmiSwitchStartedAt;
    private boolean mHdmiSwitchConfirmed;
    private boolean mHdmiNoisyPending;
    private boolean mHdmiOnlyOutput;
    private boolean mPrivateAudioOutput;
    private long mHdmiDisconnectedUntil;
    private long mPrivateDisconnectedUntil;
    private DisplayManager mDisplayManager;
    private DisplayManager.DisplayListener mPlaybackDisplayListener;
    private AudioDeviceCallback mPlaybackAudioDeviceCallback;
    private int mObservedDisplayId = -1;
    private int mObservedModeId;
    private float mObservedRefreshRate;
    private Runnable mDeferredNoisyCheck;
    private static final float REFRESH_RATE_EPSILON = 0.01f;
    private static final float EPSILON = 0.00001f;
    private Window      mWindow;
    private AudioManager mAudioManager;
    private AudioFocusRequest mAudioFocusRequest = null;
    private static volatile float mCurrentRefreshRate = 0.0f;
    private static float mCurrentFps = 0.0f;

    private VideoEffectRenderer mEffectRenderer;
    private SubtitleEngine mSubtitleEngine; // NEW: The native subtitle engine

    /*
     * Archos
     */
    private Listener mPlayerListener;
    private VideoMetadata   mVideoMetadata;
    private boolean     mIsBusy;
    private int         mBufferPosition;
    private int         mRelativePosition;
    private int         mStopPosition;
    private int         mSaveStopPosition;
    private boolean     mUpdateMetadata;

    private Handler     mHandler = new Handler(Looper.getMainLooper());
    private Runnable mPreparedAsync = new Runnable() {
        public void run() {
            if (mPlaybackEnding) return;
            if (mCurrentState == STATE_REFRESH_PREPARED) {
                mCurrentState = STATE_SURFACE_PREPARED;
                if (mRestoringSession) {
                    mRestoringSession = false;
                    if (mTargetState == STATE_PLAYING) start(PlayerController.STATE_OTHER);
                    else pause(PlayerController.STATE_OTHER);
                    if (mPlayerListener != null) mPlayerListener.onOSDUpdate();
                } else {
                    mSessionPrepared = true;
                    if (mPlayerListener != null) mPlayerListener.onPrepared();
                }
            }
        }
    };

    private Runnable mRefreshRateCheckerAsync = this::checkRefreshRate;

    private boolean waitForRefreshMode(RefreshRequest request) {
        Display display = mWindow.getDecorView().getDisplay();
        Mode current = display == null ? null : display.getMode();
        long elapsed = SystemClock.uptimeMillis() - request.startedAt;
        if (current != null) mCurrentRefreshRate = display.getRefreshRate();
        if (display != null && display.getDisplayId() != request.displayId) {
            log.info("CONFIG refresh: display changed from {} to {}, abandoning request",
                    request.displayId, display.getDisplayId());
            return false;
        }
        if (current != null && current.getModeId() == request.target.getModeId()) {
            log.info("CONFIG refresh confirmed mode={} rate={}Hz after {}ms",
                    current.getModeId(), current.getRefreshRate(), elapsed);
            return false;
        }
        // A missing display during HDMI negotiation must not strand playback in PREPARED.
        if (elapsed >= REFRESH_TIMEOUT_MS) {
            log.warn("CONFIG refresh timeout after {}ms requested={} actual={}", elapsed, request.target, current);
            Toast.makeText(mContext, R.string.refreshrate_failed, Toast.LENGTH_SHORT).show();
            return false;
        }
        // Android ignores duplicate mode requests. Only observe the original request.
        mHandler.postDelayed(mRefreshRateCheckerAsync, Math.min(REFRESH_POLL_MS, REFRESH_TIMEOUT_MS - elapsed));
        return true;
    }

    void checkRefreshRate() {
        if (mPlaybackEnding) return;
        if (mCurrentState == STATE_PREPARED) {
            if (mRefreshRequest != null && waitForRefreshMode(mRefreshRequest)) return;
            mRefreshRequest = null;

            mCurrentState = STATE_REFRESH_PREPARED;
            updateFilmSpeed();

            if (mVideoWidth > 0 && mVideoHeight > 0) {
                mSurfaceController.setVideoSize(mVideoWidth, mVideoHeight, mVideoAspect);
                if (mEffectRenderer != null)
                    mEffectRenderer.setVideoSize(mVideoWidth, mVideoHeight, mVideoAspect);
                mHandler.removeCallbacks(mPreparedAsync);
                mHandler.post(mPreparedAsync);

            } else {
                // A valid size callback can finish preparation sooner. Keep the
                // fallback for audio-only streams and decoders that never report one.
                mHandler.postDelayed(mPreparedAsync, 1000);
            }
        }
    }

    private boolean mForceSoftwareDecoding;
    private boolean mHardwareVideoDecoderSeen;
    private boolean mSoftwareFallbackNotified;
    private boolean mDoviColorFallbackNotified;
    private int mLastExistState = -1;
    private boolean mIsReleased = false;

    // --- NEW: Expose the Subtitle Engine for the UI ---
    public SubtitleEngine getSubtitleEngine() {
        return mSubtitleEngine;
    }

    // Mirrors getSubtitleEngine() above: lets SubtitleEngine reach back into the effect
    // renderer to wake its draw loop after a paused-3D style change (see
    // VideoEffectRenderer.wakeDrawLoop()'s doc comment for why that hop is needed).
    public VideoEffectRenderer getEffectRenderer() {
        return mEffectRenderer;
    }

    /**
     * Explicit, one-time teardown for this Player instance. Call this (and ONLY this) when
     * whoever holds this Player -- currently always via the Player.sPlayer static, see
     * PlayerService.removePlayerFrontend() -- is truly done with it and about to drop its last
     * reference (i.e. isFinishing()/not resuming, never on a plain background/minimize).
     *
     * Player is the sole owner of the SubtitleEngine it constructs (mSubtitleEngine = new
     * SubtitleEngine() in the constructor below) -- nothing else in the app should call
     * SubtitleEngine.release() directly. Routing all teardown through here is what guarantees
     * at most one live SubtitleEngine (and therefore native SUB_ENGINE) exists at a time: as
     * long as every discard of a Player goes through releasePlayer() before the next Player is
     * constructed, there is no window for two to be alive simultaneously.
     *
     * Idempotent: safe to call more than once, subsequent calls are a no-op.
     */
    public void releasePlayer() {
        if (mIsReleased) return;
        mIsReleased = true;
        stopHdmiObservation();
        if (mFilmSpeedPreferences != null)
            mFilmSpeedPreferences.unregisterOnSharedPreferenceChangeListener(mFilmSpeedPreferenceListener);
        stopPlayback();

        // stopPlayback() above only pauses mEffectRenderer -- its SurfaceTexture frame
        // callback (onFrameAvailable(), which drives SubtitleEngine.draw3DSubtitles() in 3D
        // mode) keeps running until the renderer is actually stopped. stop() (as opposed to
        // pause()) is what tears that callback down; assumed to block until any in-flight
        // callback invocation has returned, i.e. join semantics. Doing this BEFORE
        // mSubtitleEngine.release() below is what closes the onFrameAvailable() side of the
        // native-engine-freed-while-in-use race: once stop() returns, no new
        // draw3DSubtitles() call can start from that thread, so release() (which still
        // separately synchronizes with SubtitleEngine's own m3DDrawLock, covering the
        // remaining UI-thread redraw3DIfNeeded() path) has nothing left to race against.
        if (mEffectRenderer != null) {
            mEffectRenderer.stop();
            mEffectRenderer = null;
        }

        if (mSubtitleEngine != null) {
            mSubtitleEngine.release();
            mSubtitleEngine = null;
        }
    }

    private class ResumeCtx {
        private boolean mSubtitleTrackSet;
        private int     mSeek;
        private int     mSubtitleTrack;
        private int     mSubtitleDelay;
        private int     mSubtitleRatioN;
        private int     mSubtitleRatioD;
        private int     mAudioTrack;
        private int     mAudioFilter;
        private int     mNightModeOn;
        private int     mAvDelay;
        private float   mAvSpeed;

        public ResumeCtx() {}

        public void reset() {
            mSeek = -1;
            mSubtitleTrack = -1;
            mSubtitleTrackSet = false;
            mSubtitleDelay = 0;
            mSubtitleRatioN = -1;
            mSubtitleRatioD = -1;
            mAudioTrack = -1;
            mAudioFilter = 0;
            mNightModeOn = 0;
            mAvDelay = 0;
            mAvSpeed = 1.0f;
        }
        public void onPrepared() {
            if (mSeek != -1)
                seekTo(mSeek);
            if (log.isDebugEnabled()) log.debug("onPrepared: subtitleTrack={}", mSubtitleTrack);
            if (mSubtitleTrackSet)
                mMediaPlayer.setSubtitleTrack(mSubtitleTrack);
            if (mSubtitleDelay != 0)
                mMediaPlayer.setSubtitleDelay(mSubtitleDelay);
            if (mSubtitleRatioN != -1 && mSubtitleRatioD != -1)
                mMediaPlayer.setSubtitleRatio(mSubtitleRatioN, mSubtitleRatioD);
            if ((mAudioFilter != 0) || (mNightModeOn != 0))
                mMediaPlayer.setAudioFilter(mAudioFilter, mNightModeOn);
            if (mAvDelay != 0)
                mMediaPlayer.setAvDelay(effectiveAvDelay(mAvDelay));
            // Do not restore a previous manual multiplier on a film-only open.
            if (mFilmSpeedPreferences != null && VideoPreferencesCommon.isAutomaticFilmSpeedSelected(mFilmSpeedPreferences))
                mAvSpeed = 1f;
            if (mAvSpeed != 1.0f)
                mMediaPlayer.setAvSpeed(mAvSpeed);
            if (log.isTraceEnabled()) log.trace("onPrepared: audioTrack={}", mAudioTrack);
            if (mAudioTrack != -1)
                mMediaPlayer.setAudioTrack(mAudioTrack);
            mSeek = -1;
        }
        public void setSeek(int seek) {
            mSeek = seek;
        }
        public int getSeek() {
            return mSeek;
        }
        public void setSubtitleTrack(int subtitleTrack) {
            if (log.isDebugEnabled()) log.debug("setSubtitleTrack: {}", subtitleTrack);
            mSubtitleTrack = subtitleTrack;
            mSubtitleTrackSet = true;
        }
        public void setSubtitleDelay(int subtitleDelay) {
            mSubtitleDelay = subtitleDelay;
        }
        public void setAudioTrack(int audioTrack) {
            if (log.isDebugEnabled()) log.debug("setAudioTrack: {}", audioTrack);
            mAudioTrack = audioTrack;
        }
        public void setSubtitleRatio(int n, int d) {
            mSubtitleRatioN = n;
            mSubtitleRatioD = d;
        }
        public void setAudioFilter(int n, int enable) {
            mAudioFilter = n;
            mNightModeOn = enable;
        }
        public void setAvDelay(int delay) {
            mAvDelay = delay;
        }
        public void setAvSpeed(float speed) {
            mAvSpeed = speed;
        }
    }

    public ResumeCtx mResumeCtx = new ResumeCtx();

    private void reset() {
        mVideoWidth = 0;
        mVideoHeight = 0;
        mVideoAspect = 1.0f;
        mRelativePosition = -1;
        mBufferPosition = -1;
        mStopPosition = -1;
        mUpdateMetadata = false;
        mCurrentState = STATE_IDLE;
        mTargetState  = STATE_IDLE;
        mIsBusy = false;
        mVideoMetadata = new VideoMetadata();
        mDuration = -1;
    }

    public Player(Context context, Window window, SurfaceController surfaceController, boolean forceSoftwareDecoding) { //force software decoding is specific for floating player
        sPlayer = this;
        if (log.isDebugEnabled()) log.debug("Player");
        reset();
        mSurfaceHolder = null;
        mVideoTexture = null;
        mForceSoftwareDecoding =forceSoftwareDecoding;
        mMediaPlayer = null;
        mUri = null;
        mIsTorrent = false;
        mExtraMap = null;
        mResumeCtx.reset();
        mContext = context;
        if (ArchosFeatures.isAndroidTV(context)) {
            mFilmSpeedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
            mFilmSpeedPreferences.registerOnSharedPreferenceChangeListener(mFilmSpeedPreferenceListener);
        }
        mWindow = window;
        mAudioManager = (AudioManager) mContext.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
        startHdmiObservation();
        mEffectRenderer = new VideoEffectRenderer(mContext, VideoEffect.getDefaultType());
        // nativeCreate() lives in libavos, loaded asynchronously by CustomApplication: wait for it,
        // otherwise a cold start straight into PlayerActivity throws UnsatisfiedLinkError
        LibAvos.init(mContext);
        if (LibAvos.isAvailable()) mSubtitleEngine = new SubtitleEngine(); // NEW: Create the JNI wrapper
        setSurfaceController(surfaceController);
    }
    public void setWindow(Window window){
        if (window != mWindow) mRefreshRequest = null;
        mWindow = window;
        observePlaybackDisplay();
    }
    public void setSurfaceController(SurfaceController surfaceController){
        if(surfaceController == mSurfaceController)
            return;
        if (mDisplayTexture != null) onSurfaceTextureDestroyed(mDisplayTexture);
        else suspendForSurface();
        if (mSurfaceController != null) mSurfaceController.clearCallbacks(this, this);
        mSurfaceHolder = null;
        mDisplayTexture = null;
        mVideoTexture = null;
        mSurfaceController = surfaceController;
        if (mSurfaceController != null) {
            mSurfaceController.setTextureCallback(this);
            mSurfaceController.setSurfaceCallback(this);
            mSurfaceController.setSubtitleTextureCallback(mSubtitleEngine);
            mSurfaceController.setVideoBoxListener(mSubtitleEngine);
        }
    }
    private void setGLSupportEnabled(boolean enable) {
        if (log.isDebugEnabled()) log.debug("setGLSupportEnabled {}", enable);
        int target = mTargetState;
        saveUri();
        suspendForSurface();
        mSurfaceController.setGLSupportEnabled(enable);
        restoreUri(false); // the new surface callback performs the reopen
        mTargetState = target;
    }
    
    public int getEffectType() {
        if (mEffectRenderer != null)
            return mEffectRenderer.getEffectType();
        else return VideoEffect.getDefaultType();
    }
    
    public int getEffectMode() {
        if (mEffectRenderer != null)
            return mEffectRenderer.getEffectMode();
        else return VideoEffect.getDefaultMode();
    }
    
    public void setEffect(int type, int mode) {
        boolean needToSupportGLEffect = VideoEffect.openGLRequested(type);
        if (needToSupportGLEffect ^ mSurfaceController.supportOpenGLVideoEffect()) setGLSupportEnabled(needToSupportGLEffect);
        if (mEffectRenderer != null) {
            mEffectRenderer.setEffectType(type);
            mEffectRenderer.setEffectMode(mode);
        }
        mSurfaceController.setEffectType(type);
        mSurfaceController.setEffectMode(mode);
    }

    public int getUIMode() {
        if (mEffectRenderer != null) return mEffectRenderer.getUIMode();
        else return VideoEffect.NORMAL_2D_MODE;
    }

    public void setVideoURI(Uri uri, Map<String, String> extraMap) {
        if (mPlaybackEnding) return; // a delayed service/source callback must not revive this player
        // A queue advance already closed the previous source and retained its focus grant.
        if (mUri != null || mMediaPlayer != null) stopPlayback();
        reset();
        mMetadataReady = false;
        mHasAudio = false;
        mUri = uri;
        mExtraMap = extraMap;

        // Custom subtitle fonts folder (MX Player / mpv-android style): re-read and re-push
        // on every new video rather than only once in the Player constructor, because
        // mSubtitleEngine is created once and reused across every video played within this
        // same Player/activity instance (see constructor above) -- if the user changes this
        // setting in the Settings menu and comes back to play another video WITHOUT the
        // activity being recreated, the old value would otherwise stick around. Cheap no-op
        // reads if the user never touched the setting (both come back null and the
        // SubtitleEngine setters below are skipped).
        applySubtitleFontSettings();

        String scheme = mUri.getScheme();
        mIsLocalVideo = false;
        if (scheme == null || scheme.equals("file")) {
            mIsLocalVideo = true;
        } else {
            if (scheme.equals("content")) {
                try {
                    if (Integer.parseInt(FileUtils.getName(mUri)) <= ArchosMediaCommon.SCANNED_ID_OFFSET)
                        mIsLocalVideo = true;
                } catch (NumberFormatException e) {}
            }
        }

        if (uri.getPath() != null) {
            // FIXME: "smb://hello/world" .getPath() will return something like "hello/world".
            // fixing this the quick way will break all sort of things
            mVideoMetadata.setFile(uri.getPath());
        }
        if (log.isDebugEnabled()) log.debug("setVideoURI: {}", uri);
        openVideo();
    }

    // Reads the custom-fonts-folder settings and pushes them into the native engine.
    // fontsFolder goes through SubtitleFontsFolderSync.getFontsStorePath() rather than
    // reading KEY_SUBTITLE_FONTS_FOLDER directly, since that pref is only refreshed when
    // Settings is opened or the folder is (re)picked.
    //
    // Both calls are synchronous, with no background thread and no SAF query: read-only
    // disk access is all getFontsStorePath() ever does (see its Javadoc). This has to be
    // synchronous because sub_engine_open_track() snapshots fontsFolder fresh per video
    // and doesn't carry over what a previous video set, so it must be current before
    // openVideo() below, every time. SAF freshness is a Settings-screen-only concern --
    // see VideoPreferencesCommon's syncFromTree()/syncIfNeeded().
    //
    // Deliberately does NOT also push defaultFont through setFontFamily(): an earlier revision
    // did, via a stripFontExtension() filename guess (mirroring a since-removed native-side
    // guess) -- that's not just redundant now that font_name_resolve_family() in
    // font_name_parser.c reads the font's REAL name table instead of guessing, it's actively
    // counterproductive. sync_styles() in sub_format_ssa.c's force-mode block only substitutes
    // the correctly-resolved ctx->resolved_default_family in when u.font_family is STILL
    // exactly sub_style_create()'s untouched factory value ("roboto medium") -- calling
    // setFontFamily() here every video open overwrites that sentinel with the (wrong, guessed)
    // stripped filename, permanently defeating the resolved-family fallback for every video
    // from then on. Leaving font_family alone and passing only setDefaultFontName() is what
    // lets the native side's correct resolution actually take effect.
    private void applySubtitleFontSettings() {
        if (mSubtitleEngine == null) return;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(mContext);
        String defaultFont = prefs.getString(VideoPreferencesCommon.KEY_SUBTITLE_DEFAULT_FONT, null);
        mSubtitleEngine.setDefaultFontName(defaultFont);

        // Unconditional, same as setDefaultFontName() above: mSubtitleEngine is reused
        // across every video played within this Player instance (see setVideoURI()'s
        // comment), so a null here still needs to reach the engine to clear out whatever
        // a previous video may have left set -- guarding this on non-null would let a
        // stale folder from an earlier video silently keep applying to this one.
        String fontsFolder = SubtitleFontsFolderSync.getFontsStorePath(mContext);
        mSubtitleEngine.setFontsFolder(fontsFolder);
    }

    @SuppressWarnings("deprecation")
    private void abandonFocus() {
        ++mFocusEpoch;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (mAudioFocusRequest != null) mAudioManager.abandonAudioFocusRequest(mAudioFocusRequest);
            mAudioFocusRequest = null;
        } else {
            if (mFocusListener != null) mAudioManager.abandonAudioFocus(mFocusListener);
        }
        mFocusListener = null;
        mFocusGranted = false;
    }

    /** Mark a deliberate frontend exit without releasing a surface still owned by Android. */
    public void beginPlaybackExit() {
        if (mPlaybackEnding) return;
        mPlaybackEnding = true;
        mRefreshRequest = null;
        clearHdmiSwitch();
        ++mOpenGeneration; // reject source setup already in flight
        mHandler.removeCallbacks(mPreparedAsync);
        mHandler.removeCallbacks(mRefreshRateCheckerAsync);
    }

    private void closeCurrentPlayer() {
        IMediaPlayer old = mMediaPlayer;
        synchronized (this) {
            ++mOpenGeneration;
            if (old != null && old == mSettingSource) {
                // The source worker owns release until setDataSource returns.
                mSettingSource = null;
                old = null;
            }
        }
        mHandler.removeCallbacks(mPreparedAsync);
        mHandler.removeCallbacks(mRefreshRateCheckerAsync);
        mRefreshRequest = null;
        mMediaPlayer = null; // callbacks from this instance are now obsolete
        mPendingSubtitleCheck = false;
        mMaxPositiveAudioDelay = null;
        mCurrentState = STATE_IDLE;
        mMetadataReady = false;
        mIsBusy = false;
        mUpdateMetadata = false;
        mHardwareVideoDecoderSeen = false;
        if (mSurfaceController != null) mSurfaceController.setMediaPlayer(null);
        if (mEffectRenderer != null) mEffectRenderer.pause();
        if (old != null) old.release(); // interrupts prepare/seek and joins rendering
        if (mFilmSpeedUsed) {
            // AVOS seeds the next stream from a process-wide speed.
            LibAvos.setAudioSpeed(mResumeCtx.mAvSpeed);
        }
        mFilmSpeedUsed = mFilmSpeedConfirmed = false;
        mFilmSpeedFactor = 1f;
    }

    private void suspendForSurface() {
        if (isInPlaybackState()) {
            mStopPosition = getCurrentPosition();
            mDuration = getDuration();
            if (mCanSeekBack || mCanSeekForward) mResumeCtx.setSeek(mStopPosition);
        }
        mRestoringSession = mSessionPrepared;
        closeCurrentPlayer();
        stayAwake(false);
    }

    public void stopPlayback() {
        stopPlayback(false);
    }

    void stopPlayback(boolean continuingQueue) {
        clearHdmiSwitch();
        if (isInPlaybackState()) {
            mStopPosition = getCurrentPosition();
            mDuration = getDuration();
        }
        closeCurrentPlayer();
        mUri = null;
        mSoftwareFallbackNotified = false;
        mDoviColorFallbackNotified = false;
        mTargetState = STATE_IDLE;
        mSessionPrepared = mRestoringSession = false;
        mResumeAfterFocusLoss = false;
        if (!continuingQueue) {
            mFocusSuspended = false;
            abandonFocus();
        }
        stayAwake(false);
        mResumeCtx.reset();
    }

    void onAudioFocusChange(int focusChange) {
        // A retained request can lose focus between sources, before the next player is ready.
        if (mPlaybackEnding) return;
        if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
            mFocusGranted = true;
            mFocusSuspended = false;
            boolean resume = mResumeAfterFocusLoss && mTargetState == STATE_PLAYING;
            mResumeAfterFocusLoss = false;
            if (resume) start(PlayerController.STATE_OTHER);
        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            mFocusGranted = false;
            mFocusSuspended = true;
            mResumeAfterFocusLoss = mTargetState == STATE_PLAYING;
            if (mResumeAfterFocusLoss && mSessionPrepared && isInPlaybackState()) pauseForFocus();
        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
            mFocusGranted = false;
            mFocusSuspended = true;
            mResumeAfterFocusLoss = false;
            if (mTargetState == STATE_PLAYING && mSessionPrepared && isInPlaybackState()) {
                pause(PlayerController.STATE_OTHER);
            }
            abandonFocus();
        }
    }

    private void pauseForFocus() {
        pausePlayback(PlayerController.STATE_OTHER);
    }

    private void startHdmiObservation() {
        updateHdmiOutputs();
        observePlaybackDisplay();
        mDisplayManager = (DisplayManager) mContext.getSystemService(Context.DISPLAY_SERVICE);
        if (mDisplayManager != null) {
            mPlaybackDisplayListener = new DisplayManager.DisplayListener() {
                @Override public void onDisplayAdded(int id) { }
                @Override public void onDisplayRemoved(int id) { }
                @Override public void onDisplayChanged(int id) {
                    if (id != mObservedDisplayId) return;
                    observePlaybackDisplay();
                    // Only wake the existing verifier for the requested mode. Intermediate
                    // HDMI events must not restart polling or extend the original deadline.
                    if (mCurrentState == STATE_PREPARED && mRefreshRequest != null
                            && id == mRefreshRequest.displayId && id == mObservedDisplayId
                            && mObservedModeId == mRefreshRequest.target.getModeId()
                            && mWindow.getDecorView().getDisplay() != null) {
                        mHandler.removeCallbacks(mRefreshRateCheckerAsync);
                        checkRefreshRate();
                    }
                }
            };
            mDisplayManager.registerDisplayListener(mPlaybackDisplayListener, mHandler);
        }
        if (mAudioManager != null) {
            mPlaybackAudioDeviceCallback = new AudioDeviceCallback() {
                @Override public void onAudioDevicesAdded(AudioDeviceInfo[] devices) { updateHdmiOutputs(); }
                @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] devices) { updateHdmiOutputs(); }
            };
            mAudioManager.registerAudioDeviceCallback(mPlaybackAudioDeviceCallback, mHandler);
        }
    }

    private void stopHdmiObservation() {
        if (mPlaybackDisplayListener != null) {
            mDisplayManager.unregisterDisplayListener(mPlaybackDisplayListener);
            mPlaybackDisplayListener = null;
        }
        if (mPlaybackAudioDeviceCallback != null) {
            mAudioManager.unregisterAudioDeviceCallback(mPlaybackAudioDeviceCallback);
            mPlaybackAudioDeviceCallback = null;
        }
    }

    // Display and audio callbacks use the main handler, like noisy broadcasts.
    // Remember the preceding output because HDMI may already be absent when
    // the noisy broadcast or the display-change notification arrives.
    void updateHdmiOutputs() {
        boolean hdmi = false;
        boolean privateOutput = false;
        if (mAudioManager != null) {
            for (AudioDeviceInfo device : mAudioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int type = device.getType();
                if (type == AudioDeviceInfo.TYPE_HDMI || type == AudioDeviceInfo.TYPE_HDMI_ARC
                        || (Build.VERSION.SDK_INT >= 31 && type == AudioDeviceInfo.TYPE_HDMI_EARC)) {
                    hdmi = true;
                } else if (type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                        && type != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                        && type != AudioDeviceInfo.TYPE_BUS && type != AudioDeviceInfo.TYPE_LINE_DIGITAL) {
                    privateOutput = true;
                }
            }
        }
        long now = SystemClock.uptimeMillis();
        if (mPrivateAudioOutput && !privateOutput)
            mPrivateDisconnectedUntil = now + HDMI_AUDIO_SETTLE_MS;
        if (mHdmiOnlyOutput && !hdmi && !privateOutput)
            mHdmiDisconnectedUntil = now + HDMI_AUDIO_SETTLE_MS;
        if (hdmi || privateOutput) mHdmiDisconnectedUntil = 0;
        mHdmiOnlyOutput = hdmi && !privateOutput;
        mPrivateAudioOutput = privateOutput;
    }

    private boolean privateOutputMayHaveDisconnected() {
        return mPrivateAudioOutput || SystemClock.uptimeMillis() < mPrivateDisconnectedUntil;
    }

    private boolean hasRecentHdmiOutput() {
        return !privateOutputMayHaveDisconnected()
                && (mHdmiOnlyOutput || SystemClock.uptimeMillis() < mHdmiDisconnectedUntil);
    }

    @SuppressWarnings("deprecation") // Window's display is also available before decor attachment, on API 23+.
    void observePlaybackDisplay() {
        Display display = mWindow == null ? null : mWindow.getDecorView().getDisplay();
        if (display == null && mWindow != null && mWindow.getWindowManager() != null)
            display = mWindow.getWindowManager().getDefaultDisplay();
        Mode mode = display == null ? null : display.getMode();
        if (mode == null) {
            mObservedDisplayId = display == null ? -1 : display.getDisplayId();
            mObservedModeId = 0;
            mObservedRefreshRate = 0f;
            updateFilmSpeed();
            return;
        }
        int id = display.getDisplayId();
        int modeId = mode.getModeId();
        float refreshRate = display.getRefreshRate();
        mCurrentRefreshRate = refreshRate;
        boolean changed = id == mObservedDisplayId && mObservedModeId != 0
                && (modeId != mObservedModeId
                    || Math.abs(refreshRate - mObservedRefreshRate) > REFRESH_RATE_EPSILON);
        mObservedDisplayId = id;
        mObservedModeId = modeId;
        mObservedRefreshRate = refreshRate;
        if (changed) log.info("CONFIG refresh changed display={} mode={} rate={}Hz", id, modeId, refreshRate);
        updateFilmSpeed();
        if (!changed || mPlaybackEnding || mIsReleased || mTargetState != STATE_PLAYING
                || mFocusSuspended) return;
        updateHdmiOutputs();
        if (hasRecentHdmiOutput()) {
            armHdmiSwitch(true);
            log.debug("Observed playback display-mode change: mode={} rate={}; protecting HDMI audio recovery",
                    modeId, refreshRate);
        }
    }

    public void onAudioBecomingNoisy() {
        if (mPlaybackEnding || (mMetadataReady && !mHasAudio) || mTargetState != STATE_PLAYING)
            return;
        updateHdmiOutputs();
        observePlaybackDisplay(); // Also catches a mode change before its queued callback.
        if (!privateOutputMayHaveDisconnected()) {
            if (mHdmiSwitchDeadline <= SystemClock.uptimeMillis() && hasRecentHdmiOutput())
                armHdmiSwitch(false);
            long remaining = mHdmiSwitchDeadline - SystemClock.uptimeMillis();
            if (remaining > 0) {
                if (!mHdmiNoisyPending) {
                    mHdmiNoisyPending = true;
                    if (mDeferredNoisyCheck == null) mDeferredNoisyCheck = this::checkHdmiAudioAfterSwitch;
                    mHandler.postDelayed(mDeferredNoisyCheck, Math.min(HDMI_AUDIO_SETTLE_MS, remaining));
                }
                log.debug("Deferring HDMI noisy event; display_switch_confirmed={}", mHdmiSwitchConfirmed);
                return;
            }
        }
        pause(PlayerController.STATE_NORMAL);
    }

    void beginHdmiSwitch() {
        updateHdmiOutputs();
        if (mHdmiOnlyOutput && !privateOutputMayHaveDisconnected()) armHdmiSwitch(true);
    }

    private void armHdmiSwitch(boolean confirmed) {
        long now = SystemClock.uptimeMillis();
        if (mHdmiSwitchDeadline <= now) {
            // Never renew an outstanding noisy event, even at the deadline.
            if (mHdmiNoisyPending) return;
            mHdmiSwitchStartedAt = now;
            mHdmiSwitchConfirmed = confirmed;
            mHdmiSwitchDeadline = now + (confirmed ? HDMI_SWITCH_WINDOW_MS : HDMI_AUDIO_SETTLE_MS);
        } else if (confirmed && !mHdmiSwitchConfirmed) {
            // A noisy event may precede an external mode-change callback. Confirm
            // it without moving the start of the bounded recovery window.
            mHdmiSwitchConfirmed = true;
            mHdmiSwitchDeadline = mHdmiSwitchStartedAt + HDMI_SWITCH_WINDOW_MS;
        }
    }

    private void checkHdmiAudioAfterSwitch() {
        if (mPlaybackEnding || mTargetState != STATE_PLAYING || (mMetadataReady && !mHasAudio)
                || mFocusSuspended) {
            clearHdmiSwitch();
            return;
        }
        observePlaybackDisplay();
        updateHdmiOutputs();
        if (privateOutputMayHaveDisconnected()) {
            pause(PlayerController.STATE_NORMAL);
        } else if (mHdmiSwitchConfirmed && mHdmiOnlyOutput) {
            mHdmiNoisyPending = false;
            log.debug("HDMI audio returned after refresh-rate switch; preserving playback");
        } else if (mHdmiSwitchConfirmed && mHdmiSwitchDeadline > SystemClock.uptimeMillis()) {
            mHandler.postDelayed(mDeferredNoisyCheck,
                    Math.min(250, mHdmiSwitchDeadline - SystemClock.uptimeMillis()));
        } else {
            log.debug("HDMI noisy event unresolved; display_switch_confirmed={}; pausing playback",
                    mHdmiSwitchConfirmed);
            pause(PlayerController.STATE_NORMAL);
        }
    }

    private void clearHdmiSwitch() {
        mHdmiSwitchDeadline = 0;
        mHdmiSwitchConfirmed = false;
        mHdmiNoisyPending = false;
        if (mDeferredNoisyCheck != null) mHandler.removeCallbacks(mDeferredNoisyCheck);
    }

    boolean setSourceIfCurrent(IMediaPlayer player, int generation, Uri uri,
                               Map<String, String> headers) throws IOException {
        synchronized (this) {
            if (generation != mOpenGeneration) return false;
            mSettingSource = player;
        }
        boolean cancelled;
        try {
            // The HTTP transport keeps its escaping. AVOS consumes extra_name locally.
            if (player instanceof AvosMediaPlayer && (headers == null || !headers.containsKey("extra_name"))) {
                String name = VideoUtils.httpVideoName(uri);
                if (name != null) {
                    headers = headers == null ? new HashMap<>() : new HashMap<>(headers);
                    headers.put("extra_name", name);
                }
            }
            if (headers != null) player.setDataSource(mContext, uri, headers);
            else player.setDataSource(mContext, uri);
        } finally {
            synchronized (this) {
                cancelled = mSettingSource != player;
                if (!cancelled) mSettingSource = null;
            }
            if (cancelled) player.release();
        }
        return !cancelled;
    }

    public void openVideo() {
        if (mPlaybackEnding || mUri == null || (mSurfaceHolder == null && mVideoTexture == null)) {
            // not ready for playback just yet, will try again later
            return;
        }

        int doViMode = CodecDiscovery.DOVI_MODE_AUTO;
        try {
            String doViModeValue = PreferenceManager.getDefaultSharedPreferences(mContext)
                    .getString(VideoPreferencesCommon.KEY_DOLBY_VISION_MODE, null);
            if ("off".equals(doViModeValue)) {
                doViMode = CodecDiscovery.DOVI_MODE_OFF;
            } else if ("force".equals(doViModeValue)) {
                doViMode = CodecDiscovery.DOVI_MODE_FORCE;
            } else if (doViModeValue == null) {
                boolean isDoViDisabled = PreferenceManager.getDefaultSharedPreferences(mContext)
                        .getBoolean(VideoPreferencesCommon.KEY_DISABLE_DOLBY_VISION, false);
                doViMode = isDoViDisabled ? CodecDiscovery.DOVI_MODE_OFF : CodecDiscovery.DOVI_MODE_AUTO;
            }
        } catch (ClassCastException e) {
            boolean isDoViDisabled = PreferenceManager.getDefaultSharedPreferences(mContext)
                    .getBoolean(VideoPreferencesCommon.KEY_DISABLE_DOLBY_VISION, false);
            doViMode = isDoViDisabled ? CodecDiscovery.DOVI_MODE_OFF : CodecDiscovery.DOVI_MODE_AUTO;
        }
        CodecDiscovery.setDoViMode(doViMode);
        View playbackView = mWindow != null ? mWindow.getDecorView() : null;
        CodecDiscovery.setPlaybackDisplay(playbackView != null ? playbackView.getDisplay() : null);

        // we shouldn't clear the target state, because somebody might have
        // called start() previously
        final boolean debugTiming = log.isDebugEnabled();
        final long openStart = debugTiming ? System.nanoTime() : 0;
        if (log.isDebugEnabled()) log.debug("openVideo: {}", mUri);
        closeCurrentPlayer();
        if (mStopPosition != -1) {
            mResumeCtx.setSeek(mStopPosition);
        }
        final int generation = mOpenGeneration;
        final Uri uri = mUri;
        final Map<String, String> headers = mExtraMap == null ? null : new HashMap<>(mExtraMap);
        final IMediaPlayer player;
        try { player = MediaFactory.createPlayer(mContext, mForceSoftwareDecoding); }
        catch (RuntimeException ex) { onError(mMediaPlayer, IMediaPlayer.MEDIA_ERROR_UNKNOWN, 0, ex.getMessage()); return; }
        if (debugTiming && log.isDebugEnabled()) {
            log.debug("openVideo: generation {} player created after {} ms", generation,
                    (System.nanoTime() - openStart) / 1000000);
        }
        mMediaPlayer = player;
        mCurrentState = STATE_PREPARING;
        player.setOnPreparedListener(this);
        player.setOnCompletionListener(this);
        player.setOnInfoListener(this);
        player.setOnErrorListener(this);
        player.setOnBufferingUpdateListener(this);
        player.setOnRelativePositionUpdateListener(this);
        player.setOnSeekCompleteListener(this);
        player.setOnVideoSizeChangedListener(this);
        mAudioOutputSignature = CustomApplication.getAudioOutputSignature();
        CustomApplication.applyAudioOutputToNative(mContext);
        new Thread(() -> {
            try {
                NetworkInitialization.awaitReadyForSmb(uri, mContext);
                // Back/Stop or opening another video invalidates this request, not shared startup.
                if (generation != mOpenGeneration) return;
                if (debugTiming && log.isDebugEnabled()) {
                    log.debug("openVideo: generation {} setting data source after {} ms", generation,
                            (System.nanoTime() - openStart) / 1000000);
                }
                if (!setSourceIfCurrent(player, generation, uri, headers)) return;
                if (debugTiming && log.isDebugEnabled()) {
                    log.debug("openVideo: generation {} data source ready after {} ms, posting prepare", generation,
                            (System.nanoTime() - openStart) / 1000000);
                }
                mHandler.post(() -> {
                    if (generation != mOpenGeneration || player != mMediaPlayer) return;
                    try {
                        if (mSurfaceHolder != null && mSurfaceHolder.getSurface().isValid()) {
                            player.setDisplay(mSurfaceHolder);
                        } else if (mVideoTexture != null) {
                            Surface surface = new Surface(mVideoTexture);
                            try { player.setSurface(surface); } finally { surface.release(); }
                        } else {
                            suspendForSurface();
                            return;
                        }
                        player.setAudioStreamType(AudioManager.STREAM_MUSIC);
                        player.setScreenOnWhilePlaying(true);
                        if (mResumeCtx.getSeek() != -1 && !mSurfaceController.supportOpenGLVideoEffect()
                                && player.setStartTime(mResumeCtx.getSeek())) mResumeCtx.setSeek(-1);
                        if (debugTiming && log.isDebugEnabled()) {
                            log.debug("openVideo: generation {} calling prepareAsync after {} ms", generation,
                                    (System.nanoTime() - openStart) / 1000000);
                        }
                        player.prepareAsync();
                        if (debugTiming && log.isDebugEnabled()) {
                            log.debug("openVideo: generation {} prepareAsync returned after {} ms", generation,
                                    (System.nanoTime() - openStart) / 1000000);
                        }
                    } catch (IllegalArgumentException | IllegalStateException ex) {
                        onError(player, IMediaPlayer.MEDIA_ERROR_UNKNOWN, 0, ex.getMessage());
                    }
                });
            } catch (IOException | RuntimeException ex) {
                if (log.isDebugEnabled()) log.debug("openVideo: generation {} source setup failed", generation, ex);
                // Preserve source access failures so binge playback can try a different file.
                int extra = ex instanceof IOException || ex instanceof SecurityException
                        ? android.media.MediaPlayer.MEDIA_ERROR_IO : 0;
                mHandler.post(() -> {
                    if (generation == mOpenGeneration && player == mMediaPlayer)
                        onError(player, IMediaPlayer.MEDIA_ERROR_UNKNOWN, extra, ex.getMessage());
                });
            }
        }, "Player-source-" + generation).start();
    }

    /*
     * The behaviour of mMediaPlayer.setWakeMode is weird, use stayAwake instead
     * stay awake during video opening and video playback, don't stay awake when local video is paused
     */
    public void stayAwake(boolean awake) {
        if(mWindow == null) return;
        mWindow.getDecorView().post(new Runnable() {
            @Override
            public void run() {
                if (mWindow == null) return;
                LayoutParams lp = mWindow.getAttributes();
                if (awake) {
                    lp.flags |= SCREEN_ON_FLAGS;
                } else {
                    lp.flags &= ~SCREEN_ON_FLAGS;
                }
                mWindow.setAttributes(lp);
            }
        });
    }
    public void setIsTorrent(boolean isTorrent){
        mIsTorrent = isTorrent;
    }
    public boolean isTorrent(){
        return mIsTorrent;
    }
    /* TextureView.SurfaceTextureListener */
    public void onSurfaceTextureUpdated(SurfaceTexture surface) {
        if (log.isDebugEnabled()) log.debug("CONFIG onSurfaceTextureUpdated");
    }

    public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
        if (log.isDebugEnabled()) log.debug("CONFIG onSurfaceTextureSizeChanged: {}x{}", width, height);
        mSurfaceWidth = width;
        mSurfaceHeight = height;
        if (mEffectRenderer != null) mEffectRenderer.setSurfaceSize(width, height);
    }

    public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        if (surface != mDisplayTexture) return true;
        suspendForSurface();
        mDisplayTexture = null;
        mVideoTexture = null;
        mUISurface = null;
        if(mContext instanceof PlayerActivity)
            ((PlayerActivity) mContext).setUIExternalSurface(null);
        if(mContext instanceof FloatingPlayerService)
            ((FloatingPlayerService) mContext).setUIExternalSurface(null);
        if(mEffectRenderer!=null){
            mEffectRenderer.stop();
            mEffectRenderer = null;
        }
        return true;
    }

    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        if (log.isDebugEnabled()) log.debug("CONFIG onSurfaceTextureAvailable: {}x{}", width, height);
        if (surface == mDisplayTexture && mVideoTexture != null) return;
        if (mSurfaceHolder != null) {
            suspendForSurface();
            mSurfaceHolder = null;
        }
        if (mDisplayTexture != null && mDisplayTexture != surface)
            onSurfaceTextureDestroyed(mDisplayTexture);
        mDisplayTexture = surface;
        if(mEffectRenderer==null)
            mEffectRenderer = new VideoEffectRenderer(mContext, VideoEffect.getDefaultType());

        try { mEffectRenderer.setTexture(surface, width, height); }
        catch (RuntimeException ex) {
            onError(mMediaPlayer, IMediaPlayer.MEDIA_ERROR_UNKNOWN, 0, ex.getMessage());
            return;
        }
        mVideoTexture = mEffectRenderer.getVideoTexture();
        mUISurface = mEffectRenderer.getUISurface();
        if(mContext instanceof PlayerActivity)
            ((PlayerActivity) mContext).setUIExternalSurface(mUISurface);
        if(mContext instanceof FloatingPlayerService)
            ((FloatingPlayerService) mContext).setUIExternalSurface(mUISurface);
        mSurfaceWidth = width;
        mSurfaceHeight = height;
        openVideo();
        
    }

    /* SurfaceHolder.Callback */
    public void surfaceChanged(SurfaceHolder holder, int format,
                                int w, int h)
    {
        if (log.isDebugEnabled()) log.debug("CONFIG surfaceChanged: {}x{}", w, h);
        mSurfaceWidth = w;
        mSurfaceHeight = h;
        boolean isValidState = (mCurrentState == STATE_PREPARED);
        boolean hasValidSize = (mVideoWidth == w && mVideoHeight == h);
        if (mMediaPlayer != null && isValidState && hasValidSize) {
            mHandler.removeCallbacks(mPreparedAsync);
            mHandler.post(mPreparedAsync);
        }
    }

    public void surfaceCreated(SurfaceHolder holder)
    {
        if (log.isDebugEnabled()) log.debug("CONFIG surfaceCreated");
        if (holder == mSurfaceHolder && mMediaPlayer != null) return;
        if (mDisplayTexture != null) onSurfaceTextureDestroyed(mDisplayTexture);
        mSurfaceHolder = holder;
        openVideo();
    }

    public void surfaceDestroyed(SurfaceHolder holder)
    {
        if (holder != mSurfaceHolder) return;
        suspendForSurface(); // joins native consumers before returning to Android
        mSurfaceHolder = null;
        mSurfaceWidth = 0;
        mSurfaceHeight = 0;
    }

    private void saveUri() {
        if (mMediaPlayer != null) {
            try {
                mStopPosition = getCurrentPosition();
                mDuration = mMediaPlayer.getDuration();
            } catch (IllegalStateException e) { }
        }
        mSaveUri = mUri;
        mSaveStopPosition = mStopPosition;
    }
    
    private void restoreUri(boolean restartVideo) {
        if (log.isDebugEnabled()) log.debug("restoreUri");
        mUri = mSaveUri;
        mStopPosition = mSaveStopPosition;
        if (restartVideo) openVideo();
    }
    
    @SuppressWarnings("deprecation")
    private boolean acquireFocus() {
        if (!mHasAudio) return true;
        if (mFocusGranted) return true;
        if (mFocusSuspended) return false;
        if (mFocusListener == null) {
            final int epoch = ++mFocusEpoch;
            mFocusListener = change -> {
                if (epoch == mFocusEpoch) onAudioFocusChange(change);
            };
        }
        int result;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (mAudioFocusRequest == null) {
                mAudioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                        .setAcceptsDelayedFocusGain(false)
                        .setOnAudioFocusChangeListener(mFocusListener, mHandler).build();
            }
            result = mAudioManager.requestAudioFocus(mAudioFocusRequest);
        } else {
            result = mAudioManager.requestAudioFocus(mFocusListener, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN);
        }
        return mFocusGranted = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    void startAfterPrepare() {
        if (mFocusSuspended) {
            if (mFocusListener == null) {
                // Permanent loss: wait for an explicit play command.
                pause(PlayerController.STATE_OTHER);
            } else {
                mTargetState = STATE_PLAYING;
                mResumeAfterFocusLoss = true;
                pauseForFocus();
            }
            return;
        }
        start(PlayerController.STATE_NORMAL);
    }

    public void start(int state) {
        if (mPlaybackEnding) return;
        mTargetState = STATE_PLAYING;
        if (state == PlayerController.STATE_NORMAL) {
            mFocusSuspended = false;
            mResumeAfterFocusLoss = false;
        }
        if (!isInPlaybackState() || !mMetadataReady) return;
        if (!acquireFocus()) {
            mMediaPlayer.pause();
            mCurrentState = STATE_PAUSED;
            if (mPlayerListener != null) mPlayerListener.onPause(PlayerController.STATE_OTHER);
            stayAwake(false);
            return;
        }
        mMediaPlayer.start();
        mCurrentState = STATE_PLAYING;
        stayAwake(true);
        if (mPlayerListener != null) mPlayerListener.onPlay(state);
        if (mEffectRenderer != null) mEffectRenderer.onPlay();
    }

    public void pause(int state) {
        clearHdmiSwitch();
        mResumeAfterFocusLoss = false;
        mTargetState = STATE_PAUSED;
        pausePlayback(state);
    }

    private void pausePlayback(int state) {
        // TODO used to have if (PlayerService.sPlayerService != null) PlayerService.sPlayerService.saveVideoStateIfReady();
        if (log.isDebugEnabled()) log.debug("pause");
        if (isInPlaybackState()) {
            // Queue pause even if a preceding native start has not completed yet.
            mMediaPlayer.pause();
            mCurrentState = STATE_PAUSED;
        }
        if (mPlayerListener != null) {
            mPlayerListener.onPause(state);
        } else {
            if (log.isDebugEnabled()) log.debug("pause: no listener");
        }
        /* on pause, Don't suspend when video is non local or can't seek */
        //if (!isTorrent() && isLocalVideo() && canSeekBackward() && canSeekForward()) {
        if (!isTorrent() && canSeekBackward() && canSeekForward()) {
            if (log.isDebugEnabled()) log.debug("pause: allow to go to sleep");
            stayAwake(false);
        } else {
            if (log.isDebugEnabled()) log.debug("pause: do not sleep");
        }
    }

    // cache duration as mDuration for faster access
    public int getDuration() {
        if (isInPlaybackState()) {
            mDuration = mMediaPlayer.getDuration();
        }
        return mDuration;
    }

    public boolean hasSuspendedPosition() {
        return mUri != null && mStopPosition >= 0;
    }

    public int getCurrentPosition() {
        if (isInPlaybackState()) {
            int currentPos = mMediaPlayer.getCurrentPosition();
            if (log.isDebugEnabled()) log.debug("getCurrentPosition: {}", currentPos);
            return currentPos;
        } else if (mStopPosition != -1) {
            return mStopPosition;
        }
        return 0;
    }

    public int getBufferPosition() {
        return mBufferPosition;
    }

    public int getRelativePosition() {
        return mRelativePosition;
    }
    
    public void seekTo(int msec) {
        mStopPosition = msec;
        if (log.isDebugEnabled()) log.debug("seekTo: {} ms", msec);
        if (isInPlaybackState()) {
            if (mPlayerListener != null) {
                mPlayerListener.onSeekStart(msec);
            }
            mMediaPlayer.seekTo(msec);
            mIsBusy = true;
        } else {
            mResumeCtx.setSeek(msec);
        }
    }
    
    /*
     * return true if MediaPlayer is seeking on network videos,
     * in that case, avoid to call any MediaPlayer method in order to prevent freeze.
     */
    public boolean isBusy() {
        return mIsBusy && !isLocalVideo();
    }
            
    public boolean isPlaying() {
        return isInPlaybackState() && mMediaPlayer.isPlaying();
    }

    public boolean isPauseRequested() {
        return mTargetState == STATE_PAUSED;
    }

    public boolean isPaused() {
        return isInPlaybackState() && ! mMediaPlayer.isPlaying();
    }

    public boolean isInPlaybackState() {
        return (mMediaPlayer != null &&
                mCurrentState != STATE_ERROR &&
                mCurrentState != STATE_IDLE &&
                mCurrentState != STATE_PREPARING);
    }

    public void setLooping(boolean enable) {
        if (mMediaPlayer != null) mMediaPlayer.setLooping(enable);
    }
    
    public boolean isLocalVideo() {
        return mIsLocalVideo;
    }

    public boolean canPause() {
        return mCanPause;
    }

    public boolean canSeekBackward() {
        return mCanSeekBack;
    }

    public boolean canSeekForward() {
        return mCanSeekForward;
    }
    
    public Bitmap screenshot() {
        return null;
    }

    /* 
     * Archos Part
     */

    public int getType() {
        if (mMediaPlayer == null)
            return -1;
        else
            return mMediaPlayer.getType();
    }

    public VideoMetadata getVideoMetadata() {
        return mVideoMetadata;
    }


    public String getErrorDesc() {
        return null;
    }

    public void checkSubtitles() {
        // A copy may finish between AVOS's initial scan and its prepared callback.
        if (mCurrentState == STATE_PREPARING) mPendingSubtitleCheck = true;
        else if (isInPlaybackState()) mMediaPlayer.checkSubtitles();
    }

    public boolean setSubtitleTrack(int stream) {
        mResumeCtx.setSubtitleTrack(stream);
        if (log.isDebugEnabled()) log.debug("setSubtitleTrack: select stream {}", stream);
        if (isInPlaybackState()) {
            return mMediaPlayer.setSubtitleTrack(stream);
        }
        return true;
    }

    public int checkCurrentFileExists(){
        return  mMediaPlayer!=null?mMediaPlayer.doesCurrentFileExists():mLastExistState;
    }

    public void setSubtitleDelay(int delay) {
        mResumeCtx.setSubtitleDelay(delay);
        if (isInPlaybackState()) {
            mMediaPlayer.setSubtitleDelay(delay);
        }
    }

    /**
     * @param ratio
     * <ul>
     * <li> 1 : ntsc2pal : n = 25025, d = 24000
     * <li> 2 : pal2ntsc : n = 24000, d = 25025
     * <li> otherwise n=d=24000
     * </ul>
     */
    public void setSubtitleRatio(int ratio) {
        switch (ratio) {
            case 1:
                setSubtitleRatio(25025, 24000);
                break;
            case 2:
                setSubtitleRatio(24000, 25025);
                break;
            default:
                setSubtitleRatio(24000, 24000);
                break;
        }
    }

    private void setSubtitleRatio(int n, int d) {
        mResumeCtx.setSubtitleRatio(n, d);
        if (isInPlaybackState()) {
            try {
                mMediaPlayer.setSubtitleRatio(n, d);
            } catch (IllegalStateException e) {
                log.error("setSubtitleRatio fail", e);
            }
        }
    }
    
    public boolean setAudioFilter(int n, boolean nightOn) {
        int enable = nightOn?1:0;
        mResumeCtx.setAudioFilter(n, enable);
        if (isInPlaybackState()) {
            mMediaPlayer.setAudioFilter(n, enable);
            return true;
        }
        return true;
    }

    int getMaxPositiveAudioDelay() {
        if (mMaxPositiveAudioDelay != null) return mMaxPositiveAudioDelay;
        // Until this player opens a sink, retain the configured passthrough limit.
        return CustomApplication.isPassthroughSupported()
                && Integer.parseInt(PreferenceManager.getDefaultSharedPreferences(mContext)
                        .getString("force_audio_passthrough_multiple", "0")) > 0 ? 0 : Integer.MAX_VALUE;
    }

    private int effectiveAvDelay(int delay) {
        // AVOS uses the opposite sign to the audio delay picker.
        return Math.max(delay, -getMaxPositiveAudioDelay());
    }

    public void setAvDelay(int delay) {
        mResumeCtx.setAvDelay(delay);
        if (isInPlaybackState()) {
            mMediaPlayer.setAvDelay(effectiveAvDelay(delay));
        }
    };

    static float filmSpeedFactor(int rate, int scale, float refreshHz) {
        if (rate <= 0 || scale <= 0 || Math.abs(refreshHz - 50f) > 0.01f) return 1f;
        double fps = (double) rate / scale;
        if (Math.abs(fps - 24d) > 0.001 && Math.abs(fps - 24000d / 1001) > 0.001) return 1f;
        return (float) (25d / fps);
    }

    static int preferredFilmModeId(int rate, int scale, Display.Mode current, Display.Mode[] supported, int fallback) {
        if (filmSpeedFactor(rate, scale, current.getRefreshRate()) != 1f) return current.getModeId();
        for (Display.Mode mode : supported) {
            if (mode.getPhysicalWidth() == current.getPhysicalWidth()
                    && mode.getPhysicalHeight() == current.getPhysicalHeight()
                    && filmSpeedFactor(rate, scale, mode.getRefreshRate()) != 1f) return mode.getModeId();
        }
        return fallback;
    }

    static int selectRefreshModeId(float wantedFps, Display.Mode currentMode, Display.Mode[] supportedModes) {
        if (wantedFps <= 0f || currentMode == null || supportedModes == null || supportedModes.length == 0) {
            return 0;
        }
        final int tolerance = 10; // tolerant on metric == 0 check since on FireStick roundings make it not null
        int wantedModeId = 0;
        boolean foundMatch = false;
        int fps = Math.round(1001 * wantedFps);
        if (fps <= 0) return 0;
        int maxRhz = 0;

        // minimize judder in 2 passes selecting:
        // 1) highest rr matching rr%fr=0 (within symmetric rounding tolerance)
        // 2) else highest rr > fr maximizing number of glitches per second
        // 3) fallback to highest available same-resolution rr if all rr < fr
        if (log.isDebugEnabled()) log.debug("CONFIG min judder targeting {} fps video", wantedFps);
        if (log.isDebugEnabled()) log.debug("CONFIG min judder: highest rr matching rr%fr=0 pass");
        for (Mode sM : supportedModes) {
            int rhz = Math.round(1001 * sM.getRefreshRate());
            if (rhz >= fps - tolerance) { // no frame drop (with rounding tolerance for 1x match)
                int metric = rhz % fps;
                int distToMultiple = Math.min(metric, fps - metric);
                if (log.isDebugEnabled()) log.debug("CONFIG evaluating {}x{}({}Hz) metric = {}", sM.getPhysicalWidth(), sM.getPhysicalHeight(), sM.getRefreshRate(), distToMultiple);
                if (sM.getPhysicalWidth() == currentMode.getPhysicalWidth() && sM.getPhysicalHeight() == currentMode.getPhysicalHeight() &&
                        distToMultiple < tolerance && rhz >= maxRhz) {
                    foundMatch = true;
                    maxRhz = rhz;
                    wantedModeId = sM.getModeId();
                    if (log.isDebugEnabled()) log.debug("CONFIG selecting modeId {} for {} Hz and {} fps (metric = {})", wantedModeId, sM.getRefreshRate(), wantedFps, distToMultiple);
                }
            }
        }

        if (!foundMatch) {
            maxRhz = 0;
            int maxG = 0;
            if (log.isDebugEnabled()) log.debug("CONFIG min judder: highest rr maximizing number of glitches pass");
            for (Mode sM : supportedModes) {
                int rhz = Math.round(1001 * sM.getRefreshRate());
                if (rhz > fps) { // no frame drop
                    int k = rhz % fps;
                    int kp = fps - k;
                    int g = Math.min(k, kp); // number of glitches (uneven image duration) in 1001s
                    if (log.isDebugEnabled()) log.debug("CONFIG evaluating {}x{}({}Hz) glitches = {}", sM.getPhysicalWidth(), sM.getPhysicalHeight(), sM.getRefreshRate(), g);
                    if (sM.getPhysicalWidth() == currentMode.getPhysicalWidth() && sM.getPhysicalHeight() == currentMode.getPhysicalHeight() &&
                            (g > maxG || (g == maxG && rhz > maxRhz))) {
                        foundMatch = true;
                        maxRhz = rhz;
                        maxG = g;
                        wantedModeId = sM.getModeId();
                        if (log.isDebugEnabled()) log.debug("CONFIG selecting modeId {} for {} Hz and {} fps (glitches = {})", wantedModeId, sM.getRefreshRate(), wantedFps, g);
                    }
                }
            }
        }

        if (!foundMatch) {
            maxRhz = 0;
            if (log.isDebugEnabled()) log.debug("CONFIG min judder: fallback to highest available rr pass");
            for (Mode sM : supportedModes) {
                int rhz = Math.round(1001 * sM.getRefreshRate());
                if (sM.getPhysicalWidth() == currentMode.getPhysicalWidth() && sM.getPhysicalHeight() == currentMode.getPhysicalHeight() &&
                        rhz > maxRhz) {
                    maxRhz = rhz;
                    wantedModeId = sM.getModeId();
                    if (log.isDebugEnabled()) log.debug("CONFIG fallback selecting modeId {} for {} Hz and {} fps", wantedModeId, sM.getRefreshRate(), wantedFps);
                }
            }
        }

        return wantedModeId;
    }

    void requestDisplayMode(Display display, VideoMetadata.VideoTrack video, float wantedFps) {
        Mode current = display == null ? null : display.getMode();
        Mode[] supported = display == null ? null : display.getSupportedModes();
        if (current == null || supported == null || supported.length == 0) {
            log.warn("CONFIG refresh skipped: display or modes unavailable");
            return;
        }
        if (log.isDebugEnabled()) {
            for (Mode mode : supported) log.debug("CONFIG display supported mode {}", mode);
        }
        int wantedModeId = selectRefreshModeId(wantedFps, current, supported);
        // Only adapt tempo once both the audio route and actual display mode are confirmed.
        if (canAdaptFilmSpeed(video)) {
            wantedModeId = preferredFilmModeId(video.fpsRate, video.fpsScale, current, supported, wantedModeId);
        }
        if (wantedModeId == 0) {
            log.warn("CONFIG refresh: no matching resolution for {}", current);
            return;
        }
        if (wantedModeId == current.getModeId()) {
            log.info("CONFIG refresh keeping mode={} rate={}Hz", wantedModeId, current.getRefreshRate());
            return;
        }
        for (Mode target : supported) {
            if (target.getModeId() != wantedModeId) continue;
            log.info("CONFIG refresh requesting display={} mode={} ({}Hz) -> mode={} ({}Hz) at {}x{}",
                    display.getDisplayId(), current.getModeId(), current.getRefreshRate(), wantedModeId,
                    target.getRefreshRate(), target.getPhysicalWidth(), target.getPhysicalHeight());
            mRefreshRequest = new RefreshRequest(display.getDisplayId(), target);
            beginHdmiSwitch();
            LayoutParams lp = mWindow.getAttributes();
            lp.preferredDisplayModeId = wantedModeId;
            mWindow.setAttributes(lp);
            return;
        }
    }

    private boolean canAdaptFilmSpeed(VideoMetadata.VideoTrack track) {
        if (track == null || !track.constantFps || !mHasAudio || mFilmSpeedPreferences == null
                || !VideoPreferencesCommon.REFRESH_RATE_FILM_50HZ.equals(mFilmSpeedPreferences.getString(
                        VideoPreferencesCommon.KEY_ACTIVATE_REFRESHRATE_SWITCH, "0"))) return false;
        if (VideoPreferencesCommon.canAdaptAc3Film(mFilmSpeedPreferences))
            return mMaxPositiveAudioDelay == null || isAc3RecodeOutput();
        return VideoPreferencesCommon.supportsPcmSpeed(mFilmSpeedPreferences)
                && (mMaxPositiveAudioDelay == null || mMaxPositiveAudioDelay == Integer.MAX_VALUE);
    }

    private boolean isAc3RecodeOutput() {
        // MEDIA_INFO_AUDIO_OUTPUT_COMPRESSED carries the encoder's finite delay limit.
        return mMaxPositiveAudioDelay != null && mMaxPositiveAudioDelay > 0
                && mMaxPositiveAudioDelay != Integer.MAX_VALUE;
    }

    private void updateFilmSpeed() {
        if (mFilmSpeedPreferences == null || mPlaybackEnding || mMediaPlayer == null
                || mCurrentState < STATE_REFRESH_PREPARED || mCurrentState == STATE_PLAYBACK_COMPLETED) return;
        float factor = 1f;
        VideoMetadata.VideoTrack track = mVideoMetadata.getVideoTrack();
        if (canAdaptFilmSpeed(track) && mMaxPositiveAudioDelay != null) {
            Display display = mWindow == null ? null : mWindow.getDecorView().getDisplay();
            Mode mode = display == null ? null : display.getMode();
            if (mode != null)
                factor = filmSpeedFactor(track.fpsRate, track.fpsScale, mode.getRefreshRate());
        }
        if (factor == mFilmSpeedFactor) return;
        mFilmSpeedFactor = factor;
        mFilmSpeedUsed = true;
        setFilmSpeedConfirmed(false);
        mMediaPlayer.setAvSpeed(effectivePlaybackSpeed());
    }

    private float effectivePlaybackSpeed() {
        if (mFilmSpeedUsed && isAc3RecodeOutput()) return mFilmSpeedFactor;
        float scaled = mResumeCtx.mAvSpeed * mFilmSpeedFactor;
        // The user can still select the native maximum of 2x.
        return scaled <= 2f ? scaled : mResumeCtx.mAvSpeed;
    }

    boolean hasFilmSpeedAdjustment() {
        return mFilmSpeedFactor != 1f;
    }

    private void setFilmSpeedConfirmed(boolean confirmed) {
        if (mFilmSpeedConfirmed == confirmed) return;
        mFilmSpeedConfirmed = confirmed;
        if (mPlayerListener != null) mPlayerListener.onOSDUpdate();
    }

    boolean isFilmSpeedAdapted() {
        return mFilmSpeedConfirmed;
    }

    public void setAvSpeed(float speed) {
        mResumeCtx.setAvSpeed(speed);
        if (isInPlaybackState()) {
            mMediaPlayer.setAvSpeed(effectivePlaybackSpeed());
        }
    };

    public boolean setAudioTrack(int stream) {
        mResumeCtx.setAudioTrack(stream);
        if (log.isDebugEnabled()) log.debug("setAudioTrack: select stream {}", stream);
        if (isInPlaybackState()) {
            return mMediaPlayer.setAudioTrack(stream);
        }
        return true;
    }

    public void refreshAudioOutput() {
        if (isInPlaybackState() && mHasAudio) {
            mMediaPlayer.refreshAudioOutput();
        }
    }

    public void onAudioOutputChanged() {
        if (mPlaybackEnding) return;
        String signature = CustomApplication.getAudioOutputSignature();
        if (signature.equals(mAudioOutputSignature)) return;
        if (mMediaPlayer == null || !mMetadataReady) return; // prepare applies the newest snapshot
        mAudioOutputSignature = signature;
        if (!mHasAudio) return;
        // Close serializes with seek/track switching and preserves the pending seek target.
        suspendForSurface();
        openVideo();
    }

    private void handleMetadata(IMediaPlayer mp) {
        if (log.isDebugEnabled()) log.debug("handleMetadata");
        MediaMetadata data = mp.getMediaMetadata(IMediaPlayer.METADATA_ALL,
                                       IMediaPlayer.BYPASS_METADATA_FILTER);
        if (data != null) {
            if (data.has(IMediaPlayer.METADATA_KEY_NB_AUDIO_TRACK)) {
                mHasAudio = data.getInt(IMediaPlayer.METADATA_KEY_NB_AUDIO_TRACK) > 0;
                if (data.has(IMediaPlayer.METADATA_KEY_CURRENT_AUDIO_TRACK))
                    mHasAudio &= data.getInt(IMediaPlayer.METADATA_KEY_CURRENT_AUDIO_TRACK) >= 0;
                mMetadataReady = true;
                if (!mHasAudio) { abandonFocus(); mFocusSuspended = mResumeAfterFocusLoss = false; }
            }
            boolean enabledUpdate = false;

            if (data.has(IMediaPlayer.METADATA_KEY_PAUSE_AVAILABLE)) {
                mCanPause = data.getBoolean(IMediaPlayer.METADATA_KEY_PAUSE_AVAILABLE);
                enabledUpdate = true;
            }
            if (data.has(IMediaPlayer.METADATA_KEY_SEEK_BACKWARD_AVAILABLE)) {
                mCanSeekBack = data.getBoolean(IMediaPlayer.METADATA_KEY_SEEK_BACKWARD_AVAILABLE);
                enabledUpdate = true;
            }
            if (data.has(IMediaPlayer.METADATA_KEY_SEEK_FORWARD_AVAILABLE)) {
                mCanSeekForward = data.getBoolean(IMediaPlayer.METADATA_KEY_SEEK_FORWARD_AVAILABLE);
                enabledUpdate = true;
            }
            if (enabledUpdate && mPlayerListener != null) {
                mPlayerListener.onOSDUpdate();
            }
            // Decoder changes are reported by native recovery through metadata. Require
            // observed hardware decoding; software-only playback is not a failure.
            int decoderKey = IMediaPlayer.METADATA_KEY_VIDEO_TRACK
                    + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_DECODER;
            if (data.has(decoderKey)) {
                switch (data.getInt(decoderKey)) {
                case LibAvos.MP_DECODER_HW_OMX:
                case LibAvos.MP_DECODER_HW_OMXCODEC:
                case LibAvos.MP_DECODER_HW_MEDIACODEC:
                case LibAvos.MP_DECODER_HW_OMXPLUS:
                    mHardwareVideoDecoderSeen = true;
                    break;
                case LibAvos.MP_DECODER_SW:
                    if (mHardwareVideoDecoderSeen && !mForceSoftwareDecoding
                            && !mSoftwareFallbackNotified && !mPlaybackEnding) {
                        mSoftwareFallbackNotified = true;
                        Toast.makeText(mContext, R.string.video_software_fallback,
                                Toast.LENGTH_LONG).show();
                    }
                    break;
                }
            }
            int doviColorKey = IMediaPlayer.METADATA_KEY_VIDEO_TRACK
                    + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_DOVI_COLOR_UNSUPPORTED;
            if (!mDoviColorFallbackNotified && !mPlaybackEnding && mCurrentState != STATE_ERROR
                    && data.has(doviColorKey) && data.getBoolean(doviColorKey)) {
                mDoviColorFallbackNotified = true;
                Toast.makeText(mContext, R.string.video_dovi_color_fallback,
                        Toast.LENGTH_LONG).show();
            }
            mVideoMetadata.setData(data);
            updateFilmSpeed();

            if (mPlayerListener != null
                    && (data.has(StreamChoices.KEY_NB_QUALITY) || data.has(StreamChoices.KEY_NB_AUDIO))) {
                // the engine lists these while it reads the manifest of an adaptive stream
                StreamChoices.Metadata values = new StreamChoices.Metadata() {
                    @Override public boolean has(int key) { return data.has(key); }
                    @Override public int getInt(int key) { return data.getInt(key); }
                    @Override public String getString(int key) { return data.getString(key); }
                };
                mPlayerListener.onStreamChoicesUpdated(StreamChoices.qualities(values),
                        StreamChoices.audio(values));
            }

            if (mPlayerListener != null) {
                if (data.has(IMediaPlayer.METADATA_KEY_NB_VIDEO_TRACK))
                    mPlayerListener.onVideoMetadataUpdated(mVideoMetadata);
                if (data.has(IMediaPlayer.METADATA_KEY_NB_AUDIO_TRACK)) {
                    int currentAudio = -1;
                    if (data.has(IMediaPlayer.METADATA_KEY_CURRENT_AUDIO_TRACK))
                        currentAudio = data.getInt(IMediaPlayer.METADATA_KEY_CURRENT_AUDIO_TRACK);
                    if (log.isDebugEnabled()) log.debug("handleMetadata: currentAudioTrack -1 -> {}, calling onAudioMetadataUpdated", currentAudio);
                    mPlayerListener.onAudioMetadataUpdated(mVideoMetadata, currentAudio);
                }
                if (data.has(IMediaPlayer.METADATA_KEY_NB_SUBTITLE_TRACK)) {
                    int currentSubtitle = -1;
                    if (data.has(IMediaPlayer.METADATA_KEY_CURRENT_SUBTITLE_TRACK))
                        currentSubtitle = data.getInt(IMediaPlayer.METADATA_KEY_CURRENT_SUBTITLE_TRACK);
                    if (log.isDebugEnabled()) log.debug("handleMetadata: currentSubtitleTrack -1 -> {}, calling onSubtitleMetadataUpdated", currentSubtitle);
                    mPlayerListener.onSubtitleMetadataUpdated(mVideoMetadata, currentSubtitle);
                }
            }
        }
    }

    /* IMediaPlayer.Listener */
    public void onPrepared(IMediaPlayer mp) {
        if (mPlaybackEnding || mp != mMediaPlayer) return;
        if (log.isDebugEnabled()) log.debug("openVideo: generation {} received onPrepared", mOpenGeneration);
        mCurrentState = STATE_PREPARED;
        if (mPendingSubtitleCheck) {
            mPendingSubtitleCheck = false;
            mp.checkSubtitles();
        }
        if (mSurfaceController != null)
            mSurfaceController.setMediaPlayer(mMediaPlayer);

        // Get the capabilities of the player for this stream
        mCanPause = mCanSeekForward = mCanSeekBack = true;
        if (log.isDebugEnabled()) log.debug("onPrepared: mCanPause={}, mCanSeekForward={}, mCanSeekBack={} -> handleMetadata", mCanPause, mCanSeekForward, mCanSeekBack);
        handleMetadata(mMediaPlayer);

        // No audio tracks is a valid video session, including failed/absent audio decode.
        mMetadataReady = true;
        if (mHasAudio && !CustomApplication.getAudioOutputSignature().equals(mAudioOutputSignature)) {
            onAudioOutputChanged();
            return;
        }
        mResumeCtx.onPrepared();

        mRefreshRequest = null;
        if (mWindow != null) {
            setHdrCapabilities();
            String setting = PreferenceManager.getDefaultSharedPreferences(mContext)
                    .getString(VideoPreferencesCommon.KEY_ACTIVATE_REFRESHRATE_SWITCH, "0");
            String rates = getSupportedRefreshRates();
            CustomApplication.setSupportedRefreshRates(rates);
            VideoMetadata.VideoTrack video = mVideoMetadata.getVideoTrack();
            if (video == null || video.fpsRate <= 0 || video.fpsScale <= 0) {
                mCurrentFps = 0f;
                log.warn("CONFIG refresh skipped: missing video frame rate, setting={}", setting);
            } else {
                float wantedFps = (float) ((double) video.fpsRate / video.fpsScale);
                mCurrentFps = wantedFps;
                log.info("CONFIG refresh setting={} fps={}/{} ({}fps) current={}Hz supported={}",
                        setting, video.fpsRate, video.fpsScale, wantedFps, mCurrentRefreshRate, rates);
                if ("2".equals(setting) && Build.VERSION.SDK_INT >= 31 && mSurfaceHolder != null) {
                    // Android controls the switch for this mode without a startup wait.
                    Surface videoSurface = mSurfaceHolder.getSurface();
                    log.info("CONFIG refresh requesting {}fps via Surface.setFrameRate", wantedFps);
                    beginHdmiSwitch();
                    videoSurface.setFrameRate(wantedFps, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                            Surface.CHANGE_FRAME_RATE_ALWAYS);
                } else if (!"0".equals(setting)) {
                    requestDisplayMode(mWindow.getDecorView().getDisplay(), video, wantedFps);
                }
            }
        }
        mHandler.post(mRefreshRateCheckerAsync);

        if (log.isDebugEnabled()) log.debug("CONFIG technicalInfo: {}", CodecDiscovery.getTechnicalInfo(mContext));
    }

    public void onCompletion(IMediaPlayer mp) {
        if (mp != mMediaPlayer) return;
        mCurrentState = STATE_PLAYBACK_COMPLETED;
        mTargetState = STATE_PLAYBACK_COMPLETED;
        if (mPlayerListener != null) {
            mPlayerListener.onCompletion();
        }
    }
    public int getVideoWidth(){
        return mVideoWidth;
    }
    public int getVideoHeight(){
        return mVideoHeight;
    }
    public double getVideoAspect() { return mVideoAspect; }
    public void onVideoSizeChanged(IMediaPlayer mp, int width, int height) {
        if (mp != mMediaPlayer || mPlaybackEnding) return;
        boolean waitingForSize = mCurrentState == STATE_REFRESH_PREPARED
                && (mVideoWidth <= 0 || mVideoHeight <= 0);
        mVideoWidth = width;
        mVideoHeight = height;
        if (log.isDebugEnabled()) log.debug("CONFIG OnVideoSizeChanged: {}x{}", mVideoWidth, mVideoHeight);
        mSurfaceController.setVideoSize(mVideoWidth, mVideoHeight, mVideoAspect);
        if (mEffectRenderer != null)
                mEffectRenderer.setVideoSize(mVideoWidth, mVideoHeight, mVideoAspect);
        if (waitingForSize && width > 0 && height > 0) {
            mHandler.removeCallbacks(mPreparedAsync);
            mHandler.post(mPreparedAsync);
        }
    }

    public void onVideoAspectChanged(IMediaPlayer mp, double aspect) {
        if (mp != mMediaPlayer) return;
        mVideoAspect = aspect;
        if (log.isDebugEnabled()) log.debug("CONFIG OnVideoAspectChanged: {}", mVideoAspect);
        mSurfaceController.setVideoSize(mVideoWidth, mVideoHeight, mVideoAspect);
        if (mEffectRenderer != null)
                mEffectRenderer.setVideoSize(mVideoWidth, mVideoHeight, mVideoAspect);
    }

    public void onSeekComplete(IMediaPlayer mp) {
        if (mp != mMediaPlayer) return;
        if (log.isDebugEnabled()) log.debug("onSeekComplete");
        if (mPlayerListener != null) {
            mPlayerListener.onSeekComplete();
        }
    }

    public void onAllSeekComplete(IMediaPlayer mp) {
        if (mp != mMediaPlayer) return;
        mIsBusy = false;
        if (mUpdateMetadata) {
            if (log.isDebugEnabled()) log.debug("onAllSeekComplete: mUpdateMetadata = true -> handleMetadata");
            handleMetadata(mp);
            mUpdateMetadata = false;
        } else {
            if (log.isDebugEnabled()) log.debug("onAllSeekComplete: mUpdateMetadata = false");
        }
        if (mPlayerListener != null) {
            mPlayerListener.onAllSeekComplete();
        }
    }

    public void onRelativePositionUpdate(IMediaPlayer mp, int permil) {
        if (mp != mMediaPlayer) return;
        mRelativePosition = permil;
    }

    public boolean onInfo(IMediaPlayer mp, int what, int extra) {
        if (mp != mMediaPlayer) return true;
        if (log.isDebugEnabled()) log.debug("onInfo: {} {}", what, extra);
        switch(what) {
        case IMediaPlayer.MEDIA_INFO_AUDIO_OUTPUT_COMPRESSED:
            int maxDelay = extra == 0 ? Integer.MAX_VALUE : (extra > 1 ? extra : 0);
            if (mMaxPositiveAudioDelay != null && mMaxPositiveAudioDelay == maxDelay) return true;
            int previousMax = getMaxPositiveAudioDelay();
            mMaxPositiveAudioDelay = maxDelay;
            updateFilmSpeed();
            if (mResumeCtx.mAvDelay < 0 && isInPlaybackState()) {
                mp.setAvDelay(effectiveAvDelay(mResumeCtx.mAvDelay));
            }
            if (mPlayerListener != null && previousMax != maxDelay) {
                mPlayerListener.onAudioDelayLimitChanged();
            }
            return true;
        case IMediaPlayer.MEDIA_INFO_METADATA_UPDATE:
            if (mIsBusy) {
                if (log.isDebugEnabled()) log.debug("onInfo: mIsBusy set mUpdateMetadata = true");
                mUpdateMetadata = true;
            } else {
                if (log.isDebugEnabled()) log.debug("onInfo: handleMetadata");
                handleMetadata(mp);
            }
            return true;
        case IMediaPlayer.MEDIA_INFO_AUDIO_SPEED_APPLIED:
            float appliedSpeed = extra / 1000.0f;
            if (mFilmSpeedUsed) {
                // Acknowledgements describe the effective speed. Keep the picker
                // and its saved preset in units relative to the film's base rate.
                float effective = effectivePlaybackSpeed();
                setFilmSpeedConfirmed(effective != mResumeCtx.mAvSpeed
                        && extra == Math.round(effective * 1000));
                if (mFilmSpeedFactor != 1f || extra != Math.round(mResumeCtx.mAvSpeed * 1000)) return true;
                mFilmSpeedUsed = false; // Native has restored the unadjusted user speed.
            }
            if (log.isDebugEnabled()) log.debug("onInfo: audio speed applied {}", appliedSpeed);
            if (mPlayerListener != null) {
                mPlayerListener.onAudioSpeedApplied(appliedSpeed);
            }
            return true;
        case IMediaPlayer.MEDIA_INFO_AUDIO_TRACK_APPLIED:
        case IMediaPlayer.MEDIA_INFO_AUDIO_TRACK_FAILED:
            if (mPlayerListener != null) {
                mPlayerListener.onAudioTrackSelectionCompleted(extra,
                        what == IMediaPlayer.MEDIA_INFO_AUDIO_TRACK_APPLIED);
            }
            return true;
        case IMediaPlayer.MEDIA_INFO_SUBTITLE_TRACK_APPLIED:
        case IMediaPlayer.MEDIA_INFO_SUBTITLE_TRACK_FAILED:
            if (mPlayerListener != null) {
                mPlayerListener.onSubtitleTrackSelectionCompleted(extra,
                        what == IMediaPlayer.MEDIA_INFO_SUBTITLE_TRACK_APPLIED);
            }
            return true;
        default:
            return false;
        }
    }

    public boolean onError(IMediaPlayer mp, int errorCode, int errorQualCode, String msg) {
        if (mp != mMediaPlayer) return true;
        log.warn("onError: Error: {},{}", errorCode, errorQualCode);
        mCurrentState = STATE_ERROR;
        mTargetState = STATE_ERROR;

        if (mp != null) {
            if (log.isDebugEnabled()) log.debug("onError: handleMetadata");
            handleMetadata(mp);
        }
        //save "exist" state, may be useful later
        mLastExistState = mMediaPlayer!=null?mMediaPlayer.doesCurrentFileExists():-1;
        stopPlayback();
        /* If an error handler has been supplied, use it and finish. */
        if (mPlayerListener != null) {
            return mPlayerListener.onError(errorCode, errorQualCode, msg);
        } else {
            return false;
        }
    }

    public void onBufferingUpdate(IMediaPlayer mp, int percent) {
        if (mp != mMediaPlayer) return;
        mBufferPosition = percent * 10;
        if (mPlayerListener != null) {
            mPlayerListener.onBufferingUpdate(percent);
        }
    }

    public void setListener(Listener listener) {
        mPlayerListener = listener;
    }

    public interface Listener {
        void onPrepared();
        void onCompletion();
        boolean onError( int errorCode, int errorQualCode, String msg);
        void onSeekStart(int pos);
        void onSeekComplete();
        void onAllSeekComplete();
        void onPlay(int state);
        void onPause(int state);
        void onOSDUpdate();
        void onVideoMetadataUpdated(VideoMetadata vMetadata);
        void onAudioMetadataUpdated(VideoMetadata vMetadata, int currentAudio);
        void onSubtitleMetadataUpdated(VideoMetadata vMetadata, int currentSubtitle);
        void onBufferingUpdate(int percent);
        /** The qualities and audio languages an adaptive stream offers; null when not reported. */
        default void onStreamChoicesUpdated(List<StreamChoices.Quality> qualities,
                                            List<StreamChoices.Audio> audio) {}
        default void onAudioSpeedApplied(float speed) {}
        default void onAudioDelayLimitChanged() {}
        default void onAudioTrackSelectionCompleted(int track, boolean success) {}
        default void onSubtitleTrackSelectionCompleted(int track, boolean success) {}
    }

    public void finishActivity() {
        if(mContext instanceof PlayerActivity) ((PlayerActivity)mContext).finish();
    }

    public String getSupportedRefreshRates() {
        if (mWindow == null) return "";
        View view = mWindow.getDecorView();
        if (view == null) return "";
        Display display = view.getDisplay();
        if (display == null) return "";
        StringBuilder refreshRates = new StringBuilder();

        Display.Mode currentMode = display.getMode();
        if (currentMode == null) return "";
        Display.Mode[] supportedModes = display.getSupportedModes();
        if (supportedModes == null) return "";
        mCurrentRefreshRate = display.getRefreshRate();
        int currentWidth = currentMode.getPhysicalWidth();
        int currentHeight = currentMode.getPhysicalHeight();
        // Use TreeSet to maintain sorted order
        Set<Float> uniqueRefreshRates = new TreeSet<>();
        for (Display.Mode mode : supportedModes) {
            if (mode.getPhysicalWidth() == currentWidth && mode.getPhysicalHeight() == currentHeight) {
                // round refreshRate to 2 decimal places
                float refreshRate = Math.round(mode.getRefreshRate() * 100.0f) / 100.0f;
                uniqueRefreshRates.add(refreshRate);
            }
        }
        // Build the refresh rates string
        for (Float rate : uniqueRefreshRates) {
            refreshRates.append(rate).append("Hz, ");
        }
        // Remove trailing ", " in refreshRates and put the result into parenthesis i.e. ( at start and ) at end
        if (refreshRates.length() > 0) {
            refreshRates.setLength(refreshRates.length() - 2);
            refreshRates.insert(0, "(");
            refreshRates.append(")");
        }
        return refreshRates.toString();
    }


    public static String getRefreshRate() {
        return Math.round(mCurrentRefreshRate * 100.0f) / 100.0f + "Hz";
    }

    public static String getFps() {
        return Math.round(mCurrentFps * 100.0f) / 100.0f + "fps";
    }

    @SuppressWarnings("deprecation") // HdrCapabilities.getSupportedHdrTypes() deprecated API 34; Display.Mode.getSupportedHdrTypes() (API 30) is the replacement but this path covers API 24-29
    private void setHdrCapabilities() {
        resetHdrCapabilities();
        if (mWindow != null) {

            View v = mWindow.getDecorView();
            Display d = v != null ? v.getDisplay() : null;

            if (Build.VERSION.SDK_INT >= 24 && d != null) { // HDR capability check

                if (Build.VERSION.SDK_INT >= 26 && d.isHdr()) if (log.isDebugEnabled()) log.debug("CONFIG HDR display detected");

                Display.HdrCapabilities hdrCapabilities = d.getHdrCapabilities();
                if (hdrCapabilities != null) {
                    int[] hdrSupportedTypes = hdrCapabilities.getSupportedHdrTypes();
                    if (hdrSupportedTypes != null) {
                        for (int hdrSupportedType : hdrSupportedTypes) {
                            switch (hdrSupportedType) {
                                case Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION:
                                    if (log.isDebugEnabled()) log.debug("CONFIG HDR dolby vision supported");
                                    displaySupportsDoVi(true);
                                    break;
                                case Display.HdrCapabilities.HDR_TYPE_HDR10:
                                    if (log.isDebugEnabled()) log.debug("CONFIG HDR10 supported");
                                    displaySupportsHdr10(true);
                                    break;
                                case Display.HdrCapabilities.HDR_TYPE_HLG:
                                    if (log.isDebugEnabled()) log.debug("CONFIG HDR HLG supported");
                                    displaySupportsHdrHLG(true);
                                    break;
                                case Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS:
                                    if (log.isDebugEnabled()) log.debug("CONFIG HDR10+ supported");
                                    displaySupportsHdr10Plus(true);
                                    break;
                            }
                        }
                    }
                }
            } else {
                displaySupportsDoVi(false);
                displaySupportsHdr10(false);
                displaySupportsHdrHLG(false);
                displaySupportsHdr10Plus(false);
            }
            if (Build.VERSION.SDK_INT >= 26) {
                mWindow.setColorMode(ActivityInfo.COLOR_MODE_HDR);
                if (log.isDebugEnabled()) log.debug("CONFIG setColorMode COLOR_MODE_HDR requested");
            }
        } else {
            displaySupportsDoVi(false);
            displaySupportsHdr10(false);
            displaySupportsHdrHLG(false);
            displaySupportsHdr10Plus(false);
        }
    }

    public static String getHdr(Context context) { // only works with API34...
        Window window = sPlayer == null ? null : sPlayer.mWindow;
        if (window == null || Build.VERSION.SDK_INT < 34) {
            return "";
        }
        View v = window.getDecorView();
        if (v == null) {
            return "";
        }
        Display d = v.getDisplay();
        if (d == null) {
            return "";
        }
        Display.Mode currentMode = d.getMode();
        if (currentMode == null) {
            return "";
        }
        int[] hdrSupportedTypes = currentMode.getSupportedHdrTypes();
        if (hdrSupportedTypes == null) {
            return "";
        }
        int hdrBitMask = 0;
        for (int hdrSupportedType : hdrSupportedTypes) {
            switch (hdrSupportedType) {
                case Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION:
                    hdrBitMask |= 8;
                    break;
                case Display.HdrCapabilities.HDR_TYPE_HDR10:
                    hdrBitMask |= 1;
                    break;
                case Display.HdrCapabilities.HDR_TYPE_HLG:
                    hdrBitMask |= 2;
                    break;
                case Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS:
                    hdrBitMask |= 4;
                    break;
            }
        }
        return getHdrScreenCapabilities(context, hdrBitMask);
    }

    public int getSurfaceControllerHeight() {
        if (mSurfaceController == null) return 0;
        return mSurfaceController.getViewHeight();
    }
    public int getSurfaceControllerWidth() {
        if (mSurfaceController == null) return 0;
        return mSurfaceController.getViewWidth();
    }
    public boolean isFloatingPlayer() { return mContext instanceof FloatingPlayerService; }

}
