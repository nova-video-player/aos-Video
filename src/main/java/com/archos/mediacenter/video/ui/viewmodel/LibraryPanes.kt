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
package com.archos.mediacenter.video.ui.viewmodel

import com.archos.mediacenter.video.BuildConfig
import com.archos.mediacenter.video.ui.data.MoviesRepository
import com.archos.mediacenter.video.ui.data.TvShowsRepository
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.TvShowViewTab
import kotlinx.coroutines.CoroutineScope

internal fun moviePane(scope: CoroutineScope, repo: MoviesRepository) = LibraryPaneController(
    scope, MovieViewTab.ALL,
    content = { if (it == MovieViewTab.COLLECTIONS) LibraryContent.COLLECTIONS else LibraryContent.MOVIES },
    isDirect = { it == MovieViewTab.ALL || it == MovieViewTab.COLLECTIONS },
    loadAll = { tab, preview ->
        if (tab == MovieViewTab.COLLECTIONS) repo.loadAllCollections()
        else repo.loadAllMovies(onInitialBatch = preview)
    },
    loadBuckets = repo::loadBuckets,
    loadBucket = { _, ids -> repo.loadMoviesForBucket(ids) },
    moviePager = if (BuildConfig.TV_MOVIE_PAGING) MoviePager(scope, repo::moviePagingSource) else null
)

internal fun showPane(scope: CoroutineScope, repo: TvShowsRepository) = LibraryPaneController(
    scope, TvShowViewTab.ALL,
    content = { if (it == TvShowViewTab.EPISODES_BY_DATE) LibraryContent.EPISODES else LibraryContent.SHOWS },
    isDirect = { it == TvShowViewTab.ALL },
    loadAll = { _, preview -> repo.loadAllTvShows(onInitialBatch = preview) },
    loadBuckets = repo::loadTvShowBuckets,
    loadBucket = { tab, ids ->
        if (tab == TvShowViewTab.EPISODES_BY_DATE) repo.loadEpisodesForBucket(ids)
        else repo.loadTvShowsForBucket(ids)
    }
)

internal fun animePane(
    scope: CoroutineScope,
    movies: MoviesRepository,
    shows: TvShowsRepository
) = LibraryPaneController(
    scope, AnimeViewTab.ALL_MOVIES,
    content = {
        when (it) {
            AnimeViewTab.ALL_SHOWS -> LibraryContent.SHOWS
            AnimeViewTab.COLLECTIONS -> LibraryContent.COLLECTIONS
            else -> LibraryContent.MOVIES
        }
    },
    isDirect = { it != AnimeViewTab.BY_GENRE && it != AnimeViewTab.BY_YEAR },
    loadAll = { tab, preview ->
        when (tab) {
            AnimeViewTab.ALL_SHOWS -> shows.loadAllTvShows(animeOnly = true, onInitialBatch = preview)
            AnimeViewTab.ALL_MOVIES -> movies.loadAllMovies(animeOnly = true, onInitialBatch = preview)
            AnimeViewTab.COLLECTIONS -> movies.loadAllCollections(animeOnly = true)
            else -> error("Expected a direct grid")
        }
    },
    loadBuckets = movies::loadAnimeBuckets,
    loadBucket = { _, ids -> movies.loadMoviesForBucket(ids, animeOnly = true) }
)
