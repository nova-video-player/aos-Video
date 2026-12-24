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

import android.content.Context
import android.net.Uri
import com.archos.filecorelibrary.samba.NetworkCredentialsDatabase
import com.archos.filecorelibrary.samba.NetworkCredentialsDatabase.Credential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Only display the endpoint. Some older URIs include user info or query parameters. */
internal class LoginSummary(login: Credential) {
    val username: String = login.username
    val account: String = if (login.domain.isNullOrEmpty()) username else "${login.domain}\\$username"
    val server: String = Uri.parse(login.uriString).let { uri ->
        val host = uri.encodedAuthority?.substringAfterLast('@').orEmpty()
        if (host.isEmpty()) uri.scheme.orEmpty() else "${uri.scheme}://$host${uri.path.orEmpty()}"
    }
}

/** FileCore remains the sole owner of persistent and session credentials. */
internal class CredentialsRepository(
    context: Context,
    private val database: NetworkCredentialsDatabase = NetworkCredentialsDatabase.getInstance()
) {
    private val app = context.applicationContext

    suspend fun list() = withContext(Dispatchers.IO) {
        database.loadCredentials(app)
        database.allPersistentCredentials.sortedBy { it.uriString }
    }

    suspend fun save(original: Credential, username: String, password: String) = withContext(Dispatchers.IO) {
        require(username.isNotBlank())
        checkCurrent(original)
        // Do not mutate the cached login while editing or before persistence succeeds.
        database.saveCredential(Credential(username, password, original.uriString, original.domain, false))
    }

    suspend fun delete(original: Credential) = withContext(Dispatchers.IO) {
        checkCurrent(original)
        database.deleteCredential(original.uriString)
    }

    private fun checkCurrent(original: Credential) {
        // A temporary connection may have superseded the saved row while the editor was open.
        check(database.allPersistentCredentials.any { it === original })
    }
}
