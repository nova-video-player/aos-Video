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
package com.archos.mediacenter.video.ui

import android.app.Application
import android.view.KeyEvent
import androidx.activity.addCallback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ModernMainActivityKeyTest {
    @Test
    fun onlyACompleteUnmodifiedEscapeDispatchesBackOnce() {
        Robolectric.buildActivity(ModernMainActivity::class.java).use { controller ->
            // Supply the window's dispatcher state without starting the launcher or its services.
            val activity = controller.get()
            val state = KeyEvent.DispatcherState()
            var backs = 0
            activity.onBackPressedDispatcher.addCallback { backs++ }
            fun send(action: Int, repeat: Int = 0, meta: Int = 0, flags: Int = 0) =
                KeyEvent(0, 0, action, KeyEvent.KEYCODE_ESCAPE, repeat, meta, 0, 0, flags)
                    .dispatch(activity, state, activity)

            send(KeyEvent.ACTION_UP)
            send(KeyEvent.ACTION_DOWN, meta = KeyEvent.META_CTRL_ON)
            send(KeyEvent.ACTION_UP, meta = KeyEvent.META_CTRL_ON)
            assertTrue(send(KeyEvent.ACTION_DOWN))
            send(KeyEvent.ACTION_UP, flags = KeyEvent.FLAG_CANCELED)
            assertTrue(send(KeyEvent.ACTION_DOWN))
            assertTrue(send(KeyEvent.ACTION_DOWN, repeat = 1))
            assertEquals(0, backs)
            assertTrue(send(KeyEvent.ACTION_UP))
            send(KeyEvent.ACTION_UP)
            assertEquals(1, backs)
        }
    }
}
