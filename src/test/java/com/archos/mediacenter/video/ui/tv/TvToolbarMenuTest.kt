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
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import com.archos.mediacenter.video.ui.theme.NovaColorPalettes
import com.archos.mediacenter.video.ui.theme.NovaTvTheme
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w960dp-h540dp-land")
class TvToolbarMenuTest {
    @Test
    fun openingPressCannotActivateFirstActionButNextPressWorksImmediately() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val focus = FocusRequester()
            var clicks = 0
            activity.setContent {
                NovaTvTheme(NovaColorPalettes.novaBlack()) {
                    TvFocusableCard(
                        Modifier.size(80.dp).toolbarMenuKeys(first = true, last = true, dismiss = {}),
                        focus, {}, { clicks++ }, scale = 1f
                    ) {}
                }
            }
            shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
            focus.requestFocus()
            val keys = listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE)
            keys.forEachIndexed { index, key ->
                fun down(repeats: Int) = activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, repeats))
                fun up() = activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))

                // The file row received the initial down before the popup took focus.
                down(2)
                down(3)
                up()
                assertEquals(index, clicks)

                down(0)
                down(1)
                up()
                assertEquals(index + 1, clicks)
            }
        }
    }
}
