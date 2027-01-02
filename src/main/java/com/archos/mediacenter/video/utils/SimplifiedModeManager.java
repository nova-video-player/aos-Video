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

package com.archos.mediacenter.video.utils;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.PreferenceManager;

import com.archos.mediacenter.video.R;

/**
 * Centralizes Simplified Interface Mode state, per-feature flags,
 * and the 4-second OK/touch long-press (on the Settings icon) 5-minute temporary bypass.
 */
public final class SimplifiedModeManager {

    public static final String KEY_SIMPLE_MODE_ENABLED = "simple_mode_enabled";
    public static final String KEY_SIMPLE_HIDE_NETWORK = "simple_mode_hide_network";
    public static final String KEY_SIMPLE_HIDE_USB_SD = "simple_mode_hide_usb_sd";
    public static final String KEY_SIMPLE_HIDE_INTERNAL_UNSCRAPED = "simple_mode_hide_internal_unscraped";
    public static final String KEY_SIMPLE_HIDE_LEGACY_UI = "simple_mode_hide_legacy_ui";
    public static final String KEY_SIMPLE_HIDE_PRIVATE_MODE = "simple_mode_hide_private_mode";
    public static final String KEY_SIMPLE_HIDE_LISTS = "simple_mode_hide_lists";
    public static final String KEY_SIMPLE_DISABLE_DELETE = "simple_mode_disable_delete";
    public static final String KEY_SIMPLE_DISABLE_EDIT_SCRAPE = "simple_mode_disable_edit_scrape";
    public static final String KEY_SIMPLE_DISABLE_HIDE = "simple_mode_disable_hide";
    public static final String KEY_SIMPLE_DISABLE_MARK_SHOW_WATCHED = "simple_mode_disable_mark_show_watched";
    public static final String KEY_SIMPLE_DISABLE_MARK_VIDEO_WATCHED = "simple_mode_disable_mark_video_watched";
    public static final String KEY_SIMPLE_HIDE_SUBTITLE_ACTIONS = "simple_mode_hide_subtitle_actions";
    public static final String KEY_SIMPLE_HIDE_PLAYER_ADVANCED = "simple_mode_hide_player_advanced";

    private static final String KEY_SIMPLE_BYPASS_UNTIL_MS = "simple_mode_bypass_until_ms";
    public static final long BYPASS_DURATION_MS = 5 * 60 * 1000L;
    public static final long LONG_PRESS_DURATION_MS = 4_000L;

    private SimplifiedModeManager() {}

    public static boolean isEnabledInPrefs(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
        return prefs.getBoolean(KEY_SIMPLE_MODE_ENABLED, false);
    }

    public static long getRemainingBypassMs(Context context) {
        if (context == null) return 0L;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
        long bypassUntil = prefs.getLong(KEY_SIMPLE_BYPASS_UNTIL_MS, 0L);
        if (bypassUntil <= 0L) return 0L;
        long remaining = bypassUntil - System.currentTimeMillis();
        if (remaining > 0L && remaining <= BYPASS_DURATION_MS) {
            return remaining;
        }
        prefs.edit().remove(KEY_SIMPLE_BYPASS_UNTIL_MS).apply();
        return 0L;
    }

    public static boolean isTemporaryBypassActive(Context context) {
        return getRemainingBypassMs(context) > 0L;
    }

    public static boolean isActive(Context context) {
        return isEnabledInPrefs(context) && !isTemporaryBypassActive(context);
    }

    public static void activateTemporaryBypass(Context context) {
        if (context == null) return;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
        prefs.edit().putLong(KEY_SIMPLE_BYPASS_UNTIL_MS, System.currentTimeMillis() + BYPASS_DURATION_MS).apply();
    }

    public static void clearTemporaryBypass(Context context) {
        if (context == null) return;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
        prefs.edit().remove(KEY_SIMPLE_BYPASS_UNTIL_MS).apply();
    }

    private static boolean getFeatureFlag(Context context, String key) {
        return getFeatureFlag(context, key, true);
    }

    private static boolean getFeatureFlag(Context context, String key, boolean defaultValue) {
        if (!isActive(context)) return false;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
        return prefs.getBoolean(key, defaultValue);
    }

    public static boolean shouldHideNetwork(Context context) {
        return getFeatureFlag(context, KEY_SIMPLE_HIDE_NETWORK);
    }

    public static boolean shouldHideUsbAndSd(Context context) {
        return getFeatureFlag(context, KEY_SIMPLE_HIDE_USB_SD);
    }

    public static boolean shouldHideInternalAndUnscraped(Context context) {
        return getFeatureFlag(context, KEY_SIMPLE_HIDE_INTERNAL_UNSCRAPED);
    }

    public static boolean shouldHideLegacyUi(Context context) {
        return getFeatureFlag(context, KEY_SIMPLE_HIDE_LEGACY_UI);
    }

    public static boolean shouldHidePrivateMode(Context context) {
        return getFeatureFlag(context, KEY_SIMPLE_HIDE_PRIVATE_MODE);
    }

    public static boolean shouldHideLists(Context context) {
        return getFeatureFlag(context, KEY_SIMPLE_HIDE_LISTS);
    }

    public static boolean shouldDisableDelete(Context context) {
        return getFeatureFlag(context, KEY_SIMPLE_DISABLE_DELETE);
    }

    public static boolean shouldDisableEditAndScrape(Context context) {
        return getFeatureFlag(context, KEY_SIMPLE_DISABLE_EDIT_SCRAPE);
    }

    public static boolean shouldDisableHide(Context context) {
        return getFeatureFlag(context, KEY_SIMPLE_DISABLE_HIDE);
    }

    public static boolean shouldDisableMarkShowWatched(Context context) {
        return getFeatureFlag(context, KEY_SIMPLE_DISABLE_MARK_SHOW_WATCHED);
    }

    public static boolean shouldDisableMarkVideoWatched(Context context) {
        return getFeatureFlag(context, KEY_SIMPLE_DISABLE_MARK_VIDEO_WATCHED, false);
    }

    public static boolean shouldHideSubtitleActions(Context context) {
        return getFeatureFlag(context, KEY_SIMPLE_HIDE_SUBTITLE_ACTIONS, false);
    }

    public static boolean shouldHidePlayerAdvanced(Context context) {
        return getFeatureFlag(context, KEY_SIMPLE_HIDE_PLAYER_ADVANCED);
    }

    /**
     * Tracks a 4-second OK/Enter key hold or touch hold on the Settings icon and prompts to
     * temporarily disable Simplified Interface Mode for 5 minutes.
     */
    public static final class LongPressHelper {
        private final Activity mActivity;
        private final Runnable mOnBypassActivated;
        private final Handler mHandler = new Handler(Looper.getMainLooper());
        private boolean mArmed = false;
        private boolean mDialogAwaitingRelease = false;
        private float mTouchDownX = 0f;
        private float mTouchDownY = 0f;
        private int mTouchSlop = -1;
        private View mTouchTarget;
        private AlertDialog mDialog;

        private final Runnable mTriggerRunnable = new Runnable() {
            @Override
            public void run() {
                mArmed = false;
                if (mTouchTarget != null) {
                    mTouchTarget.setPressed(false);
                    mTouchTarget.cancelLongPress();
                    mTouchTarget = null;
                }
                showBypassPrompt();
            }
        };

        public LongPressHelper(Activity activity) {
            this(activity, null);
        }

        public LongPressHelper(Activity activity, Runnable onBypassActivated) {
            mActivity = activity;
            mOnBypassActivated = onBypassActivated;
        }

        /**
         * Returns true when this helper consumed the key event (e.g. trailing OK repeats/ACTION_UP
         * while the bypass prompt is awaiting release of the initial 4-second hold).
         */
        public boolean onDispatchKeyEvent(KeyEvent event, boolean allowedToTrigger) {
            if (event == null || mActivity == null || mActivity.isFinishing()) return false;
            int keyCode = event.getKeyCode();
            boolean isOkKey = keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER;
            if (mDialogAwaitingRelease && isOkKey) {
                if (event.getAction() == KeyEvent.ACTION_UP || event.isCanceled()) {
                    mDialogAwaitingRelease = false;
                    return true;
                }
                if (event.getRepeatCount() > 0) {
                    return true;
                }
                // Fresh key press (repeatCount == 0): clear stale flag and handle normally.
                mDialogAwaitingRelease = false;
            }
            if (!allowedToTrigger || !isActive(mActivity)) {
                cancel();
                return false;
            }
            if (!isOkKey) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    cancel();
                }
                return false;
            }
            int action = event.getAction();
            if (action == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0 && !mArmed) {
                    mTouchTarget = null;
                    arm();
                }
            } else if (action == KeyEvent.ACTION_UP || event.isCanceled()) {
                cancel();
            }
            return false;
        }

        /**
         * Tracks a 4-second touch hold on the Settings icon.
         * Returns true when this helper consumed the trailing touch events after firing the prompt.
         */
        public boolean onTouchEvent(View target, MotionEvent event) {
            if (event == null || mActivity == null || mActivity.isFinishing()) return false;
            int action = event.getActionMasked();
            if (mDialogAwaitingRelease) {
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    mDialogAwaitingRelease = false;
                    return true;
                }
                if (action == MotionEvent.ACTION_MOVE) {
                    return true;
                }
                if (action == MotionEvent.ACTION_DOWN) {
                    mDialogAwaitingRelease = false;
                }
            }
            if (!isActive(mActivity)) {
                cancel();
                return false;
            }
            if (action == MotionEvent.ACTION_DOWN) {
                mTouchDownX = event.getX();
                mTouchDownY = event.getY();
                mTouchTarget = target;
                arm();
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (mArmed && Math.hypot(event.getX() - mTouchDownX, event.getY() - mTouchDownY) > getTouchSlop()) {
                    cancel();
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                cancel();
            }
            return false;
        }

        private void arm() {
            if (!mArmed) {
                mArmed = true;
                mHandler.postDelayed(mTriggerRunnable, LONG_PRESS_DURATION_MS);
            }
        }

        private int getTouchSlop() {
            if (mTouchSlop < 0) {
                mTouchSlop = ViewConfiguration.get(mActivity).getScaledTouchSlop();
            }
            return mTouchSlop;
        }

        public boolean consumePendingBypassClick() {
            if (mDialogAwaitingRelease || (mDialog != null && mDialog.isShowing())) {
                mDialogAwaitingRelease = false;
                return true;
            }
            return false;
        }

        public void cancel() {
            if (mArmed) {
                mArmed = false;
                mHandler.removeCallbacks(mTriggerRunnable);
            }
            mTouchTarget = null;
            mDialogAwaitingRelease = false;
        }

        public void dismissDialog() {
            cancel();
            if (mDialog != null && mDialog.isShowing()) {
                mDialog.dismiss();
            }
            mDialog = null;
        }

        private void showBypassPrompt() {
            if (mActivity == null || mActivity.isFinishing() || mActivity.isDestroyed()) return;
            if (mDialog != null && mDialog.isShowing()) return;
            mDialogAwaitingRelease = true;
            mDialog = new AlertDialog.Builder(mActivity)
                    .setTitle(R.string.simple_mode_bypass_dialog_title)
                    .setMessage(R.string.simple_mode_bypass_dialog_message)
                    .setPositiveButton(R.string.simple_mode_bypass_confirm, (dialog, which) -> {
                        activateTemporaryBypass(mActivity);
                        Toast.makeText(mActivity, R.string.simple_mode_bypass_activated, Toast.LENGTH_LONG).show();
                        if (mOnBypassActivated != null) {
                            mOnBypassActivated.run();
                        } else {
                            mActivity.recreate();
                        }
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .create();
            mDialog.setOnKeyListener((dialog, keyCode, event) -> {
                boolean isOkKey = keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                        || keyCode == KeyEvent.KEYCODE_ENTER
                        || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER;
                if (mDialogAwaitingRelease && isOkKey) {
                    if (event.getAction() == KeyEvent.ACTION_UP || event.isCanceled()) {
                        mDialogAwaitingRelease = false;
                        return true;
                    }
                    if (event.getRepeatCount() > 0) {
                        return true;
                    }
                    mDialogAwaitingRelease = false;
                }
                return false;
            });
            mDialog.setOnDismissListener(dialog -> mDialogAwaitingRelease = false);
            mDialog.show();
        }
    }
}
