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

internal object SearchQueries {
    // One lean snapshot per revision. No artwork, plots or per-keystroke table scans.
    fun catalog(hideWatched: Boolean) = """
        SELECT f._id, f._data, COALESCE(f.archos_title, f.title), m.name_movie, m.year_movie,
               s.name_show, e.name_episode, e.season_episode, e.number_episode
        FROM files f
        LEFT JOIN movie m ON m.video_id = f._id
        LEFT JOIN episode e ON e.video_id = f._id
        LEFT JOIN show s ON s._id = e.show_episode
        WHERE ${VideoQuerySpec.activeFiles(hideWatched)}
    """.trimIndent()
}
