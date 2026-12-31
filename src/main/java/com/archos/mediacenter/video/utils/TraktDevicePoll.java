// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.utils;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.archos.mediacenter.utils.trakt.Trakt;
import com.archos.mediacenter.video.R;

import java.io.IOException;
import java.util.concurrent.ExecutorService;

/** One device code, with all scheduling and completion on the main thread. */
final class TraktDevicePoll {
    interface Callback {
        void complete(Trakt.accessToken token, int error);
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker;
    private final Callback callback;
    private long deadline;
    private long interval;
    private boolean stopped;

    TraktDevicePoll(ExecutorService worker, Callback callback) {
        this.worker = worker;
        this.callback = callback;
    }

    void start(Trakt.deviceCode code) {
        if (code.expires_in <= 0) {
            finish(null, R.string.trakt_device_auth_invalid_code);
            return;
        }
        long lifetime = code.expires_in * 1000L;
        deadline = SystemClock.elapsedRealtime() + lifetime;
        interval = (code.interval > 0 ? code.interval : 5) * 1000L;
        // A synchronous HTTP call can outlive the code.
        handler.postDelayed(() -> finish(null, R.string.trakt_device_auth_timeout), lifetime);
        schedule(code.device_code);
    }

    void cancel() {
        if (stopped) return;
        stopped = true;
        handler.removeCallbacksAndMessages(null);
        worker.shutdownNow();
    }

    private void schedule(String code) {
        handler.postDelayed(() -> {
            if (expired()) return;
            worker.execute(() -> poll(code));
        }, interval);
    }

    private boolean expired() {
        if (stopped) return true;
        if (SystemClock.elapsedRealtime() < deadline) return false;
        finish(null, R.string.trakt_device_auth_timeout);
        return true;
    }

    private void poll(String code) {
        try {
            Trakt.accessToken token = Trakt.pollDeviceCode(code);
            handler.post(() -> {
                if (expired()) return;
                if (token == null) schedule(code);
                else finish(token, 0);
            });
        } catch (Trakt.DeviceCodePollError e) {
            switch (e.status) {
                case 429:
                    handler.post(() -> {
                        if (expired()) return;
                        interval += 5000L;
                        schedule(code);
                    });
                    break;
                case 404:
                case 410:
                    fail(R.string.trakt_device_auth_timeout);
                    break;
                case 418:
                    fail(R.string.trakt_device_auth_denied);
                    break;
                default:
                    fail(R.string.trakt_device_auth_error);
            }
        } catch (Trakt.AccountLockedError e) {
            fail(R.string.trakt_account_locked);
        } catch (Trakt.ForbiddenError e) {
            fail(R.string.trakt_device_auth_denied);
        } catch (Trakt.ServiceUnavailableError | IOException e) {
            fail(R.string.trakt_device_auth_unavailable);
        } catch (RuntimeException e) {
            fail(R.string.trakt_device_auth_error);
        }
    }

    private void fail(int error) {
        handler.post(() -> {
            if (!expired()) finish(null, error);
        });
    }

    private void finish(Trakt.accessToken token, int error) {
        if (stopped) return;
        cancel();
        callback.complete(token, error);
    }
}
