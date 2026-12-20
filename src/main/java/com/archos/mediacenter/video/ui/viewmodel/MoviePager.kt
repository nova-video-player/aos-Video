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

import androidx.paging.InvalidatingPagingSourceFactory
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.archos.mediacenter.video.ui.data.MOVIE_PAGE_SIZE
import com.archos.mediacenter.video.ui.data.MoviePageKey
import com.archos.mediacenter.video.ui.data.MoviePagingSource
import com.archos.mediacenter.video.ui.data.PagedMovie
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The cache belongs to one active All Movies tab, under the Home ViewModel's job. */
internal class MoviePager(
    private val scope: CoroutineScope,
    newSource: (() -> MoviePageKey?) -> MoviePagingSource
) {
    private val sources = InvalidatingPagingSourceFactory { newSource { bookmark } }
    private var job: Job? = null
    private val active = MutableStateFlow<Flow<PagingData<PagedMovie>>?>(null)
    val pages = active.asStateFlow()
    @Volatile var bookmark: MoviePageKey? = null

    fun start() {
        val session = Job(scope.coroutineContext[Job])
        job = session
        active.value = Pager(
            config = PagingConfig(
                pageSize = MOVIE_PAGE_SIZE,
                initialLoadSize = 48,
                prefetchDistance = 36,
                maxSize = 240,
                enablePlaceholders = false
            ),
            initialKey = bookmark,
            pagingSourceFactory = sources
        ).flow.cachedIn(CoroutineScope(scope.coroutineContext + session))
    }

    fun invalidate() = sources.invalidate()

    fun stop() {
        active.value = null
        job?.cancel()
        job = null
        sources.invalidate()
    }
}
