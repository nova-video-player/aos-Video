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
import androidx.core.net.toUri
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.ui.data.mapper.parseVideosCursor
import com.archos.mediacenter.video.ui.data.query.HomeCardQueries
import com.archos.mediacenter.video.ui.data.query.SearchQueries
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal enum class SearchKind { ALL, MOVIES, SHOWS, SAGAS, EPISODES, FILES }

internal data class SearchResults(val sections: Map<SearchKind, List<HomeVideoItem>> = emptyMap())

private val marks = Regex("""\p{M}+""")
private val separators = Regex("""[^\p{L}\p{N}]+""")

internal fun searchText(text: String): String {
    val lower = text.lowercase(Locale.ROOT)
    val plain = if (lower.all { it.code < 128 }) lower else
        marks.replace(Normalizer.normalize(lower, Normalizer.Form.NFD), "")
    return separators.replace(plain, " ").trim()
}

internal class SearchTerms(text: String) {
    private val phrase = searchText(text)
    private val words = phrase.split(' ')

    fun rank(title: String, extra: String = "", filename: String = ""): Int? = when {
        phrase.isEmpty() -> null
        title == phrase -> 0
        title.startsWith(phrase) -> 1
        title.contains(" $phrase") -> 2
        words.all { title.contains(it) } -> 3
        extra.isNotEmpty() && words.all { title.contains(it) || extra.contains(it) } -> 4
        filename.isNotEmpty() && words.all { title.contains(it) || extra.contains(it) || filename.contains(it) } -> 5
        else -> null
    }
}

/** Only searchable strings are retained for files. Reuse Home's mapper and version resolver
 * for matches, and the existing show and collection queries for aggregate cards. */
internal class LibrarySearchRepository(context: Context) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver
    private data class Entry(
        val id: Long, val kind: SearchKind, val title: String, val extra: String, val filename: String
    )
    private data class Catalog(
        val revision: Long, val hideWatched: Boolean, val files: List<Entry>,
        val groups: List<Pair<HomeVideoItem, String>>
    )
    private data class Hit(val rank: Int, val kind: SearchKind, val item: HomeVideoItem)
    @Volatile private var catalog: Catalog? = null

    private suspend fun readCatalog(revision: Long): Catalog {
        val hide = PreferenceManager.getDefaultSharedPreferences(app)
            .getBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, false)
        val files = ArrayList<Entry>()
        val coroutine = currentCoroutineContext()
        checkNotNull(resolver.queryRaw(SearchQueries.catalog(hide))).use { c ->
            while (c.moveToNext()) {
                coroutine.ensureActive()
                val path = c.getString(1).orEmpty()
                val filename = if (path.startsWith('/')) path.substringAfterLast('/')
                    else path.toUri().lastPathSegment.orEmpty()
                val movie = c.getString(3)
                val show = c.getString(5)
                val kind = when {
                    movie != null -> SearchKind.MOVIES
                    show != null -> SearchKind.EPISODES
                    else -> SearchKind.FILES
                }
                val extra = when (kind) {
                    SearchKind.EPISODES -> {
                        val code = "s" + c.getInt(7).toString().padStart(2, '0') +
                            "e" + c.getInt(8).toString().padStart(2, '0')
                        "$code " + c.getString(6).orEmpty()
                    }
                    SearchKind.MOVIES -> c.getString(4).orEmpty()
                    else -> ""
                }
                val indexed = c.getString(2).orEmpty()
                files += Entry(c.getLong(0), kind, searchText(movie ?: show ?: indexed.ifBlank { filename }),
                    searchText(extra), searchText(if (indexed.isBlank() || indexed == filename) filename else "$indexed $filename"))
            }
        }
        val shows = TvShowsRepository(app).loadShowsForSearch()
        val sagas = MoviesRepository(app).loadAllCollections()
        return Catalog(revision, hide, files, (shows + sagas).map { it to searchText(it.title) })
    }

    suspend fun search(text: String, revision: Long): SearchResults = withContext(Dispatchers.IO) {
        val index = catalog?.takeIf { it.revision == revision } ?: readCatalog(revision).also {
            currentCoroutineContext().ensureActive()
            catalog = it
        }
        val terms = SearchTerms(text)
        val hits = ArrayList<Hit>()
        for ((item, title) in index.groups) {
            val rank = terms.rank(title) ?: continue
            hits += Hit(rank, if (item.isTvShow) SearchKind.SHOWS else SearchKind.SAGAS, item)
        }
        val matches = HashMap<Long, Pair<Int, Entry>>()
        for (file in index.files) {
            ensureActive()
            val rank = terms.rank(file.title, file.extra, file.filename) ?: continue
            // A show title should surface the show before a long list of its episodes.
            matches[file.id] = (if (file.kind == SearchKind.EPISODES) maxOf(rank, 4) else rank) to file
        }
        if (matches.isNotEmpty()) {
            val cursor = resolver.queryFirstWindow(HomeCardQueries.search(matches.keys, index.hideWatched))
            val cards = if (cursor != null) parseVideosCursor(cursor).first else {
                val where = VideoQuerySpec.baseSelection(index.hideWatched)
                resolver.queryVideos(VideoQuerySpec(VideoQuerySpec.BADGE_PROJECTION,
                    "($where) AND _id IN (" + matches.keys.joinToString(",") + ")"))
            }
            for (item in cards) {
                val (rank, entry) = matches[item.id] ?: continue
                hits += Hit(rank, entry.kind, item)
            }
        }
        ensureActive()
        hits.sortWith(compareBy<Hit> { it.rank }.thenBy { it.kind }.thenBy { it.item.title }
            .thenBy { it.item.subtitle }.thenBy { it.item.id })
        val sections = hits.groupBy({ it.kind }, { it.item }).toMutableMap()
        if (hits.isNotEmpty()) sections[SearchKind.ALL] = hits.map { it.item }
        SearchResults(sections)
    }
}
