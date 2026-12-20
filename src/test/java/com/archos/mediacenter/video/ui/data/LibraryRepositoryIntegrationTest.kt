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
import android.database.sqlite.SQLiteDatabase
import androidx.preference.PreferenceManager
import com.archos.environment.ArchosUtils
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.viewmodel.filterItemsByScraperIdsCsv
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediaprovider.VideoDb
import com.archos.mediaprovider.video.VideoProvider
import com.archos.mediaprovider.video.VideoStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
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
        db.delete("files", "_id BETWEEN 10 AND 16", null)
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
    fun alphabeticalBucketKeepsRemakesAndEveryFileOfEachMovie() = runBlocking {
        val repo = MoviesRepository(app)
        for (ignoreArticles in listOf(false, true)) {
            PreferenceManager.getDefaultSharedPreferences(app).edit()
                .putBoolean(VideoPreferencesCommon.KEY_SORT_IGNORE_ARTICLES, ignoreArticles).apply()
            val bucket = repo.loadBuckets(MovieViewTab.BY_ALPHA).single()
            assertEquals(2, bucket.count)
            assertEquals(setOf("41", "42", "43"), bucket.movieIdsCsv.split(',').toSet())
            val direct = repo.loadMoviesForBucket(bucket.movieIdsCsv)
            assertEquals(setOf(1984, 2021), direct.map { it.year }.toSet())
            val all = repo.loadAllMovies()
            assertEquals(all.map { it.id }, direct.map { it.id })
            assertEquals(direct, filterItemsByScraperIdsCsv(all, bucket.movieIdsCsv))
        }
    }
}
