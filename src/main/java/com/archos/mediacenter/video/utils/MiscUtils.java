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

package com.archos.mediacenter.video.utils;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.app.UiModeManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Insets;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Region;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.RoundedCorner;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.RelativeLayout;

import androidx.annotation.RequiresApi;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import android.view.WindowMetrics;

import static android.view.RoundedCorner.POSITION_BOTTOM_LEFT;
import static android.view.RoundedCorner.POSITION_BOTTOM_RIGHT;
import static android.view.RoundedCorner.POSITION_TOP_LEFT;
import static android.view.RoundedCorner.POSITION_TOP_RIGHT;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.player.Player;
import com.archos.mediacenter.video.player.PlayerActivity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Iterator;
import java.util.Set;

/**
 * Created by alexandre on 02/06/17.
 */

public class MiscUtils {

    private static final Logger log = LoggerFactory.getLogger(MiscUtils.class);

    public static boolean hasCutout = false;

    private static Handler handler;
    private static final int DELAY_MILLIS_NORMAL = 250; // Delay for applying relayout
    // AUTODIM_TIMEOUT_MS = 2250 in https://cs.android.com/android/platform/superproject/main/+/main:frameworks/base/packages/SystemUI/src/com/android/systemui/navigationbar/views/NavigationBar.java
    private static final int DELAY_MILLIS_GESTURE_NAVIGATION = 2300; // Delay for applying relayout

    private static Runnable relayoutRunnable;

    private static int mCutoutLeft, mCutoutTop, mCutoutRight, mCutoutBottom;
    private static int mCutoutRightBottom = -1;
    // Same for a cutout on the left half (e.g. a punch-hole camera at the top-left in landscape).
    private static int mCutoutLeftBottom = -1;
    private static int mCutoutPathLeft = -1, mCutoutPathRight = -1;
    private static int mCutoutPathCacheWidth = -1, mCutoutPathCacheHeight = -1, mCutoutPathCacheRotation = -1;
    private static int mVideoWidth, mVideoHeight, mVideoAspect;

    public static Handler getHandler() {
        if (handler == null) {
            if (Looper.myLooper() == null) {
                Looper.prepare(); // prepare lopper if necessary
            }
            handler = new Handler(Looper.getMainLooper()); // use main lopper
        }
        return handler;
    }

    public static boolean isGooglePlayServicesAvailable(Context context){
        try {
            PackageInfo packageInfo = context.getPackageManager().getPackageInfo("com.google.android.gms", 0);
            return packageInfo!=null;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public static boolean isOnTV(Context context) {
        return(context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK));
    }

    public static boolean isAndroidTV(Context context) {
        UiModeManager uiModeManager = (UiModeManager) context.getSystemService(Context.UI_MODE_SERVICE);
        // Check if the UiModeManager object is null
        if (uiModeManager != null) {
            return (uiModeManager.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION);
        } else {
            // UiModeManager is not available on this device
            return false;
        }
    }
    
    public static boolean isEmulator() {
        return (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic"))
                || Build.FINGERPRINT.startsWith("generic")
                || Build.FINGERPRINT.startsWith("unknown")
                || Build.HARDWARE.contains("goldfish")
                || Build.HARDWARE.contains("ranchu")
                || Build.MODEL.contains("google_sdk")
                || Build.MODEL.contains("Emulator")
                || Build.MODEL.contains("Android SDK built for x86")
                || Build.MANUFACTURER.contains("Genymotion")
                || Build.PRODUCT.contains("sdk_google")
                || Build.PRODUCT.contains("google_sdk")
                || Build.PRODUCT.contains("sdk")
                || Build.PRODUCT.contains("sdk_x86")
                || Build.PRODUCT.contains("vbox86p")
                || Build.PRODUCT.contains("emulator")
                || Build.PRODUCT.contains("simulator");
    }

    @SuppressWarnings("deprecation") // bundle.get: debug dumping only
    public static void dumpBundle(Bundle bundle, String TAG, Boolean isDebug) {
        if (isDebug) {
            if (bundle != null) {
                Set<String> keys = bundle.keySet();
                Iterator<String> it = keys.iterator();
                log.info(TAG + " bundle dump start");
                while (it.hasNext()) {
                    String key = it.next();
                    log.info(TAG + " [" + key + "=" + bundle.get(key) + "]");
                }
                log.info(TAG + " bundle dump stop");
            }
        }
    }

    public static int dp2Px(int dp) {
        return (int) (dp * Resources.getSystem().getDisplayMetrics().density);
    }

    public static float px2Dp(float px) {
        return px / Resources.getSystem().getDisplayMetrics().density;
    }

    // retrieve activity from context
    public static Activity getActivityFromContext(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                return (Activity) context;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    @SuppressLint({"InternalInsetResource", "DiscouragedApi"})
    public static int getNavigationBarHeight(Context context) {
        int navigationBarHeight = 0;
        Resources resources = context.getResources();
        int resourceIdNavBarHeight = resources.getIdentifier("navigation_bar_height", "dimen", "android");
        // check if navigation bar is displayed because chromeos reports a navigation_bar_height of 84 but there is none displayed
        if (resourceIdNavBarHeight > 0 && hasNavigationBar(resources))
            navigationBarHeight = resources.getDimensionPixelSize(resourceIdNavBarHeight);
        if (log.isDebugEnabled()) log.debug("getNavigationBarHeight: navigationBarHeight={}", navigationBarHeight);
        return navigationBarHeight;
    }

    public static boolean isGestureAreaDisplayed(Context context) {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) {
            WindowManager windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            if (windowManager != null) {
                WindowMetrics windowMetrics = windowManager.getCurrentWindowMetrics();
                Insets insets = windowMetrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemGestures());
                return insets.bottom > 0;
            }
        }
        return false;
    }

    public static int getGestureAreaHeight(Context context) {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) {
            WindowManager windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            if (windowManager != null) {
                WindowMetrics windowMetrics = windowManager.getCurrentWindowMetrics();
                Insets insets = windowMetrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemGestures());
                return insets.bottom;
            }
        }
        return 0;
    }

    public static int getPlayerBarBottomInset(Context context, View rootView,
                                              boolean navigationBarShowing, boolean controlBarShowing,
                                              boolean isNavBarOnBottom, boolean isGestureAreaShowing) {
        int systemBarBottom = 0;
        if (rootView != null) {
            WindowInsets insets = rootView.getRootWindowInsets();
            if (insets != null) {
                setCutoutMetrics(insets, rootView, null);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    systemBarBottom = insets.getInsets(
                            WindowInsets.Type.systemBars() & ~WindowInsets.Type.captionBar()).bottom;
                } else {
                    WindowInsetsCompat insetsCompat = WindowInsetsCompat.toWindowInsetsCompat(insets);
                    systemBarBottom = insetsCompat.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
                }
            }
        }
        int bottom = Math.max(mCutoutBottom, systemBarBottom);
        if (isGestureAreaShowing && controlBarShowing) {
            if (systemBarBottom == 0) {
                bottom = Math.max(bottom, getGestureAreaHeight(context));
            }
        } else if (isNavBarOnBottom && navigationBarShowing) {
            bottom = Math.max(bottom, getNavigationBarHeight(context));
        }
        return bottom;
    }

    @SuppressLint({"InternalInsetResource", "DiscouragedApi"})
    public static int getStatusBarHeight(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowManager windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            if (windowManager != null) {
                WindowMetrics windowMetrics = windowManager.getCurrentWindowMetrics();
                Insets insets = windowMetrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.statusBars());
                if (insets.top > 0) return insets.top;
            }
        }
        int result = 0;
        int resourceId = context.getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resourceId > 0)
            result = context.getResources().getDimensionPixelSize(resourceId);
        return result;
    }

    @SuppressLint("DiscouragedApi")
    private static boolean hasNavigationBar(Resources resources) {
        int navBarId = resources.getIdentifier("config_showNavigationBar", "bool", "android");
        if (log.isDebugEnabled()) log.debug("hasNavigationBar: navBarId={}, hasNavBar={}", navBarId, resources.getBoolean(navBarId));
        return navBarId > 0 && resources.getBoolean(navBarId);
    }

    public static boolean isNavBarAtBottom(Context context) {
        // detect navigation bar orientation https://stackoverflow.com/questions/21057035/detect-android-navigation-bar-orientation
        final boolean isNavAtBottom = (context.getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE)
                || (context.getResources().getConfiguration().smallestScreenWidthDp >= 600);
        if (log.isDebugEnabled()) log.debug("isNavBarAtBottom: NavBarAtBottom={}", isNavAtBottom);
        return isNavAtBottom;
    }

    public static boolean isSystemBarOnBottom(Context mContext) {
        Resources res=mContext.getResources();
        Configuration cfg=res.getConfiguration();
        DisplayMetrics dm=res.getDisplayMetrics();
        boolean canMove=(dm.widthPixels != dm.heightPixels &&
                cfg.smallestScreenWidthDp < 600);
        return(!canMove || dm.widthPixels < dm.heightPixels);
    }

    public static boolean isNavigationBarOnBottom(View rootView, Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Use WindowInsets API for API 30+
            WindowInsets insets = rootView.getRootWindowInsets();
            if (insets != null) {
                Insets navigationBarInsets = insets.getInsets(WindowInsets.Type.navigationBars());
                int bottomInset = navigationBarInsets.bottom;
                int rightInset = navigationBarInsets.right;
                int leftInset = navigationBarInsets.left;

                // Navigation bar is on the bottom if the bottom inset is greater than 0
                return bottomInset > 0;
            }
        } else {
            // Fallback for API < 30
            Resources resources = context.getResources();
            Configuration config = resources.getConfiguration();
            DisplayMetrics dm = resources.getDisplayMetrics();

            // Check if the navigation bar can move (e.g., on phones)
            boolean canMove = (dm.widthPixels != dm.heightPixels && config.smallestScreenWidthDp < 600);

            // Navigation bar is on the bottom if:
            // - It cannot move, or
            // - The screen is in portrait orientation
            return !canMove || dm.widthPixels < dm.heightPixels;
        }

        // Default to true if unable to determine
        return true;
    }

    @SuppressLint("DiscouragedApi")
    public static boolean hasNavBar(Resources resources) {
        int id = resources.getIdentifier("config_showNavigationBar", "bool", "android");
        if (id > 0) return resources.getBoolean(id);
        else return false;
    }

    @SuppressLint({"InternalInsetResource", "DiscouragedApi"})
    public static int getSystemBarHeight(Resources resources) {
        if (!hasNavBar(resources))
            return 0;
        int orientation = resources.getConfiguration().orientation;
        //Only phone between 0-599 has navigationbar can move
        boolean isSmartphone = resources.getConfiguration().smallestScreenWidthDp < 600;
        if (isSmartphone && Configuration.ORIENTATION_LANDSCAPE == orientation) return 0;
        int id = resources
                .getIdentifier(orientation == Configuration.ORIENTATION_PORTRAIT ? "navigation_bar_height" : "navigation_bar_height_landscape", "dimen", "android");
        if (id > 0) return resources.getDimensionPixelSize(id);
        return 0;
    }

    @SuppressLint({"InternalInsetResource", "DiscouragedApi"})
    public static int getSystemBarWidth(Resources resources) {
        if (hasNavBar(resources)) return 0;
        int orientation = resources.getConfiguration().orientation;
        //Only phone between 0-599 has navigationbar can move
        boolean isSmartphone = resources.getConfiguration().smallestScreenWidthDp < 600;
        if (orientation == Configuration.ORIENTATION_LANDSCAPE && isSmartphone) {
            int id = resources.getIdentifier("navigation_bar_width", "dimen", "android");
            if (id > 0) return resources.getDimensionPixelSize(id);
        }
        return 0;
    }

    public static int getActionBarHeight(Context context) {
        int actionBarHeight = 0;
        final TypedArray styledAttributes = context.getTheme().obtainStyledAttributes(
                new int[] { android.R.attr.actionBarSize }
        );
        actionBarHeight = (int) styledAttributes.getDimension(0, 0);
        styledAttributes.recycle();
        return actionBarHeight;
    }

    public static View getActionBarView(Window window) {
        View v = window.getDecorView();
        return v.findViewById(R.id.action_bar_container);
    }

    public static int getRoundCornersRadius(WindowInsets insets) {
        // determine round edges radius
        // needed to shift subs when using left/right top/bottom positions
        int radius = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            final RoundedCorner topRight = insets.getRoundedCorner(POSITION_TOP_RIGHT);
            final int radiusTopRight = (topRight != null ? topRight.getRadius() : 0);
            final RoundedCorner topLeft = insets.getRoundedCorner(POSITION_TOP_LEFT);
            final int radiusTopLeft = (topLeft != null ? topLeft.getRadius() : 0);
            final RoundedCorner bottomRight = insets.getRoundedCorner(POSITION_BOTTOM_RIGHT);
            final int radiusBottomRight = (bottomRight != null ? bottomRight.getRadius() : 0);
            final RoundedCorner bottomLeft = insets.getRoundedCorner(POSITION_BOTTOM_LEFT);
            final int radiusBottomLeft = (bottomLeft != null ? bottomLeft.getRadius() : 0);
            radius = Math.max(Math.max(radiusTopLeft, radiusTopRight), Math.max(radiusBottomLeft, radiusBottomRight));
        }
        return radius;
    }

    // Design principles
    // videoView does not avoid round edges
    // videoView can avoid cutout conditionally resulting in shifting videoView of screen size minus cutout safe insets
    // subtitleTextView avoids round edges to avoid text clipping
    // subtitleTextView and subtitleGfxView are centered in the videoView
    // subtitleTextView a
    // subtitleGfxView has a fixed size and is centered in the videoView and does not avoid round edges to preserve aspect ratio
    // playerControllerView always avoids cutouts and navigation bar or gesture navigation area
    // -> videoViewLeftMargin=cutoutLeft, videoViewRightMargin=cutoutRight, videoViewTopMargin=cutoutTop, videoViewBottomMargin=cutoutBottom
    // -> subViewleftMargin=(cl-cr)/2-max[cl+cr,max(cl,r)+max(cr,r)]/2, subViewRightMargin=(cr-cl)/2+max[cl+cr,max(cl,r)+max(cr,r)]/2, subViewTopMargin=(ct-cb)/2-max[ct+cb,max(ct,r)+max(cb,r)]/2, subViewBottomMargin=(ct-cb)/2+max[ct+cb,max(ct,r)+max(cb,r)]/2
    // In case of subtitleGfxView, it needs to be scaled along with the videoView (surfaceControllerView) that can be larger than the screen size. Thus an additional negative margin needs to be applied to match with virtual screen size
    // Player.sPlayer.getSurfaceControllerWidth(), Player.sPlayer.getSurfaceControllerHeight() is for the video surface used

    // Calculus to center subtitle view inside video view when cutout margins are applied on video view and subtitle view avoids round edges
    // Screen width w by height h in sizes. video window and subtitle window.
    // Both windows are of screen height h.
    // The video window due to cutout in the screen need to occupy between abscissa [cl, w-cr] (i.e. cl left margin and cr right margin).
    // Because of round edges to avoid text clipping, subtitle window needs to occupy between abscissa [max(cr, r), w-max(cl,r)] where r is the round edge radius.
    // The video window is set but I want to adjust size of the subtitle window to be centered inside the video window but in respecting the [max(cr, r), w-max(cl,r)] abscissa boundary.
    // Below is the calculus to derive left and right margin to apply to this subtitle window
    // Wv=w-cl-cr, Ws=w-max(cl,r)-max(cr,r)
    // subtitle new width for centering W=min(Wv,Ws)=w-max[cl+cr,max(cl,r)+max(cr,r)]
    // both centers coincides c=cl+Wv/2=w/2+(cl-cr)/2 (computed only with Wv)
    // subtitleLeftMargin slm=c-W/2=w/2+(cl-cr)/2-w/2+max[cl+cr,max(cl,r)+max(cr,r)]/2=(cl-cr)/2+max[cl+cr,max(cl,r)+max(cr,r)]/2
    // subtitleRightMargin srm=w-c-W/2=w-w/2-(cl-cr)/2-w/2+max[cl+cr,max(cl,r)+max(cr,r)]/2=(cr-cl)/2+max[cl+cr,max(cl,r)+max(cr,r)]/2

    public static int calcMarginAvoidEdge(int left, int right, int radius) {
        // this is for left margin but holds with permutations
        return Math.round((left - right) / 2.0f + Math.max(left + right, Math.max(left, radius) + Math.max(right, radius)) / 2.0f);
    }


    /**
     * Safely obtains a {@link Display} instance.
     * Checks provided views first, then falls back to {@link Context#getDisplay()} (API 30+)
     * catching {@link UnsupportedOperationException} for non-visual contexts (e.g. Service or Application),
     * and finally falls back to {@link DisplayManager} or {@link WindowManager#getDefaultDisplay()}.
     */
    @SuppressWarnings("deprecation") // getDefaultDisplay: fallback when context.getDisplay() is not supported on non-visual context
    public static Display getDisplay(Context context, View... views) {
        if (views != null) {
            for (View view : views) {
                if (view != null && view.getDisplay() != null) {
                    return view.getDisplay();
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && context != null) {
            try {
                return context.getDisplay();
            } catch (UnsupportedOperationException ignored) {
                // Non-visual Context (such as Service or Application)
            }
        }
        if (context != null) {
            DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
            if (dm != null) {
                Display display = dm.getDisplay(Display.DEFAULT_DISPLAY);
                if (display != null) {
                    return display;
                }
            }
            WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) {
                return wm.getDefaultDisplay();
            }
        }
        return null;
    }

    /**
     * Returns a {@link Context} associated with the display the UI is running on, so that windows
     * created from it (e.g. Toasts) show up on that display instead of the default one.
     */
    public static Context getDisplayContext(Context context, View... views) {
        if (context == null) return null;
        Display display = getDisplay(context, views);
        return display != null ? context.createDisplayContext(display) : context;
    }

    /**
     * Safely obtains the current display rotation.
     */
    public static int getRotation(Context context, View... views) {
        Display display = getDisplay(context, views);
        return display != null ? display.getRotation() : Surface.ROTATION_0;
    }

    // this adjust margins but not view size
    public static void adjustViewLayoutForInsets(Context context, View rootView, View viewLayout, String viewName, boolean navigationBarShowing, boolean systemBarShowing, boolean actionBarShowing,
                                                 boolean controlBarShowing, boolean isNavBarOnBottom, boolean isGestureAreaShowing,
                                                 int additionalBottomMargin, int alreadyAppliedBottomMargin,
                                                 boolean adjustLeft, boolean adjustTop, boolean adjustRight, boolean adjustBottom,
                                                 boolean avoidCutoutLeft, boolean avoidCutoutTop, boolean avoidCutoutRight, boolean avoidCutoutBottom,
                                                 boolean avoidRoundEdges, boolean applyGlobalShift) {
        // additionalBottomMargin is the margin to apply to the bottom of the view (captures for subtitleView the height of playerController control bar being an external component if displayed)
        // alreadyAppliedBottomMargin is the margin already applied to the bottom of the view (captures the vertical position of subtitleView set in subtitles settings)
        // globalShiftLeft and globalShiftUp are to shift the view globally in the screen and needed for subtitleGfxView to match the videoView (surfaceControllerView) that can be larger than the screen size
        if (Player.sPlayer == null) {
            if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: {} Player.sPlayer is null, aborting", viewName);
            return;
        }
        if (viewLayout == null || rootView == null) {
            if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: {} viewLayout or rootView is null, aborting", viewName);
            return;
        }
        if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: {} navigationBarShowing={}, systemBarShowing={}, actionBarShowing={}, controlBarShowing={}, isNavBarOnBottom={}, isGestureAreaShowing={}, additionalBottomMargin={}, alreadyAppliedBottomMargin={}",
                viewName, navigationBarShowing, systemBarShowing, actionBarShowing, controlBarShowing, isNavBarOnBottom, isGestureAreaShowing, additionalBottomMargin, alreadyAppliedBottomMargin);
        if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: {} getNavigationBarHeight()={}, getGestureAreaHeight()={}, getStatusBarHeight()={}, getActionBarHeight()={}, getSystemBarHeight()={}",
                viewName, MiscUtils.getNavigationBarHeight(context), MiscUtils.getGestureAreaHeight(context), MiscUtils.getStatusBarHeight(context), MiscUtils.getActionBarHeight(context), MiscUtils.getSystemBarHeight(context.getResources()));
        if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: {} additionalBottomMargin={}, alreadyAppliedBottomMargin={}", viewName, additionalBottomMargin, alreadyAppliedBottomMargin);
        if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: {} adjust=({},{},{},{}), avoidCutout=({},{},{},{}), avoidRoundEdges={}, applyGlobalShift={}",
                viewName, adjustLeft, adjustTop, adjustRight, adjustBottom, avoidCutoutLeft, avoidCutoutTop, avoidCutoutRight, avoidCutoutBottom, avoidRoundEdges, applyGlobalShift);
        if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: videoSurface=({},{}), ar={}, screen=({},{})", Player.sPlayer.getVideoWidth(), Player.sPlayer.getVideoHeight(), Player.sPlayer.getVideoAspect(), PlayerActivity.getScreenWidth(), PlayerActivity.getScreenHeight());
        int left, top, right, bottom;
        left = top = right = bottom = 0;
        int systemBarLeft, systemBarTop, systemBarRight, systemBarBottom;
        boolean navAreaPresentOnBottom = (isGestureAreaShowing && controlBarShowing) || (isNavBarOnBottom && navigationBarShowing);
        int rotation;
        if (PlayerActivity.isRotationLocked()) {
            rotation = PlayerActivity.getLockedRotation();
        } else {
            rotation = getRotation(context, rootView, viewLayout);
        }

        WindowInsets insets = rootView.getRootWindowInsets();
        if (insets == null) return;
        setCutoutMetrics(insets, rootView, null);
        if (avoidCutoutLeft) left = mCutoutLeft;
        if (avoidCutoutTop) top = mCutoutTop;
        if (avoidCutoutRight) right = mCutoutRight;
        if (avoidCutoutBottom) bottom = mCutoutBottom;
        int screenVideoAvailableWidth = PlayerActivity.getScreenWidth() - left - right; // screen width minus cutout insets if applied which provides width of area for videoView
        int screenVideoAvailableHeight = PlayerActivity.getScreenHeight() - top - bottom; // screen height minus cutout insets if applied which provides height of area for videoView
        if (Player.sPlayer.getSurfaceControllerWidth() == 0 || Player.sPlayer.getSurfaceControllerHeight() == 0) {
            if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: {} Player.sPlayer.getSurfaceControllerWidth() or getSurfaceControllerHeight() is 0, aborting", viewName);
            return;
        }
        // when not null this is the shift to apply to recenter the subtitleView when larger then the screen
        int globalShiftLeft = Math.min(Math.round((screenVideoAvailableWidth - Player.sPlayer.getSurfaceControllerWidth()) / 2.0f), 0);
        int globalShiftUp = Math.min(Math.round((screenVideoAvailableHeight - Player.sPlayer.getSurfaceControllerHeight()) / 2.0f), 0);

        // when not null this is the margin to apply to center the subtitleView in the allowed video space
        int centerLeftMargin = Math.max(Math.round((screenVideoAvailableWidth - Player.sPlayer.getSurfaceControllerWidth()) / 2.0f), 0);
        int centerTopMargin = Math.max(Math.round((screenVideoAvailableHeight - Player.sPlayer.getSurfaceControllerHeight()) / 2.0f), 0);

        int radius = 0; // round edges radius needed to shift subs when using l/r/t/b positions to be determined below
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Insets systemBarsInsets = insets.getInsets(WindowInsets.Type.systemBars());
            Insets navigationBarInsets = insets.getInsets(WindowInsets.Type.navigationBars());
            Insets statusBarInsets = insets.getInsets(WindowInsets.Type.statusBars());
            radius = getRoundCornersRadius(insets);
            if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: {} LTRB systemBarsInsets=({},{},{},{}), navigationBarInsets=({},{},{},{}), statusBarInsets=({},{},{},{}), cutout=({},{},{},{}), roundedCornerRadius={}",
                    viewName, systemBarsInsets.left, systemBarsInsets.top, systemBarsInsets.right, systemBarsInsets.bottom,
                    navigationBarInsets.left, navigationBarInsets.top, navigationBarInsets.right, navigationBarInsets.bottom,
                    statusBarInsets.left, statusBarInsets.top, statusBarInsets.right, statusBarInsets.bottom,
                    mCutoutLeft, mCutoutTop, mCutoutRight, mCutoutBottom, radius);
            // exclude the caption bar from the system bar insets: in desktop/freeform windowing systemBars()
            // includes the caption bar which the layout dimensions already exclude (cf. issue #1541), so adding
            // it here would shift the controller down by the caption height a second time and clip it at the
            // bottom. Keeping status/navigation and any other system bar inset preserves the previous top-edge
            // protection.
            Insets systemBarsNoCaptionInsets = insets.getInsets(
                    WindowInsets.Type.systemBars() & ~WindowInsets.Type.captionBar());
            systemBarLeft = systemBarsNoCaptionInsets.left;
            systemBarTop = systemBarsNoCaptionInsets.top;
            systemBarRight = systemBarsNoCaptionInsets.right;
            systemBarBottom = systemBarsNoCaptionInsets.bottom;
        } else {
            WindowInsetsCompat insetsCompat = WindowInsetsCompat.toWindowInsetsCompat(insets);
            androidx.core.graphics.Insets systemBarsInsets = insetsCompat.getInsets(WindowInsetsCompat.Type.systemBars());
            if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: {} LTRB insets=({},{},{},{}), cutout=({},{},{},{})", viewName, systemBarsInsets.left, systemBarsInsets.top, systemBarsInsets.right, systemBarsInsets.bottom,
                    mCutoutLeft, mCutoutTop, mCutoutRight, mCutoutBottom);
            radius = 0;
            systemBarLeft = systemBarsInsets.left;
            systemBarTop = systemBarsInsets.top;
            systemBarRight = systemBarsInsets.right;
            systemBarBottom = systemBarsInsets.bottom;
        }
        // avoidRoundEdges is false for gfx subtitleView
        if (avoidRoundEdges) { // at this point left/top/right/bottom is already set to cutout insets if applied
            // this centers the subtitle view inside the video view avoiding text clipping due to round edges
            // avoiding round edges is only needed for left/right margins, benefit to limit to left/right is to not shift too high subs in landscape mode
            left = calcMarginAvoidEdge(left, right, radius);
            top = calcMarginAvoidEdge(top, bottom, 0);
            right = calcMarginAvoidEdge(right, left, radius);
            bottom = calcMarginAvoidEdge(bottom, top, 0);
        }
        int uncompressibleBottom = bottom; // keep it for later since it represents the bottom margin that cannot be compressed i.e. not influenced by OSD playerController or system bars
        int effectiveBottomInset = systemBarBottom;
        if (isGestureAreaShowing && controlBarShowing) {
            effectiveBottomInset = Math.max(systemBarBottom, MiscUtils.getGestureAreaHeight(context));
        } else if (isNavBarOnBottom && navigationBarShowing) {
            effectiveBottomInset = Math.max(systemBarBottom, MiscUtils.getNavigationBarHeight(context));
        }
        // only shift if not already overlapping
        if (adjustLeft && systemBarShowing && left < systemBarLeft) left += systemBarLeft - left;
        if (adjustTop && systemBarShowing && top < systemBarTop) top += systemBarTop - top;
        if (adjustRight && systemBarShowing && right < systemBarRight) right += systemBarRight - right;
        if (adjustBottom && navAreaPresentOnBottom && bottom < effectiveBottomInset) bottom += effectiveBottomInset - bottom; // bottom margin is 0 if no navigation bar
        ViewGroup.MarginLayoutParams layoutParams = (ViewGroup.MarginLayoutParams) viewLayout.getLayoutParams();
        int prevLeft, prevTop, prevRight, prevBottom;
        prevLeft = layoutParams.leftMargin; prevTop = layoutParams.topMargin; prevRight = layoutParams.rightMargin; prevBottom = layoutParams.bottomMargin;
        if (applyGlobalShift) { // debias the previous margins
            prevLeft -= globalShiftLeft + centerLeftMargin;
            prevTop -= globalShiftUp + centerTopMargin;
        }
        if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets, {} orientation is {}({}), isRotationLocked={}", viewName, PlayerActivity.getHumanReadableRotation(rotation), rotation, PlayerActivity.isRotationLocked());
        // extra logic for subtitles handling that need to be shifted up above controlBar of playerController if the subtitleVposPixel is not shifting them already above
        // Whether Subtitle minimum Vertical Position should be above the StatusBar or not. Only changes the Vertical Position if it is too low.
        int shiftBottom = Math.max(bottom + additionalBottomMargin - alreadyAppliedBottomMargin, 0);
        if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: {} layoutParams ({},{},{},{})->({},{},{},{}), applyGlobalShift={}, globalShift=({},{}), centerShift=({},{})",
                viewName, prevLeft, prevTop, prevRight, prevBottom,
                left, top, right, shiftBottom, applyGlobalShift, globalShiftLeft, globalShiftUp, centerLeftMargin, centerTopMargin);
        // do not delay when having a gfx subtitle or floating player hence ! applyGlobalShift
        if (! isGestureAreaShowing && ! applyGlobalShift && prevBottom > uncompressibleBottom && shiftBottom == uncompressibleBottom && navAreaPresentOnBottom) {
            if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: Delaying relayout due to give time to navigation bar to fade out");
            // Schedule the delayed relayout
            if (relayoutRunnable != null) {
                if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: Cancel previous delayed relayout");
                getHandler().removeCallbacks(relayoutRunnable);
            }
            final int finalLeft, finalTop, finalRight, finalShiftBottom;
            finalLeft = left; finalTop = top; finalRight = right; finalShiftBottom = shiftBottom;
            relayoutRunnable = () -> {
                layoutParams.leftMargin = finalLeft;
                if (applyGlobalShift) layoutParams.leftMargin += globalShiftLeft + centerLeftMargin;
                layoutParams.topMargin = finalTop;
                if (applyGlobalShift) layoutParams.topMargin += globalShiftUp + centerTopMargin;
                layoutParams.rightMargin = finalRight;
                layoutParams.bottomMargin = finalShiftBottom;
                if (applyGlobalShift) {
                    layoutParams.height = Player.sPlayer.getSurfaceControllerHeight();
                    layoutParams.width = Player.sPlayer.getSurfaceControllerWidth();
                }
                viewLayout.setLayoutParams(layoutParams);
                viewLayout.forceLayout();
                viewLayout.requestLayout();
                if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: Delayed relayout applied");
            };
            int delay = (isNavBarOnBottom && navigationBarShowing) ? DELAY_MILLIS_NORMAL : 0;
            // wait a little: avoid a glitch (subtitles being displayed under the system bar for x ms), note that gesture bar fades away slowly
            getHandler().postDelayed(relayoutRunnable, delay);
        } else {
            // Apply the relayout immediately
            layoutParams.leftMargin = left;
            if (applyGlobalShift) layoutParams.leftMargin += globalShiftLeft + centerLeftMargin;
            layoutParams.topMargin = top;
            if (applyGlobalShift) layoutParams.topMargin += globalShiftUp + centerTopMargin;
            layoutParams.rightMargin = right;
            layoutParams.bottomMargin = shiftBottom;
            if (applyGlobalShift) {
                layoutParams.height = Player.sPlayer.getSurfaceControllerHeight();
                layoutParams.width = Player.sPlayer.getSurfaceControllerWidth();
            }
            viewLayout.setLayoutParams(layoutParams);
            viewLayout.forceLayout();
            viewLayout.requestLayout();
            if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: Immediate relayout applied");
        }
        if (log.isDebugEnabled()) log.debug("adjustViewLayoutForInsets: {} finalLayoutMargins=({},{},{},{}), wh=({},{})", viewName, layoutParams.leftMargin, layoutParams.topMargin, layoutParams.rightMargin, layoutParams.bottomMargin, layoutParams.width, layoutParams.height);
    }

    public static Rect adjustPlayerBarsForInsets(Context context, View rootView, View controllerView,
                                                 View controlBar, View volumeBar,
                                                 boolean navigationBarShowing, boolean controlBarShowing,
                                                 boolean isNavBarOnBottom, boolean isGestureAreaShowing) {
        Rect contentInsets = new Rect();
        if (rootView == null || controllerView == null) return contentInsets;
        WindowInsets insets = rootView.getRootWindowInsets();
        if (insets == null) return contentInsets;
        setCutoutMetrics(insets, rootView, null);
        int systemBarLeft, systemBarTop, systemBarRight;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Insets systemBarsNoCaptionInsets = insets.getInsets(
                    WindowInsets.Type.systemBars() & ~WindowInsets.Type.captionBar());
            systemBarLeft = systemBarsNoCaptionInsets.left;
            systemBarTop = systemBarsNoCaptionInsets.top;
            systemBarRight = systemBarsNoCaptionInsets.right;
        } else {
            WindowInsetsCompat insetsCompat = WindowInsetsCompat.toWindowInsetsCompat(insets);
            androidx.core.graphics.Insets systemBarsInsets = insetsCompat.getInsets(WindowInsetsCompat.Type.systemBars());
            systemBarLeft = systemBarsInsets.left;
            systemBarTop = systemBarsInsets.top;
            systemBarRight = systemBarsInsets.right;
        }
        int left = Math.max(mCutoutLeft, systemBarLeft);
        int top = Math.max(mCutoutTop, systemBarTop);
        int right = Math.max(mCutoutRight, systemBarRight);
        int bottom = getPlayerBarBottomInset(context, rootView, navigationBarShowing, controlBarShowing,
                isNavBarOnBottom, isGestureAreaShowing);
        int volumeBarLeft = left;
        if (mCutoutPathLeft >= 0 && mCutoutPathLeft < left) {
            volumeBarLeft = Math.max(mCutoutPathLeft, systemBarLeft);
        }
        int controlBarRight = right;
        if (mCutoutPathRight >= 0 && mCutoutPathRight < right) {
            controlBarRight = Math.max(mCutoutPathRight, systemBarRight);
        }
        // A cutout that ends above the control bar does not need to be avoided by it: let the bar
        // (seek bar included) reach the screen edge on that side, on the left as on the right.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mCutoutRightBottom >= 0
                && !cutoutOverlapsBottomBand(rootView, controlBar, bottom, mCutoutRightBottom)) {
            controlBarRight = Math.max(systemBarRight, 0);
        }
        int controlBarLeft = left;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mCutoutLeftBottom >= 0
                && !cutoutOverlapsBottomBand(rootView, controlBar, bottom, mCutoutLeftBottom)) {
            controlBarLeft = Math.max(systemBarLeft, 0);
        }
        contentInsets.set(left, top, right, bottom);
        int controlBarEndPadding = getControlBarEndPadding(insets, rootView, controlBar,
                controlBarRight, bottom);

        ViewGroup.LayoutParams controllerParams = controllerView.getLayoutParams();
        if (controllerParams instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) controllerParams;
            if (margins.leftMargin != 0 || margins.topMargin != 0
                    || margins.rightMargin != 0 || margins.bottomMargin != 0) {
                margins.setMargins(0, 0, 0, 0);
                controllerView.setLayoutParams(margins);
            }
        }
        applyPlayerBarInsets(controllerView, controlBar, volumeBar, controlBarLeft, volumeBarLeft, top,
                controlBarRight, bottom, controlBarEndPadding);
        return contentInsets;
    }

    private static int getControlBarEndPadding(WindowInsets insets, View rootView, View controlBar,
                                               int controlBarRight, int bottom) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || insets == null
                || rootView == null || controlBar == null) {
            return 0;
        }
        if (controlBar.getParent() instanceof View) {
            View parent = (View) controlBar.getParent();
            if (parent.getScaleX() != 1f || parent.getScaleY() != 1f) {
                return 0;
            }
        }
        RoundedCorner corner = insets.getRoundedCorner(POSITION_BOTTOM_RIGHT);
        if (corner == null) return 0;
        int radius = corner.getRadius();
        if (radius <= 0) return 0;
        int[] rootLocation = new int[2];
        rootView.getLocationOnScreen(rootLocation);
        int centerX = corner.getCenter().x - rootLocation[0];
        int centerY = corner.getCenter().y - rootLocation[1];
        int barRight = rootView.getWidth() - controlBarRight;
        int barBottom = rootView.getHeight() - bottom;
        int dy = barBottom - centerY;
        if (dy <= 0 || dy > radius) return 0;
        int dx = (int) Math.sqrt((double) radius * radius - (double) dy * dy);
        int endPadding = Math.max(0, barRight - (centerX + dx));
        int diagonalPadding = (int) Math.round(radius * (1.0 - 1.0 / Math.sqrt(2.0)));
        endPadding = Math.min(endPadding, diagonalPadding);
        if (log.isDebugEnabled()) {
            log.debug("getControlBarEndPadding: radius={}, center=({},{}), barBottom={}, barRight={}, endPadding={}",
                    radius, centerX, centerY, barBottom, barRight, endPadding);
        }
        return endPadding;
    }

    private static boolean cutoutOverlapsBottomBand(View rootView, View controlBar,
                                                     int bottomInset, int cutoutBottom) {
        int barHeight = controlBar != null ? controlBar.getHeight() : 0;
        if (rootView == null || barHeight <= 0) return true;
        int barTop = rootView.getHeight() - bottomInset - barHeight;
        return cutoutBottom > barTop;
    }

    private static void applyPlayerBarInsets(View controllerView, View controlBar, View volumeBar,
                                             int controlBarLeft, int volumeBarLeft, int top, int controlBarRight,
                                             int bottom, int controlBarEndPadding) {
        int width = controllerView.getWidth();
        int height = controllerView.getHeight();
        if (width <= 0 || height <= 0) return;
        boolean landscape = width > height;

        if (controlBar != null && controlBar.getLayoutParams() instanceof RelativeLayout.LayoutParams) {
            RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) controlBar.getLayoutParams();
            if (landscape) {
                boolean volumeBarGone = volumeBar == null || volumeBar.getVisibility() == View.GONE;
                params.leftMargin = volumeBarGone ? controlBarLeft : 0;
                params.rightMargin = controlBarRight;
            } else {
                params.leftMargin = 0;
                params.rightMargin = 0;
            }
            params.bottomMargin = bottom;
            controlBar.setLayoutParams(params);
            int endPadding = landscape ? controlBarEndPadding : 0;
            if (controlBar.getPaddingEnd() != endPadding) {
                controlBar.setPaddingRelative(controlBar.getPaddingStart(),
                        controlBar.getPaddingTop(), endPadding, controlBar.getPaddingBottom());
            }
        }

        if (volumeBar != null && volumeBar.getLayoutParams() instanceof RelativeLayout.LayoutParams) {
            RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) volumeBar.getLayoutParams();
            int volumeBarWidth = params.width > 0 ? params.width : volumeBar.getWidth();
            volumeBarWidth = Math.max(volumeBarWidth - volumeBar.getPaddingLeft(), 0);
            int volumePaddingTop = 0;
            int volumePaddingBottom = 0;
            int volumePaddingLeft = 0;
            if (landscape) {
                params.leftMargin = 0;
                params.topMargin = 0;
                params.bottomMargin = 0;
                params.width = volumeBarWidth + volumeBarLeft;
                params.height = Math.max(height - bottom, 0);
                volumePaddingTop = top;
                volumePaddingLeft = volumeBarLeft;
            } else {
                params.leftMargin = 0;
                params.topMargin = 0;
                params.bottomMargin = 0;
                params.width = volumeBarWidth;
                params.height = ViewGroup.LayoutParams.MATCH_PARENT;
            }
            volumeBar.setLayoutParams(params);
            if (volumeBar.getPaddingLeft() != volumePaddingLeft
                    || volumeBar.getPaddingTop() != volumePaddingTop
                    || volumeBar.getPaddingBottom() != volumePaddingBottom) {
                volumeBar.setPadding(volumePaddingLeft, volumePaddingTop,
                        volumeBar.getPaddingRight(), volumePaddingBottom);
            }
        }
    }

    public interface CutoutMetricsSetter {
        void setCutoutMetrics(int left, int top, int right, int bottom);
    }

    public static void setCutoutMetrics(WindowInsets insets, View rootView, CutoutMetricsSetter setter) {
        DisplayCutout cutout = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            cutout = insets.getDisplayCutout();
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            cutout = rootView.getRootWindowInsets().getDisplayCutout();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && cutout != null) {
            mCutoutLeft = cutout.getSafeInsetLeft();
            mCutoutTop = cutout.getSafeInsetTop();
            mCutoutRight = cutout.getSafeInsetRight();
            mCutoutBottom = cutout.getSafeInsetBottom();
            setCutoutPathInsets(cutout, rootView);
            setCutoutBottomEdges(cutout, rootView);
            if (setter != null) {
                setter.setCutoutMetrics(mCutoutLeft, mCutoutTop, mCutoutRight, mCutoutBottom);
            }
        } else {
            mCutoutLeft = mCutoutTop = mCutoutRight = mCutoutBottom = 0;
            mCutoutRightBottom = mCutoutLeftBottom = -1;
            mCutoutPathLeft = mCutoutPathRight = -1;
            if (setter != null) {
                setter.setCutoutMetrics(0, 0, 0, 0);
            }
        }
    }

    // Bottom edge (root view coordinates) of the cutouts on each half of the screen, -1 if none.
    private static void setCutoutBottomEdges(DisplayCutout cutout, View rootView) {
        mCutoutRightBottom = mCutoutLeftBottom = -1;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || rootView == null) return;
        int width = rootView.getWidth();
        if (width <= 0) return;
        int[] rootLocation = new int[2];
        rootView.getLocationOnScreen(rootLocation);
        int centerX = rootLocation[0] + width / 2;
        for (Rect rect : cutout.getBoundingRects()) {
            if (rect.isEmpty()) continue;
            int bottom = rect.bottom - rootLocation[1];
            if (rect.centerX() < centerX) mCutoutLeftBottom = Math.max(mCutoutLeftBottom, bottom);
            else mCutoutRightBottom = Math.max(mCutoutRightBottom, bottom);
        }
    }

    private static void setCutoutPathInsets(DisplayCutout cutout, View rootView) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || rootView == null) {
            mCutoutPathLeft = mCutoutPathRight = -1;
            return;
        }
        int width = rootView.getWidth();
        int height = rootView.getHeight();
        Display display = rootView.getDisplay();
        int rotation = display != null ? display.getRotation() : -1;
        if (mCutoutPathCacheWidth == width && mCutoutPathCacheHeight == height
                && mCutoutPathCacheRotation == rotation) {
            return;
        }
        mCutoutPathCacheWidth = width;
        mCutoutPathCacheHeight = height;
        mCutoutPathCacheRotation = rotation;
        mCutoutPathLeft = computeCutoutPathLeft(cutout, rootView);
        mCutoutPathRight = computeCutoutPathRight(cutout, rootView);
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private static int computeCutoutPathLeft(DisplayCutout cutout, View rootView) {
        Path cutoutPath = cutout.getCutoutPath();
        Rect leftRect = cutout.getBoundingRectLeft();
        if (cutoutPath == null || leftRect.isEmpty()) return -1;
        Region region = new Region();
        if (!region.setPath(cutoutPath, new Region(leftRect))) return -1;
        Rect pathBounds = region.getBounds();
        if (pathBounds.isEmpty()) return -1;
        int[] rootLocation = new int[2];
        rootView.getLocationOnScreen(rootLocation);
        int pathLeft = Math.max(pathBounds.right - rootLocation[0], 0);
        if (log.isDebugEnabled()) {
            log.debug("computeCutoutPathLeft: leftRect={} pathBounds={} rootX={} pathLeft={}",
                    leftRect, pathBounds, rootLocation[0], pathLeft);
        }
        return pathLeft;
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private static int computeCutoutPathRight(DisplayCutout cutout, View rootView) {
        Path cutoutPath = cutout.getCutoutPath();
        Rect rightRect = cutout.getBoundingRectRight();
        if (cutoutPath == null || rightRect.isEmpty()) return -1;
        Region region = new Region();
        if (!region.setPath(cutoutPath, new Region(rightRect))) return -1;
        Rect pathBounds = region.getBounds();
        if (pathBounds.isEmpty()) return -1;
        int[] rootLocation = new int[2];
        rootView.getLocationOnScreen(rootLocation);
        int pathRight = Math.max(rootView.getWidth() - (pathBounds.left - rootLocation[0]), 0);
        if (log.isDebugEnabled()) {
            log.debug("computeCutoutPathRight: rightRect={} pathBounds={} rootX={} pathRight={}",
                    rightRect, pathBounds, rootLocation[0], pathRight);
        }
        return pathRight;
    }

    public interface OnSystemInsetsListener {
        void onApplyInsets(View v, int left, int top, int right, int bottom);
    }

    public static void applySystemWindowInsets(View view) {
        applySystemWindowInsets(view, false, (v, left, top, right, bottom) ->
                v.setPadding(left, top, right, bottom));
    }

    /**
     * Sets the status/navigation bar icon appearance to stay legible against the given
     * background color: dark icons on a light background, light (white) icons on a dark
     * background.
     * NOTE: setAppearanceLightStatusBars(true) means "the bar background is light, so use
     * dark icons" - callers must pass whether the background is LIGHT, not whether it is dark.
     */
    public static void applyStatusBarIconContrast(WindowInsetsControllerCompat insetsController, int backgroundColor) {
        if (insetsController == null) return;
        boolean isBackgroundLight = !VideoUtils.isColorDark(backgroundColor);
        insetsController.setAppearanceLightStatusBars(isBackgroundLight);
        insetsController.setAppearanceLightNavigationBars(isBackgroundLight);
    }

    @SuppressWarnings("deprecation") // getSystemWindowInset*: pre-R fallback
    public static void applySystemWindowInsets(View view, boolean includeCutout, OnSystemInsetsListener listener) {
        if (view == null) return;
        view.setOnApplyWindowInsetsListener((v, insets) -> {
            int left = 0, top = 0, right = 0, bottom = 0;
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Insets systemBars = insets.getInsets(WindowInsets.Type.systemBars());
                    left = systemBars.left;
                    top = systemBars.top;
                    right = systemBars.right;
                    bottom = systemBars.bottom;
                    if (includeCutout) {
                        Insets cutout = insets.getInsets(WindowInsets.Type.displayCutout());
                        left = Math.max(left, cutout.left);
                        top = Math.max(top, cutout.top);
                        right = Math.max(right, cutout.right);
                        bottom = Math.max(bottom, cutout.bottom);
                    }
                } else {
                    WindowInsetsCompat insetsCompat = WindowInsetsCompat.toWindowInsetsCompat(insets);
                    androidx.core.graphics.Insets systemBars = insetsCompat.getInsets(WindowInsetsCompat.Type.systemBars());
                    left = systemBars.left;
                    top = systemBars.top;
                    right = systemBars.right;
                    bottom = systemBars.bottom;
                    if (includeCutout) {
                        androidx.core.graphics.Insets cutout = insetsCompat.getInsets(WindowInsetsCompat.Type.displayCutout());
                        left = Math.max(left, cutout.left);
                        top = Math.max(top, cutout.top);
                        right = Math.max(right, cutout.right);
                        bottom = Math.max(bottom, cutout.bottom);
                    }
                }
            } catch (Throwable t) {
                if (log.isDebugEnabled()) log.debug("applySystemWindowInsets: caught exception getting insets", t);
                try {
                    left = insets.getSystemWindowInsetLeft();
                    top = insets.getSystemWindowInsetTop();
                    right = insets.getSystemWindowInsetRight();
                    bottom = insets.getSystemWindowInsetBottom();
                } catch (Throwable ignored) {}
            }
            if (listener != null) {
                listener.onApplyInsets(v, left, top, right, bottom);
            }
            return insets;
        });
        if (view.isAttachedToWindow()) {
            view.requestApplyInsets();
        } else {
            view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                    v.removeOnAttachStateChangeListener(this);
                    v.requestApplyInsets();
                }

                @Override
                public void onViewDetachedFromWindow(View v) {}
            });
        }
    }
}
