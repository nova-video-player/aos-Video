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

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import androidx.tv.material3.Button as TvButton
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme as TvMaterialTheme
import androidx.tv.material3.OutlinedButton as TvOutlinedButton
import androidx.tv.material3.Text as TvText
import com.archos.mediacenter.video.CustomApplication
import com.archos.mediacenter.video.EntryActivity
import com.archos.mediacenter.video.UiChoiceDialog
import com.archos.mediacenter.video.ui.theme.NovaMobileTheme
import com.archos.mediacenter.video.ui.theme.NovaTvTheme
import com.archos.mediacenter.video.utils.VideoPreferencesActivity

class ModernMainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as CustomApplication).loadLocale()
        super.onCreate(savedInstanceState)

        val isTvMode = UiChoiceDialog.applicationIsInLeanbackMode(this)
        setContent {
            if (isTvMode) {
                NovaTvTheme {
                    TvShellPlaceholder(
                        onOpenSettings = ::openSettings,
                        onSwitchToClassicUi = ::switchToClassicUi
                    )
                }
            } else {
                NovaMobileTheme {
                    MobileShellPlaceholder(
                        onOpenSettings = ::openSettings,
                        onSwitchToClassicUi = ::switchToClassicUi
                    )
                }
            }
        }
    }

    private fun openSettings() {
        startActivity(Intent(this, VideoPreferencesActivity::class.java))
    }

    private fun switchToClassicUi() {
        PreferenceManager.getDefaultSharedPreferences(this)
            .edit()
            .putBoolean(UiChoiceDialog.USE_MODERN_UI_KEY, false)
            .apply()
        val intent = Intent(this, EntryActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
        finish()
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvShellPlaceholder(
    onOpenSettings: () -> Unit,
    onSwitchToClassicUi: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvMaterialTheme.colorScheme.background)
            .padding(48.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            TvText(
                text = "Nova — Modern TV UI (Prototype)",
                style = TvMaterialTheme.typography.headlineLarge,
                color = TvMaterialTheme.colorScheme.onBackground
            )
            TvText(
                text = "Phase 0 Compose for TV shell is active. Use D-pad to test focus.",
                style = TvMaterialTheme.typography.bodyLarge,
                color = TvMaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvButton(onClick = onOpenSettings) {
                    TvText(text = "Open Settings")
                }
                TvOutlinedButton(onClick = onSwitchToClassicUi) {
                    TvText(text = "Back to Classic UI")
                }
            }
        }
    }
}

@Composable
private fun MobileShellPlaceholder(
    onOpenSettings: () -> Unit,
    onSwitchToClassicUi: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = "Nova — Modern UI (Prototype)",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Phase 0 Material 3 Compose shell is active.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onOpenSettings) {
                    Text(text = "Open Settings")
                }
                OutlinedButton(onClick = onSwitchToClassicUi) {
                    Text(text = "Back to Classic UI")
                }
            }
        }
    }
}
