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
 * Per-video manual zoom and width/height stretch, remembered on this device only, so that resuming
 * or reopening a video restores the picture size tuned for it.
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
 * while the format preference itself is global. Only videos with a zoom or a stretch are stored:
 * going back to 100% everywhere removes the entry and the video follows the global format again.
 *
 * Value: "format,zoom,lastUsedMs,stretchWidth,stretchHeight". Entries written before the stretch
 * existed have only the first three fields and read as a 100% stretch.
 *
 * Trade-offs: the key is the video URI, so a moved or renamed file loses its zoom; entries are
 * not removed when a video is deleted (bounded by the cap). Nothing is read or written while the
 * private mode is active.
 */
public final class VideoZoomStore {

    private static final String PREFS_NAME = "player_video_zoom";
    private static final int MAX_ENTRIES = 200;

    /** Saved format, zoom and stretch for one video. */
    public static final class Entry {
        public final int format;
        public final int zoomPercent;
        public final int stretchWidthPercent;
        public final int stretchHeightPercent;
        Entry(int format, int zoomPercent, int stretchWidthPercent, int stretchHeightPercent) {
            this.format = format;
            this.zoomPercent = zoomPercent;
            this.stretchWidthPercent = stretchWidthPercent;
            this.stretchHeightPercent = stretchHeightPercent;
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
        return value == null ? null : new Entry((int) value[0], (int) value[1], (int) value[3], (int) value[4]);
    }

    /**
     * Saves the format, zoom and stretch of this video, or removes its entry when they are all at
     * 100%. Refreshes the last-used time, then drops the least recently used entries over the cap.
     */
    public static void save(Context context, Uri uri, int format, int zoomPercent,
                            int stretchWidthPercent, int stretchHeightPercent) {
        if (uri == null || PrivateMode.isActive()) return;
        SharedPreferences prefs = prefs(context);
        String key = uri.toString();
        int none = SurfaceController.ZOOM_DEFAULT_PERCENT;
        if (zoomPercent == none && stretchWidthPercent == none && stretchHeightPercent == none) {
            if (prefs.contains(key)) prefs.edit().remove(key).apply();
            return;
        }
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString(key, format + "," + zoomPercent + "," + System.currentTimeMillis()
                + "," + stretchWidthPercent + "," + stretchHeightPercent);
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

    // "format,zoom,lastUsedMs[,stretchWidth,stretchHeight]" ->
    // {format, zoom, lastUsedMs, stretchWidth, stretchHeight}, null if missing or malformed.
    private static long[] parse(String value) {
        if (value == null) return null;
        String[] parts = value.split(",");
        if (parts.length != 3 && parts.length != 5) return null;
        try {
            long none = SurfaceController.ZOOM_DEFAULT_PERCENT;
            return new long[] { Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Long.parseLong(parts[2]),
                    parts.length == 5 ? Integer.parseInt(parts[3]) : none,
                    parts.length == 5 ? Integer.parseInt(parts[4]) : none };
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
