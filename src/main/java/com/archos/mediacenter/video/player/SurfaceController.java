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
    // the subtitle canvas being clipped to the visible area (see clipVertically/clipHorizontally).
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
    // The final picture still has top/bottom bars (dch < dchMax): used by the subtitle canvas.
    // Kept apart from willStretchY, which it used to overwrite, giving Fullscreen a wrong icon.
    private boolean mHasVerticalBars;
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
    // flag -- see updateSurface()'s mSubtitleView sizing block below. For ASS this also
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
        void onVideoBoxChanged(int x, int y, int w, int h);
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
            listener.onVideoBoxChanged(getVideoBoxLeft(), getVideoBoxTop(), mSurfaceWidth, mSurfaceHeight);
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
    
    public void setProjectorMode(boolean projectorMode){
        //Get the layout paramters for the Views.
        FrameLayout.LayoutParams paramsEffect = (FrameLayout.LayoutParams) mEffectView.getLayoutParams();
        FrameLayout.LayoutParams paramsSurface = (FrameLayout.LayoutParams) mSurfaceView.getLayoutParams();

        // Set gravity to top and center horizontally if we are in projector mode.
        paramsEffect.gravity = projectorMode ? Gravity.TOP | Gravity.CENTER_HORIZONTAL : Gravity.CENTER;
        paramsSurface.gravity = projectorMode ? Gravity.TOP | Gravity.CENTER_HORIZONTAL : Gravity.CENTER;

        // Set the new layout parameters
        mSurfaceView.setLayoutParams(paramsSurface);
        mEffectView.setLayoutParams(paramsEffect);
    }
    
    synchronized public void updateSurface() {
        if (log.isDebugEnabled()) log.debug("updateSurface");
        // get screen size
        int dw, dh, vw, vh, fmt, dcw, dch;
        float cropW = 1.0f;
        float cropH = 1.0f;
        
        //Get the Video Size
        vw = mVideoWidth;
        vh = mVideoHeight;

        // calculate aspect ratio
        double sar = (double) vw / (double) vh; // sar = source aspect ratio (video)
        
        //Get the Pixel Aspect Ratio
        double par = mVideoAspect;

        //Get the applied cutout size, since it can be changed on the fly now.
        int cutoutLeft, cutoutTop, cutoutRight, cutoutBottom = 0;
        if (mFullScreenWithCutout) 
            cutoutLeft = cutoutTop = cutoutRight = cutoutBottom = 0;
        else {
            cutoutLeft = mCutoutLeft;
            cutoutTop = mCutoutTop;
            cutoutRight = mCutoutRight;
            cutoutBottom = mCutoutBottom;

            //If we have the Cut both sides option on, apply it now.
            //This doesnt need to be done on Y, X is where the screen rounding kills screen symmetry
            if (mCutBothSidesX)  {
                if (cutoutLeft > 0 && cutoutRight == 0)
                    cutoutRight = cutoutLeft;
                else if (cutoutRight > 0 && cutoutLeft == 0)
                    cutoutLeft = cutoutRight;
            }
        } 

        //Get the Display size, with and wihtout cutout.
        if (mHdmiPlugged) {
            dw = mHdmiWidth;
            dh = mHdmiHeight;
            dcw = dw;
            dch = dh;
        } else {
            dw = mLcdWidth;
            dh = mLcdHeight;
            dcw =  dw - cutoutLeft - cutoutRight;
            dch =  dh - cutoutTop - cutoutBottom;
        }
        // Cutout-adjusted MAX available height, before any format-specific shrink/stretch
        // below -- i.e. what dch would still be if this format produced no vertical bars at
        // all. Compared against dch's FINAL value further down to compute mHasVerticalBars for
        // real (see that comment for why -- item #9). Needs the same HDMI remap dch/dh get
        // below so the later comparison stays in one consistent coordinate space.
        int dchMax = dch;
        // Same, for the width: what dcw would be if this format did not scale past the screen
        // horizontally (portrait Fit / Auto crop scale the video to the full height, so it is wider
        // than the screen and cropped left and right).
        int dcwMax = dcw;

        if (log.isDebugEnabled()) log.debug("CONFIG updateSurface: v=({},{})", vw, vh);

        //Get the Display aspect ratio, with and without cutouts.
        double dar = (double) dw / (double) dh;     // display aspect ratio
        double dcar = (double) dcw / (double) dch;  // display aspect ratio without cutout
        
        //Early exit in case of error or nothing to do (yet)
        if (mMediaPlayer == null) log.warn("updateSurface: mMediaPlayer is null!");
        if (vw <= 0 || vh <= 0 || dcw <= 0 || dch <= 0 || mMediaPlayer == null)
            return;
        
        //Do the Aspect Ratio Override if required.
        fmt = getVideoFormat().getFmt();
        double ar = switch (fmt) {
            case VideoFormat.FORCE43 -> 4f / 3f;
            case VideoFormat.FORCE169 -> 16f / 9f;
            case VideoFormat.FORCE185 -> 1.85f;
            case VideoFormat.FORCE239 -> 2.39f;
            default -> par * sar;
        };

        //Is the FILL doing Y? (also selects the Fullscreen icon, see willStretchY)
        willStretchY = (dcar < ar) ;

        if (log.isDebugEnabled()) log.debug("CONFIG updateSurface: sar={}, ar={}, dar={}, dcar={}", sar, ar, dar, dcar);

        //Apply any Video Format Effects, stretch to the right size.
        switch (fmt) {
            case VideoFormat.ORIGINAL, VideoFormat.FORCE43, VideoFormat.FORCE169, VideoFormat.FORCE185, VideoFormat.FORCE239:
                if (dcar < ar) {
                    //4:3 movie on 16:9 screen or 16:9 movie on portrait screen
                    dch = (int) (dcw/ (ar));
                    if (log.isDebugEnabled()) log.debug("CONFIG updateSurface: VideoFormat.ORIGINAL dcar<ar dch={}", dch);
                } else {
                    //16:9 movie on 4:3 screen
                    cutoutLeft = cutoutTop = cutoutRight = cutoutBottom = 0;
                    dcw = (int) (dch * ar);
                    if (log.isDebugEnabled()) log.debug("CONFIG updateSurface: VideoFormat.ORIGINAL dcar>=ar dcw={}", dcw);
                }
                break;
            case VideoFormat.FILL:
                //Height can go over the screen top, but set width.
                // Now we have a remove black bar in portrait too...
                if (willStretchY) {
                    //THERE IS NO POSSIBLE WAY TO AVOID THE CUTOUT, AND KEEP ASPECT.
                    //NOT KEEPING ASPECT MAKES THIS STRETCH.
                    //I HATE THIS CASE!
                    
                    //I have now made it so that if cutouts are not enabled, this works normally
                    //It also works normally in Portrait, since the problem is a landscape only issue
                    //If cutouts are enabled, you cannot stretch Cinema Vertically on Phone.
                    //If I allowed this, the rules would not be respected and Cutout pref would not be honored.
                     if (dcar < 1 || mFullScreenWithCutout)
                        dcw = (int) (dch * (ar));
                        //cropW = (float) dcar / (float) ar;        //Cropping won't help you! We need a way to not draw the left and r-ecentre, cutting equal left and right. 
                    else {
                        //WE ARE FULLSCREEN, turn Video with Cutouts ON to FIX!
                        if (!mCutoutBugToasted) Toast.makeText(mView.getContext(), R.string.toast_cutout_aspect_ratio_fix, Toast.LENGTH_SHORT).show();
                        mCutoutBugToasted = true;
                    }
                    
                } else
                    //This stops the Fullscreen Video with Cutouts button from moving Video side to side
                    //It doesnt take up the whole width, so we will just set cutouts to 0 and have same postition
                    dch = (int) (dcw / (ar));
                break;
            case VideoFormat.STRETCH: { // display on full screen resolution stretched: keep dcw and dch
                //cropW = 1.0f;
                //cropH = 1.0f;
                //if (log.isDebugEnabled()) log.debug("CONFIG updateSurface: VideoFormat.STRETCH dc=({},{}), crop=({},{})", dcw, dch, cropW, cropH);
                break;
            }
            case VideoFormat.AUTO: {
                //cropW = 1.0f;
                //cropH = 1.0f;
                if (dcar > ar) {
                    dcw = dcw + (((int) (dch * ar)) - dcw) / 2;
                    cropH = (float) dch / (float) (dcw / ar);
                    if (log.isDebugEnabled()) log.debug("CONFIG updateSurface: VideoFormat.AUTO dcar>ar dc=({},{})", dcw, dch);
                } else {
                    dch = dch + (((int) (dcw / ar)) - dch) / 2;
                    cropW = (float) dcw / (float) (dch * ar);
                    if (log.isDebugEnabled()) log.debug("CONFIG updateSurface: VideoFormat.AUTO dcar<=ar dc=({},{})", dcw, dch);
                }
                break;
            }
        }

        // Manual zoom then width/height stretch on top of the format (see mZoomPercent and
        // mStretchWidthPercent). Applied before the 3D doubling and the AUTO crop so both keep
        // scaling the already adjusted box.
        if (isPictureAdjusted()) {
            dcw = (int) ((long) dcw * mZoomPercent * mStretchWidthPercent / 10000);
            dch = (int) ((long) dch * mZoomPercent * mStretchHeightPercent / 10000);
        }

        if (((mEffectMode & VideoEffect.TB_MODE)!=0) && (ar <= 1.5)) dcw *= 2;
        if (((mEffectMode & VideoEffect.SBS_MODE)!=0) && (ar >= 3.0)) dch *= 2;

        if (log.isDebugEnabled()) log.debug("CONFIG updateSurface: setFixedSize({},{})", vw, vh);

        if (mSurfaceView != null) mSurfaceView.getHolder().setFixedSize(vw, vh);

        dcw = Math.round(dcw  / cropW);
        dch = Math.round(dch / cropH);

        if (mHdmiPlugged) {
            /*
             * dcw/dch are expressed in the external display coordinate space because the
             * aspect-ratio calculations above use mHdmiWidth/mHdmiHeight.  mView, however,
             * is still a child of PlayerActivity on the mirrored phone display, whose
             * coordinate space is mLcdWidth/mLcdHeight.  Applying HDMI pixels directly as
             * LayoutParams creates a smaller box whenever both viewports differ (for
             * example 1920x1080 inside 2404x1080 on a Pixel connected to a TV).
             *
             * Map the desired external rectangle back into the local mirrored viewport.
             * Android's display mirroring then maps it to the corresponding rectangle on
             * the HDMI output.  This deliberately affects only HDMI mirroring; the normal
             * phone/tablet path below keeps its existing dimensions unchanged.
             */
            int hdmiLayoutWidth = dcw;
            int hdmiLayoutHeight = dch;
            if (mHdmiWidth > 0 && mHdmiHeight > 0 && mLcdWidth > 0 && mLcdHeight > 0) {
                dcw = mapDimension(hdmiLayoutWidth, mHdmiWidth, mLcdWidth);
                dch = mapDimension(hdmiLayoutHeight, mHdmiHeight, mLcdHeight);
                // dh feeds the mVideoBoxTop calculation below via (dh - dch)/2 -- that formula
                // only makes sense when dh and dch share the same coordinate space. dch was
                // just remapped into LOCAL (mLcdWidth/mLcdHeight) space because mView/
                // mSubtitleView are laid out on the mirrored phone display, not the external
                // one; dh needs the identical remap on the same axis, or (dh - dch) silently
                // mixes HDMI-space pixels with LCD-space pixels and produces a garbage vertical
                // box offset whenever the two displays' resolutions differ. dchMax gets the
                // same treatment so the mHasVerticalBars computation below stays in this same space.
                dh = mapDimension(dh, mHdmiHeight, mLcdHeight);
                dchMax = mapDimension(dchMax, mHdmiHeight, mLcdHeight);
                dcwMax = mapDimension(dcwMax, mHdmiWidth, mLcdWidth);
                if (log.isDebugEnabled()) {
                    log.debug("CONFIG updateSurface: HDMI layout map external=({},{}) viewport=({},{}) -> local=({},{}) viewport=({},{})",
                            hdmiLayoutWidth, hdmiLayoutHeight, mHdmiWidth, mHdmiHeight,
                            dcw, dch, mLcdWidth, mLcdHeight);
                }
            }
        }

        // Compute mHasVerticalBars now that dch has reached its FINAL value (post format-switch,
        // post TB/SBS effect doubling, post crop rounding, post HDMI remap) -- see item #9. The
        // pre-switch value set above (still needed, unchanged, by the FILL case itself --
        // it wants the naive aspect-vs-screen prediction regardless of which format ends up
        // selected) predicts whether bars WOULD exist under a naive aspect-preserving fit; it
        // does NOT reflect what the selected format actually produced -- STRETCH keeps no
        // bars at all, FILL's own true branch removes vertical bars by growing width
        // instead, AUTO partially crops rather than leaving a hard bar. extendVertically
        // (below) needs the real answer: a format that never has bars still gets its subtitle
        // canvas needlessly extended into MATCH_PARENT otherwise, and on a device with a
        // display cutout the (dh - dch) difference that extension is built from would be pure
        // cutout margin, not real bar height, double-counting the cutout offset against
        // mMarginTop.
        mHasVerticalBars = dch < dchMax;

        if (log.isDebugEnabled()) log.debug("CONFIG updateSurface: setLayoutParams({},{})", dcw, dch);

        // margins to avoid cutout
        // When HDMI is plugged, do not apply phone's cutout margins to external display
        mMarginLeft = mHdmiPlugged || mFullScreenWithCutout ? 0 : (int)((cutoutLeft - cutoutRight)/ 2.0f);
        mMarginTop = mHdmiPlugged || mFullScreenWithCutout ? 0 : (int)((cutoutTop - cutoutBottom)/ 2.0f);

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

        // mSubtitleView's sizing depends only on the use-margins preference now -- it applies
        // uniformly to every subtitle category (plain text, ASS/SSA, and GFX alike). The
        // category enum is still tracked (see SubtitleManager.getLayoutCategory()), but it no
        // longer gates whether margins are used.
        //
        //   mUseSubMargins=false: tethered exactly like mView (dcw x dch, same margins) --
        //   clipped to the video's own box, no black-bar usage.
        //
        //   mUseSubMargins=true: WIDTH stays exactly dcw (matches the video view's own width,
        //   same horizontal margin) -- left/right bars are intentionally NEVER used, regardless
        //   of this preference. HEIGHT extends to fill the full available vertical space
        //   (letterbox bars included) ONLY when mHasVerticalBars is true, i.e. only when top/bottom
        //   bars actually exist for this content/screen combination (computed from the final
        //   box every call, so this generalizes correctly across any screen aspect ratio, not
        //   just 16:9). When mHasVerticalBars is false (bars are
        //   left/right instead, or there are none at all), there's nothing vertical to gain, so
        //   it falls back to the same tethered sizing as the non-margins case.
        //
        //   For ASS specifically, expanding the canvas also requires the native side to widen
        //   what it tells libass its frame size is (see sub_engine_open_track() in
        //   sub_engine.c) -- otherwise the track's own PlayResX/PlayResY scale would be computed
        //   against the old, smaller video-only canvas while actually being drawn into the
        //   larger one, distorting text size/position. That native-side change is separate from
        //   this Java layout change; both are needed together.
        boolean extendVertically = mUseSubMargins && mHasVerticalBars;

        // Vertical offset of the video's own on-screen box within the subtitle canvas'
        // own coordinate space, cached for getVideoBoxTop() below.
        //
        // When extended, mSubtitleView is MATCH_PARENT with a 0 top margin, so its top
        // edge sits at parent-relative y=0. mView, however, is only dcw x dch: the
        // FrameLayout's own gravity="center" (see player.xml) centers it within the full
        // dh-tall parent FIRST -- offset (dh - dch) / 2 -- and mMarginTop is then applied
        // ON TOP of that centering, not instead of it. So mView's top edge actually sits
        // at (dh - dch) / 2 + mMarginTop, and that whole amount -- not mMarginTop alone --
        // is the video box's vertical offset within the (0-based) canvas. Using mMarginTop
        // alone silently dropped the (dh - dch) / 2 term, which is exactly half the
        // letterbox bar height being absorbed -- i.e. precisely the common case this
        // mechanism exists for -- pushing GFX (PGS/VobSub) bitmaps up by that amount
        // whenever margins are in use.
        //
        // When NOT extended, mSubtitleView is sized/margined identically to mView (same
        // dcw x dch, same mMarginLeft/mMarginTop), so both get the exact same centering
        // offset and the same margin -- the two cancel out exactly, offset 0.
        mVideoBoxTop = extendVertically ? ((dh - dch) / 2 + mMarginTop) : 0;

        // Opposite case of the letterbox extension above: the video view is TALLER than the
        // screen (e.g. "Fit width" on a 3840x2160 file with baked-in black bars, shown on a
        // 2.2:1 phone: video is scaled to the full width, so its height overflows the screen
        // and is clipped equally at the top and bottom). mView is centered by the parent
        // FrameLayout, and so was mSubtitleView because it was sized identically, so the
        // subtitle canvas overflowed the screen by the same amount: bottom-aligned subtitles,
        // which live in the baked-in bar at the bottom of the video, were laid out below the
        // visible area.
        //
        // Clip the subtitle canvas to the visible area instead (dchMax, same centering and
        // margins as mView) and report the video box as a rectangle that is centered in that
        // canvas and larger than it, i.e. with a negative y. The native side accepts exactly
        // this shape (see ssa_geom_compute() in aos-avos: full-width box covering the canvas)
        // and maps it to negative libass margins, so for text subtitles (SRT/ASS):
        //   - \pos / \move events (signs, typesetting) keep their mapping to the VIDEO and stay
        //     aligned with the picture, and
        //   - ordinary bottom/top-aligned dialogue is laid out against the visible canvas, so it
        //     stays on screen.
        // GFX (PGS/VobSub) bitmaps do not use the box at all: native fits each cue to this visible
        // canvas (uniform scale, kept clear of the controls), so zooming or cropping the picture
        // can neither enlarge them nor push them off screen. 3D (TB/SBS) modes have their own
        // overlay path and are left untouched.
        boolean clipVertically = !extendVertically && dch > dchMax && dchMax > 0
                && (mEffectMode & (VideoEffect.TB_MODE | VideoEffect.SBS_MODE)) == 0;
        if (clipVertically) mVideoBoxTop = (dchMax - dch) / 2;

        // Same thing on the horizontal axis: portrait Fit / Auto scale the video to the full
        // screen height, so it is wider than the screen and cropped left and right. The subtitle
        // canvas is clipped to the visible width and the box is reported centered in it with a
        // negative x (mView and mSubtitleView share the same centering and left margin, so the
        // box's offset inside the canvas is exactly (dcwMax - dcw) / 2). Text subtitles then wrap
        // and center on the visible screen instead of on a canvas wider than it; \pos events
        // stay tied to the video (GFX bitmaps are fitted to the canvas, see above). Can combine with extendVertically (Auto leaves
        // bars on top and bottom as well as cropping the sides).
        boolean clipHorizontally = dcw > dcwMax && dcwMax > 0
                && (mEffectMode & (VideoEffect.TB_MODE | VideoEffect.SBS_MODE)) == 0;
        mVideoBoxLeft = clipHorizontally ? (dcwMax - dcw) / 2 : 0;
        final int subWidth = clipHorizontally ? dcwMax : dcw;

        if (subLp instanceof ViewGroup.MarginLayoutParams subMarginParams) {
            subMarginParams.width = subWidth;
            if (extendVertically) {
                subMarginParams.height = ViewGroup.LayoutParams.MATCH_PARENT;
                subMarginParams.setMargins(mMarginLeft, 0, 0, 0);
            } else {
                subMarginParams.height = clipVertically ? dchMax : dch;
                subMarginParams.setMargins(mMarginLeft, mMarginTop, 0, 0);
            }
            mSubtitleView.setLayoutParams(subMarginParams);
        } else if (subLp != null) {
            subLp.width = subWidth;
            subLp.height = extendVertically ? ViewGroup.LayoutParams.MATCH_PARENT
                                            : (clipVertically ? dchMax : dch);
            mSubtitleView.setLayoutParams(subLp);
        }

        mView.invalidate();
        if (mSubtitleView != null) mSubtitleView.invalidate(); // NEW

        mSurfaceWidth = dcw;
        mSurfaceHeight = dch;

        // Tell the subtitle engine where the video's own on-screen box sits within the
        // canvas we just laid out above -- needed by libass to keep positioned ASS/SSA
        // (\pos, \move) aligned with the picture. PGS/VobSub ignore it. w/h are always dcw/dch.
        // x is 0 unless the canvas was clipped to the visible width (negative then, see
        // getVideoBoxLeft()); y depends on whether the canvas was extended to absorb letterbox
        // bars or clipped to the visible height.
        if (mVideoBoxListener != null) mVideoBoxListener.onVideoBoxChanged(getVideoBoxLeft(), getVideoBoxTop(), dcw, dch);

        if (log.isDebugEnabled()) log.debug("CONFIG updateSurface: ({},{})->({},{}) / formatCrop: ({},{}) / mEffectMode: {}", vw, vh, dcw, dch, cropW, cropH, mEffectMode);
    }

    private static int mapDimension(int dimension, int sourceViewport, int destinationViewport) {
        return (int) Math.round(dimension * (double) destinationViewport / sourceViewport);
    }

    public View getView() { return mView; }
    public int getViewWidth() { return mSurfaceWidth; }
    public int getViewHeight() { return mSurfaceHeight; }
    public int getMarginLeft() { return mMarginLeft; }
    public int getMarginTop() { return mMarginTop; }

    /**
     * Vertical offset of the video's own on-screen box within the subtitle canvas' own
     * coordinate space -- 0 when the canvas is tethered exactly to the video (both get the
     * same centering offset and the same mMarginTop, which cancel out), or
     * (dh - dch) / 2 + mMarginTop when the canvas has been extended to absorb letterbox
     * bars (its own top moved to 0 while the video's top -- centered within the taller
     * parent, then shifted by mMarginTop -- didn't). See the mSubtitleView sizing block
     * above, where this is actually computed/cached. Horizontal offset: see getVideoBoxLeft().
     */
    public int getVideoBoxTop() { return mVideoBoxTop; }

    /**
     * Horizontal counterpart of getVideoBoxTop(): 0 normally, negative ((dcwMax - dcw) / 2) when
     * the video is wider than the screen and the subtitle canvas has been clipped to the visible
     * width (portrait Fit / Auto).
     */
    public int getVideoBoxLeft() { return mVideoBoxLeft; }
}
