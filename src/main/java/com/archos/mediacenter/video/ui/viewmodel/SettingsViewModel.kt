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
import androidx.lifecycle.viewModelScope
import com.archos.mediacenter.video.ui.data.SettingsRepository
import com.archos.mediacenter.video.ui.data.SettingsToggle
import com.archos.mediacenter.video.ui.data.SettingsChoice
import com.archos.mediacenter.video.ui.data.TraktDeviceSignIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.stateIn

internal class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SettingsRepository(application)
    val traktLogin = TraktDeviceSignIn(application, viewModelScope)
    val state = repository.changes.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), repository.snapshot())

    fun setEnabled(toggle: SettingsToggle, enabled: Boolean) = repository.setEnabled(toggle, enabled)
    fun select(choice: SettingsChoice, value: String): Boolean = repository.select(choice, value)
    fun openTrakt(newLogin: Boolean) = repository.openTrakt(newLogin)
    fun leaveAdvanced() = repository.leaveAdvanced()
    fun setDownloads(values: Set<String>) = repository.setDownloads(values)

    suspend fun saveAccount(username: String, password: String) = repository.saveAccount(username, password)
    suspend fun updateBlocklist(url: String) = repository.updateBlocklist(url)

    fun refreshBlocklist() {
        viewModelScope.launch { repository.refreshBlocklist() }
    }

    private val fontSync = Mutex()

    fun refreshFonts(force: Boolean = false) {
        viewModelScope.launch { fontSync.withLock { repository.refreshFonts(force) } }
    }
}
