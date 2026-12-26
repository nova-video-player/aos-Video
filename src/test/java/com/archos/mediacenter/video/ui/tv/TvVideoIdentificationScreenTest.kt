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
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.VideoMatch
import com.archos.mediacenter.video.ui.theme.NovaColorPalettes
import com.archos.mediacenter.video.ui.theme.NovaTvTheme
import com.archos.mediacenter.video.ui.viewmodel.IdentificationState
import com.archos.mediascraper.SearchResult
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w960dp-h540dp-land-television")
class TvVideoIdentificationScreenTest {
    @Test
    fun selectAppliesOnceAndFailureKeepsTheChosenPosterFocused() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val matches = listOf("First", "Second").map { title ->
                VideoMatch.online(SearchResult().apply { setTitle(title) })
            }
            var state by mutableStateOf(IdentificationState(file = "Test.mkv", matches = matches, searching = false))
            val saves = mutableListOf<VideoMatch>()
            activity.setContent {
                NovaTvTheme(NovaColorPalettes.novaBlack()) {
                    TvVideoIdentificationScreen(state, { error("Unexpected search") }) {
                        saves.add(it)
                        state = state.copy(savingMatch = it, error = null)
                    }
                }
            }
            controller.windowFocusChanged(true)
            val main = shadowOf(Looper.getMainLooper())
            val view = activity.window.decorView
            val canvas = Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888))
            fun settle() {
                main.idleFor(300, TimeUnit.MILLISECONDS)
                view.draw(canvas)
                main.idleFor(50, TimeUnit.MILLISECONDS)
            }
            fun press(code: Int) {
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                settle()
            }
            settle()
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            // Advance the indeterminate progress animation only when the test advances time.
            ShadowChoreographer.setPaused(true)
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            assertEquals(listOf(matches[1]), saves)
            press(KeyEvent.KEYCODE_DPAD_LEFT)
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            assertEquals(1, saves.size)
            state = state.copy(savingMatch = null, error = R.string.error)
            settle()
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            assertEquals(listOf(matches[1], matches[1]), saves)
            state = state.copy(savingMatch = null)
            settle()
        }
    }
}
