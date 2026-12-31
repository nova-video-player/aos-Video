// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.browser.loader;

import android.content.Context;

import com.archos.mediacenter.video.utils.SortUtils;
import com.archos.mediaprovider.video.VideoStore.Video.VideoColumns;

/** Narrow queries for counts and categories that don't need the full video view. */
final class LibraryQueries {
    private LibraryQueries() {}

    // Mirror the video view. The loader supplies user visibility and Hide Watched.
    private static final String VISIBLE = "f.volume_hidden = 0 AND f.media_type = 3 AND "
            + "(f.Archos_smbserver = 0 OR f.Archos_smbserver IN (SELECT _id FROM smb_server WHERE active = 1))";

    static String nonScrapedCount(String filters) {
        // Match the browser even when a scraper ID is stale or the linked show is missing.
        return "SELECT COUNT(*) FROM files f"
                + " LEFT JOIN movie m ON m.video_id = f._id"
                + " LEFT JOIN episode e ON e.video_id = f._id"
                + " LEFT JOIN show s ON s._id = e.show_episode"
                + " WHERE m._id IS NULL AND s._id IS NULL AND " + VISIBLE
                + (filters.isEmpty() ? "" : " AND " + filters)
                + " AND f._data NOT LIKE ?";
    }

    private static final String SHOW_ROWS = "group_concat(s._id) AS list, "
            + "group_concat(p.s_po_large_file) AS po_file_list, COUNT(*) AS number"
            + " FROM show s LEFT JOIN show_posters p ON p._id = s.s_poster_id";

    // Probe the episode index once per show and stop at its first eligible file.
    private static String visibleEpisode(String filters) {
        return " EXISTS (SELECT 1 FROM episode e CROSS JOIN files f ON f._id = e.video_id"
                + " WHERE e.show_episode = s._id AND " + VISIBLE + filters + ")";
    }

    static String showsByAlpha(Context context, String filters, String order) {
        String column = SortUtils.getAlphaBucketColumn(context, SortUtils.SortScope.SHOW);
        String title = VideoColumns.SCRAPER_S_SORT_NAME.equals(column) ? "s.sort_name_show" : "s.name_show";
        return "SELECT UNICODE(SUBSTR(" + title + ",1,1)) AS _id, UPPER(SUBSTR(" + title + ",1,1)) AS name, "
                + SHOW_ROWS + " WHERE " + title + " IS NOT NULL AND" + visibleEpisode(filters)
                + " GROUP BY name ORDER BY " + order;
    }

    static String showsByGenre(String filters, String order) {
        return "SELECT g._id AS _id, g.name_genre AS name, " + SHOW_ROWS
                + " JOIN belongs_show b ON s._id = b.show_belongs JOIN genre g ON g._id = b.genre_belongs"
                + " WHERE" + visibleEpisode(filters) + " GROUP BY g._id ORDER BY " + order;
    }

    static String showsByRating(String filters, String order) {
        return "SELECT CAST(s.rating_show AS int) AS _id, CAST(s.rating_show AS int) AS name, "
                + SHOW_ROWS + " WHERE s.rating_show > 0 AND" + visibleEpisode(filters)
                + " GROUP BY name ORDER BY " + order;
    }
}
