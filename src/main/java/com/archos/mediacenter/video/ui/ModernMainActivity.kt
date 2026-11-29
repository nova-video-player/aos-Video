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
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.preference.PreferenceManager
import com.archos.mediacenter.video.CustomApplication
import com.archos.mediacenter.video.EntryActivity
import com.archos.mediacenter.video.UiChoiceDialog
import com.archos.mediacenter.video.leanback.animes.AllAnimesGridActivity
import com.archos.mediacenter.video.leanback.collections.AllCollectionsGridActivity
import com.archos.mediacenter.video.leanback.details.VideoDetailsActivity
import com.archos.mediacenter.video.leanback.details.VideoDetailsFragment
import com.archos.mediacenter.video.leanback.filebrowsing.LocalListingActivity
import com.archos.mediacenter.video.leanback.movies.AllMoviesGridActivity
import com.archos.mediacenter.video.leanback.network.NetworkRootActivity
import com.archos.mediacenter.video.leanback.nonscraped.NonScrapedVideosActivity
import com.archos.mediacenter.video.leanback.search.VideoSearchActivity
import com.archos.mediacenter.video.leanback.tvshow.AllTvshowsGridActivity
import com.archos.mediacenter.video.ui.common.HomeDestination
import com.archos.mediacenter.video.ui.mobile.MobileHomeScreen
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.theme.NovaMobileTheme
import com.archos.mediacenter.video.ui.theme.NovaTvTheme
import com.archos.mediacenter.video.ui.tv.TvHomeScreen
import com.archos.mediacenter.video.ui.viewmodel.HomeViewModel
import com.archos.mediacenter.video.utils.ThemeManager
import com.archos.mediacenter.video.utils.VideoPreferencesActivity

class ModernMainActivity : ComponentActivity() {

    private val homeViewModel: HomeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.getInstance(this).applyWindowTheme(this)
        (application as CustomApplication).loadLocale()
        super.onCreate(savedInstanceState)

        val isTvMode = UiChoiceDialog.applicationIsInLeanbackMode(this)
        setContent {
            val uiState by homeViewModel.uiState.collectAsStateWithLifecycle()
            if (isTvMode) {
                NovaTvTheme {
                    TvHomeScreen(
                        uiState = uiState,
                        onVideoClick = ::openVideoDetails,
                        onNavigate = ::handleNavigation
                    )
                }
            } else {
                NovaMobileTheme {
                    MobileHomeScreen(
                        uiState = uiState,
                        onVideoClick = ::openVideoDetails,
                        onNavigate = ::handleNavigation
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as CustomApplication).loadLocale()
        if (!UiChoiceDialog.applicationUsesModernUi(this)) {
            relaunchEntry()
            return
        }
        homeViewModel.refresh()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_SEARCH) {
            handleNavigation(HomeDestination.SEARCH)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun openVideoDetails(item: HomeVideoItem) {
        val intent = Intent(this, VideoDetailsActivity::class.java).apply {
            putExtra(VideoDetailsFragment.EXTRA_VIDEO, item.video)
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

    private fun handleNavigation(destination: HomeDestination) {
        when (destination) {
            HomeDestination.MOVIES ->
                startActivity(Intent(this, AllMoviesGridActivity::class.java))
            HomeDestination.TV_SHOWS ->
                startActivity(Intent(this, AllTvshowsGridActivity::class.java))
            HomeDestination.ANIMES ->
                startActivity(Intent(this, AllAnimesGridActivity::class.java))
            HomeDestination.COLLECTIONS ->
                startActivity(Intent(this, AllCollectionsGridActivity::class.java))
            HomeDestination.NON_SCRAPED ->
                startActivity(Intent(this, NonScrapedVideosActivity::class.java))
            HomeDestination.FILES ->
                startActivity(Intent(this, LocalListingActivity::class.java))
            HomeDestination.NETWORK ->
                startActivity(Intent(this, NetworkRootActivity::class.java))
            HomeDestination.SEARCH -> {
                val intent = Intent(this, VideoSearchActivity::class.java).apply {
                    putExtra(VideoSearchActivity.EXTRA_SEARCH_MODE, VideoSearchActivity.SEARCH_MODE_ALL)
                }
                startActivity(intent)
            }
            HomeDestination.SETTINGS ->
                startActivity(Intent(this, VideoPreferencesActivity::class.java))
            HomeDestination.CLASSIC_UI -> switchToClassicUi()
        }
    }

    private fun switchToClassicUi() {
        PreferenceManager.getDefaultSharedPreferences(this)
            .edit()
            .putBoolean(UiChoiceDialog.USE_MODERN_UI_KEY, false)
            .apply()
        relaunchEntry()
    }

    private fun relaunchEntry() {
        val intent = Intent(this, EntryActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
        finish()
    }
}
