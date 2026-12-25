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

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.TraktLogin
import com.archos.mediacenter.video.ui.theme.NovaTheme
import io.nayuki.qrcodegen.QrCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun TvTraktSignInPane(login: TraktLogin, onRetry: () -> Unit, onExit: () -> Unit) {
    val colors = NovaTheme.colors
    val focus = remember { FocusRequester() }
    Column(Modifier.settingsPane(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (login) {
            TraktLogin.Loading -> WaitingLabel(stringResource(R.string.loading))
            TraktLogin.Connected -> SettingsButton(stringResource(R.string.trakt_device_auth_success), focus, onClick = onExit)
            is TraktLogin.Failure -> {
                SettingsMessage(stringResource(login.message))
                SettingsButton(stringResource(R.string.trakt_device_auth_retry), focus, onClick = onRetry)
            }
            is TraktLogin.Waiting -> {
                Row(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(12.dp)).padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    ActivationQr(login.url)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.trakt_device_auth_scan), color = colors.textSecondary, fontSize = 15.sp)
                        Text(login.url.removePrefix("https://"), color = colors.onSurface, fontSize = 21.sp,
                            style = TextStyle(textDirection = TextDirection.Ltr), fontWeight = FontWeight.Medium)
                        Text(stringResource(R.string.trakt_device_auth_enter), color = colors.textSecondary, fontSize = 15.sp)
                        Text(login.code, color = colors.onSurface, fontSize = 32.sp, fontWeight = FontWeight.Bold,
                            style = TextStyle(textDirection = TextDirection.Ltr), letterSpacing = 2.sp)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    WaitingLabel(stringResource(R.string.trakt_device_auth_waiting), Modifier.weight(1f))
                    Countdown(login.expiresAt)
                }
            }
        }
        if (login != TraktLogin.Connected) {
            SettingsButton(stringResource(android.R.string.cancel), focus.takeUnless { login is TraktLogin.Failure },
                onClick = onExit)
        }
    }
    LaunchedEffect(login) {
        focus.requestFocus()
        if (login == TraktLogin.Connected) {
            delay(1100)
            onExit()
        }
    }
}

@Composable
private fun WaitingLabel(label: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator(Modifier.size(18.dp), color = NovaTheme.colors.onSurface, strokeWidth = 2.dp)
        Text(label, color = NovaTheme.colors.onSurface, fontSize = 15.sp)
    }
}

@Composable
private fun Countdown(deadline: Long) {
    fun remaining() = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)
    val seconds by produceState((remaining() + 999) / 1000, deadline) {
        while (value > 0) {
            delay(1000)
            value = (remaining() + 999) / 1000
        }
    }
    val time = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    Text(stringResource(R.string.trakt_device_auth_expires, time),
        color = NovaTheme.colors.textSecondary, fontSize = 15.sp)
}

/** The QR carries only the public verification URL. Draw whole pixels and a four-module quiet zone. */
@Composable
private fun ActivationQr(url: String) {
    val qr by produceState<QrCode?>(null, url) {
        value = withContext(Dispatchers.Default) { QrCode.encodeText(url, QrCode.Ecc.MEDIUM) }
    }
    Canvas(Modifier.size(152.dp).background(Color.White, RoundedCornerShape(8.dp))) {
        val matrix = qr ?: return@Canvas
        val scale = (size.minDimension / (matrix.size + 8)).toInt()
        val origin = ((size.minDimension - matrix.size * scale) / 2).toInt()
        val module = Size(scale.toFloat(), scale.toFloat())
        for (y in 0 until matrix.size) for (x in 0 until matrix.size) {
            if (matrix.getModule(x, y)) {
                drawRect(Color.Black, Offset((origin + x * scale).toFloat(), (origin + y * scale).toFloat()), module)
            }
        }
    }
}
