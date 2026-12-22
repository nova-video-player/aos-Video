// Copyright 2026 Nova Video Player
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

import static com.archos.mediacenter.video.utils.VideoPreferencesCommon.KEY_SUBTITLE_DEFAULT_FONT;
import static com.archos.mediacenter.video.utils.VideoPreferencesCommon.KEY_SUBTITLE_FONTS_FOLDER;
import static com.archos.mediacenter.video.utils.VideoPreferencesCommon.KEY_SUBTITLE_FONTS_FOLDER_URI;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.net.Uri;

import androidx.annotation.WorkerThread;
import androidx.preference.PreferenceManager;

import com.archos.mediacenter.video.R;

import java.io.File;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared subtitle account status and the private font store used by the player. */
public final class SubtitlePreferences {
    private static final Logger log = LoggerFactory.getLogger(SubtitlePreferences.class);

    private SubtitlePreferences() {}

    public static String accountSummary(Resources res, SharedPreferences prefs) {
        String username = prefs.getString(
                OpenSubtitlesCredentialsDialog.OPENSUBTITLES_USERNAME, "");
        String identity = username.isEmpty()
                ? res.getString(R.string.opensubtitles_summary_anonymous)
                : res.getString(R.string.opensubtitles_summary_user_account);
        int status = prefs.getInt(
                OpenSubtitlesApiHelper.PREF_LAST_STATUS, OpenSubtitlesApiHelper.OS_STATUS_NONE);
        int remaining = prefs.getInt(OpenSubtitlesApiHelper.PREF_LAST_REMAINING_DOWNLOADS, -1);
        int allowed = prefs.getInt(OpenSubtitlesApiHelper.PREF_LAST_ALLOWED_DOWNLOADS, -1);
        String resetTimeUtc = prefs.getString(OpenSubtitlesApiHelper.PREF_LAST_RESET_TIME_UTC, "");
        final String summary;
        if (username.isEmpty()) {
            if (status == OpenSubtitlesApiHelper.OS_STATUS_BAD_CREDENTIALS) {
                // Credentials were cleared after a failed validation — still surface the failure.
                summary = res.getString(R.string.opensubtitles_summary_login_failed);
            } else if (remaining >= 0 && allowed > 0) {
                summary = res.getString(R.string.opensubtitles_summary_status, identity,
                        res.getString(R.string.opensubtitles_quota_download_remaining, remaining, allowed));
            } else {
                summary = res.getString(R.string.subtitles_credentials_summary);
            }
        } else {
            switch (status) {
                case OpenSubtitlesApiHelper.OS_STATUS_OK:
                    if (remaining >= 0 && allowed > 0) {
                        summary = res.getString(R.string.opensubtitles_summary_status, identity,
                                res.getString(R.string.opensubtitles_quota_download_remaining, remaining, allowed));
                    } else {
                        summary = res.getString(R.string.opensubtitles_summary_status, identity,
                                res.getString(R.string.opensubtitles_summary_credentials_verified));
                    }
                    break;
                case OpenSubtitlesApiHelper.OS_STATUS_QUOTA_EXCEEDED:
                    String timeLeft = OpenSubtitlesApiHelper.getTimeRemainingFromUtc(resetTimeUtc);
                    String resetStr = timeLeft.isEmpty()
                            ? res.getString(R.string.opensubtitles_summary_quota_exhausted)
                            : res.getString(R.string.opensubtitles_quota_reset_time_remaining, timeLeft);
                    summary = res.getString(R.string.opensubtitles_summary_status, identity, resetStr);
                    break;
                case OpenSubtitlesApiHelper.OS_STATUS_BAD_CREDENTIALS:
                    summary = res.getString(R.string.opensubtitles_summary_status, identity,
                            res.getString(R.string.opensubtitles_summary_login_failed));
                    break;
                case OpenSubtitlesApiHelper.OS_STATUS_NETWORK_ERROR:
                    summary = res.getString(R.string.opensubtitles_summary_status, identity,
                            res.getString(R.string.opensubtitles_summary_service_unavailable));
                    break;
                default:
                    summary = res.getString(R.string.opensubtitles_summary_status, identity,
                            res.getString(R.string.opensubtitles_summary_not_checked));
                    break;
            }
        }
        return summary;
    }

    @SuppressLint("WrongConstant") // Persist only the URI grant flags returned by the picker.
    public static Uri persistFolder(Context context, Intent data) {
        Uri uri = data == null ? null : data.getData();
        if (uri == null) return null;
        try {
            context.getContentResolver().takePersistableUriPermission(uri, data.getFlags()
                    & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        } catch (SecurityException e) {
            log.warn("Could not retain subtitle font folder access", e);
            return null;
        }
        PreferenceManager.getDefaultSharedPreferences(context)
                .edit().putString(KEY_SUBTITLE_FONTS_FOLDER_URI, uri.toString()).apply();
        return uri;
    }

    /** Serialize copies and parsing across both settings screens. Ignore stale picker results. */
    @WorkerThread
    public static synchronized Map<String, String> syncFonts(Context context, Uri uri, boolean force) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        if (!uri.toString().equals(prefs.getString(KEY_SUBTITLE_FONTS_FOLDER_URI, null))) {
            return java.util.Collections.emptyMap();
        }
        int count = force ? SubtitleFontsFolderSync.syncFromTree(context, uri)
                : SubtitleFontsFolderSync.syncIfNeeded(context, uri);
        File dir = SubtitleFontsFolderSync.getFontsStoreDir(context);
        Map<String, String> fonts = readFonts(dir);
        if (uri.toString().equals(prefs.getString(KEY_SUBTITLE_FONTS_FOLDER_URI, null))) {
            SharedPreferences.Editor edit = prefs.edit();
            if (count >= 0) edit.putString(KEY_SUBTITLE_FONTS_FOLDER, dir.getAbsolutePath());
            if (!fonts.isEmpty() && !fonts.containsValue(prefs.getString(KEY_SUBTITLE_DEFAULT_FONT, null))) {
                edit.putString(KEY_SUBTITLE_DEFAULT_FONT, fonts.values().iterator().next());
            }
            edit.apply();
        }
        return fonts;
    }

    // Populates the "default font" ListPreference from whatever's currently in the app's
    // private fonts store dir (see SubtitleFontsFolderSync) -- unlike an earlier revision of
    // this method, this now lists EVERY selectable (family, style) combination each font file
    // actually contains, not just one entry per file. A single font file can legitimately
    // contain many: a .ttc collection bundles several distinct fonts, and a variable font
    // (e.g. bahnschrift.ttf) reports many named instances ("Bahnschrift Bold",
    // "Bahnschrift SemiCondensed", ...) all under one file -- confirmed via fc-scan showing
    // bahnschrift.ttf alone has 15 distinct (family, style) combinations.
    //
    // Real names come from FontNameParser (JNI -> font_name_parser.c, FreeType-based),
    // reading each file's actual name table -- NOT guessed from the filename, which was
    // confirmed wrong for real fonts (bahnschrift.ttf's family is "Bahnschrift", unrelated to
    // its filename by any string transform; Roboto-Medium.ttf's real family is
    // "Roboto"/"Roboto Medium", not "Roboto-Medium").
    //
    // Stored preference value format: "filename" for a file's default/only entry (face 0,
    // instance 0 -- the overwhelmingly common case), or "filename#faceIndex.namedInstance" for
    // a SPECIFIC entry when a file yields more than one (matches
    // FontNameParser.Entry.encodeSelector()). Native code's resolve_real_family_name()
    // decodes this suffix to select the exact same face/instance FreeType reported here,
    // rather than only ever resolving a file's default state.
    //
    // `dir` here is ALWAYS this app's own private store directory (getFontsStoreDir()-based),
    // never a user-picked path -- so there's no permission concern to check.
    private static Map<String, String> readFonts(File dir) {
        Map<String, String> fonts = new LinkedHashMap<>();
        File[] files = dir.listFiles();
        if (files == null) return fonts;
        Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File file : files) {
            for (FontNameParser.Entry entry : FontNameParser.parse(file.getAbsolutePath())) {
                String label = entry.displayLabel();
                if (!fonts.containsKey(label)) fonts.put(label, file.getName() + entry.encodeSelector());
            }
        }
        return fonts;
    }
}
