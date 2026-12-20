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

import android.content.UriMatcher
import com.archos.mediaprovider.DbHolder
import com.archos.mediaprovider.video.ScraperProvider
import com.archos.mediaprovider.video.ScraperStore.MovieCollections
import com.archos.mediaprovider.video.VideoOpenHelper
import com.archos.mediascraper.ScraperImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class CollectionArtworkTest {
    private fun poster(path: String) = ScraperImage(ScraperImage.Type.COLLECTION_POSTER, null).apply {
        largeUrl = "https://image.tmdb.org/t/p/w342/$path"
        thumbUrl = "https://image.tmdb.org/t/p/w92/$path"
    }

    @Test
    fun keepsCurrentImageOnceAndAllowsReturningToIt() {
        val current = poster("original.jpg").apply {
            largeFile = "/cache/original.jpg"
            largeUrl = "https://image.tmdb.org/t/p/original/original.jpg"
        }
        current.id = 42
        val alternative = poster("second.jpg").apply { id = 51 }
        val choices = CollectionDetailsRepository.artworkChoices(current, listOf(poster("original.jpg"), alternative))
        assertEquals(listOf(current, alternative), choices)
        val options = CollectionDetailsRepository.artworkOptions(choices, current)
        assertEquals(listOf(42L, 51L), options.map { it.id })
        assertTrue(options.first().isSelected)
        assertEquals(File("/cache/original.jpg"), options.first().fullModel)
        assertEquals(alternative.thumbUrl, options.last().previewModel)
        assertEquals(alternative.largeUrl, options.last().fullModel)
        val changed = CollectionDetailsRepository.artworkOptions(choices, alternative)
        assertFalse(changed.first().isSelected)
        assertTrue(changed.last().isSelected)
        assertEquals(options.map { it.id }, changed.map { it.id })
    }

    @Test
    fun offersOnlyActionableChoices() {
        val current = poster("original.jpg")
        assertTrue(CollectionDetailsRepository.artworkChoices(current, emptyList()).isEmpty())
        assertTrue(CollectionDetailsRepository.artworkChoices(current, listOf(current)).isEmpty())
        assertEquals(listOf(current), CollectionDetailsRepository.artworkChoices(null, listOf(current)))
    }

    @Test
    fun savingArtworkChangesOnlyTheSelectedSagaAndPreservesTheOtherImage() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val holder = DbHolder(VideoOpenHelper(context))
        try {
            ScraperProvider.hookUriMatcher(UriMatcher(UriMatcher.NO_MATCH))
            val provider = ScraperProvider(context, holder)
            ShadowContentResolver.registerProviderInternal(MovieCollections.URI.BASE.authority, provider)
            val db = holder.get()
            db.execSQL("INSERT INTO movie_collection(m_coll_id, m_coll_name) VALUES (10, 'A'), (20, 'B')")
            val repository = CollectionDetailsRepository(context)
            val poster = File(context.cacheDir, "poster.jpg").apply { writeText("poster") }
            val backdrop = File(context.cacheDir, "backdrop.jpg").apply { writeText("backdrop") }
            val first = ScraperImage.fromExistingCover(poster.path, ScraperImage.Type.COLLECTION_POSTER)
            val second = ScraperImage.fromExistingCover(backdrop.path, ScraperImage.Type.COLLECTION_BACKDROP)
            assertTrue(first.save(context, 10) > 0)
            assertTrue(second.save(context, 10) > 0)
            assertEquals(null, repository.applyArtwork(20, first))
            assertEquals(poster, repository.applyArtwork(10, first))
            assertEquals(backdrop, repository.applyArtwork(10, second))
            db.rawQuery(
                "SELECT m_coll_name, m_coll_po_large_file, m_coll_bd_large_file, m_coll_poster_id, m_coll_backdrop_id " +
                    "FROM movie_collection ORDER BY m_coll_id", null
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("A", cursor.getString(0))
                assertEquals(poster.path, cursor.getString(1))
                assertEquals(backdrop.path, cursor.getString(2))
                assertEquals(first.id, cursor.getLong(3))
                assertEquals(second.id, cursor.getLong(4))
                assertTrue(cursor.moveToNext())
                assertEquals("B", cursor.getString(0))
                assertTrue(cursor.isNull(1) && cursor.isNull(2))
            }
            val shared = ScraperImage.fromExistingCover(poster.path, ScraperImage.Type.COLLECTION_POSTER)
            assertTrue(shared.save(context, 20) > 0)
            assertTrue(shared.id != first.id)
            assertEquals(poster, repository.applyArtwork(20, shared))
            db.rawQuery("SELECT COUNT(DISTINCT m_coll_poster_id) FROM movie_collection " +
                "WHERE m_coll_po_large_file=?", arrayOf(poster.path)).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(2, cursor.getInt(0))
            }
        } finally {
            holder.close()
        }
    }
}
