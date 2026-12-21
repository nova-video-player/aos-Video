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
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.theme.NovaColorPalettes
import com.archos.mediacenter.video.ui.theme.NovaTvTheme
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w960dp-h540dp-land")
class TvHomeRowFocusTest {
    @Test
    fun heldKeysTraverseBothWaysAndFreshPressEntersRailInBothLayouts() {
        checkRow(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT)
        RuntimeEnvironment.setQualifiers("ar-rEG-ldrtl-w960dp-h540dp-land")
        checkRow(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)
    }

    private fun checkRow(towardEnd: Int, towardStart: Int) {
        val rail = FocusRequester()
        val firstPoster = FocusRequester()
        val items = List(50) { HomeVideoItem(it.toLong(), "Film $it", "", "", 2020, 0f, null, null, 0f, false, null) }
        val row = LazyListState()
        var focus = -2
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            activity.setContent {
                NovaTvTheme(NovaColorPalettes.novaBlack()) {
                    Row {
                        Box(Modifier.size(48.dp).focusRequester(rail).onFocusChanged {
                            if (it.isFocused) focus = -1
                        }.focusable())
                        TvVideoRow(
                            "New", items, row, 0, firstPoster, rail,
                            onFocus = { index, _ -> focus = index }, onClick = {}
                        )
                    }
                }
            }
            fun settle(ms: Long = 100) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
            fun hold(key: Int, start: Int, step: Int) {
                val downTime = SystemClock.uptimeMillis()
                // Keep one downTime through the entire hold, including repeats past the edge.
                repeat(items.size + 3) { repeat ->
                    val now = SystemClock.uptimeMillis()
                    activity.dispatchKeyEvent(KeyEvent(downTime, now, KeyEvent.ACTION_DOWN, key, repeat))
                    settle(if (repeat == 0) 400 else 50)
                    val expected = (start + step * (repeat + 1)).coerceIn(items.indices)
                    assertEquals("key $key repeat $repeat", expected, focus)
                    val layout = row.layoutInfo
                    val poster = layout.visibleItemsInfo.firstOrNull { it.index == focus }
                    val details = "key=$key repeat=$repeat index=$focus offset=${poster?.offset} width=${poster?.size}" +
                        " viewport=${layout.viewportStartOffset}..${layout.viewportEndOffset}"
                    assertTrue(
                        details,
                        poster != null && poster.offset >= layout.viewportStartOffset &&
                            poster.offset + poster.size <= layout.viewportEndOffset
                    )
                }
                activity.dispatchKeyEvent(KeyEvent(downTime, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, key, 0))
                settle()
            }

            settle()
            firstPoster.requestFocus()
            settle()
            assertEquals(0, focus)
            hold(towardEnd, 0, 1)
            assertEquals(items.lastIndex, focus)
            hold(towardStart, items.lastIndex, -1)
            assertEquals(0, focus)
            activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, towardStart))
            activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, towardStart))
            settle()
            assertEquals(-1, focus)
        }
    }
}
