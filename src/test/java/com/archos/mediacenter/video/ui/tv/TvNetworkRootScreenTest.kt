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
package com.archos.mediacenter.video.ui.tv

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.archos.mediacenter.video.leanback.adapter.`object`.GenericNetworkShortcut
import com.archos.mediacenter.video.leanback.adapter.`object`.NetworkShortcut
import com.archos.mediacenter.video.ui.data.NetworkEntry
import com.archos.mediacenter.video.ui.data.NetworkFolders
import com.archos.mediacenter.video.ui.theme.NovaColorPalettes
import com.archos.mediacenter.video.ui.theme.NovaTvTheme
import com.archos.mediacenter.video.ui.viewmodel.NetworkRootState
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w960dp-h540dp-land-television")
class TvNetworkRootScreenTest {
    @Test
    fun newRowsNeverStealFocusAndRemovingTheFocusedServerSelectsItsNeighbor() {
        val folders = NetworkFolders(
            indexed = listOf(NetworkEntry.Saved(NetworkShortcut(1, "smb://nas/Films/", "Movies", null), true)),
            shortcuts = listOf(NetworkEntry.Saved(GenericNetworkShortcut(1, "ftp://nas/", "Archive", null), false))
        )
        var state by mutableStateOf(NetworkRootState(folders))
        val selected = mutableListOf<String>()
        val first = NetworkEntry.Server("a", Uri.parse("smb://a/"), "First", null)
        val second = NetworkEntry.Server("b", Uri.parse("smb://b/"), "Second", null)
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            controller.get().setTheme(android.R.style.Theme_Material_NoActionBar)
            val activity = controller.setup().get()
            activity.setContent {
                NovaTvTheme(NovaColorPalettes.novaBlack()) {
                    TvNetworkRootScreen(state) { selected.add(it.key) }
                }
            }
            controller.windowFocusChanged(true)
            val main = shadowOf(Looper.getMainLooper())
            val view = activity.window.decorView
            main.idleFor(300, TimeUnit.MILLISECONDS)
            // Place newly inserted lazy rows before asking Compose to search for focus.
            val canvas = Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888))
            fun settle() {
                main.idleFor(300, TimeUnit.MILLISECONDS)
                view.draw(canvas)
                main.idleFor(100, TimeUnit.MILLISECONDS)
                view.draw(canvas)
            }
            fun press(code: Int) {
                val down = KeyEvent(KeyEvent.ACTION_DOWN, code)
                activity.dispatchKeyEvent(down)
                settle()
                activity.dispatchKeyEvent(KeyEvent.changeAction(down, KeyEvent.ACTION_UP))
                settle()
            }
            fun expect(key: String) {
                settle()
                press(KeyEvent.KEYCODE_DPAD_CENTER)
                assertEquals(listOf(key), selected)
                selected.clear()
            }
            expect("indexed:1")
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            expect("saved:1")
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            expect("rescan")
            state = state.copy(smb = listOf(first, second), folders = folders.copy(scanAtStartup = true))
            expect("rescan")
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            expect("connect")
            press(KeyEvent.KEYCODE_DPAD_LEFT)
            expect("rescan")
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            expect("a")
            press(KeyEvent.KEYCODE_DPAD_UP)
            expect("rescan")
            press(KeyEvent.KEYCODE_DPAD_UP)
            expect("saved:1")
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            expect("a")
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            expect("b")
            state = state.copy(smb = listOf(second.copy(name = "Archive"), first))
            expect("b")
            state = state.copy(smb = listOf(first))
            expect("a")
            // If multiple hosts vanish, keep the same column even across protocols.
            val media = NetworkEntry.Server("upnp://1/0", Uri.parse("upnp://1/0"), "UPnP", null)
            state = state.copy(smb = listOf(first, second), upnp = listOf(media))
            settle()
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            expect("b")
            state = state.copy(smb = listOf(first.copy(address = "c")))
            expect(media.key)
            state = NetworkRootState(NetworkFolders())
            expect("connect")
            press(KeyEvent.KEYCODE_DPAD_LEFT)
            expect("rescan")
            state = state.copy(folders = folders)
            expect("rescan")
        }
    }
}
