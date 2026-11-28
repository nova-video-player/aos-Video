// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Per-video manual zoom, remembered on this device only, so that resuming or reopening a video
 * restores the zoom tuned for it.
 *
 * Why a dedicated SharedPreferences file and not the video database:
 * - Device-local on purpose. The other per-video player state (resume point, audio/subtitle
 *   tracks, subtitle delay) lives in VideoDbInfo, which IndexHelper also exports for network
 *   files to a ".archosresume.xml" next to the video on the share (XmlDb, "network_bookmarks"
 *   setting) so that devices share it. A zoom depends on the screen it was tuned on: a phone and
 *   a TV playing the same file must not overwrite each other's value, so it must stay out of
 *   VideoDbInfo/XmlDb.
 * - Works for every video, including the ones that are not in the library (network browsing,
 *   external player intents) and therefore have no database row.
 * - No MediaLib database migration and no coupling with library updates (rescan, rescrape).
 * - Kept out of the default preferences file, which is loaded by most of the app: the number of
 *   entries is capped (least recently used dropped first).
 *
 * The format is stored with the zoom because a zoom only makes sense on top of its format (e.g.
 * 4:3 + 134% removes the bars of a 2.39 film baked into a 16:9 frame, Original + 134% crops it),
 * while the format preference itself is global. Only videos with a zoom are stored: going back
 * to 100% removes the entry and the video follows the global format again.
 *
 * Trade-offs: the key is the video URI, so a moved or renamed file loses its zoom; entries are
 * not removed when a video is deleted (bounded by the cap). Nothing is read or written while the
 * private mode is active.
 */
public final class VideoZoomStore {

    private static final String PREFS_NAME = "player_video_zoom";
    private static final int MAX_ENTRIES = 200;

    /** Saved format and zoom for one video. */
    public static final class Entry {
        public final int format;
        public final int zoomPercent;
        Entry(int format, int zoomPercent) {
            this.format = format;
            this.zoomPercent = zoomPercent;
        }
    }

    private VideoZoomStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Returns the saved entry for this video, or null when none (or in private mode). */
    public static Entry get(Context context, Uri uri) {
        if (uri == null || PrivateMode.isActive()) return null;
        long[] value = parse(prefs(context).getString(uri.toString(), null));
        return value == null ? null : new Entry((int) value[0], (int) value[1]);
    }

    /**
     * Saves the format and zoom of this video, or removes its entry when the zoom is the default
     * one. Refreshes the last-used time, then drops the least recently used entries over the cap.
     */
    public static void save(Context context, Uri uri, int format, int zoomPercent) {
        if (uri == null || PrivateMode.isActive()) return;
        SharedPreferences prefs = prefs(context);
        String key = uri.toString();
        if (zoomPercent == SurfaceController.ZOOM_DEFAULT_PERCENT) {
            if (prefs.contains(key)) prefs.edit().remove(key).apply();
            return;
        }
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString(key, format + "," + zoomPercent + "," + System.currentTimeMillis());
        Map<String, ?> all = prefs.getAll();
        int excess = all.size() + (all.containsKey(key) ? 0 : 1) - MAX_ENTRIES;
        if (excess > 0) {
            // List.sort()/removeIf() are API 24: use Collections.sort() and a plain loop (API 23).
            List<Map.Entry<String, ?>> entries = new ArrayList<>();
            for (Map.Entry<String, ?> e : all.entrySet()) if (!e.getKey().equals(key)) entries.add(e);
            Collections.sort(entries, (a, b) -> Long.compare(lastUsed(a.getValue()), lastUsed(b.getValue())));
            for (int i = 0; i < excess && i < entries.size(); i++) editor.remove(entries.get(i).getKey());
        }
        editor.apply();
    }

    private static long lastUsed(Object value) {
        long[] parsed = value instanceof String ? parse((String) value) : null;
        return parsed == null ? 0 : parsed[2];
    }

    // "format,zoom,lastUsedMs" -> {format, zoom, lastUsedMs}, null if missing or malformed.
    private static long[] parse(String value) {
        if (value == null) return null;
        String[] parts = value.split(",");
        if (parts.length != 3) return null;
        try {
            return new long[] { Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Long.parseLong(parts[2]) };
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
