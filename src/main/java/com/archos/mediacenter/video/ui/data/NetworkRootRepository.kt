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
import android.database.Cursor
import android.net.Uri
import com.archos.filecorelibrary.samba.SambaDiscovery
import com.archos.filecorelibrary.samba.Share
import com.archos.filecorelibrary.samba.Workgroup
import com.archos.mediacenter.filecoreextension.upnp2.UpnpServiceManager
import com.archos.mediacenter.utils.ShortcutDbAdapter
import com.archos.mediacenter.video.browser.ShortcutDb
import com.archos.mediacenter.video.leanback.adapter.GenericNetworkShortcutMapper
import com.archos.mediacenter.video.leanback.adapter.NetworkShortcutMapper
import com.archos.mediacenter.video.leanback.adapter.`object`.Shortcut
import com.archos.mediacenter.video.leanback.network.rescan.ScheduledRescanPeriod
import com.archos.mediaprovider.video.NetworkAutoRefresh
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory

/** Only the existing shortcut details activity needs the original serializable shortcut. */
internal sealed class NetworkEntry(val key: String) {
    object Connect : NetworkEntry("connect")
    object Rescan : NetworkEntry("rescan")
    class Saved(val shortcut: Shortcut, val indexed: Boolean, val rescan: Boolean = false) :
        NetworkEntry((if (indexed) "indexed:" else "saved:") + shortcut.id)
    data class Server(val address: String, val uri: Uri, val name: String, val detail: String?) :
        NetworkEntry(address)
}

internal data class NetworkFolders(
    val indexed: List<NetworkEntry.Saved> = emptyList(),
    val shortcuts: List<NetworkEntry.Saved> = emptyList(),
    val schedule: String? = null,
    val scanAtStartup: Boolean = false
)

private fun Collection<NetworkEntry.Server>.sortedServers() =
    sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { server: NetworkEntry.Server -> server.name }
        .thenBy { it.address })

/** A TCP reply can arrive before the share's name. Keep the same card and prefer the
 * named reply. Drop missing servers only at the end of a complete discovery pass. */
internal class SmbPass(previous: List<NetworkEntry.Server>) {
    private val visible = previous.associateByTo(mutableMapOf()) { it.address }
    private val seen = mutableSetOf<String>()

    fun update(shares: Sequence<Share>): List<NetworkEntry.Server> {
        for (share in shares) {
            val address = share.address ?: continue
            seen.add(address)
            if (share.name.isNullOrEmpty() && address in visible) continue
            visible[address] = NetworkEntry.Server(address, share.toUri(), share.displayName, share.workgroup)
        }
        return visible.values.sortedServers()
    }

    fun finish() = visible.filterKeys { it in seen }.values.sortedServers()
}

internal class NetworkRootRepository(context: Context) {
    private val app = context.applicationContext
    private val log = LoggerFactory.getLogger(javaClass)

    private fun indexedFolders() =
        readShortcuts(true) { ShortcutDbAdapter.VIDEO.queryAllShortcuts(app) }

    suspend fun indexedRootPaths() = withContext(Dispatchers.IO) {
        indexedFolders().mapTo(hashSetOf()) { it.shortcut.uri.toString().trimEnd('/') }
    }

    suspend fun folders() = withContext(Dispatchers.IO) {
        val indexed = indexedFolders()
        val saved = readShortcuts(false) { ShortcutDb.STATIC.getCursorAllShortcuts(app) }
        NetworkFolders(
            indexed, saved,
            // Share the menu's localized period labels, including its rounding of old values.
            if (NetworkAutoRefresh.getRescanPeriod(app) > 0) ScheduledRescanPeriod.getStringForCurrentValue(app) else null,
            NetworkAutoRefresh.autoRescanAtStart(app)
        )
    }

    // One unavailable database must not hide the other row or the manual connection action.
    private fun readShortcuts(indexed: Boolean, query: () -> Cursor?): List<NetworkEntry.Saved> = try {
        query()?.use { cursor ->
            val bind: (Cursor) -> Any = if (indexed) {
                NetworkShortcutMapper().apply { bindColumns(cursor) }::bind
            } else {
                GenericNetworkShortcutMapper().apply { bindColumns(cursor) }::bind
            }
            val rescan = if (indexed) cursor.getColumnIndex(ShortcutDbAdapter.KEY_RESCAN) else -1
            buildList {
                while (cursor.moveToNext()) {
                    add(NetworkEntry.Saved(bind(cursor) as Shortcut, indexed, rescan >= 0 && cursor.getInt(rescan) == 1))
                }
            }
        }.orEmpty()
    } catch (e: RuntimeException) {
        log.warn("Cannot read network shortcuts (indexed={})", indexed, e)
        emptyList()
    }

    // FileCore posts discovery callbacks to the main looper. Each pass owns its listener,
    // so late callbacks from a previous scan cannot replace a newer snapshot.
    suspend fun watchSmb(initial: List<NetworkEntry.Server>, publish: (List<NetworkEntry.Server>) -> Unit) {
        var previous = initial
        while (currentCoroutineContext().isActive) {
            val pass = SmbPass(previous)
            val finished = CompletableDeferred<Boolean>()
            val discovery = SambaDiscovery(app)
            val listener = object : SambaDiscovery.Listener {
                override fun onDiscoveryStart() = Unit
                override fun onDiscoveryUpdate(workgroups: List<Workgroup>) {
                    previous = pass.update(workgroups.asSequence().flatMap { it.shares.asSequence() })
                    publish(previous)
                }
                override fun onDiscoveryEnd() { finished.complete(true) }
                override fun onDiscoveryFatalError() { finished.complete(false) }
            }
            discovery.setMinimumUpdatePeriodInMs(100)
            discovery.addListener(listener)
            try {
                // start() can return false without a callback when Wi-Fi is down.
                val started = discovery.start()
                val completed = started && withTimeoutOrNull(30_000) { finished.await() } == true
                if (completed) previous = pass.finish()
                if (!started) previous = emptyList()
                publish(previous)
            } catch (e: SecurityException) {
                log.warn("SMB discovery unavailable", e)
                publish(emptyList())
                return
            } finally {
                discovery.removeListener(listener)
                discovery.abort()
            }
            delay(2_000)
        }
    }

    suspend fun watchUpnp(publish: (List<NetworkEntry.Server>) -> Unit) {
        val manager = try {
            UpnpServiceManager.startServiceIfNeeded(app)
        } catch (e: SecurityException) {
            log.warn("UPnP discovery unavailable", e)
            publish(emptyList())
            return
        }
        val owner = currentCoroutineContext()
        val listener = UpnpServiceManager.Listener { devices ->
            // The manager can already have posted its initial snapshot when we leave.
            if (owner.isActive) {
                publish(devices.map { device ->
                    val uri = UpnpServiceManager.getDeviceUri(device)
                    NetworkEntry.Server(uri.toString(), uri, UpnpServiceManager.getDeviceFriendlyName(device),
                        device.details?.modelDetails?.modelName)
                }.distinctBy { it.address }.sortedServers())
            }
        }
        manager.addListener(listener)
        try {
            awaitCancellation()
        } finally {
            manager.removeListener(listener)
        }
    }
}
