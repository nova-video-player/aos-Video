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

import android.app.Application
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.os.Looper
import android.os.OperationCanceledException
import androidx.paging.PagingConfig
import androidx.paging.PagingSource.LoadParams
import androidx.paging.PagingSource.LoadResult
import androidx.paging.PagingState
import androidx.preference.PreferenceManager
import com.archos.environment.ArchosUtils
import com.archos.mediacenter.video.BuildConfig
import com.archos.mediacenter.video.ui.data.query.EpisodeQueries
import com.archos.mediacenter.video.ui.data.query.MovieQueries
import com.archos.mediacenter.video.ui.data.query.TvShowQueries
import com.archos.mediacenter.video.ui.data.query.VideoDetailsQueries
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import com.archos.mediacenter.video.ui.viewmodel.filterItemsByScraperIdsCsv
import com.archos.mediacenter.video.ui.viewmodel.moviePane
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediaprovider.VideoDb
import com.archos.mediaprovider.video.VideoProvider
import com.archos.mediaprovider.video.VideoStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class LibraryRepositoryIntegrationTest {
    private lateinit var app: Application
    private lateinit var db: SQLiteDatabase

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        ArchosUtils.setGlobalContext(app)
        Robolectric.setupContentProvider(VideoProvider::class.java, VideoStore.AUTHORITY)
        db = VideoDb.get(app)
        // VideoDb survives between methods, including the bulk grid and Home fixtures.
        db.delete("files", "_id BETWEEN 10 AND 16 OR _id BETWEEN 100 AND 500", null)
        db.delete("movie_collection", "m_coll_id=8091", null)
        db.delete("show", "_id=3", null)
        db.execSQL("""
            INSERT INTO files(_id,remote_id,_data,media_type,bookmark) VALUES
            (10,10,'/Ep1.mkv',3,-2),
            (11,11,'/Ep1Copy.mkv',3,-2),
            (12,12,'/Ep2.mkv',3,0),
            (13,13,'/Dune1984.mkv',3,0),
            (14,14,'/Dune2021.mkv',3,0),
            (15,15,'/Dune1984copy.mkv',3,0)
        """)
        db.execSQL("""
            INSERT INTO show(_id,s_online_id,name_show,sort_name_show) VALUES(3,3,'Show','Show')
        """)
        db.execSQL("""
            INSERT INTO episode(_id,video_id,show_episode,name_episode,season_episode,number_episode) VALUES(20,10,3,'First',1,1),
            (21,11,3,'First',1,1),
            (22,12,3,'Second',1,2)
        """)
        db.execSQL("""
            INSERT INTO movie(_id,video_id,name_movie,sort_name_movie,year_movie,m_online_id,m_imdb_id) VALUES
            (41,13,'Dune','Dune',1984,501,'tt1'),
            (42,14,'Dune','Dune',2021,502,'tt2'),
            (43,15,'Dune','Dune',1984,501,'tt1')
        """)
    }

    @Test
    fun moviePagesMatchCompleteLoaderAcrossVersionsFiltersAndEviction() = runBlocking {
        val repo = MoviesRepository(app)
        db.execSQL("UPDATE movie SET name_movie='Zulu', sort_name_movie='Zulu' WHERE _id=43")
        db.execSQL("UPDATE files SET bookmark=30000, duration=60000 WHERE _id=15")
        db.execSQL("UPDATE files SET bookmark=-2 WHERE _id=14")
        db.execSQL("INSERT INTO files(_id,remote_id,_data,title,media_type) VALUES " +
            (100..420).joinToString { "($it,$it,'/Film$it.mkv','Film$it',3)" })
        db.execSQL("INSERT INTO movie(_id,video_id,name_movie,sort_name_movie,m_online_id) VALUES " +
            (100..420).joinToString {
                val title = if (it == 105) "NULL" else "'The Film$it'"
                "($it,$it,$title,'Film$it',0)"
            })
        db.execSQL("UPDATE files SET volume_hidden=1 WHERE _id=101")
        db.execSQL("UPDATE files SET Archos_smbserver=987 WHERE _id=102")
        db.execSQL("UPDATE files SET Archos_hiddenByUser=1 WHERE _id=103")
        for (ignore in listOf(false, true)) for (hide in listOf(false, true)) {
            PreferenceManager.getDefaultSharedPreferences(app).edit()
                .putBoolean(VideoPreferencesCommon.KEY_SORT_IGNORE_ARTICLES, ignore)
                .putBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, hide).apply()
            val expected = repo.loadAllMovies()
            val source = repo.moviePagingSource()
            var page = source.load(LoadParams.Refresh(null, 48, false)) as LoadResult.Page
            val cards = page.data.toMutableList()
            assertEquals(expected.size, cards.first().total)
            assertEquals(15L, cards.single { it.key.group == "mv_501" }.item.id)
            while (page.nextKey != null) {
                page = source.load(LoadParams.Append(page.nextKey!!, 24, false)) as LoadResult.Page
                cards += page.data
            }
            assertEquals(expected, cards.map { it.item })
            assertEquals(expected.indices.toList(), cards.map { it.key.position })
            val previous = source.load(LoadParams.Prepend(page.prevKey!!, 24, false)) as LoadResult.Page
            assertEquals(cards.subList(previous.itemsBefore, page.itemsBefore), previous.data)
            val anchor = source.getRefreshKey(PagingState(listOf(previous, page), 7, PagingConfig(24), 0))
            assertEquals(previous.data[7].key, anchor)
            val restored = repo.moviePagingSource().load(LoadParams.Refresh(anchor, 48, false)) as LoadResult.Page
            assertTrue(restored.data.contains(previous.data[7]))
            assertEquals(0, restored.itemsBefore % 6)
        }
    }

    @Test
    fun pagingSwitchOnlyBypassesTheAllMoviesCache() = runBlocking {
        val pane = moviePane(this, MoviesRepository(app))
        try {
            pane.ensureLoaded()
            if (BuildConfig.TV_MOVIE_PAGING) {
                val pager = requireNotNull(pane.moviePager)
                val stream = withTimeout(5000) { pager.pages.first { it != null } }
                assertTrue(pane.uiState.value.items.isEmpty())
                pane.invalidate()
                assertTrue(stream === pager.pages.value)
                pager.bookmark = MoviePageKey(1, "mv_502")
                pane.deactivate()
                assertTrue(pager.pages.value == null)
                assertEquals(1, pager.bookmark?.position)
                pane.ensureLoaded()
                withTimeout(5000) { pager.pages.first { it != null } }
            } else {
                assertEquals(2, withTimeout(5000) { pane.uiState.first { !it.isLoadingItems } }.items.size)
            }
            pane.selectTab(MovieViewTab.BY_YEAR)
            val year = withTimeout(5000) { pane.uiState.first { !it.isLoadingItems } }
            assertEquals(2, year.buckets.size)
            assertTrue(pane.moviePager?.pages?.value == null)
            assertTrue(pane.moviePager?.bookmark == null)
        } finally {
            pane.deactivate()
        }
    }

    @Test
    fun oneLargeMovieGroupIsResolvedOnceAcrossQueryBatches() = runBlocking {
        db.execSQL("INSERT INTO files(_id,remote_id,_data,media_type) VALUES " +
            (100..500).joinToString { "($it,$it,'/Copy$it.mkv',3)" })
        db.execSQL("INSERT INTO movie(_id,video_id,name_movie,sort_name_movie,m_online_id) VALUES " +
            (100..500).joinToString { "($it,$it,'Dune','Dune',501)" })
        db.execSQL("UPDATE files SET bookmark=30000 WHERE _id=500")
        val repo = MoviesRepository(app)
        val first = repo.moviePagingSource().load(LoadParams.Refresh(null, 1, false)) as LoadResult.Page
        assertEquals(500L, first.data.single().item.id)
        assertEquals(repo.loadAllMovies().first(), first.data.single().item)
    }

    class ViewOnlyProvider : VideoProvider() {
        override fun query(
            uri: android.net.Uri, projection: Array<String>?, selection: String?,
            args: Array<String>?, sort: String?, signal: android.os.CancellationSignal?
        ): android.database.Cursor? {
            if (uri == VideoStore.RAW_QUERY) return null
            return super.query(uri, projection, selection, args, sort, signal)
        }
    }

    @Test
    fun moviePagingCanReadTheProviderViewWhenRawQueriesAreUnavailable() = runBlocking {
        val repo = MoviesRepository(app)
        val expected = repo.loadAllMovies()
        Robolectric.setupContentProvider(ViewOnlyProvider::class.java, VideoStore.AUTHORITY)
        val first = repo.moviePagingSource().load(LoadParams.Refresh(null, 48, false))
        if (first is LoadResult.Error) throw first.throwable
        assertEquals(expected, (first as LoadResult.Page).data.map { it.item })
    }

    @Test
    fun changedMovieMembershipInvalidatesAnOldIndex() = runBlocking {
        val source = MoviesRepository(app).moviePagingSource()
        val first = source.load(LoadParams.Refresh(null, 1, false)) as LoadResult.Page
        assertEquals(2, first.data.single().total)
        db.execSQL("UPDATE movie SET m_online_id=999 WHERE _id=42")
        assertTrue(source.load(LoadParams.Append(first.nextKey!!, 1, false)) is LoadResult.Invalid)
        db.execSQL("UPDATE files SET volume_hidden=1")
        val empty = MoviesRepository(app).moviePagingSource().load(LoadParams.Refresh(null, 48, false)) as LoadResult.Page
        assertTrue(empty.data.isEmpty() && empty.prevKey == null && empty.nextKey == null)
    }

    @Test
    fun alphabeticalBucketKeepsRemakesAndEveryFileOfEachMovie() = runBlocking {
        val repo = MoviesRepository(app)
        for (ignoreArticles in listOf(false, true)) {
            PreferenceManager.getDefaultSharedPreferences(app).edit()
                .putBoolean(VideoPreferencesCommon.KEY_SORT_IGNORE_ARTICLES, ignoreArticles).apply()
            val bucket = repo.loadBuckets(MovieViewTab.BY_ALPHA).single()
            assertEquals(2, bucket.count)
            assertEquals(setOf("41", "42", "43"), bucket.idsCsv.split(',').toSet())
            val direct = repo.loadMoviesForBucket(bucket.idsCsv)
            assertEquals(setOf(1984, 2021), direct.map { it.year }.toSet())
            val all = repo.loadAllMovies()
            assertEquals(all.map { it.id }, direct.map { it.id })
            assertEquals(direct, filterItemsByScraperIdsCsv(all, bucket.idsCsv))
        }
    }

    @Test
    fun animeMoviesAndSeriesShareTheSameFiltersAndDirectSagaGrid() = runBlocking {
        db.execSQL("INSERT INTO movie_collection(m_coll_id,m_coll_name) VALUES(8091,'Dune saga')")
        db.execSQL("UPDATE movie SET m_genre_ids=',16,', m_coll_id=8091 WHERE _id IN (41,43)")
        db.execSQL("UPDATE show SET s_genre_ids=',16,' WHERE _id=3")
        val movies = MoviesRepository(app)
        val shows = TvShowsRepository(app)
        val bucket = movies.loadAnimeBuckets(AnimeViewTab.BY_YEAR).single()
        assertEquals(1, bucket.count)
        assertEquals(1984, movies.loadAllMovies(animeOnly = true).single().year)
        assertEquals(1984, movies.loadMoviesForBucket(bucket.idsCsv, animeOnly = true).single().year)
        assertEquals(3L, shows.loadAllTvShows(animeOnly = true).single().id)
        assertEquals(8091L, movies.loadAllCollections(animeOnly = true).single().id)
        assertTrue(movies.loadAnimeBuckets(AnimeViewTab.COLLECTIONS).isEmpty())
    }

    @Test
    fun validEmptyCollectionsAreNotAnError() = runBlocking {
        assertTrue(MoviesRepository(app).loadAllCollections().isEmpty())
    }

    @Test
    fun watchedAndResumableCopiesAgreeAcrossGridAndSaga() = runBlocking {
        db.execSQL("INSERT INTO movie_collection(m_coll_id,m_coll_name) VALUES(8091,'Dune saga')")
        db.execSQL("UPDATE movie SET m_coll_id=8091 WHERE _id IN (41,43)")
        db.execSQL("UPDATE files SET _size=5000000 WHERE _id=13")
        val movies = MoviesRepository(app)
        val sagas = CollectionDetailsRepository(app)
        suspend fun checkSelection(id: Long, watched: Boolean) {
            val grid = movies.loadAllMovies()
            val item = grid.single { it.year == 1984 }
            assertFalse(grid.single { it.year == 2021 }.isWatched)
            val saga = sagas.loadCollectionDetails(8091).uiState.movies.single()
            assertEquals(id, item.id)
            assertEquals(id, saga.videoId)
            assertEquals(watched, item.isWatched)
            assertEquals(watched, saga.isWatched)
        }
        db.execSQL("UPDATE files SET bookmark=30000 WHERE _id=15")
        checkSelection(15, false)
        db.execSQL("UPDATE files SET bookmark=-2 WHERE _id=15")
        checkSelection(13, true)
    }

    @Test
    fun watchedFilterIsAppliedBeforeCountingVisibleFiles() = runBlocking {
        PreferenceManager.getDefaultSharedPreferences(app).edit()
            .putBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, true).apply()
        db.execSQL("UPDATE files SET bookmark=-2 WHERE _id IN (13,15)")
        val movies = MoviesRepository(app)
        assertEquals(1, movies.loadBuckets(MovieViewTab.BY_YEAR).single().count)
        assertEquals(2021, movies.loadAllMovies().single().year)
        val grid = TvShowsRepository(app)
        assertEquals(0f, grid.loadAllTvShows().single().progressFraction, 0f)
        db.execSQL("UPDATE files SET bookmark=-2 WHERE _id=12")
        assertTrue(grid.loadAllTvShows().isEmpty())
    }

    @Test
    fun fullPageOfCopiesStillLoadsBeyondTheFirstPage() = runBlocking {
        db.execSQL("UPDATE movie SET name_movie='Z', sort_name_movie='Z' WHERE _id=42")
        val previews = mutableListOf<Int>()
        val load = async {
            MoviesRepository(app).loadAllMovies(initialLimit = 2) { previews.add(it.size) }
        }
        withTimeout(5000) {
            while (!load.isCompleted) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(10)
            }
        }
        assertEquals(listOf(1), previews)
        assertEquals(2, load.await().size)
    }

    @Test
    fun notificationRefreshesAnOpenAlphabeticalBucketAndCoalescesBursts() = runBlocking {
        val pane = moviePane(this, MoviesRepository(app))
        pane.selectTab(MovieViewTab.BY_ALPHA)
        withTimeout(5000) { pane.uiState.first { !it.isLoadingItems } }
        assertEquals(2, pane.uiState.value.items.size)
        val events = Channel<Unit>(Channel.UNLIMITED)
        val observer = launch {
            var initial = true
            LibraryChangeObserver(app).changes(emptyFlow()).collect {
                if (!initial) pane.invalidate()
                initial = false
                events.send(Unit)
            }
        }
        try {
            withTimeout(5000) { events.receive() }
            db.execSQL("INSERT INTO files(_id,remote_id,_data,media_type) VALUES(16,16,'/Dredd.mkv',3)")
            db.execSQL("""
                INSERT INTO movie(_id,video_id,name_movie,sort_name_movie,year_movie,m_online_id)
                VALUES(44,16,'Dredd','Dredd',2012,503)
            """)
            repeat(3) { app.contentResolver.notifyChange(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, null) }
            shadowOf(Looper.getMainLooper()).idle()
            withTimeout(5000) {
                events.receive()
                pane.uiState.first { !it.isLoadingItems }
            }
            assertEquals(3, pane.uiState.value.items.size)
            assertEquals(3, pane.uiState.value.selectedBucket?.count)
            assertTrue(events.tryReceive().isFailure)
        } finally {
            observer.cancelAndJoin()
            events.close()
        }
    }

    @Test
    fun aHiddenCompletedCopyDoesNotMarkTheVisibleSpecialWatched() = runBlocking {
        db.execSQL("UPDATE episode SET season_episode=0 WHERE _id IN (20,21)")
        db.execSQL("UPDATE files SET bookmark=0 WHERE _id=10")
        db.execSQL("UPDATE files SET Archos_hiddenByUser=1 WHERE _id=11")
        val item = TvShowsRepository(app).loadAllTvShows().single()
        assertEquals(0f, item.progressFraction, 0f)
        val state = TvShowDetailsRepository(app).loadShowBase(3L, null).uiState
        assertEquals(2, state.episodeCount)
        assertEquals(0, state.watchedCount)
    }

    @Test
    fun watchedCopiesCountOnceInBothSeriesQueriesAndDetails() = runBlocking {
        val grid = TvShowsRepository(app)
        val details = TvShowDetailsRepository(app)
        val spec = TvShowQueries.buildAllTvShowsSpec(hideWatched = false)
        suspend fun checkProgress() {
            val item = grid.loadAllTvShows().single()
            assertFalse(item.isWatched)
            assertEquals(0.5f, item.progressFraction, 0f)
            app.contentResolver.query(spec.buildUri(), spec.projection, spec.selection,
                spec.selectionArgs, spec.sortOrder)!!.use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(cursor.getColumnIndexOrThrow("episode_watched_count")))
            }
            val state = details.loadShowBase(3L, null).uiState
            assertEquals(2, state.episodeCount)
            assertEquals(1, state.watchedCount)
            assertFalse(state.isWatched)
        }
        checkProgress()
        db.execSQL("UPDATE files SET bookmark=0 WHERE _id IN (10,11)")
        db.execSQL("UPDATE files SET ${VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN}=1 WHERE _id=11")
        checkProgress()
    }

    @Test
    fun weeklyEpisodesKeepLocalBoundariesCopiesAndVisibility() = runBlocking {
        // Use SQLite's local time zone for both the fixture and the query, even on a UTC host.
        fun aired(id: Int, date: String) {
            db.execSQL("UPDATE episode SET aired_episode=strftime('%s', '$date', 'utc') * 1000 WHERE _id=$id")
        }
        aired(20, "2021-01-03 23:59:59")
        aired(21, "2020-12-28 00:00:00")
        aired(22, "2021-01-04 00:00:00")
        val shows = TvShowsRepository(app)
        val weeks = shows.loadTvShowBuckets(TvShowViewTab.EPISODES_BY_DATE)
        assertEquals(listOf("2021 01/04-01/10", "2020 12/28-01/03"), weeks.map { it.label })
        assertEquals(2, weeks.last().count)
        assertEquals(setOf("20", "21"), weeks.last().idsCsv.split(',').toSet())
        assertEquals(weeks.last().id, db.rawQuery("SELECT aired_episode FROM episode WHERE _id=20", null).use {
            it.moveToFirst()
            it.getLong(0)
        })
        val ids = "20,21,22"
        val rows = shows.loadEpisodesForBucket(ids)
        assertEquals(listOf(12L, 10L), rows.map { it.id })
        assertEquals(rows, app.contentResolver.queryVideos(EpisodeQueries.buildEpisodesByIdsSpec(ids, false)))
        PreferenceManager.getDefaultSharedPreferences(app).edit()
            .putBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, true).apply()
        assertEquals("22", shows.loadTvShowBuckets(TvShowViewTab.EPISODES_BY_DATE).single().idsCsv)
        assertEquals(12L, shows.loadEpisodesForBucket(ids).single().id)
        db.execSQL("UPDATE files SET Archos_smbserver=987 WHERE _id=12")
        assertTrue(shows.loadTvShowBuckets(TvShowViewTab.EPISODES_BY_DATE).isEmpty())
        assertTrue(shows.loadEpisodesForBucket(ids).isEmpty())
    }

    @Test
    fun directBucketsApplyMovieIdentityGenreVisibilityAndShowEligibility() = runBlocking {
        db.execSQL("INSERT INTO genre(_id,name_genre) VALUES(91,'Drama')")
        db.execSQL("INSERT INTO belongs_movie(movie_belongs,genre_belongs) VALUES(41,91),(42,91),(43,91)")
        db.execSQL("INSERT INTO belongs_show(show_belongs,genre_belongs) VALUES(3,91)")
        db.execSQL("UPDATE movie SET rating_movie=8.5, m_genre_ids=',16,' WHERE _id IN (41,43)")
        db.execSQL("UPDATE show SET rating_show=7.8, sort_name_show='Another' WHERE _id=3")
        val movies = MoviesRepository(app)
        val shows = TvShowsRepository(app)
        val genre = movies.loadBuckets(MovieViewTab.BY_GENRE).single()
        assertEquals(2, genre.count)
        assertEquals(setOf("41", "42", "43"), genre.idsCsv.split(',').toSet())
        assertEquals(1, movies.loadAnimeBuckets(AnimeViewTab.BY_GENRE).single().count)
        assertEquals(8L, movies.loadBuckets(MovieViewTab.BY_RATING).single().id)
        assertEquals(7L, shows.loadTvShowBuckets(TvShowViewTab.BY_RATING).single().id)
        assertEquals(1, shows.loadTvShowBuckets(TvShowViewTab.BY_GENRE).single().count)
        PreferenceManager.getDefaultSharedPreferences(app).edit()
            .putBoolean(VideoPreferencesCommon.KEY_SORT_IGNORE_ARTICLES, true)
            .putBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, true).apply()
        assertEquals("A", shows.loadTvShowBuckets(TvShowViewTab.BY_ALPHA).single().label)
        db.execSQL("UPDATE files SET volume_hidden=1 WHERE _id IN (12,13)")
        db.execSQL("UPDATE files SET Archos_hiddenByUser=1 WHERE _id=15")
        assertTrue(shows.loadTvShowBuckets(TvShowViewTab.BY_GENRE).isEmpty())
        assertTrue(shows.loadTvShowBuckets(TvShowViewTab.BY_ALPHA).isEmpty())
        assertTrue(movies.loadAnimeBuckets(AnimeViewTab.BY_GENRE).isEmpty())
        assertEquals("42", movies.loadBuckets(MovieViewTab.BY_GENRE).single().idsCsv)
    }

    @Test
    fun filteredSeriesAndSiblingsUseLocalShowIdsBeforeCounting() = runBlocking {
        db.execSQL("UPDATE show SET s_online_id=801, s_genre_ids=',16,' WHERE _id=3")
        db.execSQL("INSERT INTO show(_id,s_online_id,name_show) VALUES(4,801,'Copy'),(5,802,'Other')")
        db.execSQL("UPDATE episode SET show_episode=4 WHERE _id=21")
        db.execSQL("UPDATE episode SET show_episode=5, number_episode=1 WHERE _id=22")
        val shows = TvShowsRepository(app)
        val all = shows.loadAllTvShows()
        assertEquals(3, all.size)
        assertEquals(all.filter { it.id == 3L }, shows.loadAllTvShows(animeOnly = true))
        assertEquals(all.filter { it.id != 4L }, shows.loadTvShowsForBucket("3,5,3"))
        fun siblings() = db.rawQuery(
            VideoDetailsQueries.buildEpisodeSiblingsRawSql(), arrayOf("1", "1", "801")
        ).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getLong(0)) }
        }
        assertEquals(setOf(10L, 11L), siblings())
        db.execSQL("UPDATE files SET Archos_hiddenByUser=1 WHERE _id=11")
        assertEquals(setOf(10L), siblings())
        PreferenceManager.getDefaultSharedPreferences(app).edit()
            .putBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, true).apply()
        assertTrue(shows.loadAllTvShows(animeOnly = true).isEmpty())
        assertEquals(5L, shows.loadTvShowsForBucket("3,4,5").single().id)
    }

    @Test
    fun lastAddedKeepsProviderOrderingAndSmartRepresentativesBeforeApplyingLimit() = runBlocking {
        db.execSQL("UPDATE show SET s_imdb_id='tt3' WHERE _id=3")
        db.execSQL("UPDATE files SET date_added=100 WHERE _id IN (10,11,13,14,15)")
        db.execSQL("UPDATE files SET date_added=NULL WHERE _id=12")
        db.execSQL("UPDATE files SET Archos_lastTimePlayed=55 WHERE _id=14")
        val resolver = app.contentResolver
        suspend fun compare(expectedCount: Int? = null) {
            for (smart in listOf(false, true)) for (hide in listOf(false, true)) {
                val reference = resolver.queryVideos(VideoQuerySpec.lastAdded(hide, smart))
                val sql = VideoQuerySpec.lastAddedRawSql(hide, smart)
                val result = checkNotNull(resolver.queryVideosRawWithRowCount(sql))
                assertEquals("smart=$smart hide=$hide", reference.map { it.id }, result.first.map { it.id })
                if (expectedCount != null) assertEquals(expectedCount, result.second)
            }
        }
        compare()
        db.execSQL("UPDATE files SET date_added=150 WHERE _id=15")
        db.execSQL("UPDATE files SET Archos_hiddenByUser=1 WHERE _id=10")
        db.execSQL("UPDATE files SET Archos_smbserver=17 WHERE _id=11")
        compare()
        for (id in 160 downTo 100) {
            db.execSQL("INSERT INTO files(_id,remote_id,_data,media_type,date_added,bookmark) " +
                "VALUES($id,$id,'/$id.mkv',3,$id,0)")
            db.execSQL("INSERT INTO movie(_id,video_id,name_movie,m_imdb_id) VALUES($id,$id,'F$id','tt$id')")
        }
        compare(50)
    }

    @Test
    fun cancelledReadSignalsProviderClosesLateCursorAndSkipsFallback() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val cancelled = CountDownLatch(1)
        val late = MatrixCursor(arrayOf("_id"))
        var fallback = false
        val job = launch(Dispatchers.IO) {
            queryOrNull {
                cancellableCursor { signal ->
                    signal.setOnCancelListener { cancelled.countDown() }
                    started.complete(Unit)
                    check(cancelled.await(5, TimeUnit.SECONDS))
                    late
                }
            }?.close() ?: run { fallback = true }
        }
        withTimeout(5000) { started.await() }
        job.cancelAndJoin()
        assertEquals(0L, cancelled.count)
        assertTrue(late.isClosed)
        assertFalse(fallback)
    }

    @Test
    fun onlyOrdinaryProviderFailuresAllowFallback() = runBlocking {
        assertEquals(null, queryOrNull { cancellableCursor { error("Unavailable") } })
        try {
            queryOrNull { cancellableCursor { throw OperationCanceledException() } }
            throw AssertionError("Cancellation was swallowed")
        } catch (e: CancellationException) {
            assertTrue(generateSequence<Throwable>(e) { it.cause }.any { it is OperationCanceledException })
        }
    }

    @Test
    fun moviePreviewLimitsEligibleFilesWithTheFullTitleOrder() = runBlocking {
        db.execSQL("UPDATE movie SET m_genre_ids=',16,' WHERE _id IN (41,43)")
        db.execSQL("UPDATE movie SET name_movie=NULL WHERE _id=41")
        db.execSQL("UPDATE files SET title='Dune' WHERE _id=13")
        val resolver = app.contentResolver
        suspend fun ids(limit: Int?, anime: Boolean, hide: Boolean): List<Long> {
            val filter = if (anime) "m_genre_ids LIKE '%,16,%'" else null
            val sql = MovieQueries.buildMoviesRawSql(filter, hide, limit = limit)
            return checkNotNull(resolver.queryRaw(sql)).use { c ->
                buildList { while (c.moveToNext()) add(c.getLong(0)) }
            }
        }
        assertEquals(listOf(13L, 14L, 15L), ids(null, false, false))
        for (anime in listOf(false, true)) {
            assertEquals(ids(null, anime, false).take(2), ids(2, anime, false))
        }
        db.execSQL("UPDATE files SET bookmark=-2 WHERE _id=13")
        db.execSQL("UPDATE files SET Archos_smbserver=17 WHERE _id=14")
        assertEquals(listOf(15L), ids(1, false, true))
        db.execSQL("UPDATE files SET Archos_hiddenByUser=1 WHERE _id=13")
        assertEquals(listOf(15L), ids(1, true, false))
    }

    @Test
    fun progressiveGridKeepsVersionWinnersAndResolvesDeferredBadgesLikeEagerMapping() = runBlocking {
        db.execSQL("""
            WITH RECURSIVE n(i) AS (SELECT 100 UNION ALL SELECT i+1 FROM n WHERE i<420)
            INSERT INTO files(_id,remote_id,_data,media_type,bookmark,ArchosMediaScraper_type,width,height)
            SELECT i,i,'/Film.'||i||'.x265.DTS.5.1.mkv',3,0,11,1920,1080 FROM n
        """)
        db.execSQL("""
            INSERT INTO movie(_id,video_id,name_movie,sort_name_movie,year_movie,rating_movie,m_online_id)
            SELECT _id,_id,'Movie '||_id,'Movie '||_id,2020,7.6,_id+1000 FROM files WHERE _id>=100
        """)
        db.execSQL("UPDATE files SET width=NULL,height=NULL WHERE _id=200")
        db.execSQL("UPDATE movie SET m_online_id=1170 WHERE _id=391")
        db.execSQL("UPDATE files SET bookmark=12345 WHERE _id=391")
        val previews = mutableListOf<Int>()
        val load = async { MoviesRepository(app).loadAllMovies { previews.add(it.size) } }
        withTimeout(15000) {
            while (!load.isCompleted) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(10)
            }
        }
        val grid = load.await()
        assertEquals(listOf(47, 143), previews)
        val sql = MovieQueries.buildMoviesRawSql(null, hideWatched = false)
        val reference = checkNotNull(app.contentResolver.queryVideosRawWithRowCount(sql)).first
        assertEquals(reference.map { it.id }, grid.map { it.id })
        assertTrue(grid.take(48).all { it.deferredBadges == null })
        val winner = grid.single { it.id == 391L }
        assertTrue(winner.deferredBadges == null)
        assertTrue("×2" in winner.technicalBadges)
        for (id in listOf(199L, 200L, 420L)) {
            val item = grid.single { it.id == id }
            val labels = VideoBadgeFormatter.badgesFor(checkNotNull(item.deferredBadges))
            assertEquals(reference.single { it.id == id }, item.copy(technicalBadges = labels, deferredBadges = null))
        }
    }
}
