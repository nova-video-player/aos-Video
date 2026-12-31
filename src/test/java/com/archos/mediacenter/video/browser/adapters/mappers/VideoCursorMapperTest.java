// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.browser.adapters.mappers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.database.MatrixCursor;
import android.provider.BaseColumns;
import android.provider.MediaStore;

import com.archos.mediacenter.video.browser.adapters.object.Episode;
import com.archos.mediacenter.video.browser.adapters.object.Movie;
import com.archos.mediacenter.video.browser.adapters.object.Video;
import com.archos.mediacenter.video.browser.loader.VideoLoader;
import com.archos.mediaprovider.video.VideoStore;
import com.archos.mediaprovider.video.VideoStore.Video.VideoColumns;
import com.archos.mediascraper.BaseTags;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class VideoCursorMapperTest {
    private static final long FILE_SIZE = 5L * 1024 * 1024 * 1024;

    @Test
    public void moviesAndEpisodesKeepMeasuredAndGuessedFormatsSeparate() {
        Video movie = map(BaseTags.MOVIE, null, null);
        Video episode = map(BaseTags.TV_SHOW, null, null);
        assertTrue(movie instanceof Movie);
        assertTrue(episode instanceof Episode);
        for (Video video : new Video[]{movie, episode}) {
            assertFormats(video);
            assertEquals(VideoColumns.ARCHOS_DEFINITION_720P, video.getNormalizedDefinition());
        }
    }

    @Test
    public void unscrapedFileKeepsLargeSizeDimensionsAndAudioMetadata() {
        Video video = map(0, 3840, 2160);
        assertEquals(Video.class, video.getClass());
        assertEquals(FILE_SIZE, video.getSize());
        assertEquals(VideoColumns.ARCHOS_DEFINITION_4K, video.getNormalizedDefinition());
        assertEquals(6, video.getCalculatedBestAudiotrack());
        assertEquals(2, video.getOccurencies());
        assertFormats(video);
    }

    private static void assertFormats(Video video) {
        assertEquals("AV1", video.getCalculatedVideoFormat());
        assertEquals("DTS", video.getCalculatedBestAudioFormat());
        assertEquals("H264", video.getGuessedVideoFormat());
        assertEquals("AC3", video.getGuessedAudioFormat());
    }

    private static Video map(int type, Integer width, Integer height) {
        String[] columns = {
                BaseColumns._ID, VideoStore.MediaColumns.DATA, VideoLoader.COLUMN_NAME,
                VideoLoader.COLUMN_COUNT, VideoLoader.COLUMN_COVER_PATH, VideoLoader.COLUMN_DATE,
                VideoLoader.COLUMN_RATING, VideoLoader.COLUMN_PLOT, VideoColumns.SCRAPER_CONTENT_RATING,
                VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE, VideoColumns.SCRAPER_ONLINE_ID,
                VideoColumns.SCRAPER_MOVIE_ID, VideoColumns.SCRAPER_EPISODE_ID,
                VideoColumns.SCRAPER_E_SEASON, VideoColumns.SCRAPER_E_EPISODE,
                VideoColumns.SCRAPER_E_NAME, VideoColumns.SCRAPER_E_PICTURE, VideoColumns.SCRAPER_TITLE,
                VideoColumns.DURATION, VideoColumns.BOOKMARK, VideoColumns.ARCHOS_LAST_TIME_PLAYED,
                VideoColumns.SUBTITLE_COUNT_EXTERNAL, VideoColumns.ARCHOS_VIDEO_STEREO,
                VideoColumns.ARCHOS_VIDEO_DEFINITION, VideoColumns.ARCHOS_TRAKT_SEEN,
                VideoColumns.ARCHOS_TRAKT_LIBRARY, VideoColumns.ARCHOS_HIDDEN_BY_USER,
                VideoColumns.NOVA_PINNED, VideoColumns.SIZE,
                VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_CHANNELS,
                VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT,
                VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT, VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT,
                VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT, MediaStore.Video.VideoColumns.WIDTH,
                MediaStore.Video.VideoColumns.HEIGHT
        };
        try (MatrixCursor cursor = new MatrixCursor(columns)) {
            cursor.newRow().add(BaseColumns._ID, 1L).add(VideoStore.MediaColumns.DATA, "/movie.mkv")
                    .add(VideoLoader.COLUMN_NAME, "Movie").add(VideoLoader.COLUMN_COUNT, 2)
                    .add(VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE, type)
                    .add(VideoColumns.ARCHOS_VIDEO_DEFINITION, VideoColumns.ARCHOS_DEFINITION_720P)
                    .add(VideoColumns.SIZE, FILE_SIZE)
                    .add(VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_CHANNELS, 6)
                    .add(VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT, "DTS")
                    .add(VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT, "AV1")
                    .add(VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT, "AC3")
                    .add(VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT, "H264")
                    .add(MediaStore.Video.VideoColumns.WIDTH, width)
                    .add(MediaStore.Video.VideoColumns.HEIGHT, height);
            assertTrue(cursor.moveToFirst());
            VideoCursorMapper mapper = new VideoCursorMapper();
            mapper.bindColumns(cursor);
            return (Video) mapper.bind(cursor);
        }
    }
}
