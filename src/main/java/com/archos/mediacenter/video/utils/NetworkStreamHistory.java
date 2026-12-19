/*
 * Copyright 2026 Courville Software
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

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
    /** Positions closer than this to the start or the end are not worth resuming. */
    private static final int RESUME_MARGIN_MS = 10000;

    private static final String PREFERENCES = "network_streams";
    private static final String KEY_HISTORY = "history";

    private NetworkStreamHistory() {}

    public static List<NetworkStream> get(Context context) {
        List<NetworkStream> streams = new ArrayList<>();
        for (String line : preferences(context).getString(KEY_HISTORY, "").split("\n")) {
            NetworkStream stream = NetworkStream.deserialize(line);
            if (stream != null) streams.add(stream);
        }
        return streams;
    }

    /** @return the remembered stream with this URL, or null */
    public static NetworkStream find(Context context, String url) {
        for (NetworkStream stream : get(context)) {
            if (stream.url.equals(url)) return stream;
        }
        return null;
    }

    /**
     * Puts a stream first, keeping the resume position of a URL already known. Nothing is
     * remembered in private mode, or for a URL holding a password.
     */
    public static void add(Context context, NetworkStream stream) {
        if (PrivateMode.isActive() || NetworkStreamUrl.hasPassword(stream.url)
                || NetworkStreamUrl.hasPassword(stream.subtitles)) {
            return;
        }
        save(context, withEntry(get(context), stream));
    }

    /**
     * Called by the player when it stops, to resume there next time. Does nothing for URLs not in
     * the history.
     *
     * @param position in milliseconds, negative when unknown or when playback completed
     * @param duration in milliseconds, 0 or less for live streams
     */
    public static void savePosition(Context context, String url, int position, int duration,
                                    boolean completed) {
        if (PrivateMode.isActive() || duration <= 0 || (position < 0 && !completed)) return;
        List<NetworkStream> streams = get(context);
        for (int i = 0; i < streams.size(); i++) {
            if (!streams.get(i).url.equals(url)) continue;
            streams.set(i, streams.get(i).withPosition(
                    completed ? 0 : resumePosition(position, duration)));
            save(context, streams);
            return;
        }
    }

    /** Forgets the resume position; an edit of what is stored, so done in private mode too. */
    public static void resetPosition(Context context, String url) {
        List<NetworkStream> streams = get(context);
        for (int i = 0; i < streams.size(); i++) {
            if (streams.get(i).url.equals(url)) streams.set(i, streams.get(i).withPosition(0));
        }
        save(context, streams);
    }

    public static void remove(Context context, String url) {
        List<NetworkStream> streams = get(context);
        for (int i = streams.size() - 1; i >= 0; i--) {
            if (streams.get(i).url.equals(url)) streams.remove(i);
        }
        save(context, streams);
    }

    public static void clear(Context context) {
        preferences(context).edit().remove(KEY_HISTORY).apply();
    }

    static int resumePosition(int position, int duration) {
        return position < RESUME_MARGIN_MS || position > duration - RESUME_MARGIN_MS ? 0 : position;
    }

    static List<NetworkStream> withEntry(List<NetworkStream> streams, NetworkStream stream) {
        List<NetworkStream> result = new ArrayList<>();
        result.add(stream);
        for (NetworkStream other : streams) {
            if (other.url.equals(stream.url)) {
                if (stream.position == 0) result.set(0, stream.withPosition(other.position));
            } else if (result.size() < MAX_ENTRIES) {
                result.add(other);
            }
        }
        return result;
    }

    private static void save(Context context, List<NetworkStream> streams) {
        List<String> lines = new ArrayList<>();
        for (NetworkStream stream : streams) lines.add(stream.serialize());
        preferences(context).edit().putString(KEY_HISTORY, TextUtils.join("\n", lines)).apply();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }
}
