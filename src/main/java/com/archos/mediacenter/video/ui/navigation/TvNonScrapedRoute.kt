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

import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.archos.environment.NetworkState
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.tv.TvNonScrapedScreen
import com.archos.mediacenter.video.ui.viewmodel.NonScrapedViewModel
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediascraper.AutoScrapeService

internal const val ROUTE_NON_SCRAPED = "non-scraped"

@Composable
internal fun NovaNavigation.TvNonScrapedRoute(model: NonScrapedViewModel, nav: NavController) {
    val context = LocalContext.current
    val revision by homeViewModel.libraryRevision.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(revision) { model.refresh(revision) }
    TvNonScrapedScreen(
        state, model, exit = { nav.popBackStack() },
        details = { nav.navigate(detailsRoute(it.id)) },
        identify = { nav.navigate(identifyRoute(it.id)) },
        retry = { model.refresh(revision, force = true) },
        refreshHome = homeViewModel::refresh,
        retryIdentification = {
            if (!NetworkState.isNetworkConnected(context)) {
                Toast.makeText(context, R.string.scrap_no_network, Toast.LENGTH_SHORT).show()
            } else if (!LoaderUtils.getScrapeInProgress()) {
                // Keep Classic's explicit retry scope, including manually removed descriptions.
                val intent = Intent(context, AutoScrapeService::class.java)
                    .putExtra(AutoScrapeService.RESCAN_EVERYTHING, true)
                    .putExtra(AutoScrapeService.RESCAN_ONLY_DESC_NOT_FOUND, true)
                if (context.startService(intent) == null) {
                    Toast.makeText(context, R.string.error, Toast.LENGTH_SHORT).show()
                }
            }
        }
    )
}
