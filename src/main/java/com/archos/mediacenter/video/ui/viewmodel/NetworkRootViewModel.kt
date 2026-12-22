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

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.archos.mediacenter.video.ui.data.NetworkEntry
import com.archos.mediacenter.video.ui.data.NetworkFolders
import com.archos.mediacenter.video.ui.data.NetworkRootRepository
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class NetworkRootState(
    val folders: NetworkFolders? = null,
    val smb: List<NetworkEntry.Server> = emptyList(),
    val upnp: List<NetworkEntry.Server> = emptyList()
)

internal class NetworkRootViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = NetworkRootRepository(application)
    private val current = MutableStateFlow(NetworkRootState())
    val state = current.asStateFlow()

    // Returning from either a listing or shortcut details can change both databases.
    suspend fun refreshFolders() {
        val folders = repository.folders()
        current.update { it.copy(folders = folders) }
    }

    suspend fun discover() = coroutineScope {
        launch {
            repository.watchSmb(current.value.smb) { servers -> current.update { it.copy(smb = servers) } }
        }
        launch {
            repository.watchUpnp { servers -> current.update { it.copy(upnp = servers) } }
        }
    }
}
