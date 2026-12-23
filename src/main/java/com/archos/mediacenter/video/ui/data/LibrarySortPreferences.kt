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
package com.archos.mediacenter.video.ui.data

import android.content.Context
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.leanback.tvshow.EpisodesByDateFragment
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.EpisodePeriod
import com.archos.mediacenter.video.ui.model.LibrarySort
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.TvShowViewTab

/** TV presentation preferences. Neither Classic SQL ordering nor library invalidation reads these. */
internal class LibrarySortPreferences(context: Context) {
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    // Classic stored the dialog index. Read it until the user chooses a modern grouping.
    var episodePeriod: EpisodePeriod
        get() {
            val value = prefs.getString("tv_episode_period", null)
            EpisodePeriod.entries.firstOrNull { it.name == value }?.let { return it }
            return when (prefs.getInt(EpisodesByDateFragment::class.java.name + "_VIEW", 0)) {
                1 -> EpisodePeriod.MONTH
                2 -> EpisodePeriod.YEAR
                else -> EpisodePeriod.WEEK
            }
        }
        set(value) { prefs.edit { putString("tv_episode_period", value.name) } }

    private fun key(tab: Enum<*>) = when (tab) {
        MovieViewTab.ALL -> "tv_all_movies_order"
        is MovieViewTab -> "tv_movies_order_${tab.name}"
        is TvShowViewTab -> "tv_shows_order_${tab.name}"
        is AnimeViewTab -> "tv_animes_order_${tab.name}"
        else -> error("Unknown library tab $tab")
    }

    fun read(tab: Enum<*>): LibrarySort? {
        val saved = prefs.getString(key(tab), null)
        return LibrarySort.entries.firstOrNull { it.name == saved }
    }

    fun save(tab: Enum<*>, order: LibrarySort) {
        prefs.edit { putString(key(tab), order.name) }
    }
}
