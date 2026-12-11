// Copyright 2017 Archos SA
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

import com.archos.mediacenter.video.R;

import com.archos.medialib.IMediaPlayer;

import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SurfaceController {

    private static final Logger log = LoggerFactory.getLogger(SurfaceController.class);

    private boolean mEffectEnable = false;

    public void setAlpha(float i) {
        mView.setAlpha(i);
    }

    public class VideoFormat {
        public static final int ORIGINAL = 0;
        // "Fullscreen": fills the screen keeping the aspect ratio, one axis cropped (no stretch).
        // Values are stored in the preferences and per-video entries: never renumber them.
        public static final int FILL = 1;
        // "Stretched": the picture is forced to the screen box, distorted.
        public static final int STRETCH = 2;
        public static final int FORCE43 = 3;
        public static final int FORCE169 = 4;
        public static final int FORCE185 = 5;
        public static final int FORCE239 = 6;
        public static final int AUTO = 7;
        
        public static final double VIDEO_FORMAT_AUTO_THRES = 0.7;

        private final int[] mode = {ORIGINAL, FILL, STRETCH, FORCE43, FORCE169, FORCE185, FORCE239, AUTO};
        private final int max;
        private int idx;
        public VideoFormat(int max) {
            this.max = max;
            this.idx = 0;
        }

        private int getFmt() {
            return mode[idx];
        }
        private void setFmt(int fmt) {
            for (int i = 0; i < max; ++i) {
                if (mode[i] == fmt) {
                    idx = i;
                    return;
                }
            }
            idx = 0;
        }
        private int switchFmt() {
            idx = (idx + 1) % max;
            return mode[idx];
        }

        private int getNextFmt() {
            return mode[(idx + 1) % max];
        }
        public int getMax(){
            return max;
        }
    }
    public interface Listener {
        void onSwitchVideoFormat(int fmt, int autoFmt);
        // Any zoom change (pinch, dialog, reset on a new video), not the silent reset done by a
        // format change, which onSwitchVideoFormat() already reports.
        void onZoomChanged(int zoomPercent);
    }

    private View mView;
    private SurfaceView mSurfaceView = null;
    private TextureView mEffectView = null;
    private TextureView mSubtitleView = null; // NEW: The OpenGL Subtitle Layer
    private IMediaPlayer mMediaPlayer = null;
    private SurfaceController.Listener      mSurfaceListener;
    private int         mLcdWidth = 0;
    private int         mLcdHeight = 0;
    private boolean     mHdmiPlugged = false;
    private int         mHdmiWidth = 0;
    private int         mHdmiHeight = 0;
    private int         mVideoWidth = 0;
    private int         mVideoHeight = 0;
    private double      mVideoAspect = 1.0f;
    private VideoFormat mVideoFormat = new VideoFormat(7);
    private VideoFormat mAutoVideoFormat = new VideoFormat(8);
    // Manual zoom, applied proportionally on top of the selected video format, in percent of the
    // box that format produces (100 = untouched). The shape comes from the format: e.g. a 2.39 film
    // letterboxed inside a 16:9 frame fills a 16:9 screen without cropping the sides with 4:3 and
    // a 134% zoom. The box may exceed the screen: it stays centered and the overflow is cropped,
    // the subtitle canvas being clipped to the visible area (see SurfaceGeometry.calculate()).
    public static final int ZOOM_MIN_PERCENT = 50;
    public static final int ZOOM_MAX_PERCENT = 200;
    public static final int ZOOM_DEFAULT_PERCENT = 100;
    private int         mZoomPercent = ZOOM_DEFAULT_PERCENT;
    // Width and height stretch, in percent, applied after the zoom (same range, 100 = none). The
    // only controls that change the picture shape on purpose: zoom + height 134% (width 100%)
    // removes the bars of a 2.39 film baked into a 16:9 frame without cropping its sides, at the
    // cost of a taller picture. The zoom itself never distorts. Reset with the zoom.
    private int         mStretchWidthPercent = ZOOM_DEFAULT_PERCENT;
    private int         mStretchHeightPercent = ZOOM_DEFAULT_PERCENT;
    private int         mSurfaceWidth = 0;
    private int         mSurfaceHeight = 0;
    // Fullscreen (FILL) prediction: the video is wider than the screen, so Fullscreen fills
    // the height (sides cropped, ↕ icon) instead of the width (↔ icon). Read by the format icon.
    public boolean willStretchY;
    private int mEffectMode = VideoEffect.getDefaultMode();
    private int mEffectType = VideoEffect.getDefaultType();

    // --- Subtitle surface sizing ---
    // Three genuine categories (see PlayerActivity.updateSubtitleLayoutMode() for how the
    // active track maps to one of these: SubtitleManager.getLayoutCategory() derives it from the
    // native-provided track kind). mSubtitleView's sizing itself no longer branches on category
    // (see mUseSubMargins below).
    public static final int SUBTITLE_CATEGORY_PLAIN_TEXT = 0; // SRT/VTT
    public static final int SUBTITLE_CATEGORY_ASS         = 1; // embedded/external ASS/SSA
    public static final int SUBTITLE_CATEGORY_GFX         = 2; // VobSub .idx/.sub, PGS

    private int mSubtitleCategory = SUBTITLE_CATEGORY_PLAIN_TEXT;
    // User preference (pref_play_subtitle_use_margins_key): when true, ALL subtitle categories
    // -- plain text, ASS/SSA, and GFX alike -- are allowed to use top/bottom letterbox bars
    // (mpv's sub-use-margins equivalent). Left/right bars are NEVER used regardless of this
    // flag -- see SurfaceGeometry.calculate() for the canvas sizing. For ASS this also
    // requires a matching native-side change (sub_engine_open_track() in sub_engine.c) so
    // libass's own frame-size call reflects the same expanded canvas Java is now handing it.
    private boolean mUseSubMargins = true;

    private int mCutoutLeft = 0;
    private int mCutoutTop = 0;
    private int mCutoutRight = 0;
    private int mCutoutBottom = 0;
    private int mMarginLeft = 0;
    private int mMarginTop = 0;
    // Cached from updateSurface()'s last run -- see getVideoBoxTop() below.
    private int mVideoBoxTop = 0;
    private int mVideoBoxLeft = 0;
    private boolean mProjectorMode;
    private int mTopCropCanvasHeight;
    private boolean mOriginalFourThree;
    private boolean mCutoutBugToasted = false;
    public boolean mFullScreenWithCutout = false;
    public boolean mCutBothSidesX = false;

    /**
     * Reports where the video's own on-screen box sits within the subtitle canvas,
     * whenever updateSurface() recomputes it (rotation, use_sub_margins toggling, a new
     * video's aspect ratio changing the letterbox/pillarbox amount). Mirrors the existing
     * TextureView.SurfaceTextureListener-based callback pattern used for
     * setSubtitleTextureCallback() above, just for this one extra piece of geometry that
     * Android's own TextureView lifecycle doesn't carry.
     */
    public interface VideoBoxListener {
        void onVideoBoxChanged(int x, int y, int w, int h, int topCropCanvasHeight, boolean originalFourThree);
    }
    private VideoBoxListener mVideoBoxListener;
    public void setVideoBoxListener(VideoBoxListener listener) {
        mVideoBoxListener = listener;
        // Mirror setTextureCallback()/setSubtitleTextureCallback() above: if updateSurface()
        // has already run at least once, replay the box it last computed immediately instead
        // of leaving this listener to find out only on the NEXT geometry event -- which may be
        // a long time from now (nothing else about the layout has to change) or, on the native
        // side, may leave the engine's video_box_* sitting at its zeroed/invalidated fallback
        // (see sub_engine_attach_surface()'s doc comment in sub_engine.c) for that entire
        // window. mSurfaceWidth is 0 until updateSurface() sets it at the same point it fires
        // onVideoBoxChanged() below, so it's a reliable "is there anything real to replay yet"
        // check.
        if (listener != null && mSurfaceWidth > 0) {
            listener.onVideoBoxChanged(getVideoBoxLeft(), getVideoBoxTop(), mSurfaceWidth, mSurfaceHeight, mTopCropCanvasHeight, mOriginalFourThree);
        }
    }

    public SurfaceController(View rootView) {
        ViewGroup mLp = (ViewGroup)rootView;
 
        mEffectView =  (TextureView) mLp.findViewById(R.id.gl_surface_view);
        mSurfaceView =  (SurfaceView) mLp.findViewById(R.id.surface_view);
        mSubtitleView = (TextureView) mLp.findViewById(R.id.gl_subtitle_view); // NEW
        // --- NATIVE OPENGL UPGRADE FIX ---
        // CRITICAL: TextureViews are opaque by default! If we don't set this to false,
        // Android thinks this view is a solid black box, optimizes out the 3D video
        // underneath it, and causes the hardware MediaCodec to stall and crash!
        if (mSubtitleView != null) {
            mSubtitleView.setOpaque(false);
        }
        if (mEffectEnable) {
            mView = mEffectView;
            mSurfaceView.setVisibility(View.GONE);
         } else {
             mView = mSurfaceView;
             mEffectView.setVisibility(View.GONE);
        }
    }
  
    public void setGLSupportEnabled(boolean enable){
        if (log.isDebugEnabled()) log.debug("setGLSupportEnabled: {}", enable);
        if (mEffectEnable == enable) return;
        mView.setVisibility(View.GONE);
        if (enable) {
            //Need openGL, let's use TextureView
            mView = mEffectView;
        } else {
            //Do not need openGL, let's use SurfaceView
            mView = mSurfaceView;
        }
        mView.setVisibility(View.VISIBLE);
        mEffectEnable = enable;
        updateSurface();
    }
    synchronized public void setMediaPlayer(IMediaPlayer player) {
        mMediaPlayer = player;
        updateSurface();
    }

    public void setSurfaceCallback(SurfaceHolder.Callback callback) {
        if (mSurfaceView != null) {
            SurfaceHolder holder = mSurfaceView.getHolder();
            holder.addCallback(callback);
            if (mView == mSurfaceView && holder.getSurface().isValid())
                callback.surfaceCreated(holder);
        }
    }
    
    public void clearCallbacks(SurfaceHolder.Callback surface, TextureView.SurfaceTextureListener texture) {
        if (mSurfaceView != null) mSurfaceView.getHolder().removeCallback(surface);
        if (mEffectView != null && mEffectView.getSurfaceTextureListener() == texture)
            mEffectView.setSurfaceTextureListener(null);
    }

    public boolean supportOpenGLVideoEffect() {
        if (log.isDebugEnabled()) log.debug("supportOpenGLVideoEffect: {}", (mEffectView == mView) && (VideoEffect.openGLRequested(mEffectType)));
        return (mEffectView == mView) && (VideoEffect.openGLRequested(mEffectType));
    }

    public void setTextureCallback(TextureView.SurfaceTextureListener callback) {
        if (mEffectView != null) {
            mEffectView.setSurfaceTextureListener(callback);
            if (mView == mEffectView && mEffectView.isAvailable())
                callback.onSurfaceTextureAvailable(mEffectView.getSurfaceTexture(),
                        mEffectView.getWidth(), mEffectView.getHeight());
        }
    }

    public void setSubtitleTextureCallback(TextureView.SurfaceTextureListener callback) {
        if (mSubtitleView != null) {
            mSubtitleView.setSurfaceTextureListener(callback);
            if (callback != null && mSubtitleView.isAvailable()) {
                callback.onSurfaceTextureAvailable(mSubtitleView.getSurfaceTexture(),
                    mSubtitleView.getWidth(), mSubtitleView.getHeight());
            }
        }
    }

    public int getSubtitleViewWidth() { return mSubtitleView != null ? mSubtitleView.getWidth() : 0; }
    public int getSubtitleViewHeight() { return mSubtitleView != null ? mSubtitleView.getHeight() : 0; }

    public void setHdmiPlugged(boolean plugged, int hdmiWidth, int hdmiHeight) {
        if (log.isDebugEnabled()) log.debug("setHdmiPlugged: plugged={}, hdmi=({},{})", plugged, hdmiWidth, hdmiHeight);
        if (plugged != mHdmiPlugged || (plugged && (mHdmiWidth != hdmiWidth || mHdmiHeight != hdmiHeight))) {
            mHdmiPlugged = plugged;
            mHdmiWidth = hdmiWidth;
            mHdmiHeight = hdmiHeight;
            updateSurface();
        }
    }

    public void setScreenSize(int lcdWidth, int lcdHeight) {
        mLcdWidth = lcdWidth;
        mLcdHeight = lcdHeight;
        updateSurface();
    }

    public void setCutoutMetrics(int cutoutLeft, int cutoutTop, int cutoutRight, int cutoutBottom) {
        if (mCutoutLeft != cutoutLeft || mCutoutTop != cutoutTop || mCutoutRight != cutoutRight || mCutoutBottom != cutoutBottom) {
            mCutoutLeft = cutoutLeft;
            mCutoutTop = cutoutTop;
            mCutoutRight = cutoutRight;
            mCutoutBottom = cutoutBottom;
            updateSurface();
        }
    }

    public void setVideoSize(int videoWidth, int videoHeight, double aspect) {
        if (mVideoWidth != videoWidth || mVideoHeight != videoHeight || mVideoAspect != aspect) {
            mVideoWidth = videoWidth;
            mVideoHeight = videoHeight;
            mVideoAspect = aspect;
            updateSurface();
        }
    }

    public void setListener(SurfaceController.Listener listener) {
        mSurfaceListener = listener;
    }

    /**
     * Called whenever the active subtitle track's category becomes known or changes (see
     * PlayerActivity.updateSubtitleLayoutMode()), and whenever the use-margins preference
     * changes, so updateSurface() can size mSubtitleView appropriately:
     *   - useMargins=true  : full video width, extended into top/bottom letterbox bars only
     *     (never left/right), regardless of category (plain text, ASS, or GFX alike).
     *   - useMargins=false : tethered exactly to the video's own on-screen box, same as the
     *     video view itself.
     * category is still recorded (it comes from SubtitleManager.getLayoutCategory()) even
     * though it no longer affects sizing here.
     * Triggers an immediate relayout if either value actually changed and a video is already
     * laid out.
     */
    public void setSubtitleLayoutMode(int category, boolean useMargins) {
        if (mSubtitleCategory == category && mUseSubMargins == useMargins) return;
        mSubtitleCategory = category;
        mUseSubMargins = useMargins;
        updateSurface();
    }

    public int getMax(){
        return getVideoFormat().getMax();
    }
    public int getCurrentFormat(){
        if (log.isDebugEnabled()) log.debug("getCurrentFormat: {}", getVideoFormat().getFmt());
        return getVideoFormat().getFmt();
    }
    private VideoFormat getVideoFormat() {
        if (!mHdmiPlugged && ((mVideoWidth / (double) mVideoHeight) - (mLcdWidth / (double) mLcdHeight) > VideoFormat.VIDEO_FORMAT_AUTO_THRES)) {
            // on special screen sizes that are closer to 4:3 then enable the "optimized" aspect ratio
            if (log.isDebugEnabled()) log.debug("getVideoFormat: return mAutoVideoFormat");
            return mAutoVideoFormat;
        } else {
            if (log.isDebugEnabled()) log.debug("getVideoFormat: return mVideoFormat");
            return mVideoFormat;
        }
    }

    public void switchVideoFormat() {
        if (log.isDebugEnabled()) log.debug("switchVideoFormat");
        // While zoomed or stretched, the first press of the format button (or F/green key) only
        // cancels the zoom and stretch and keeps the current format, so the badged icon returns
        // to the plain format instead of jumping to the next one. Reported as a format change so
        // the format OSD, indicators and per-video entry follow.
        if (!isPictureAdjusted()) getVideoFormat().switchFmt();
        resetZoomOnFormatChange();
        updateSurface();
        if (mSurfaceListener != null) {
            mSurfaceListener.onSwitchVideoFormat(mVideoFormat.getFmt(), mAutoVideoFormat.getFmt());
        }
    }
    public void setVideoFormat(int fmt) {
        if (log.isDebugEnabled()) log.debug("setVideoFormat fmt={}", fmt);
        getVideoFormat().setFmt(fmt);
        resetZoomOnFormatChange();
        updateSurface();
        if (mSurfaceListener != null) {
            mSurfaceListener.onSwitchVideoFormat(mVideoFormat.getFmt(), mAutoVideoFormat.getFmt());
        }
    }
    public void setVideoFormat(int fmt, int autoFmt) {
        if (log.isDebugEnabled()) log.debug("setVideoFormat fmt={}, autoFmt={}", fmt, autoFmt);
        mVideoFormat.setFmt(fmt);
        mAutoVideoFormat.setFmt(autoFmt);
        updateSurface();
    }

    public int getNextVideoFormat() {
        return getVideoFormat().getNextFmt();
    }

    public int getCurrentVideoFormat() {
        return getVideoFormat().getFmt();
    }

    /**
     * Sets the manual zoom, in percent of the current format's box, clamped to
     * [ZOOM_MIN_PERCENT, ZOOM_MAX_PERCENT]. Relayouts only when the value changes.
     */
    public void setZoomPercent(int zoom) {
        zoom = Math.max(ZOOM_MIN_PERCENT, Math.min(ZOOM_MAX_PERCENT, zoom));
        if (zoom == mZoomPercent) return;
        if (log.isDebugEnabled()) log.debug("setZoomPercent: {} -> {}", mZoomPercent, zoom);
        mZoomPercent = zoom;
        updateSurface();
        if (mSurfaceListener != null) mSurfaceListener.onZoomChanged(mZoomPercent);
    }

    public int getZoomPercent() { return mZoomPercent; }

    private static int clampPercent(int percent) {
        return Math.max(ZOOM_MIN_PERCENT, Math.min(ZOOM_MAX_PERCENT, percent));
    }

    /** Sets the width and height stretch (see mStretchWidthPercent), clamped like the zoom. */
    public void setStretchPercent(int widthPercent, int heightPercent) {
        widthPercent = clampPercent(widthPercent);
        heightPercent = clampPercent(heightPercent);
        if (widthPercent == mStretchWidthPercent && heightPercent == mStretchHeightPercent) return;
        if (log.isDebugEnabled()) log.debug("setStretchPercent: {}x{} -> {}x{}", mStretchWidthPercent, mStretchHeightPercent, widthPercent, heightPercent);
        mStretchWidthPercent = widthPercent;
        mStretchHeightPercent = heightPercent;
        updateSurface();
        if (mSurfaceListener != null) mSurfaceListener.onZoomChanged(mZoomPercent);
    }

    public int getStretchWidthPercent() { return mStretchWidthPercent; }
    public int getStretchHeightPercent() { return mStretchHeightPercent; }

    /** True when the zoom or a stretch differs from 100%. */
    public boolean isPictureAdjusted() {
        return mZoomPercent != ZOOM_DEFAULT_PERCENT || mStretchWidthPercent != ZOOM_DEFAULT_PERCENT
                || mStretchHeightPercent != ZOOM_DEFAULT_PERCENT;
    }

    /** Zoom and both stretches back to 100% (dialog Reset, Alt+Backspace). */
    public void resetPictureSize() {
        if (!isPictureAdjusted()) return;
        resetZoomOnFormatChange();
        updateSurface();
        if (mSurfaceListener != null) mSurfaceListener.onZoomChanged(mZoomPercent);
    }

    /**
     * Restores a video's format and zoom (see VideoZoomStore) without reporting a user format
     * change, so the global format preference is left untouched. Always reports onZoomChanged()
     * so the zoom indicators follow the restored state.
     */
    public void restoreVideoState(int fmt, int zoom, int stretchWidth, int stretchHeight) {
        if (log.isDebugEnabled()) log.debug("restoreVideoState: fmt={} zoom={} stretch={}x{}", fmt, zoom, stretchWidth, stretchHeight);
        // Both format sets: the restore runs before the new video's size is known, so the set
        // that getVideoFormat() picks now may not be the one used once the size arrives (e.g. in
        // portrait almost every video uses mAutoVideoFormat). AUTO only exists in
        // mAutoVideoFormat and falls back to ORIGINAL in mVideoFormat.
        mVideoFormat.setFmt(fmt);
        mAutoVideoFormat.setFmt(fmt);
        mZoomPercent = clampPercent(zoom);
        mStretchWidthPercent = clampPercent(stretchWidth);
        mStretchHeightPercent = clampPercent(stretchHeight);
        updateSurface();
        if (mSurfaceListener != null) mSurfaceListener.onZoomChanged(mZoomPercent);
    }

    // Called only from the user-driven format changes (format button, TV Format menu, keyboard),
    // not from setVideoFormat(fmt, autoFmt) which restores the saved format at start: any format
    // change cancels the manual zoom and stretch. Reset without a relayout since the caller
    // relayouts right after.
    private void resetZoomOnFormatChange() {
        mZoomPercent = ZOOM_DEFAULT_PERCENT;
        mStretchWidthPercent = ZOOM_DEFAULT_PERCENT;
        mStretchHeightPercent = ZOOM_DEFAULT_PERCENT;
    }

    public void setEffectMode(int mode) {
        mEffectMode = mode;
        updateSurface();
    }
    
    public void setEffectType(int type) {
        mEffectType = type;
        updateSurface();
    }
    
    public void setProjectorMode(boolean projectorMode) {
        if (mProjectorMode == projectorMode) return;
        mProjectorMode = projectorMode;
        int gravity = projectorMode ? Gravity.TOP | Gravity.CENTER_HORIZONTAL : Gravity.CENTER;
        setSurfaceGravity(mSurfaceView, gravity);
        setSurfaceGravity(mEffectView, gravity);
        if (mSubtitleView != null) setSurfaceGravity(mSubtitleView, gravity);
        updateSurface();
    }

    private static void setSurfaceGravity(View view, int gravity) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        params.gravity = gravity;
        view.setLayoutParams(params);
    }

    synchronized public void updateSurface() {
        if (log.isDebugEnabled()) log.debug("updateSurface");
        if (mMediaPlayer == null) {
            log.warn("updateSurface: mMediaPlayer is null!");
            return;
        }
        int fmt = getVideoFormat().getFmt();
        SurfaceGeometry.Display display = new SurfaceGeometry.Display(mLcdWidth, mLcdHeight,
                mCutoutLeft, mCutoutTop, mCutoutRight, mCutoutBottom, mFullScreenWithCutout,
                mCutBothSidesX, mHdmiPlugged, mHdmiWidth, mHdmiHeight);
        SurfaceGeometry.Picture picture = new SurfaceGeometry.Picture(mVideoWidth, mVideoHeight,
                mVideoAspect, fmt, mZoomPercent, mStretchWidthPercent, mStretchHeightPercent,
                (mEffectMode & VideoEffect.TB_MODE) != 0, (mEffectMode & VideoEffect.SBS_MODE) != 0);
        SurfaceGeometry layout = SurfaceGeometry.calculate(display, picture, mUseSubMargins, mProjectorMode);
        if (layout == null) return;

        if (layout.warnCutout() && !mCutoutBugToasted) {
            Toast.makeText(mView.getContext(), R.string.toast_cutout_aspect_ratio_fix, Toast.LENGTH_SHORT).show();
            mCutoutBugToasted = true;
        }
        willStretchY = layout.fillHeight();
        if (mSurfaceView != null) mSurfaceView.getHolder().setFixedSize(mVideoWidth, mVideoHeight);
        int dcw = layout.videoWidth(), dch = layout.videoHeight();
        mMarginLeft = layout.marginLeft();
        mMarginTop = layout.marginTop();

        ViewGroup.LayoutParams lp = mView.getLayoutParams();
        ViewGroup.LayoutParams subLp = mSubtitleView != null ? mSubtitleView.getLayoutParams() : null; // NEW
        if (lp instanceof ViewGroup.MarginLayoutParams marginParams) {
            if (log.isDebugEnabled()) log.debug("MARC works with MarginLayoutParams");
            lp.width = dcw;
            lp.height = dch;
            // video view is centered on the screen, in order to avoid cutout it needs to be shifted slightly
            marginParams.setMargins(mMarginLeft, mMarginTop, 0, 0);
            mView.setLayoutParams(marginParams);
        } else {
            if (log.isDebugEnabled()) log.debug("MARC works with LayoutParams NO MARGIN");
            lp.width = dcw;
            lp.height = dch;
            mView.setLayoutParams(lp);
        }

        // Keep MATCH_PARENT for an extended subtitle canvas: the measured parent determines
        // its height even during a resize. Its top margin is zero because the native video
        // box already includes the video's cutout offset within that canvas.
        boolean extendVertically = layout.extendVertically();
        int subWidth = layout.subtitleWidth();
        mVideoBoxTop = layout.boxTop();
        mVideoBoxLeft = layout.boxLeft();
        mTopCropCanvasHeight = layout.topCropHeight();

        if (subLp instanceof ViewGroup.MarginLayoutParams subMarginParams) {
            subMarginParams.width = subWidth;
            if (extendVertically) {
                subMarginParams.height = ViewGroup.LayoutParams.MATCH_PARENT;
                subMarginParams.setMargins(mMarginLeft, 0, 0, 0);
            } else {
                subMarginParams.height = layout.subtitleHeight();
                subMarginParams.setMargins(mMarginLeft, mMarginTop, 0, 0);
            }
            mSubtitleView.setLayoutParams(subMarginParams);
        } else if (subLp != null) {
            subLp.width = subWidth;
            subLp.height = extendVertically ? ViewGroup.LayoutParams.MATCH_PARENT
                                            : layout.subtitleHeight();
            mSubtitleView.setLayoutParams(subLp);
        }

        mView.invalidate();
        if (mSubtitleView != null) mSubtitleView.invalidate(); // NEW

        mOriginalFourThree = layout.originalFourThree();
        mSurfaceWidth = dcw;
        mSurfaceHeight = dch;

        // Tell the subtitle engine where the video's own on-screen box sits within the
        // canvas we just laid out above -- needed by libass to keep positioned ASS/SSA
        // (\pos, \move) aligned with the picture. w/h are always dcw/dch.
        // x is 0 unless the canvas was clipped to the visible width (negative then, see
        // getVideoBoxLeft()); y depends on whether the canvas was extended to absorb letterbox
        // bars or clipped to the visible height.
        if (mVideoBoxListener != null) mVideoBoxListener.onVideoBoxChanged(getVideoBoxLeft(), getVideoBoxTop(), dcw, dch, mTopCropCanvasHeight, mOriginalFourThree);

        if (log.isDebugEnabled()) log.debug("CONFIG updateSurface: format={} display={} picture={} layout={}",
                fmt, display, picture, layout);
    }

    public View getView() { return mView; }
    public int getViewWidth() { return mSurfaceWidth; }
    public int getViewHeight() { return mSurfaceHeight; }
    public int getMarginLeft() { return mMarginLeft; }
    public int getMarginTop() { return mMarginTop; }

    /**
     * Video top relative to the subtitle canvas after gravity, clipping and cutout margins.
     * Both views share an origin when tethered. See SurfaceGeometry.calculate() for extended and clipped canvases.
     */
    public int getVideoBoxTop() { return mVideoBoxTop; }

    /**
     * Horizontal counterpart of getVideoBoxTop(). When portrait Fit / Auto clips the canvas
     * to the visible width, the wider video's centered left edge has a negative canvas coordinate.
     */
    public int getVideoBoxLeft() { return mVideoBoxLeft; }
}
