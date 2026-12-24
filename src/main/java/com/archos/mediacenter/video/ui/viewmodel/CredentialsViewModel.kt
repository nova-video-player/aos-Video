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
import com.archos.filecorelibrary.samba.NetworkCredentialsDatabase.Credential
import com.archos.mediacenter.video.ui.data.CredentialsRepository
import com.archos.mediacenter.video.ui.data.LoginSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class CredentialsState(
    val entries: List<LoginSummary> = emptyList(),
    val index: Int = 0,
    val editing: Boolean = false,
    val busy: Boolean = false,
    val failed: Boolean = false
) {
    val selected get() = if (editing) entries.getOrNull(index) else null
}

/** Screen state contains no passwords. A draft belongs to the editor and is never saved in a Bundle. */
internal class CredentialsViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = CredentialsRepository(app)
    private var records = emptyList<Credential>()
    private val current = MutableStateFlow(CredentialsState())
    val state = current.asStateFlow()

    fun refresh() {
        if (!current.value.editing) reload()
    }

    fun edit(index: Int) {
        val state = current.value
        if (!state.busy && index in state.entries.indices) {
            current.value = state.copy(index = index, editing = true, failed = false)
        }
    }

    fun password(): String {
        val state = current.value
        check(state.editing)
        return records[state.index].password
    }

    fun cancelEdit() {
        val state = current.value
        if (state.busy) return
        current.value = state.copy(editing = false, failed = false)
        if (state.failed) refresh()
    }

    fun save(username: String, password: String) {
        val state = current.value
        if (state.editing && username.isNotBlank()) reload { repository.save(records[state.index], username, password) }
    }

    fun delete() {
        val state = current.value
        if (state.editing) reload(deleting = true) { repository.delete(records[state.index]) }
    }

    private fun reload(deleting: Boolean = false, change: suspend () -> Unit = {}) {
        val state = current.value
        if (state.busy) return
        val path = if (deleting) null else records.getOrNull(state.index)?.uriString
        current.value = state.copy(busy = true, failed = false)
        viewModelScope.launch {
            try {
                change()
                val updated = repository.list()
                val index = updated.indexOfFirst { it.uriString == path }.takeIf { it >= 0 }
                    ?: state.index.coerceAtMost(updated.lastIndex).coerceAtLeast(0)
                records = updated
                current.value = CredentialsState(updated.map(::LoginSummary), index)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.value = state.copy(failed = true)
            }
        }
    }
}
