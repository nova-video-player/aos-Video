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

import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.ModernMainActivity
import com.archos.mediacenter.video.ui.tv.TvDuplicateCleanup
import com.archos.mediacenter.video.ui.tv.TvDuplicatesScreen
import com.archos.mediacenter.video.ui.viewmodel.DuplicatesViewModel
import kotlinx.coroutines.launch

internal const val ROUTE_DUPLICATES = "duplicates"

@Composable
internal fun NovaNavigation.TvDuplicatesRoute(model: DuplicatesViewModel, nav: NavController) {
    val activity = LocalActivity.current as ModernMainActivity
    val scope = rememberCoroutineScope()
    val revision by homeViewModel.libraryRevision.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(revision, retry) { model.refresh(revision) }
    TvDuplicatesScreen(state, model, retry = { retry++ }, details = { id ->
        nav.navigate(detailsRoute(id)) { launchSingleTop = true }
    }) { confirmed ->
        scope.launch {
            val ok = activity.removeCopies { await -> model.delete(confirmed, await) }
            Toast.makeText(activity, if (ok) R.string.delete_done else R.string.cleanup_stopped,
                Toast.LENGTH_LONG).show()
            homeViewModel.refresh()
            retry++
        }
    }
}
