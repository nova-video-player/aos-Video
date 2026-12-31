// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.browser.loader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.loader.content.CursorLoader;

import com.archos.mediaprovider.VideoDb;
import com.archos.mediaprovider.video.LoaderUtils;
import com.archos.mediaprovider.video.VideoProvider;
import com.archos.mediaprovider.video.VideoStore;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class LibraryQueriesTest {
    private Application app;
    private SQLiteDatabase db;
    private boolean previousHide;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        Robolectric.setupContentProvider(VideoProvider.class, VideoStore.AUTHORITY);
        db = VideoDb.get(app);
        db.beginTransaction();
        previousHide = LoaderUtils.mMustHideWatchedVideo;
        LoaderUtils.mMustHideWatchedVideo = false;
        for (String table : new String[]{"belongs_show", "episode", "show", "movie", "movie_collection", "files", "genre"}) {
            db.delete(table, null, null);
        }
        db.execSQL("INSERT INTO files(_id,remote_id,_data,title,media_type,volume_hidden,Archos_hiddenByUser,"
                + "Archos_smbserver,bookmark,Archos_traktSeen) VALUES"
                + "(1,1,'/a','a',3,0,0,0,-2,0),(2,2,'/b','b',3,0,0,0,-2,0),"
                + "(3,3,'/c','c',3,0,0,0,0,0),(4,4,'/d','d',3,0,1,0,-2,1),"
                + "(5,5,'/e','e',3,1,0,0,-2,1),(6,6,'/f','f',3,0,0,42,-2,1)");
    }

    @After
    public void tearDown() {
        LoaderUtils.mMustHideWatchedVideo = previousHide;
        db.endTransaction();
    }

    private void episodes() {
        db.execSQL("INSERT INTO show(_id,name_show,sort_name_show,rating_show,s_genre_ids) VALUES"
                + "(10,'Drama','Drama',8.5,',18,'),(11,'Offline','Offline',7,',16,')");
        db.execSQL("INSERT INTO episode(video_id,show_episode,season_episode,number_episode) VALUES"
                + "(1,10,0,1),(2,10,0,1),(3,10,0,2),(4,10,0,2),(5,11,1,1),(6,11,1,2)");
    }

    private static void counts(CursorLoader loader, String total, String watched, int expected) {
        try (Cursor c = loader.loadInBackground()) {
            assertEquals(1, c.getCount());
            assertTrue(c.moveToFirst());
            assertEquals(2, c.getInt(c.getColumnIndexOrThrow(total)));
            assertEquals(expected, c.getInt(c.getColumnIndexOrThrow(watched)));
        }
    }

    @Test
    public void specialsCountOncePerVisibleEpisodeAndHonorTrakt() {
        episodes();
        counts(new AllTvshowsLoader(app), "episode_count", "episode_watched_count", 1);
        counts(new SeasonsLoader(app, 10), "episode_total_count", "episode_watched_count", 1);
        db.execSQL("UPDATE files SET Archos_traktSeen=1 WHERE _id=3");
        counts(new TvshowLoader(app, 10), "episode_count", "episode_watched_count", 2);
        counts(new SeasonsLoader(app, 10), "episode_total_count", "episode_watched_count", 2);
    }

    @Test
    public void collectionsUseVisibleMovieArtAndCountTitlesWithoutImdb() {
        db.execSQL("INSERT INTO movie_collection(m_coll_id,m_coll_name) VALUES(10,'Saga')");
        db.execSQL("INSERT INTO movie(video_id,m_coll_id,m_online_id,cover_movie,backdrop_movie) VALUES"
                + "(1,10,23,'/poster','/backdrop'),(2,10,23,NULL,NULL),(3,10,NULL,NULL,NULL),"
                + "(4,10,42,'/hidden','/hidden')");
        counts(new AllCollectionsLoader(app), "collection_movie_count", "collection_movie_watched_count", 1);
        try (Cursor c = new AllCollectionsLoader(app).loadInBackground()) {
            assertTrue(c.moveToFirst());
            assertEquals(0, c.getInt(c.getColumnIndexOrThrow("Archos_traktSeen")));
            assertEquals(0, c.getInt(c.getColumnIndexOrThrow("Archos_traktLibrary")));
            assertEquals("/poster", c.getString(c.getColumnIndexOrThrow("m_coll_po_large_file")));
            assertEquals("/backdrop", c.getString(c.getColumnIndexOrThrow("m_coll_bd_large_file")));
        }
        db.execSQL("UPDATE files SET Archos_traktSeen=1, Archos_traktLibrary=2 WHERE _id=1");
        db.execSQL("UPDATE movie_collection SET m_coll_po_large_file='/saga'");
        db.execSQL("UPDATE files SET Archos_traktSeen=1 WHERE _id=3");
        counts(new CollectionLoader(app, 10), "collection_movie_count", "collection_movie_watched_count", 2);
        try (Cursor c = new AllCollectionsLoader(app).loadInBackground()) {
            assertTrue(c.moveToFirst());
            assertEquals(1, c.getInt(c.getColumnIndexOrThrow("Archos_traktSeen")));
            assertEquals(0, c.getInt(c.getColumnIndexOrThrow("Archos_traktLibrary")));
            assertEquals("/saga", c.getString(c.getColumnIndexOrThrow("m_coll_po_large_file")));
        }
    }

    @Test
    public void categoriesCountEachVisibleShowOnceAndApplyHideWatched() {
        episodes();
        db.execSQL("INSERT INTO genre(_id,name_genre) VALUES(101,'Drama')");
        db.execSQL("INSERT INTO belongs_show(show_belongs,genre_belongs) VALUES(10,101)");
        for (CursorLoader loader : new CursorLoader[]{new TvshowsByAlphaLoader(app),
                new TvshowsByGenreLoader(app), new TvshowsByRatingLoader(app),
                new TvshowsNoAnimeByAlphaLoader(app), new TvshowsNoAnimeByRatingLoader(app),
                new TvshowsNoAnimeByGenreLoader(app)}) {
            try (Cursor c = loader.loadInBackground()) {
                assertEquals(1, c.getCount());
                assertTrue(c.moveToFirst());
                assertEquals("10", c.getString(c.getColumnIndexOrThrow("list")));
                assertEquals(1, c.getInt(c.getColumnIndexOrThrow("number")));
            }
        }
        db.execSQL("UPDATE show SET s_genre_ids=',16,' WHERE _id=10");
        try (Cursor c = new AnimeShowsByAlphaLoader(app).loadInBackground()) {
            assertEquals(1, c.getCount());
        }
        try (Cursor c = new TvshowsNoAnimeByAlphaLoader(app).loadInBackground()) {
            assertEquals(0, c.getCount());
        }
        db.execSQL("UPDATE files SET Archos_traktSeen=1 WHERE _id=3");
        CursorLoader hidden = (CursorLoader) new TvshowsByRatingLoader(app).getV4CursorLoader(false, true);
        try (Cursor c = hidden.loadInBackground()) {
            assertEquals(0, c.getCount());
        }
    }

    @Test
    public void homeBadgeMatchesBrowserWithStaleScraperIdsAndHiddenFiles() {
        db.execSQL("UPDATE files SET ArchosMediaScraper_id=77 WHERE _id=3");
        db.execSQL("INSERT INTO movie(video_id,name_movie) VALUES(1,'Film')");
        for (boolean hide : new boolean[]{false, true}) {
            LoaderUtils.mMustHideWatchedVideo = hide;
            try (Cursor count = new NonScrapedVideosCountLoader(app).loadInBackground();
                 Cursor browser = new NonScrapedVideosLoader(app).loadInBackground()) {
                assertEquals(hide ? 1 : 2, browser.getCount());
                assertEquals(browser.getCount(), NonScrapedVideosCountLoader.getNonScrapedVideoCount(count));
            }
        }
    }
}
