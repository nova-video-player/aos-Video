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
import android.provider.BaseColumns
import android.provider.MediaStore
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.browser.loader.VideoLoader
import com.archos.mediacenter.video.ui.data.query.EpisodeQueries
import com.archos.mediacenter.video.ui.data.query.MovieQueries
import com.archos.mediacenter.video.ui.data.query.VideoQuerySpec
import com.archos.mediaprovider.video.VideoStore
import com.archos.mediaprovider.video.VideoStore.Video.VideoColumns
import com.archos.mediascraper.BaseTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class VideoCursorToBadgeTest {

    private val fiveGiB = 5L * 1024L * 1024L * 1024L

    @Test
    fun badgeProjectionIncludesCodecAndDimensionColumnsAcrossQueries() {
        val required = listOf(
            VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT,
            VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT,
            VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT,
            VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT,
            MediaStore.Video.VideoColumns.HEIGHT,
            MediaStore.Video.VideoColumns.WIDTH
        )
        val specs = listOf(
            VideoQuerySpec.lastAdded(hideWatched = false, smartRecentlyRows = false),
            VideoQuerySpec.lastPlayed(hideWatched = false, smartRecentlyRows = false),
            VideoQuerySpec.watchingUpNext(hideWatched = false),
            VideoQuerySpec.videoById(42L),
            MovieQueries.buildAllMoviesSpec(hideWatched = false),
            MovieQueries.buildMoviesByIdsSpec("1,2", hideWatched = false),
            EpisodeQueries.buildEpisodesByIdsSpec("3,4", hideWatched = false),
            MovieQueries.buildAnimeMoviesSpec("(m_genres LIKE '%Animation%')", hideWatched = false)
        )
        for (spec in specs) {
            val cols = spec.projection.toSet()
            for (col in required) {
                assertTrue("Missing $col in projection", cols.contains(col))
            }
        }
    }

    @Test
    fun movieCursorPreservesMeasuredOverGuessedOverFilenamePrecedence() {
        val measured = mapRow(
            scraperType = BaseTags.MOVIE,
            filePath = "/storage/movies/Test.Movie.2026.1080p.x265.DTS.5.1.mkv",
            guessedDefinition = VideoColumns.ARCHOS_DEFINITION_720P,
            width = 3840,
            height = 2160,
            calcVideo = "AV1",
            guessedVideo = "H264",
            calcAudio = """{ audiotracks:[ {format : "TrueHD",channels : "7.1"} ]}""",
            guessedAudio = "AC3",
            size = 14_000_000_000L
        )
        assertTrue(measured is Movie)
        assertEquals("AV1", measured.calculatedVideoFormat)
        assertEquals("H264", measured.guessedVideoFormat)
        assertEquals("AC3", measured.guessedAudioFormat)
        assertEquals(
            listOf("UHD", "AV1", "TrueHD 7.1"),
            VideoBadgeFormatter.profileOf(measured).toTechnicalBadges()
        )

        val guessedOnly = mapRow(
            scraperType = BaseTags.MOVIE,
            filePath = "/storage/movies/Test.Movie.2026.x264.AAC.2.0.mkv",
            guessedDefinition = VideoColumns.ARCHOS_DEFINITION_1080P,
            width = 0,
            height = 0,
            calcVideo = null,
            guessedVideo = "HEVC/H.265",
            calcAudio = null,
            guessedAudio = "EAC3",
            size = 4_000_000_000L
        )
        assertEquals("HEVC/H.265", guessedOnly.guessedVideoFormat)
        assertEquals("EAC3", guessedOnly.guessedAudioFormat)
        assertEquals(
            listOf("FHD", "HEVC", "EAC3 2.0"),
            VideoBadgeFormatter.profileOf(guessedOnly).toTechnicalBadges()
        )
    }

    @Test
    fun episodeCursorPreservesGuessedVideoAndAudioSlotsWithoutSwapping() {
        val measured = mapRow(
            scraperType = BaseTags.TV_SHOW,
            filePath = "/storage/shows/Show.S01E02.720p.x264.AAC.2.0.mkv",
            guessedDefinition = VideoColumns.ARCHOS_DEFINITION_720P,
            width = 1920,
            height = 1080,
            calcVideo = "VP9",
            guessedVideo = "HEVC",
            calcAudio = """{ audiotracks:[ {format : "DTS-HD",channels : "7.1"} ]}""",
            guessedAudio = "AC3",
            size = 2_500_000_000L
        )
        assertTrue(measured is Episode)
        assertEquals("VP9", measured.calculatedVideoFormat)
        assertEquals("HEVC", measured.guessedVideoFormat)
        assertEquals("AC3", measured.guessedAudioFormat)
        assertEquals(
            listOf("FHD", "VP9", "DTS-HD 7.1"),
            VideoBadgeFormatter.profileOf(measured).toTechnicalBadges()
        )

        val guessedOnly = mapRow(
            scraperType = BaseTags.TV_SHOW,
            filePath = "/storage/shows/VisionQuest.S01E02.mkv",
            guessedDefinition = VideoColumns.ARCHOS_DEFINITION_720P,
            width = 0,
            height = 0,
            calcVideo = null,
            guessedVideo = "HEVC/H.265",
            calcAudio = null,
            guessedAudio = "EAC3",
            size = 900_000_000L
        )
        assertEquals("HEVC/H.265", guessedOnly.guessedVideoFormat)
        assertEquals("EAC3", guessedOnly.guessedAudioFormat)
        assertEquals(
            listOf("HD", "HEVC", "EAC3"),
            VideoBadgeFormatter.profileOf(guessedOnly).toTechnicalBadges()
        )
    }

    @Test
    fun unscrapedVideoPreserves64BitSizeAndDetailedBadgeColumns() {
        val unscraped = mapRow(
            scraperType = 0,
            filePath = "/storage/downloads/HomeCapture.2026.mkv",
            guessedDefinition = VideoColumns.ARCHOS_DEFINITION_SD,
            width = 3840,
            height = 2160,
            calcVideo = "HEVC",
            guessedVideo = "H264",
            calcAudio = """{ audiotracks:[ {format : "EAC3",channels : "5.1"} ]}""",
            guessedAudio = "AAC",
            size = fiveGiB
        )
        assertEquals(fiveGiB, unscraped.size)
        assertEquals("HEVC", unscraped.calculatedVideoFormat)
        assertEquals("H264", unscraped.guessedVideoFormat)
        assertEquals("AAC", unscraped.guessedAudioFormat)
        assertEquals(
            listOf("UHD", "HEVC", "EAC3 5.1"),
            VideoBadgeFormatter.profileOf(unscraped).toTechnicalBadges()
        )
    }

    private fun mapRow(
        scraperType: Int,
        filePath: String,
        guessedDefinition: Int,
        width: Int,
        height: Int,
        calcVideo: String?,
        guessedVideo: String?,
        calcAudio: String?,
        guessedAudio: String?,
        size: Long
    ): Video {
        val columns = arrayOf(
            BaseColumns._ID,
            VideoStore.MediaColumns.DATA,
            VideoLoader.COLUMN_NAME,
            VideoLoader.COLUMN_COUNT,
            VideoLoader.COLUMN_COVER_PATH,
            VideoLoader.COLUMN_DATE,
            VideoLoader.COLUMN_RATING,
            VideoLoader.COLUMN_PLOT,
            VideoColumns.SCRAPER_CONTENT_RATING,
            VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE,
            VideoColumns.SCRAPER_ONLINE_ID,
            VideoColumns.SCRAPER_MOVIE_ID,
            VideoColumns.SCRAPER_C_ID,
            VideoColumns.SCRAPER_EPISODE_ID,
            VideoColumns.SCRAPER_E_SEASON,
            VideoColumns.SCRAPER_E_EPISODE,
            VideoColumns.SCRAPER_E_NAME,
            VideoColumns.SCRAPER_E_PICTURE,
            VideoColumns.SCRAPER_TITLE,
            VideoColumns.DURATION,
            VideoColumns.BOOKMARK,
            VideoColumns.ARCHOS_BOOKMARK,
            VideoColumns.ARCHOS_LAST_TIME_PLAYED,
            VideoColumns.CREDITS_START_MS,
            VideoColumns.SUBTITLE_COUNT_EXTERNAL,
            VideoColumns.ARCHOS_VIDEO_STEREO,
            VideoColumns.ARCHOS_VIDEO_DEFINITION,
            VideoColumns.ARCHOS_TRAKT_SEEN,
            VideoColumns.ARCHOS_TRAKT_LIBRARY,
            VideoColumns.ARCHOS_HIDDEN_BY_USER,
            VideoColumns.NOVA_PINNED,
            VideoColumns.SIZE,
            VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_CHANNELS,
            VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT,
            VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT,
            VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT,
            VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT,
            MediaStore.Video.VideoColumns.WIDTH,
            MediaStore.Video.VideoColumns.HEIGHT
        )
        val cursor = MatrixCursor(columns)
        cursor.addRow(
            arrayOf<Any?>(
                101L,
                filePath,
                "Title",
                1,
                null,
                2026,
                8.1f,
                "Plot",
                "PG-13",
                scraperType,
                999L,
                55L,
                0L,
                77L,
                1,
                2,
                "Episode Two",
                null,
                "Show Name",
                3_600_000,
                0,
                0,
                0L,
                0L,
                0,
                0,
                guessedDefinition,
                0,
                0,
                0,
                0L,
                size,
                0,
                calcAudio,
                calcVideo,
                guessedAudio,
                guessedVideo,
                width,
                height
            )
        )
        cursor.use { c ->
            assertTrue(c.moveToFirst())
            val mapper = VideoCursorMapper()
            mapper.bindColumns(c)
            return mapper.bind(c) as Video
        }
    }
}
