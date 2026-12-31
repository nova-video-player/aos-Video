// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.browser.loader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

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

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class LastAddedLoaderTest {
    private Application app;
    private SQLiteDatabase db;
    private boolean previousSmart;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        Robolectric.setupContentProvider(VideoProvider.class, VideoStore.AUTHORITY);
        db = VideoDb.get(app);
        // Robolectric can retain the provider between tests. Roll back each fixture.
        db.beginTransaction();
        db.delete("movie", null, null);
        db.delete("files", null, null);
        previousSmart = LoaderUtils.mSmartRecentlyRows;
        LoaderUtils.mSmartRecentlyRows = true;
    }

    @After
    public void tearDown() {
        LoaderUtils.mSmartRecentlyRows = previousSmart;
        db.endTransaction();
    }

    private void populate(int count) {
        String sequence = "WITH RECURSIVE seq(i) AS (SELECT 1 UNION ALL SELECT i+1 FROM seq WHERE i<" + count + ") ";
        db.execSQL(sequence + "INSERT INTO files(_id,remote_id,_data,title,date_added,media_type,volume_hidden,"
                + "Archos_hiddenByUser,Archos_smbserver,Archos_lastTimePlayed)"
                + " SELECT i,i,'/movie-'||i,'Movie '||i,i,3,0,0,0,0 FROM seq");
        db.execSQL(sequence + "INSERT INTO movie(_id,video_id,name_movie,m_imdb_id,release_date_movie)"
                + " SELECT i,i,'Movie '||i,'tt'||i,date(i,'unixepoch') FROM seq");
    }

    private List<Long> ids(LastAddedLoader loader, boolean full) {
        try (Cursor cursor = full ? app.getContentResolver().query(loader.getUri(),
                loader.getProjection(), loader.getSelection(), null, loader.getSortOrder())
                : loader.loadInBackground()) {
            List<Long> ids = new ArrayList<>();
            int column = cursor.getColumnIndexOrThrow("_id");
            while (cursor.moveToNext()) ids.add(cursor.getLong(column));
            return ids;
        }
    }

    @Test
    public void smallLibraryAndPlainModeKeepClassicResults() {
        populate(12);
        LastAddedLoader smart = new LastAddedLoader(app);
        assertEquals(12, ids(smart, false).size());
        LoaderUtils.mSmartRecentlyRows = false;
        LastAddedLoader plain = new LastAddedLoader(app);
        assertEquals(ids(plain, true), ids(plain, false));
    }

    @Test
    public void smartRowsKeepAllCutoffTiesAndFallBackForSparseGroups() {
        populate(3000);
        db.execSQL("UPDATE files SET date_added=3000 WHERE _id>=500");
        db.execSQL("UPDATE movie SET release_date_movie=date('2000-01-01','+'||(3000-_id)||' days')");
        db.execSQL("UPDATE files SET Archos_hiddenByUser=1 WHERE _id=500");
        db.execSQL("UPDATE files SET Archos_lastTimePlayed=42 WHERE _id=501");
        db.execSQL("UPDATE files SET volume_hidden=1 WHERE _id=502");
        db.execSQL("UPDATE files SET bookmark=-2 WHERE _id=503");
        LastAddedLoader loader = new LastAddedLoader(app);
        loader.getV4CursorLoader(false, true);
        List<Long> actual = ids(loader, false);
        assertEquals(ids(loader, true), actual);
        assertEquals(Long.valueOf(504), actual.get(0));
        db.execSQL("UPDATE movie SET m_imdb_id='same' WHERE _id>=500");
        db.execSQL("UPDATE files SET date_added=_id");
        assertEquals(ids(loader, true), ids(loader, false));
        assertEquals(50, ids(loader, false).size());
    }

    @Test
    public void largeLibraryMatchesTheFullGroupedQuery() {
        populate(12000);
        LastAddedLoader loader = new LastAddedLoader(app);
        List<Long> full = ids(loader, true);
        assertEquals(50, full.size());
        assertEquals(full, ids(loader, false));
        long start = System.nanoTime();
        for (int i = 0; i < 3; i++) assertEquals(full, ids(loader, true));
        long middle = System.nanoTime();
        for (int i = 0; i < 3; i++) assertEquals(full, ids(loader, false));
        System.out.println("LastAdded 12k, three runs in ms, full=" + (middle - start) / 1000000
                + " recent=" + (System.nanoTime() - middle) / 1000000);
        assertTrue(full.contains(12000L));
    }
}
