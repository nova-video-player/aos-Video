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
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.archos.mediacenter.video.CustomApplication
import com.archos.mediacenter.video.UiChoiceDialog
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.leanback.details.VideoDetailsActivity
import com.archos.mediacenter.video.leanback.details.VideoDetailsFragment
import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediacenter.video.ui.mobile.MobileVideoDetailsScreen
import com.archos.mediacenter.video.ui.theme.NovaMobileTheme
import com.archos.mediacenter.video.ui.theme.NovaTvTheme
import com.archos.mediacenter.video.ui.tv.TvVideoDetailsScreen
import com.archos.mediacenter.video.ui.viewmodel.VideoDetailsViewModel
import com.archos.mediacenter.video.utils.ExternalPlayerResultListener
import com.archos.mediacenter.video.utils.ExternalPlayerWithResultStarter
import com.archos.mediacenter.video.utils.PlayUtils
import com.archos.mediacenter.video.utils.SubtitlesDownloaderActivity2
import com.archos.mediacenter.video.utils.ThemeManager

class ModernVideoDetailsActivity : ComponentActivity(), ExternalPlayerWithResultStarter {

    private val viewModel: VideoDetailsViewModel by viewModels()
    private var skipNextResumeRefresh: Boolean = false

    private val externalPlayerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        ExternalPlayerResultListener.getInstance().onActivityResult(
            PLAY_ACTIVITY_REQUEST_CODE,
            result.resultCode,
            result.data
        )
        viewModel.refresh()
    }

    companion object {
        private const val PLAY_ACTIVITY_REQUEST_CODE = 1
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.getInstance(this).applyWindowTheme(this)
        (application as CustomApplication).loadLocale()
        super.onCreate(savedInstanceState)

        val video = extractVideoExtra(intent)
        if (video == null) {
            finish()
            return
        }
        skipNextResumeRefresh = true
        viewModel.load(video)

        val isTvMode = UiChoiceDialog.applicationIsInLeanbackMode(this)
        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            if (isTvMode) {
                NovaTvTheme {
                    TvVideoDetailsScreen(
                        uiState = uiState,
                        onPlayFromStart = { startPlayback(resume = false) },
                        onResume = { startPlayback(resume = true) },
                        onToggleWatched = { viewModel.toggleWatched() },
                        onDownloadSubtitles = ::downloadSubtitles,
                        onOpenClassicDetails = ::openClassicDetails
                    )
                }
            } else {
                NovaMobileTheme {
                    MobileVideoDetailsScreen(
                        uiState = uiState,
                        onBack = { finish() },
                        onPlayFromStart = { startPlayback(resume = false) },
                        onResume = { startPlayback(resume = true) },
                        onToggleWatched = { viewModel.toggleWatched() },
                        onDownloadSubtitles = ::downloadSubtitles,
                        onOpenClassicDetails = ::openClassicDetails
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as CustomApplication).loadLocale()
        if (skipNextResumeRefresh) {
            skipNextResumeRefresh = false
        } else {
            viewModel.refresh()
        }
    }

    override fun startActivityWithResultListener(intent: Intent) {
        externalPlayerLauncher.launch(intent)
    }

    private fun startPlayback(resume: Boolean) {
        val video = viewModel.uiState.value.video ?: return
        val resumeMode = if (resume) {
            PlayerActivity.RESUME_FROM_LOCAL_POS
        } else {
            PlayerActivity.RESUME_NO
        }
        val resumePos = if (resume) video.resumeMs else 0
        PlayUtils.startVideo(
            this,
            video,
            resumeMode,
            false,
            resumePos,
            this,
            -1L
        )
    }

    private fun downloadSubtitles() {
        val video = viewModel.uiState.value.video ?: return
        val intent = Intent(Intent.ACTION_MAIN).apply {
            setClass(this@ModernVideoDetailsActivity, SubtitlesDownloaderActivity2::class.java)
            putExtra(SubtitlesDownloaderActivity2.FILE_URL, video.filePath)
            if (!video.name.isNullOrBlank()) {
                putExtra(SubtitlesDownloaderActivity2.FILE_NAME, video.name)
            }
        }
        startActivity(intent)
    }

    private fun openClassicDetails() {
        val video = viewModel.uiState.value.video ?: return
        val intent = Intent(this, VideoDetailsActivity::class.java).apply {
            putExtra(VideoDetailsFragment.EXTRA_VIDEO, video)
            putExtra(VideoDetailsFragment.EXTRA_LIST_ID, -1L)
            putExtra(VideoDetailsFragment.EXTRA_FORCE_VIDEO_SELECTION, true)
            putExtra(VideoDetailsFragment.EXTRA_SHOULD_LOAD_BACKDROP, true)
            putExtra(
                VideoDetailsFragment.EXTRA_DETAILS_LAUNCH_UPTIME_MS,
                SystemClock.elapsedRealtime()
            )
        }
        startActivity(intent)
    }

    @Suppress("DEPRECATION")
    private fun extractVideoExtra(intent: Intent?): Video? {
        if (intent == null) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getSerializableExtra(VideoDetailsFragment.EXTRA_VIDEO, Video::class.java)
        } else {
            intent.getSerializableExtra(VideoDetailsFragment.EXTRA_VIDEO) as? Video
        }
    }
}
