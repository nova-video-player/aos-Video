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

import com.archos.mediacenter.video.ui.data.query.CollectionQueries
import com.archos.mediacenter.video.ui.model.CollectionMovieItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionDetailsRepositoryTest {
    @Test
    fun gridFiltersWholeSagasAndDeduplicatesFileVersions() {
        val movies = CollectionQueries.buildCollectionsRawSql(null, hideWatched = false)
        val anime = CollectionQueries.buildCollectionsRawSql("m_genre_ids LIKE '%,16,%'", hideWatched = true)
        assertTrue(movies.contains("GROUP BY m.m_coll_id"))
        assertTrue(movies.contains("COUNT(DISTINCT CASE WHEN m.m_online_id > 0 THEN m.m_online_id ELSE -m._id END)"))
        assertFalse(movies.contains("HAVING"))
        assertFalse(movies.contains("agg.watched_count < agg.movie_count"))
        assertTrue(anime.contains("HAVING MAX(CASE WHEN (m_genre_ids LIKE '%,16,%')"))
        assertTrue(anime.contains("agg.watched_count < agg.movie_count"))
    }

    @Test
    fun detailsQueryBindsCollectionAndOrdersByRelease() {
        val sql = CollectionQueries.buildCollectionMoviesRawSql()
        assertTrue(sql.contains("m.m_coll_id = ?"))
        assertTrue(sql.contains("CROSS JOIN files AS f ON (f._id = m.video_id)"))
        assertTrue(sql.contains("INNER JOIN movie_collection AS c"))
        assertTrue(sql.contains("m.year_movie, m.release_date_movie"))
        assertTrue(sql.contains("f.volume_hidden = 0"))
        assertTrue(sql.contains("c.m_coll_po_large_file"))
        assertTrue(sql.contains("c.m_coll_bd_large_file"))
        assertTrue(sql.contains("m.m_actors"))
    }

    @Test
    fun castRanksRecurringActorsThenBillingThenFirstAppearance() {
        val cast = CollectionDetailsRepository.collectionCast(listOf(
            "Ben (Knight), Sam (Queen), Lou",
            "Ada, Sam (Queen), Ben (Squire)"
        ))
        assertEquals("Ben (Knight / Squire), Sam (Queen), Ada, Lou", cast)
    }

    @Test
    fun castCountsEachActorOncePerMovieAndPreservesRolePunctuation() {
        val cast = CollectionDetailsRepository.collectionCast(listOf(
            "Ari (Captain, Pilot (voice)), ARI (Captain, Pilot (voice)), Lee",
            "Lee (Guard)"
        ))
        assertEquals("Lee (Guard), Ari (Captain, Pilot (voice))", cast)
    }

    @Test
    fun absentCastLeavesBothSectionsHidden() {
        assertEquals("", CollectionDetailsRepository.collectionCast(listOf("", "   ")))
        assertEquals("", CollectionDetailsRepository.collectionCast(emptyList()))
    }

    @Test
    fun resumePrefersInProgressThenUnwatchedThenReplayFromFirst() {
        val first = movie(1L, watched = true)
        val second = movie(2L)
        val third = movie(3L, progress = 0.6f)
        assertEquals(3L, CollectionDetailsRepository.pickResumeMovie(listOf(first, second, third))?.second)
        assertEquals(2L, CollectionDetailsRepository.pickResumeMovie(listOf(first, second))?.second)
        assertEquals(1L, CollectionDetailsRepository.pickResumeMovie(listOf(first, movie(2L, watched = true)))?.second)
        assertNull(CollectionDetailsRepository.pickResumeMovie<Long>(emptyList()))
    }

    @Test
    fun subtitleUsesLocalizedCountAndSkipsMissingMetadata() {
        assertEquals("1 film", CollectionDetailsRepository.formatCollectionSubtitle("1 film", 0, 0, 0f))
        assertEquals("2 films · 2001", CollectionDetailsRepository.formatCollectionSubtitle("2 films", 2001, 2001, 0f))
        assertEquals("3 films · 2001–2004 · ★ 8.5",
            CollectionDetailsRepository.formatCollectionSubtitle("3 films", 2001, 2004, 8.5f))
    }

    private fun movie(id: Long, watched: Boolean = false, progress: Float = 0f) =
        CollectionMovieItem(id, "Movie $id", 2000, 0f, "", "", isWatched = watched, progressFraction = progress) to id
}
