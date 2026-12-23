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
package com.archos.mediacenter.video.ui.data.query

/**
 * The subset of MediaLib's video view needed by BADGE_PROJECTION and Home ordering.
 * On TV, "FROM video WHERE _id IN (...)" can scan every visible file via files_hidden.
 * Start with the small set of chosen files instead, then attach metadata and artwork.
 * Keep the outer projection shared with the provider so both paths use the same mapper.
 */
internal object HomeCardQueries {
    // IDs originate from the library cursor. A single set keeps all versions together
    // and avoids the bind variable limit on older Android SQLite releases.
    fun search(ids: Set<Long>, hideWatched: Boolean): String =
        cards("files f", "f._id IN (${ids.joinToString(",")}) AND ${VideoQuerySpec.activeFiles(hideWatched)}")

    fun added(picks: String, order: String): String =
        cards("($picks) p CROSS JOIN files f ON f.local_id = p.chosen") +
            " ORDER BY date_added DESC, $order"

    fun played(hideWatched: Boolean, spec: VideoQuerySpec): String = buildString {
        // VideoDbInfo stores positive playback timestamps. Match the partial index
        // predicate exactly so even older planners can use it.
        val filter = "f.Archos_lastTimePlayed > 0 AND ${VideoQuerySpec.activeFiles(hideWatched)}"
        append(cards("files f INDEXED BY idx_video_last_played_desc", filter))
        spec.groupBy?.let { append(" GROUP BY $it") }
        spec.having?.let { append(" HAVING $it") }
        append(" ORDER BY ${spec.sortOrder}")
    }

    private fun cards(source: String, filter: String? = null): String = """
        SELECT ${VideoQuerySpec.BADGE_PROJECTION.joinToString(", ")} FROM (
            SELECT f._id, f._data, COALESCE(f.archos_title, f.title) AS title, f.date_added,
                f.bookmark, f.Archos_bookmark, f.Archos_lastTimePlayed, f.duration, f._size,
                f.Archos_traktSeen, f.credits_start_ms, f.Archos_traktLibrary, f.Archos_videoStereo,
                f.Archos_videoDefinition, f.Archos_hiddenByUser, f.subtitle_count_ext,
                f.ArchosMediaScraper_type, f.ArchosMediaScraper_id, f.Archos_bestAudiotrackFormat,
                f.Archos_calculatedVideoFormat, f.Archos_guessedAudioFormat, f.Archos_guessedVideoFormat,
                f.height, f.width, m._id AS m_id, c.m_coll_id, s._id AS s_id, e._id AS e_id,
                m.m_imdb_id, s.s_imdb_id, s.s_online_id, COALESCE(m.m_online_id, s.s_online_id) AS online_id,
                COALESCE(m.name_movie, s.name_show) AS scraper_name,
                COALESCE(m.sort_name_movie, s.sort_name_show) AS sort_name,
                COALESCE(m.rating_movie, e.rating_episode) AS rating,
                COALESCE(m.m_content_rating, s.s_content_rating) AS content_rating,
                COALESCE(m.Nova_pinned, s.Nova_pinned) AS Nova_pinned,
                m.year_movie AS m_year, m.release_date_movie AS m_release_date, m.plot_movie AS m_plot,
                e.aired_episode AS e_aired, e.plot_episode AS e_plot, e.name_episode AS e_name,
                e.season_episode AS e_season, e.number_episode AS e_episode, e.picture_episode AS e_picture,
                COALESCE(mp._id, ep._id, sp._id) AS poster_id,
                COALESCE(mp.m_po_large_file, m.cover_movie, ep.s_po_large_file, e.cover_episode,
                         sp.s_po_large_file, s.cover_show) AS cover,
                COALESCE(mb.m_bd_large_url, sb.s_bd_large_url) AS bd_large_url,
                COALESCE(mb.m_bd_large_file, sb.s_bd_large_file) AS bd_large_file
            FROM $source
            LEFT JOIN movie m ON m.video_id = f._id
            LEFT JOIN movie_posters mp ON mp._id = m.m_poster_id
            LEFT JOIN movie_backdrops mb ON mb._id = m.m_backdrop_id
            LEFT JOIN episode e ON e.video_id = f._id
            LEFT JOIN show_posters ep ON ep._id = e.e_poster_id
            LEFT JOIN show s ON s._id = e.show_episode
            LEFT JOIN show_posters sp ON sp._id = s.s_poster_id
            LEFT JOIN show_backdrops sb ON sb._id = s.s_backdrop_id
            LEFT JOIN movie_collection c ON c.m_coll_id = m.m_coll_id
            ${filter?.let { "WHERE $it" }.orEmpty()}
        )
    """.trimIndent()
}
