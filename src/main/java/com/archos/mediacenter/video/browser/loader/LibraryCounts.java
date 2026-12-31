// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.browser.loader;

import com.archos.mediacenter.utils.trakt.Trakt;
import com.archos.mediacenter.video.player.PlayerActivity;
import com.archos.mediaprovider.video.VideoStore.Video.VideoColumns;

/** The total and watched counts must use the same identity across visible copies. */
final class LibraryCounts {
    private LibraryCounts() {}

    // Queries are grouped by show or scoped to one show. Season zero includes specials.
    static final String EPISODE = "((" + VideoColumns.SCRAPER_E_SEASON + " << 32) | "
            + VideoColumns.SCRAPER_E_EPISODE + ")";
    static final String MOVIE = "CASE WHEN " + VideoColumns.SCRAPER_M_ONLINE_ID + " > 0 THEN "
            + VideoColumns.SCRAPER_M_ONLINE_ID + " ELSE -" + VideoColumns.SCRAPER_MOVIE_ID + " END";

    static String total(String key, String alias) {
        return "COUNT(DISTINCT " + key + ") AS " + alias;
    }

    static String watched(String key, String alias) {
        return total("CASE WHEN " + VideoColumns.BOOKMARK + " = " + PlayerActivity.LAST_POSITION_END
                + " OR " + VideoColumns.ARCHOS_TRAKT_SEEN + " = " + Trakt.TRAKT_DB_MARKED
                + " THEN " + key + " END", alias);
    }

    // Pending unmarks have value 2. Summing flags would count one as two marked titles.
    static String trakt(String key, String flag) {
        return "CASE WHEN COUNT(DISTINCT " + key + ") > 0 AND COUNT(DISTINCT " + key + ")"
                + " = COUNT(DISTINCT CASE WHEN " + flag + " = " + Trakt.TRAKT_DB_MARKED
                + " THEN " + key + " END) THEN 1 ELSE 0 END AS " + flag;
    }

    static String artwork(String collection, String movie) {
        return "COALESCE(NULLIF(" + collection + ", ''), MIN(NULLIF(" + movie + ", ''))) AS " + collection;
    }
}
