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

import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.theme.NovaTheme

internal fun isWebPage(uri: Uri): Boolean =
    uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null

/** Read-only public links. Authentication and playback have their own hosts. */
@Composable
internal fun TvWebViewer(url: String, onClose: () -> Unit) {
    var web by remember { mutableStateOf<WebView?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember(url, attempt) { mutableStateOf(!isWebPage(url.toUri())) }
    var address by remember(url, attempt) { mutableStateOf(url.toUri()) }
    var loading by remember(url, attempt) { mutableStateOf(true) }
    val colors = NovaTheme.colors
    BackHandler {
        val view = web
        if (!failed && view != null && view.canGoBack()) view.goBack() else onClose()
    }
    LifecycleResumeEffect(web) {
        val current = web
        current?.onResume()
        onPauseOrDispose { current?.onPause() }
    }
    Column(Modifier.fillMaxSize().background(colors.background).padding(horizontal = 24.dp, vertical = 10.dp)) {
        SettingsMessage("↩  " + stringResource(R.string.tv_settings_back) + "     " + address.host.orEmpty())
        if (failed) {
            TvSettingConfirmation(stringResource(R.string.settings_web_error),
                stringResource(R.string.trakt_device_auth_retry), onClose) { attempt++ }
        } else key(url, attempt) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.primary)
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    val host = FrameLayout(context)
                    // Some TV images ship without a WebView provider.
                    val view = try {
                        WebView(context)
                    } catch (_: RuntimeException) {
                        failed = true
                        return@AndroidView host
                    }
                    web = view
                    host.addView(view)
                    view.settings.apply {
                        allowFileAccess = false
                        allowContentAccess = false
                        useWideViewPort = true
                        loadWithOverviewMode = true
                    }
                    view.webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, progress: Int) {
                            loading = progress < 100
                            address = (view.url ?: url).toUri()
                        }
                    }
                    view.webViewClient = object : WebViewClient() {
                        @Deprecated("Needed for API 23")
                        override fun shouldOverrideUrlLoading(view: WebView, url: String) = !isWebPage(url.toUri())

                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                            !isWebPage(request.url)

                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                            if (request.isForMainFrame) failed = true
                        }

                        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                            if (request.isForMainFrame) failed = true
                        }
                    }
                    view.loadUrl(url)
                    view.requestFocus()
                    host
                },
                onRelease = { host ->
                    val view = host.getChildAt(0) as? WebView ?: return@AndroidView
                    if (web == view) web = null
                    host.removeView(view)
                    view.stopLoading()
                    view.webChromeClient = null
                    view.webViewClient = WebViewClient()
                    view.destroy()
                }
            )
        }
    }
}
