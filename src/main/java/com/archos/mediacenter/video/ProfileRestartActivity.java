package com.archos.mediacenter.video;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.util.Log;

import androidx.tvprovider.media.tv.TvContractCompat;

import java.util.List;

// Runs outside the library process so Android can launch a fresh provider and services.
public class ProfileRestartActivity extends Activity {
    static boolean isRestartProcess(Context context) {
        String name = context.getPackageName() + ":profileRestart";
        if (Build.VERSION.SDK_INT >= 28) return name.equals(Application.getProcessName());
        List<ActivityManager.RunningAppProcessInfo> processes =
                context.getSystemService(ActivityManager.class).getRunningAppProcesses();
        if (processes != null) {
            for (ActivityManager.RunningAppProcessInfo info : processes) {
                if (info.pid == Process.myPid()) return name.equals(info.processName);
            }
        }
        return false;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        int pid = getIntent().getIntExtra("pid", -1);
        if (pid <= 0 || state != null) {
            finish();
            return;
        }
        List<ActivityManager.RunningAppProcessInfo> processes =
                getSystemService(ActivityManager.class).getRunningAppProcesses();
        if (processes != null) {
            for (ActivityManager.RunningAppProcessInfo info : processes) {
                if (info.uid == Process.myUid() && info.processName.equals(getPackageName() + ":scanner")) {
                    Process.killProcess(info.pid);
                }
            }
        }
        Process.killProcess(pid);
        new Thread(() -> {
            try {
                clearRecommendations();
            } catch (RuntimeException e) {
                Log.w("ProfileRestart", "Could not clear recommendations", e);
            }
            runOnUiThread(() -> {
                startActivity(new Intent(this, EntryActivity.class)
                        .putExtra(EntryActivity.PROFILE_RESTART, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                finishAndRemoveTask();
            });
        }, "ProfileRestart").start();
    }

    private void clearRecommendations() {
        if (!getPackageManager().hasSystemFeature("android.software.leanback")) return;
        if (Build.VERSION.SDK_INT < 26) {
            android.app.NotificationManager manager = getSystemService(android.app.NotificationManager.class);
            for (android.service.notification.StatusBarNotification item : manager.getActiveNotifications()) {
                if (android.app.Notification.CATEGORY_RECOMMENDATION.equals(item.getNotification().category)) {
                    manager.cancel(item.getTag(), item.getId());
                }
            }
            return;
        }
        // IDs can repeat in another media.db. Keep channel subscriptions, discard old cards.
        try (Cursor rows = getContentResolver().query(TvContractCompat.PreviewPrograms.CONTENT_URI,
                new String[]{"_id", "package_name"}, null, null, null)) {
            while (rows != null && rows.moveToNext()) {
                if (getPackageName().equals(rows.getString(1))) {
                    getContentResolver().delete(TvContractCompat.buildPreviewProgramUri(rows.getLong(0)), null, null);
                }
            }
        }
    }
}
