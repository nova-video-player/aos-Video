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
package com.archos.mediacenter.video.ui.navigation

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.navigation.NavController
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.ui.common.HomeDestination
import com.archos.mediacenter.video.ui.model.CollectionPreviewSeed
import com.archos.mediacenter.video.ui.model.PlaybackMode
import com.archos.mediacenter.video.ui.model.TvShowPreviewSeed
import com.archos.mediacenter.video.ui.model.VideoPreviewSeed
import com.archos.mediacenter.video.ui.viewmodel.DownloadViewModel
import com.archos.mediacenter.video.ui.viewmodel.HomeViewModel

/** Owned by the activity. Seeds exist only until the target ViewModel can draw its first frame. */
internal class NovaNavigation(
    val homeViewModel: HomeViewModel,
    val downloads: DownloadViewModel,
    val isTvMode: Boolean,
    val handleNavigation: (HomeDestination, NavController) -> Unit,
    val startPlayback: (Video, PlaybackMode) -> Unit,
    val openAddToList: (Video) -> Unit,
    val openManualScrape: (Video) -> Unit,
    val startDeleteVideo: (Video, () -> Unit) -> Unit,
    val openTrailer: (String) -> Unit,
    val downloadSubtitles: (Video) -> Unit,
    val chooseSubtitles: (Video) -> Unit
) {
    val searchRequests = kotlinx.coroutines.channels.Channel<SearchRequest>(kotlinx.coroutines.channels.Channel.CONFLATED)
    var pendingCollectionSeed: CollectionPreviewSeed? = null
    var pendingTvShowSeed: TvShowPreviewSeed? = null
    var pendingVideoSeed: VideoPreviewSeed? = null

    private class Callbacks(val resume: () -> Unit, val subtitles: () -> Unit)
    private var active: Callbacks? = null

    /** Outgoing and incoming screens overlap during a transition. Only detach our own callbacks. */
    @Composable
    fun BindResults(owner: Any, onResume: () -> Unit, onSubtitles: () -> Unit = {}) {
        DisposableEffect(owner) {
            val callbacks = Callbacks(onResume, onSubtitles)
            active = callbacks
            onDispose {
                if (active === callbacks) active = null
            }
        }
    }

    fun onReturn() {
        homeViewModel.refresh()
        active?.resume?.invoke()
    }

    fun onSubtitlesChanged() {
        active?.subtitles?.invoke()
    }
}

internal fun Context.reportArtworkChange(ok: Boolean, backdrop: Boolean) {
    val message = when {
        !ok -> R.string.error
        backdrop -> R.string.leanback_backdrop_changed
        else -> R.string.leanback_poster_changed
    }
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
