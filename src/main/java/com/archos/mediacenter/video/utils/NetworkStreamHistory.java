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

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import com.archos.mediacenter.video.player.PrivateMode;

import java.util.ArrayList;
import java.util.List;

/** Recently opened network streams, most recent first. */
public final class NetworkStreamHistory {

    static final int MAX_ENTRIES = 20;

    private static final String PREFERENCES = "network_streams";
    private static final String KEY_HISTORY = "history";

    private NetworkStreamHistory() {}

    public static List<String> get(Context context) {
        List<String> urls = new ArrayList<>();
        for (String url : preferences(context).getString(KEY_HISTORY, "").split("\n")) {
            if (!url.isEmpty()) urls.add(url);
        }
        return urls;
    }

    /** Remembers a normalized URL, unless private mode is on or the URL holds a password. */
    public static void add(Context context, String url) {
        if (PrivateMode.isActive() || NetworkStreamUrl.hasPassword(url)) return;
        save(context, withEntry(get(context), url));
    }

    public static void remove(Context context, String url) {
        List<String> urls = get(context);
        urls.remove(url);
        save(context, urls);
    }

    public static void clear(Context context) {
        preferences(context).edit().remove(KEY_HISTORY).apply();
    }

    static List<String> withEntry(List<String> urls, String url) {
        List<String> result = new ArrayList<>();
        result.add(url);
        for (String other : urls) {
            if (result.size() >= MAX_ENTRIES) break;
            if (!other.equals(url)) result.add(other);
        }
        return result;
    }

    private static void save(Context context, List<String> urls) {
        preferences(context).edit().putString(KEY_HISTORY, TextUtils.join("\n", urls)).apply();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }
}
