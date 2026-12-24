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

import android.app.Application
import com.archos.filecorelibrary.samba.NetworkCredentialsDatabase
import com.archos.filecorelibrary.samba.NetworkCredentialsDatabase.Credential
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class CredentialsRepositoryTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val db = NetworkCredentialsDatabase()
    private val repo = CredentialsRepository(app, db)

    @Test
    fun editorUsesClassicStorePreservesDomainAndExcludesSessionLogins() = runBlocking {
        val path = "smb://media.example.org/Movies"
        repo.list()
        db.saveCredential(Credential("demo", "before", path, "WORK", false))
        db.addCredential(Credential("guest", "", "ftp://server.example.org/", "", true))
        val original = repo.list().single()
        assertEquals("WORK\\demo", LoginSummary(original).account)
        assertTrue(runCatching { repo.save(original, " ", "after") }.isFailure)
        repo.save(original, "new", "after%20")
        assertEquals("before", original.password)
        val classic = NetworkCredentialsDatabase().apply { loadCredentials(app) }
        val saved = classic.getCredential(path)
        assertEquals("new", saved.username)
        assertEquals("WORK", saved.domain)
        assertEquals("after%20", saved.password)
        repo.delete(repo.list().single())
        assertTrue(repo.list().isEmpty())
        assertTrue(NetworkCredentialsDatabase().apply { loadCredentials(app) }.allPersistentCredentials.isEmpty())
    }

    @Test
    fun staleEditorCannotDeleteOrReplaceANewerConnection() = runBlocking {
        val path = "ftp://server.example.org/Series/"
        repo.list()
        db.saveCredential(Credential("old", "demo", path, "", false))
        val login = repo.list().single()
        db.addCredential(Credential("guest", "", path, "", true))
        assertTrue(runCatching { repo.delete(login) }.isFailure)
        assertTrue(runCatching { repo.save(login, "new", "new") }.isFailure)
        assertEquals("guest", db.getCredential(path).username)
        assertEquals("old", NetworkCredentialsDatabase().apply { loadCredentials(app) }.getCredential(path).username)
    }

    @Test
    fun listOmitsUriUserInfoAndQueryParameters() {
        val login = Credential("demo", "", "ftp://user:pass@server.example.org:21/TV%20Shows/?token=test", "", false)
        assertEquals("ftp://server.example.org:21/TV Shows/", LoginSummary(login).server)
    }
}
