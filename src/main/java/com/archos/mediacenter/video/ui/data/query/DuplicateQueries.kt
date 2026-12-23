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

import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec.Companion.ACTIVE_FILE_FILTER

/** Count groups, not extra files. Use the same keys as VideoVersionResolver and include
 * watched files for maintenance. No window functions or row-value comparisons on API 23. */
internal object DuplicateQueries {
    private fun groups(projection: String) = """
        SELECT $projection
        FROM movie m CROSS JOIN files f ON f._id = m.video_id
        WHERE m.m_online_id > 0 AND $ACTIVE_FILE_FILTER
        GROUP BY m.m_online_id HAVING COUNT(DISTINCT f._id) > 1
        UNION ALL
        SELECT $projection
        FROM episode e JOIN show s ON s._id = e.show_episode
        CROSS JOIN files f ON f._id = e.video_id
        WHERE s.s_online_id > 0 AND e.season_episode >= 0 AND e.number_episode >= 0
          AND $ACTIVE_FILE_FILTER
        GROUP BY s.s_online_id, e.season_episode, e.number_episode HAVING COUNT(DISTINCT f._id) > 1
    """.trimIndent()

    val count = "SELECT COUNT(*) FROM (${groups("1")})"
    val fileIds = groups("GROUP_CONCAT(DISTINCT f._id)")
}
