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
import android.net.Uri
import android.os.Looper
import android.os.OperationCanceledException
import androidx.preference.PreferenceManager
import com.archos.environment.ArchosUtils
import com.archos.filecorelibrary.localstorage.JavaFile2
import com.archos.mediacenter.utils.ShortcutDbAdapter
import com.archos.mediacenter.video.leanback.filebrowsing.ListingFragment
import com.archos.mediacenter.video.ui.data.query.BucketQueries
import com.archos.mediacenter.video.ui.data.query.CollectionQueries
import com.archos.mediacenter.video.ui.data.query.EpisodeQueries
import com.archos.mediacenter.video.ui.data.query.HomeCardQueries
import com.archos.mediacenter.video.ui.data.query.MovieQueries
import com.archos.mediacenter.video.ui.data.query.TvShowQueries
import com.archos.mediacenter.video.ui.data.query.VideoDetailsQueries
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.EpisodePeriod
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.LibrarySort
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import com.archos.mediacenter.video.ui.navigation.detailsSource
import com.archos.mediacenter.video.ui.navigation.fileVideo
import com.archos.mediacenter.video.player.PrivateMode
import com.archos.mediacenter.video.ui.viewmodel.LibrarySearchViewModel
import com.archos.mediacenter.video.ui.viewmodel.ExplorerState
import com.archos.mediacenter.video.ui.viewmodel.MissingFilter
import com.archos.mediacenter.video.ui.viewmodel.filterItemsByScraperIdsCsv
import com.archos.mediacenter.video.ui.viewmodel.missingRows
import com.archos.mediacenter.video.ui.viewmodel.moviePane
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediaprovider.ArchosMediaIntent
import com.archos.mediaprovider.VideoDb
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.ScraperStore
import com.archos.mediaprovider.video.VideoProvider
import com.archos.mediaprovider.video.VideoStore
import com.archos.mediascraper.MovieTags
import com.archos.mediascraper.SearchResult
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        db.delete("files", "_id BETWEEN 10 AND 16 OR _id BETWEEN 100 AND 420", null)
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
    fun searchHistoryDeduplicatesAndStaysOffInPrivateMode() {
        val privateBefore = PrivateMode.isActive()
        try {
            PrivateMode.setActive(app, false)
            val model = LibrarySearchViewModel(app)
            model.forget(null)
            repeat(11) { model.record("Movie $it") }
            model.record("movie 5")
            assertEquals(10, model.history.value.size)
            assertEquals("movie 5", model.history.value.first())
            assertFalse("Movie 5" in model.history.value)
            model.forget("movie 5")
            PrivateMode.setActive(app, true)
            val privateSearch = LibrarySearchViewModel(app)
            privateSearch.record("Hidden")
            assertTrue(privateSearch.history.value.isEmpty())
            PrivateMode.setActive(app, false)
            assertEquals(model.history.value, LibrarySearchViewModel(app).history.value)
            model.forget(null)
            assertTrue(LibrarySearchViewModel(app).history.value.isEmpty())
        } finally {
            PrivateMode.setActive(app, privateBefore)
        }
    }

    @Test
    fun liveSearchGroupsVersionsAndRanksShowsAheadOfEpisodes() = runBlocking {
        db.execSQL("INSERT INTO movie_collection(m_coll_id,m_coll_name) VALUES(8091,'Dune saga')")
        db.execSQL("UPDATE movie SET m_coll_id=8091 WHERE _id IN (41,42,43)")
        val repo = LibrarySearchRepository(app)
        val results = repo.search("dune", 1).sections
        assertEquals(2, results.getValue(SearchKind.MOVIES).size)
        assertEquals(8091L, results.getValue(SearchKind.SAGAS).single().id)
        assertEquals(listOf("Dune", "Dune", "Dune saga"), results.getValue(SearchKind.ALL).map { it.title })
        assertEquals(1984, repo.search("Dune 1984", 1).sections.getValue(SearchKind.ALL).single().year)
        val shows = repo.search("show", 1).sections
        assertTrue(shows.getValue(SearchKind.ALL).first().isTvShow)
        assertEquals(2, shows.getValue(SearchKind.EPISODES).size)
        assertEquals(12L, repo.search("show S01E02", 1).sections.getValue(SearchKind.ALL).single().id)
        assertEquals(12L, repo.search("second", 1).sections.getValue(SearchKind.ALL).single().id)
        assertTrue(repo.search("xyzzy", 1).sections.isEmpty())
    }

    @Test
    fun liveSearchHandlesAccentsFilenamesAndVisibilityChanges() = runBlocking {
        db.execSQL("""
            INSERT INTO files(_id,remote_id,_data,title,media_type) VALUES
            (100,100,'smb://user:pass@nas/share/Clip%20test.mp4?token=hidden','Été',3),
            (101,101,'/Visible.mkv','Visible',3)
        """)
        db.execSQL("UPDATE files SET Archos_hiddenByUser=1 WHERE _id=101")
        val repo = LibrarySearchRepository(app)
        assertEquals(100L, repo.search("ete", 1).sections.getValue(SearchKind.FILES).single().id)
        assertEquals(100L, repo.search("clip test", 1).sections.getValue(SearchKind.FILES).single().id)
        assertTrue(repo.search("pass", 1).sections.isEmpty())
        assertTrue(repo.search("hidden", 1).sections.isEmpty())
        assertTrue(repo.search("visible", 1).sections.isEmpty())
        db.execSQL("UPDATE files SET Archos_hiddenByUser=0 WHERE _id=101")
        assertEquals(101L, repo.search("v", 2).sections.getValue(SearchKind.FILES).single().id)
    }

    @Test
    fun duplicatesCountTitlesAndEpisodesAndKeepEachFileAddressable() = runBlocking {
        val repo = DuplicatesRepository(app)
        val before = repo.load()
        assertEquals(2, repo.count())
        assertEquals(2, before.size)
        assertEquals(setOf(13L, 15L), before.single { !it.episode }.files.map { it.id }.toSet())
        assertEquals(setOf(10L, 11L), before.single { it.episode }.files.map { it.id }.toSet())
        db.execSQL("""
            INSERT INTO files(_id,remote_id,_data,media_type) VALUES
            (100,100,'smb://user:pass@nas/share/A.mkv?token=test',3),
            (101,101,'/A.mkv',3),(102,102,'/B.mkv',3)
        """)
        db.execSQL("""
            INSERT INTO movie(_id,video_id,name_movie,year_movie,m_online_id) VALUES
            (101,100,'Dune',1984,501),(102,101,'Other',2000,0),(103,102,'Other',2000,0)
        """)
        db.execSQL("UPDATE files SET Archos_traktSeen=1 WHERE _id=100")
        assertEquals(2, repo.count())
        val movie = repo.load().single { !it.episode }
        assertEquals(3, movie.files.size)
        assertEquals("smb://nas/share", movie.files.single { it.id == 100L }.folder)
        assertEquals("A.mkv", movie.files.single { it.id == 100L }.name)
        db.execSQL("UPDATE files SET Archos_smbserver=987 WHERE _id=100")
        db.execSQL("UPDATE files SET Archos_hiddenByUser=1 WHERE _id=15")
        assertEquals(1, repo.count())
        assertTrue(repo.load().single().episode)
        db.execSQL("UPDATE episode SET season_episode=2 WHERE video_id=11")
        assertEquals(0, repo.count())
        db.execSQL("UPDATE episode SET season_episode=1 WHERE video_id=11")
        db.execSQL("UPDATE files SET volume_hidden=1 WHERE _id=11")
        assertEquals(0, repo.count())
        assertTrue(repo.load().isEmpty())
    }

    @Test
    fun nonScrapedRowsFollowHomeVisibilityWithoutMergingFiles() = runBlocking {
        db.execSQL("""
            INSERT INTO files(_id,remote_id,_data,title,media_type,ArchosMediaScraper_id,duration,date_added) VALUES
            (100,100,'/A/Clip #1.mkv','Clip',3,0,70000,30),
            (101,101,'smb://user:pass@nas/share/B/Clip%20%231.mkv?token=test','Clip',3,-2,50000,40),
            (102,102,'/A/Private.mp4','Private',3,-1,0,20),
            (103,103,'/A/Hidden.mkv','Hidden',3,0,0,10)
        """)
        db.execSQL("UPDATE files SET Archos_hiddenByUser=1 WHERE _id=103")
        db.execSQL("UPDATE files SET Archos_traktSeen=1 WHERE _id=102")
        db.execSQL("INSERT INTO videothumbnails(video_id,_data) VALUES(100,'/small.jpg'),(100,'/large.jpg')")
        val repo = NonScrapedRepository(app)
        val all = repo.load()
        assertEquals(app.contentResolver.queryNonScrapedCount(false), all.size)
        val fallback = VideoQuerySpec.nonScrapedVideosSql(false, indexed = false)
        checkNotNull(app.contentResolver.queryRaw(fallback, VideoQuerySpec.nonScrapedCount(false).selectionArgs)).use {
            assertEquals(all.size, it.count)
        }
        val rows = all.filter { it.id in 100L..103L }
        assertEquals(listOf(100L, 101L, 102L), rows.map { it.id })
        assertEquals(listOf("Clip #1.mkv", "Clip #1.mkv"), rows.take(2).map { it.name })
        assertEquals("smb://nas/share/B", rows[1].folder)
        assertTrue(rows.first().video.posterUri != null)
        val filter = MissingFilter(MissingSort.DURATION)
        assertEquals(listOf("101", "100", "102"), missingRows(rows, filter) { "" }.map { it.key })
        assertEquals(listOf("101"), missingRows(rows, filter.copy(search = "SHARE")) { "" }.map { it.key })
        val groups = missingRows(rows, filter.copy(group = MissingGroup.FOLDER)) { "" }
        assertEquals(2, groups.single { it.key == "/A" }.count)
        assertEquals(3, missingRows(rows, filter.copy(group = MissingGroup.STATUS)) { it.toString() }.size)
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        prefs.edit().putBoolean(VideoPreferencesCommon.KEY_HIDE_WATCHED, true).apply()
        try {
            val visible = repo.load()
            assertEquals(app.contentResolver.queryNonScrapedCount(true), visible.size)
            assertFalse(visible.any { it.id == 102L })
        } finally {
            // The thumbnail DELETE trigger uses a native filesystem function absent in Robolectric.
            db.execSQL("UPDATE videothumbnails SET video_id=-1 WHERE video_id=100")
            prefs.edit().remove(VideoPreferencesCommon.KEY_HIDE_WATCHED).apply()
        }
    }

    @Test
    fun manualIdentificationKeepsEpisodeNumbersAndOnlyUpdatesTheChosenFile() = runBlocking {
        // applyBatch uses the second authority of VideoProvider. Initialize it on the main thread.
        Robolectric.setupContentProvider(VideoProvider::class.java, ScraperStore.AUTHORITY)
        val episode = VideoMatch.online(SearchResult().apply {
            setTvShow()
            setTitle("Series")
            setYear("2020")
            setOriginSearchSeason(2)
            setOriginSearchEpisode(3)
        })
        assertEquals("S02E03 · 2020", episode.subtitle)
        db.execSQL("""
            INSERT INTO files(_id,remote_id,_data,title,media_type,ArchosMediaScraper_id) VALUES
            (100,100,'/A/Clip.mkv','Clip',3,-2),
            (101,101,'/B/Clip.mkv','Clip',3,-2)
        """)
        val unmatched = NonScrapedRepository(app)
        val file = unmatched.load().single { it.id == 100L }.video
        val match = VideoMatch.local(MovieTags().apply { setTitle("Identified"); setOnlineId(1234L) })
        assertEquals("NFO", match.subtitle)
        val repository = VideoIdentificationRepository(app)
        repository.apply(file, match)
        assertEquals(listOf(101L), unmatched.load().map { it.id }.filter { it in 100L..101L })
        assertTrue(runCatching { repository.apply(file, match) }.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun explorerSortMenuKeepsClassicPreferenceValuesRegardlessOfMenuPosition() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        val repo = FileBrowserRepository(app)
        val values = listOf("name_asc", "name_desc", "date_desc", "date_asc", "size_desc", "size_asc")
        assertEquals(values.size, FileSort.entries.size)
        assertEquals(values.size, FileSort.entries.map { app.getString(it.label) }.distinct().size)
        for ((key, choice) in values.zip(FileSort.entries)) {
            repo.sort = choice
            assertEquals(key, prefs.getString(ListingFragment.SORT_PARAM_KEY, null))
            assertEquals(choice, FileBrowserRepository(app).sort)
        }
    }

    @Test
    fun explorerRescansOnlyTheIndexedNetworkRoot() = runBlocking {
        val uri = Uri.parse("smb://server/download/")
        val folder = BrowserFolder(uri, "download")
        val db = ShortcutDbAdapter.VIDEO
        val shortcut = ShortcutDbAdapter.Shortcut(folder.name, uri.toString().trimEnd('/'))
        assertTrue(db.addShortcut(app, shortcut))
        try {
            db.setRescanShortcut(app, false, folder.name)
            val state = ExplorerState(listOf(folder), FileSort.NAME_ASC, false,
                indexedRoots = NetworkRootRepository(app).indexedRootPaths())
            assertTrue(state.canRescan)
            for (other in listOf("smb://server/download/sub/", "ftp://server/download/", "file:///download/")) {
                assertFalse(state.copy(path = listOf(BrowserFolder(Uri.parse(other), folder.name))).canRescan)
            }

            val actions = FileBrowserActions(app)
            val options = actions.options(folder, true)
            assertTrue(FileAction.REFRESH in options.actions)
            assertFalse(FileAction.SCAN in options.actions)
            val before = shadowOf(app).broadcastIntents.size
            actions.changeFolder(folder, FileAction.SCAN)
            val scans = shadowOf(app).broadcastIntents.drop(before)
                .filter { it.action == ArchosMediaIntent.ACTION_VIDEO_SCANNER_SCAN_FILE }
            assertEquals(listOf(uri), scans.map { it.data })
        } finally {
            db.deleteShortcut(app, shortcut.id)
        }
    }

    @Test
    fun explorerMatchesPathsWithoutGroupingVersionsOrLosingSelection() = runBlocking {
        val repo = FileBrowserRepository(app)
        val paths = listOf("Dune1984.mkv", "Dune1984copy.mkv", "Ep1.mkv", "100% #2.mkv", "Clip.mp4")
        val dir = java.io.File(app.cacheDir, "local files").apply { mkdirs() }
        val files = paths.map { java.io.File(dir, it).apply { createNewFile() } }
        files.zip(listOf(13, 15, 10, 14)).forEach { (file, id) ->
            db.execSQL("UPDATE files SET _data=? WHERE _id=?", arrayOf(file.absolutePath, id))
        }
        val raw = repo.mapFiles(files.map { JavaFile2(it) }, false)
        assertEquals(5, raw.size)
        assertTrue(raw.all { it.video != null && !it.matched })
        assertFalse(FileAction.INDEX in fileActions(raw, true))
        db.execSQL("UPDATE show SET backdrop_show='/series.jpg' WHERE _id=3")
        db.execSQL("UPDATE episode SET picture_episode='/ep1.jpg' WHERE video_id=10")
        db.execSQL("UPDATE movie SET backdrop_movie='/dune.jpg' WHERE video_id=13")
        val matched = repo.matchLibrary(raw)
        assertEquals(listOf(13L, 15L, 10L, 14L, null), matched.map { it.card?.id })
        assertEquals(paths, matched.map { it.name })
        assertEquals("Dune", matched.first().displayTitle)
        assertEquals("1984", matched.first().rowSubtitle())
        assertEquals("2021", matched[3].rowSubtitle())
        assertEquals(java.io.File("/dune.jpg"), matched.first().thumbnailModels().first())
        assertEquals("Show", matched[2].displayTitle)
        assertEquals("S01E01 · First", matched[2].rowSubtitle())
        assertEquals(listOf(java.io.File("/ep1.jpg"), java.io.File("/series.jpg")), matched[2].thumbnailModels())
        assertEquals("Clip.mp4", matched.last().displayTitle)
        assertEquals("MP4", matched.last().rowSubtitle())
        assertTrue(matched.last().thumbnailModels().isEmpty())
        assertTrue(matched[2].watched)
        assertEquals(files.last().absolutePath, matched.last().video?.fileUri?.path)
        assertTrue(FileAction.INDEX in fileActions(matched.takeLast(1), true))
        assertFalse(FileAction.INDEX in fileActions(matched, true))
        assertTrue(FileAction.UNINDEX in fileActions(matched.take(2), true))
        assertFalse(FileAction.DELETE in fileActions(matched + BrowserFile(JavaFile2(dir)), true))

        // OK must work even when pressed before the batched lookup returns.
        assertEquals(FileAction.DETAILS, fileActions(raw.takeLast(1), false).first())
        val details = VideoDetailsRepository(app)
        val early = details.loadBaseDetails(-1L, source = raw.first().detailsSource().fileVideo())
        assertEquals(13L, early.uiState.videoId)
        assertEquals("Dune", early.uiState.title)
        assertEquals(14L, details.loadBaseDetails(-1L,
            source = raw[3].detailsSource().fileVideo()).uiState.videoId)
        val unindexed = details.loadBaseDetails(-1L,
            source = raw.last().detailsSource().fileVideo(), sourceWritable = false)
        assertFalse(unindexed.uiState.isIndexed)
        assertTrue(unindexed.uiState.isSourceReady)
        assertTrue(unindexed.uiState.title.contains("Clip"))
        assertEquals(files.last().absolutePath, unindexed.playbackVideo?.fileUri?.path)
        assertFalse(unindexed.uiState.canDelete)
        assertTrue(unindexed.uiState.actions.playback.isNotEmpty())

        val state = ExplorerState(emptyList(), FileSort.NAME_ASC, false, raw,
            selection = setOf(raw[0].key, raw.last().key))
        val sorted = state.withFiles(matched.reversed())
        assertEquals(listOf("Clip.mp4", "Dune1984.mkv"), sorted.selectedFiles().map { it.name })
        assertEquals(listOf("Clip.mp4"), sorted.withFiles(matched.drop(1)).selectedFiles().map { it.name })
    }

    @Test
    fun allMoviesRetainsSortInputsAndLooksUpExactReleaseDatesByMovieId() = runBlocking {
        db.execSQL("UPDATE files SET duration = 97000, date_added = 1701123456 WHERE _id=14")
        db.execSQL("UPDATE movie SET release_date_movie = '2021-10-22' WHERE _id=42")
        val repo = MoviesRepository(app)
        val item = repo.loadAllMovies().single { it.id == 14L }
        assertEquals(1701123456L, item.dateAdded)
        assertEquals(97000, item.durationMs)
        assertEquals(20211022, repo.releaseDates()[item.scraperId])
        val fallback = MovieQueries.buildAllMoviesSpec(false)
        val other = app.contentResolver.queryVideos(fallback).single { it.id == 14L }
        assertEquals(item.dateAdded, other.dateAdded)
        assertEquals(item.durationMs, other.durationMs)
        val prefs = LibrarySortPreferences(app)
        prefs.save(MovieViewTab.ALL, LibrarySort.RATING)
        prefs.save(AnimeViewTab.ALL_MOVIES, LibrarySort.ADDED)
        prefs.save(TvShowViewTab.ALL, LibrarySort.EPISODE_COUNT)
        prefs.save(MovieViewTab.BY_YEAR, LibrarySort.DURATION)
        val restored = LibrarySortPreferences(app)
        assertEquals(LibrarySort.RATING, restored.read(MovieViewTab.ALL))
        assertEquals(LibrarySort.ADDED, restored.read(AnimeViewTab.ALL_MOVIES))
        assertEquals(LibrarySort.EPISODE_COUNT, restored.read(TvShowViewTab.ALL))
        assertEquals(LibrarySort.DURATION, restored.read(MovieViewTab.BY_YEAR))
        assertNull(restored.read(AnimeViewTab.BY_YEAR))
    }

    @Test
    fun libraryGridsUseCompactIndexesAndMatchOriginalRows() {
        db.execSQL("INSERT INTO movie_collection(m_coll_id,m_coll_name) VALUES(8091,'Dune saga')")
        db.execSQL("UPDATE movie SET m_coll_id=8091 WHERE _id IN (41,42,43)")
        db.execSQL("INSERT INTO movie_posters(_id,movie_id,m_po_large_file) VALUES(900,41,'cover.jpg')")
        db.execSQL("INSERT INTO movie_backdrops(_id,movie_id,m_bd_large_file) VALUES(901,41,'wide.jpg')")
        db.execSQL("UPDATE movie SET m_poster_id=900,m_backdrop_id=901 WHERE _id IN (41,43)")
        db.execSQL("UPDATE movie SET cover_movie='cover.jpg',backdrop_movie='wide.jpg' WHERE _id=41")
        fun rows(sql: String) = db.rawQuery(sql, null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(List(cursor.columnCount) { cursor.getString(it) })
            }
        }
        fun checkGrid(vararg indexes: String, build: (Boolean) -> String) {
            val sql = build(true)
            val plan = rows("EXPLAIN QUERY PLAN $sql").joinToString()
            for (index in indexes) assertTrue(plan, plan.contains(index))
            val expected = rows(build(false))
            assertTrue(expected.isNotEmpty())
            assertEquals(expected, rows(sql))
        }
        db.execSQL("UPDATE episode SET aired_episode=1609754400000 WHERE _id=22")
        for (period in EpisodePeriod.entries) {
            checkGrid("idx_episode_grid", "idx_files_grid") {
                checkNotNull(BucketQueries.buildTvShowBucketsRawSql(
                    TvShowViewTab.EPISODES_BY_DATE, false, indexed = it, period = period
                ))
            }
        }
        checkGrid("idx_movie_grid", "idx_files_grid") {
            checkNotNull(BucketQueries.buildBucketsRawSql(MovieViewTab.BY_YEAR, false, indexed = it))
        }
        checkGrid("idx_movie_grid") { MovieQueries.buildMoviesRawSql(null, false, gridOnly = true, indexed = it) }
        checkGrid("idx_movie_saga_grid", "idx_files_grid") { CollectionQueries.buildCollectionsRawSql(null, false, it) }
        checkGrid("idx_episode_grid", "idx_files_grid") { TvShowQueries.buildTvShowsRawSql(null, false, indexed = it) }
        checkGrid("idx_episode_grid", "idx_files_grid") { TvShowQueries.buildTvShowsFastRawSql(null, true, indexed = it) }
    }

    @Test
    fun gridRetriesOriginalArtworkQueryWithoutIndex() = runBlocking {
        db.beginTransaction()
        try {
            db.execSQL("DROP INDEX idx_movie_grid")
            db.execSQL("INSERT INTO movie_posters(_id,movie_id,m_po_large_file) VALUES(910,41,'chosen.jpg')")
            db.execSQL("UPDATE movie SET m_poster_id=910,cover_movie='old.jpg' WHERE _id=41")
            val result = app.contentResolver.queryGrid {
                MovieQueries.buildMoviesRawSql(null, false, gridOnly = true, indexed = it)
            }
            checkNotNull(result).use {
                assertTrue(it.moveToFirst())
                assertEquals("chosen.jpg", it.getString(it.getColumnIndexOrThrow("cover")))
            }
        } finally {
            db.endTransaction()
        }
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
            assertTrue(direct.all { it.deferredMovieHero })
        }
    }

    @Test
    fun allMoviesRespectsAnimationSeparation() = runBlocking {
        db.execSQL("UPDATE movie SET m_genre_ids=',16,', name_movie='Animated' WHERE _id IN (41,43)")
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        val movies = MoviesRepository(app)
        prefs.edit().putBoolean(VideoPreferencesCommon.KEY_SEPARATE_ANIME_MOVIE_SHOW, true).apply()
        val grid = movies.loadAllMovies()
        assertEquals(2021, grid.single().year)
        assertEquals(1984, movies.loadAllMovies(animeOnly = true).single().year)

        prefs.edit().putBoolean(VideoPreferencesCommon.KEY_SEPARATE_ANIME_MOVIE_SHOW, false).apply()
        assertEquals(setOf(1984, 2021), movies.loadAllMovies().map { it.year }.toSet())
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
    fun sortInputsIncludeOnlyVisibleEpisodesAndTheSagaYearRange() = runBlocking {
        db.execSQL("UPDATE show SET premiered_show=946684800000 WHERE _id=3")
        db.execSQL("UPDATE files SET date_added=100 WHERE _id IN (10,11,12)")
        db.execSQL("UPDATE files SET date_added=301 WHERE _id=12")
        val shows = TvShowsRepository(app)
        val show = shows.loadAllTvShows().single()
        assertEquals(2, show.itemCount)
        assertEquals(946684800000L, show.premiereMs)
        assertEquals(301L, show.dateAdded)
        db.execSQL("INSERT INTO movie_collection(m_coll_id,m_coll_name) VALUES(8091,'Dune saga')")
        db.execSQL("UPDATE movie SET m_coll_id=8091 WHERE _id IN (41,42)")
        val saga = MoviesRepository(app).loadAllCollections().single()
        assertEquals(2, saga.itemCount)
        assertEquals(1984, saga.year)
        assertEquals(2021, saga.lastYear)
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
    fun versionsShareOnePosterAndKeepTheNextTitle() = runBlocking {
        db.execSQL("UPDATE movie SET name_movie='Z', sort_name_movie='Z' WHERE _id=42")
        val grid = MoviesRepository(app).loadAllMovies()
        assertEquals(2, grid.size)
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
    fun scanAndBulkScrapeDeferOnlyProviderChangesUntilOneFinalRefresh() = runBlocking {
        val manual = Channel<Unit>(Channel.UNLIMITED)
        val events = Channel<Unit>(Channel.UNLIMITED)
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        fun notifyWrites() {
            repeat(3) { app.contentResolver.notifyChange(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, null) }
            shadowOf(Looper.getMainLooper()).idle()
        }
        suspend fun expectQuiet() {
            delay(400) // Longer than the normal provider debounce.
            assertTrue(events.tryReceive().isFailure)
        }
        suspend fun expectRefresh() = withTimeout(5000) { events.receive() }

        LoaderUtils.beginNetworkScan()
        val observer = launch {
            LibraryChangeObserver(app).changes(manual.receiveAsFlow()).collect { events.send(Unit) }
        }
        try {
            try {
                expectRefresh() // Home can open during a scan.
                notifyWrites()
                expectQuiet()
                LoaderUtils.setPostScanScrapePending(true)
            } finally {
                LoaderUtils.endNetworkScan(app)
            }
            notifyWrites()
            expectQuiet()
            LoaderUtils.setBulkScrapeInProgress(true)
            LoaderUtils.clearPostScanScrapePending(app)
            notifyWrites()
            expectQuiet()

            manual.send(Unit)
            expectRefresh()
            prefs.edit().putBoolean(PREF_SHOW_LAST_PLAYED, false).apply()
            shadowOf(Looper.getMainLooper()).idle()
            expectRefresh()
            notifyWrites()
            expectQuiet()

            LoaderUtils.setBulkScrapeInProgress(false)
            LoaderUtils.clearPostScanScrapePending(app)
            shadowOf(Looper.getMainLooper()).idle()
            expectRefresh()
            expectQuiet()

            notifyWrites()
            expectRefresh()
        } finally {
            observer.cancelAndJoin()
            LoaderUtils.setBulkScrapeInProgress(false)
            LoaderUtils.setPostScanScrapePending(false)
            prefs.edit().remove(PREF_SHOW_LAST_PLAYED).apply()
        }
    }

    @Test
    fun downloadsFollowTheSelectedVersionAndSkipLocalEpisodesInBatches() = runBlocking {
        db.execSQL("UPDATE files SET _data='smb://nas/show/first.mkv' WHERE _id=10")
        db.execSQL("UPDATE files SET _data='webdavs://nas/show/second.mkv' WHERE _id=12")
        db.execSQL("UPDATE episode SET season_episode=2 WHERE _id=22")
        val details = VideoDetailsRepository(app)
        assertTrue(details.loadBaseDetails(10).uiState.canDownload)
        assertFalse(details.loadBaseDetails(11).uiState.canDownload)
        val shows = TvShowDetailsRepository(app)
        val mixed = shows.loadShowBase(3L, null)
        assertEquals(listOf(0, 1), mixed.uiState.seasons.map { it.downloadCount })
        assertEquals(mapOf(2 to listOf(Uri.parse("webdavs://nas/show/second.mkv"))), mixed.downloadsBySeason)

        db.execSQL("UPDATE files SET _data='sftp://nas/show/alternate.mkv' WHERE _id=11")
        val remote = shows.loadShowBase(3L, null)
        val winner = remote.episodesBySeason.getValue(1).single().videoId
        assertEquals(details.loadBaseDetails(winner).playbackVideo?.fileUri, remote.downloadsBySeason.getValue(1).single())
        assertEquals(listOf(1, 1), remote.uiState.seasons.map { it.downloadCount })
        db.execSQL("UPDATE files SET Archos_hiddenByUser=1 WHERE _id=12")
        assertEquals(setOf(1), shows.loadShowBase(3L, null).downloadsBySeason.keys)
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
    fun datePreferenceStartsFromClassicAndModernChangesAreIndependent() {
        val key = com.archos.mediacenter.video.leanback.tvshow.EpisodesByDateFragment::class.java.name + "_VIEW"
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        val modern = LibrarySortPreferences(app)
        assertEquals(EpisodePeriod.WEEK, modern.episodePeriod)
        prefs.edit().putInt(key, 1).apply()
        assertEquals(EpisodePeriod.MONTH, modern.episodePeriod)
        prefs.edit().putInt(key, 2).apply()
        assertEquals(EpisodePeriod.YEAR, modern.episodePeriod)
        modern.episodePeriod = EpisodePeriod.MONTH
        assertEquals(EpisodePeriod.MONTH, LibrarySortPreferences(app).episodePeriod)
        assertEquals(2, prefs.getInt(key, -1))
    }

    @Test
    fun episodeGroupsRespectCalendarBoundariesAndAnimationSeparation() = runBlocking {
        fun air(id: Int, date: String) {
            db.execSQL("UPDATE episode SET aired_episode=strftime('%s', '$date', 'utc') * 1000 WHERE _id=$id")
        }
        air(20, "2024-12-31 23:59:59")
        air(21, "2025-01-01 00:00:00")
        air(22, "2025-02-01 00:00:00")
        val shows = TvShowsRepository(app)
        val tab = TvShowViewTab.EPISODES_BY_DATE
        val months = shows.loadTvShowBuckets(tab, EpisodePeriod.MONTH)
        assertEquals(listOf("22", "21", "20"), months.map { it.idsCsv })
        assertEquals(3, months.map { it.label }.distinct().size)
        assertTrue(months.first().label.contains("2025"))
        val years = shows.loadTvShowBuckets(tab, EpisodePeriod.YEAR)
        assertEquals(listOf("2025", "2024"), years.map { it.label })
        assertEquals(setOf("21", "22"), years.first().idsCsv.split(',').toSet())
        assertEquals(months.first().id, years.first().id)
        assertEquals(listOf(12L, 11L), shows.loadEpisodesForBucket(years.first().idsCsv).map { it.id })
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        prefs.edit().putBoolean(VideoPreferencesCommon.KEY_SEPARATE_ANIME_MOVIE_SHOW, true).apply()
        db.execSQL("UPDATE show SET s_genre_ids=',16,' WHERE _id=3")
        for (mode in EpisodePeriod.entries) assertTrue(shows.loadTvShowBuckets(tab, mode).isEmpty())
        db.execSQL("UPDATE show SET s_genre_ids=NULL, s_genres='Animation' WHERE _id=3")
        assertTrue(shows.loadTvShowBuckets(tab, EpisodePeriod.MONTH).isEmpty())
        prefs.edit().putBoolean(VideoPreferencesCommon.KEY_SEPARATE_ANIME_MOVIE_SHOW, false).apply()
        assertEquals(years, shows.loadTvShowBuckets(tab, EpisodePeriod.YEAR))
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
    fun separateAnimationFiltersSeriesBeforeGroupingAndKeepsSearchInclusive() = runBlocking {
        db.execSQL("UPDATE show SET rating_show=7.8 WHERE _id=3")
        db.execSQL("""
            INSERT INTO show(_id,s_online_id,name_show,sort_name_show,rating_show,s_genre_ids,s_genres) VALUES
            (101,101,'Space','Space',7.4,',16,18,','Adventure'),
            (102,102,'Cartoon','Cartoon',9.2,NULL,'Animation')
        """)
        db.execSQL("UPDATE episode SET show_episode=101 WHERE _id=21")
        db.execSQL("UPDATE episode SET show_episode=102 WHERE _id=22")
        db.execSQL("INSERT INTO genre(_id,name_genre) VALUES(101,'Adventure'),(102,'Animation')")
        db.execSQL("INSERT INTO belongs_show(show_belongs,genre_belongs) VALUES(3,101),(101,101),(101,102),(102,102)")
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        val shows = TvShowsRepository(app)
        val tabs = listOf(TvShowViewTab.BY_ALPHA, TvShowViewTab.BY_RATING, TvShowViewTab.BY_GENRE)
        prefs.edit().putBoolean(VideoPreferencesCommon.KEY_SEPARATE_ANIME_MOVIE_SHOW, true).apply()
        for (tab in tabs) {
            val group = shows.loadTvShowBuckets(tab).single()
            assertEquals(tab.name, 1, group.count)
            assertEquals(tab.name, "3", group.idsCsv)
            assertEquals(3L, shows.loadTvShowsForBucket(group.idsCsv).single().id)
        }
        assertEquals(3L, shows.loadAllTvShows().single().id)
        assertEquals(setOf(101L, 102L), shows.loadAllTvShows(animeOnly = true).map { it.id }.toSet())
        val results = LibrarySearchRepository(app).search("space", 1)
        assertEquals(101L, results.sections.getValue(SearchKind.SHOWS).single().id)

        prefs.edit().putBoolean(VideoPreferencesCommon.KEY_SEPARATE_ANIME_MOVIE_SHOW, false).apply()
        for (tab in tabs) {
            val groups = shows.loadTvShowBuckets(tab)
            assertEquals(tab.name, 2, groups.size)
            assertEquals(tab.name, setOf("3", "101", "102"), groups.flatMap { it.idsCsv.split(',') }.toSet())
        }
        assertEquals(3, shows.loadAllTvShows().size)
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
        PreferenceManager.getDefaultSharedPreferences(app).edit()
            .putBoolean(VideoPreferencesCommon.KEY_SEPARATE_ANIME_MOVIE_SHOW, false).apply()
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
    fun lastPlayedCardsMatchProviderAndRecoverWithoutPlaybackIndex() = runBlocking {
        val resolver = app.contentResolver
        db.beginTransaction()
        try {
            db.execSQL("UPDATE show SET s_imdb_id='tt3' WHERE _id=3")
            db.execSQL("UPDATE files SET Archos_lastTimePlayed=100 WHERE _id BETWEEN 10 AND 15")
            db.execSQL("UPDATE files SET Archos_lastTimePlayed=200 WHERE _id=12")
            db.execSQL("UPDATE files SET Archos_traktSeen=1 WHERE _id=14")
            db.execSQL("UPDATE files SET Archos_hiddenByUser=1 WHERE _id=15")
            db.execSQL("INSERT INTO files(_id,remote_id,_data,media_type,title,archos_title,Archos_lastTimePlayed) " +
                "VALUES(16,16,'/raw.mkv',3,'Raw','Local title',300)")
            suspend fun compare(indexed: Boolean) {
                for (hide in listOf(false, true)) for (smart in listOf(false, true)) {
                    val spec = VideoQuerySpec.lastPlayed(hide, smart)
                    val expected = resolver.queryVideos(spec)
                    if (indexed) {
                        val raw = resolver.queryVideosRawWithRowCount(HomeCardQueries.played(hide, spec))
                        assertEquals(expected, raw?.first)
                    }
                    assertEquals(expected, resolver.queryLastPlayed(hide, smart))
                }
            }
            compare(true)
            val count = resolver.queryNonScrapedCount(false)
            assertTrue(count > 0)
            db.execSQL("DROP INDEX idx_video_last_played_desc")
            db.execSQL("DROP INDEX files_scraper_idx")
            compare(false)
            assertEquals(count, resolver.queryNonScrapedCount(false))
        } finally {
            db.endTransaction()
        }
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
                assertEquals(reference, resolver.queryLastAdded(hide, smart))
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
    fun smartAddedIncludesCutoffTiesAndFallsBackForSparseGroupsOrMissingIndex() = runBlocking {
        val resolver = app.contentResolver
        db.beginTransaction()
        try {
            // 2,047 newer episodes of one show. Every movie ties for the next place,
            // including the two copies of tt1. Limiting files would lose the movies.
            db.execSQL("UPDATE show SET s_imdb_id='tt3' WHERE _id=3")
            db.execSQL("UPDATE files SET date_added=100")
            for (id in 100..160) {
                db.execSQL("INSERT INTO files(_id,remote_id,_data,media_type,date_added) " +
                    "VALUES($id,$id,'/$id.mkv',3,100)")
                db.execSQL("INSERT INTO movie(_id,video_id,name_movie,m_imdb_id) VALUES($id,$id,'F$id','tt$id')")
            }
            db.execSQL("INSERT INTO files(_id,remote_id,_data,media_type,date_added) " +
                "SELECT a._id*1000+b._id,a._id*1000+b._id,'/ep'||a._id||'-'||b._id,3,200 " +
                "FROM files a CROSS JOIN files b LIMIT 2047")
            db.execSQL("INSERT INTO episode(_id,video_id,show_episode,name_episode,season_episode,number_episode) " +
                "SELECT _id,_id,3,'Episode',1,_id FROM files WHERE date_added=200")
            db.execSQL("UPDATE files SET Archos_traktSeen=1 WHERE _id=100")
            suspend fun compare(expectedRecent: Int?) {
                for (hide in listOf(false, true)) {
                    val expected = resolver.queryVideos(VideoQuerySpec.lastAdded(hide, true)).map { it.id }
                    if (expectedRecent != null) {
                        val recent = checkNotNull(resolver.queryVideosRawWithRowCount(VideoQuerySpec.recentSmartAddedSql(hide)))
                        assertEquals(expectedRecent, recent.second)
                        if (expectedRecent == 50) {
                            assertEquals(resolver.queryVideos(VideoQuerySpec.lastAdded(hide, true)), recent.first)
                        }
                    }
                    assertEquals(expected, resolver.queryLastAdded(hide, true).map { it.id })
                }
            }
            compare(50)
            db.execSQL("UPDATE files SET date_added=200 WHERE _id=12")
            compare(1)
            db.execSQL("DROP INDEX idx_video_date_added")
            compare(null)
        } finally {
            db.endTransaction()
        }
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
    fun focusedMovieLoadsPlotSeparatelyAndChecksBothIds() = runBlocking {
        db.execSQL("UPDATE movie SET plot_movie='Full synopsis' WHERE _id=42")
        val repo = MoviesRepository(app)
        val item = repo.loadAllMovies().single { it.id == 14L }
        assertTrue(item.deferredMovieHero)
        assertEquals("", item.plot)
        val hero = repo.loadMovieHero(item)
        assertEquals("Full synopsis", hero.plot)
        assertEquals(item.posterModel, hero.backdropModel)
        assertFalse(hero.deferredMovieHero)
        assertEquals("", repo.loadMovieHero(item.copy(id = 13L)).plot)
    }

    @Test
    fun gridMatchesFullTitleOrderAndVisibility() = runBlocking {
        db.execSQL("UPDATE movie SET m_genre_ids=',16,' WHERE _id IN (41,43)")
        db.execSQL("UPDATE movie SET name_movie=NULL WHERE _id=41")
        db.execSQL("UPDATE files SET title='Dune' WHERE _id=13")
        val resolver = app.contentResolver
        suspend fun ids(grid: Boolean, anime: Boolean, hide: Boolean): List<Long> {
            val filter = if (anime) "m_genre_ids LIKE '%,16,%'" else null
            val sql = MovieQueries.buildMoviesRawSql(filter, hide, gridOnly = grid)
            return checkNotNull(resolver.queryRaw(sql)).use { c ->
                buildList { while (c.moveToNext()) add(c.getLong(0)) }
            }
        }
        assertEquals(listOf(13L, 14L, 15L), ids(false, false, false))
        for (anime in listOf(false, true)) {
            assertEquals(ids(false, anime, false), ids(true, anime, false))
        }
        db.execSQL("UPDATE files SET bookmark=-2 WHERE _id=13")
        db.execSQL("UPDATE files SET Archos_smbserver=17 WHERE _id=14")
        assertEquals(listOf(15L), ids(true, false, true))
        db.execSQL("UPDATE files SET Archos_hiddenByUser=1 WHERE _id=13")
        assertEquals(listOf(15L), ids(true, true, false))
    }

    private suspend fun HomeVideoItem.withResolvedGridBadges() = copy(
        technicalBadges = deferredBadges?.let { VideoBadgeFormatter.badgesFor(it) } ?: technicalBadges,
        deferredBadges = null,
        deferredMovieHero = false
    )

    @Test
    fun compactMovieRowsMatchPlaybackObjectsForLocalAndNetworkFiles() = runBlocking {
        db.execSQL("UPDATE movie SET rating_movie=8.25, cover_movie='/posters/A%20B.jpg' WHERE _id=41")
        db.execSQL("UPDATE movie SET m_online_id=NULL,year_movie=NULL,rating_movie=NULL WHERE _id=42")
        db.execSQL("UPDATE files SET duration=80000, bookmark=20000, width=1728, height=800, " +
            "Archos_videoStereo=1, _data='smb://nas/Film%20A.x265.DTS.5.1.mkv' WHERE _id=13")
        db.execSQL("UPDATE files SET width=NULL,height=NULL,Archos_videoDefinition=1," +
            "Archos_traktSeen=1 WHERE _id=14")
        db.execSQL("UPDATE files SET width=3840,height=2160 WHERE _id=15")
        suspend fun compare(): List<Long> {
            val actual = MoviesRepository(app).loadAllMovies()
            val full = MovieQueries.buildMoviesRawSql(null, hideWatched = false)
            val reference = checkNotNull(app.contentResolver.queryVideosRawWithRowCount(full)).first
            assertEquals(reference, actual.map { it.withResolvedGridBadges() })
            return actual.map { it.id }
        }
        // A partial copy wins until any version is marked watched.
        assertEquals(listOf(13L, 14L), compare())
        db.execSQL("UPDATE files SET bookmark=-2 WHERE _id=15")
        assertEquals(listOf(15L, 14L), compare())
    }

    @Test
    fun completeGridKeepsVersionWinnersAndResolvesDeferredBadgesLikeEagerMapping() = runBlocking {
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
        db.execSQL("UPDATE files SET bookmark=12345,width=3840,height=2160 WHERE _id=391")
        val grid = MoviesRepository(app).loadAllMovies()
        val sql = MovieQueries.buildMoviesRawSql(null, hideWatched = false)
        val reference = checkNotNull(app.contentResolver.queryVideosRawWithRowCount(sql)).first
        // The first single copy can defer just like a poster far down the grid.
        val firstSingle = grid.first { it.year == 2021 }
        assertTrue(grid.indexOf(firstSingle) < 48)
        assertEquals(1, firstSingle.deferredBadges?.versionCount)
        // The two 1984 copies tie on resolution, so reuse the winning profile.
        val tied = grid.single { it.year == 1984 }
        assertTrue(tied.deferredBadges == null)
        assertTrue("×2" in tied.technicalBadges)
        // Quick Select can seed Details with both cheap labels before focus settles.
        val winner = grid.single { it.id == 391L }
        assertEquals(listOf("UHD", "×2"), winner.technicalBadges)
        assertEquals(2, winner.deferredBadges?.versionCount)
        assertEquals(reference, grid.map { it.withResolvedGridBadges() })
    }
}
