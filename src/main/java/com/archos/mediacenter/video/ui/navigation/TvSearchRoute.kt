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

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.model.HomeUiState
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.tv.TvSearchScreen
import com.archos.mediacenter.video.ui.viewmodel.LibrarySearchViewModel

internal const val ROUTE_SEARCH = "search"
private const val VOICE = "startVoice"
private const val QUERY = "systemQuery"

internal sealed interface SearchRequest {
    data object Key : SearchRequest
    data class Query(val text: String) : SearchRequest
    data class Video(val id: Long) : SearchRequest
}

@Composable
internal fun NovaNavigation.BindSearchRequests(nav: NavController) {
    LaunchedEffect(nav) {
        for (request in searchRequests) {
            if (request is SearchRequest.Video) {
                nav.navigate(detailsRoute(request.id)) { launchSingleTop = true }
            } else {
                val alreadySearching = nav.currentDestination?.route == ROUTE_SEARCH
                if (!alreadySearching) nav.navigate(ROUTE_SEARCH)
                val target = nav.currentBackStackEntry?.savedStateHandle ?: continue
                if (request is SearchRequest.Query) target[QUERY] = request.text
                else if (alreadySearching) target[VOICE] = true
            }
        }
    }
}

@Composable
internal fun NovaNavigation.TvSearchRoute(
    entry: NavBackStackEntry, model: LibrarySearchViewModel, home: HomeUiState, open: (HomeVideoItem) -> Unit
) {
    val context = LocalContext.current
    val revision by homeViewModel.libraryRevision.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    val recent by model.history.collectAsStateWithLifecycle()
    LaunchedEffect(revision) { model.refresh(revision) }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull { it.isNotBlank() }?.let(model::submit)
        }
    }
    val prompt = stringResource(R.string.library_search_hint)
    fun speak() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
        try {
            voice.launch(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.library_search_voice_unavailable, Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(context, R.string.library_search_voice_unavailable, Toast.LENGTH_SHORT).show()
        }
    }
    val handle = entry.savedStateHandle
    val query by handle.getStateFlow<String?>(QUERY, null).collectAsStateWithLifecycle()
    val startVoice by handle.getStateFlow(VOICE, false).collectAsStateWithLifecycle()
    LaunchedEffect(query) {
        query?.let {
            handle[QUERY] = null
            model.submit(it)
        }
    }
    LaunchedEffect(startVoice) {
        if (startVoice) {
            handle[VOICE] = false
            speak()
        }
    }
    TvSearchScreen(state, home.lastAdded.takeIf { home.showLastAdded }.orEmpty(),
        if (home.isPrivateMode) emptyList() else recent,
        edit = { model.search(it) }, submit = model::submit, forget = model::forget, speak = ::speak
    ) { item ->
        model.record(state.query)
        open(item)
    }
}
