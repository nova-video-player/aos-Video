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
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.lifecycleScope
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.model.LibraryBucket
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.theme.NovaColorPalettes
import com.archos.mediacenter.video.ui.theme.NovaTvTheme
import com.archos.mediacenter.video.ui.viewmodel.LibraryContent
import com.archos.mediacenter.video.ui.viewmodel.LibraryPaneController
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w960dp-h540dp-land")
class TvLibraryPaneFocusTest {
    @Test
    fun downEntersTheSelectedFilterEvenWhenItIsFarFromTheTab() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val entry = FocusRequester()
            val pane = LibraryPaneController(
                activity.lifecycleScope, MovieViewTab.BY_YEAR,
                content = { LibraryContent.MOVIES },
                isDirect = { it == MovieViewTab.ALL },
                loadAll = { _, _ -> emptyList() },
                loadBuckets = { _, _ -> List(30) { LibraryBucket(2026L - it, (2026 - it).toString(), "1", 1) } },
                loadBucket = { _, _ -> emptyList() }
            )
            val tabs = listOf(
                MovieViewTab.ALL to R.string.all_movies,
                MovieViewTab.BY_YEAR to R.string.movies_by_year,
                MovieViewTab.BY_ALPHA to R.string.movies_by_alpha
            )
            activity.setContent {
                NovaTvTheme(NovaColorPalettes.novaBlack()) {
                    TvLibraryPane(
                        "Movies", "", tabs, pane, entryFocusRequester = entry,
                        leftRailFocusRequester = null, onItemClick = {}, onContentFocusChanged = {}
                    )
                }
            }
            fun settle() {
                val main = shadowOf(Looper.getMainLooper())
                main.idleFor(300, TimeUnit.MILLISECONDS)
                // Robolectric needs a draw pass to lay out the newly loaded filter row.
                activity.window.decorView.draw(Canvas())
                main.idleFor(50, TimeUnit.MILLISECONDS)
            }
            fun press(key: Int) {
                assertTrue(activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key)))
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
                settle()
            }

            settle()
            entry.requestFocus()
            settle()
            // Visit both tabs so their filters can be swapped without a loading screen.
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            press(KeyEvent.KEYCODE_DPAD_LEFT)
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            assertEquals(2026L, pane.uiState.value.selectedBucketId)
            repeat(17) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
            assertEquals(2009L, pane.uiState.value.selectedBucketId)
            press(KeyEvent.KEYCODE_DPAD_UP)
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            assertEquals(2009L, pane.uiState.value.selectedBucketId)

            // Switching between cached filters must not carry over the horizontal scroll.
            press(KeyEvent.KEYCODE_DPAD_UP)
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertEquals(MovieViewTab.BY_ALPHA, pane.uiState.value.activeTab)
            press(KeyEvent.KEYCODE_DPAD_LEFT)
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertEquals(MovieViewTab.BY_YEAR, pane.uiState.value.activeTab)
            assertEquals(2025L, pane.uiState.value.selectedBucketId)
        }
    }
}
