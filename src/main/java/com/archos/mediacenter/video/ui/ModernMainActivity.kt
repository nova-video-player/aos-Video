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
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.archos.environment.NetworkState
import com.archos.filecorelibrary.FileUtils
import com.archos.filecorelibrary.FileUtilsQ
import com.archos.mediacenter.video.CustomApplication
import com.archos.mediacenter.video.DensityTweak
import com.archos.mediacenter.video.EntryActivity
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.UiChoiceDialog
import com.archos.mediacenter.video.browser.BrowserByIndexedVideos.lists.ListDialog
import com.archos.mediacenter.video.browser.Delete
import com.archos.mediacenter.video.browser.PermissionChecker
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.leanback.MainActivityLeanback
import com.archos.mediacenter.video.leanback.VideosByListActivity
import com.archos.mediacenter.video.leanback.animes.AllAnimesGridActivity
import com.archos.mediacenter.video.leanback.animes.AnimesByGenreActivity
import com.archos.mediacenter.video.leanback.animes.AnimesByYearActivity
import com.archos.mediacenter.video.leanback.channels.WatchNextManager
import com.archos.mediacenter.video.leanback.filebrowsing.LocalListingActivity
import com.archos.mediacenter.video.leanback.movies.AllMoviesGridActivity
import com.archos.mediacenter.video.leanback.movies.MoviesByAlphaActivity
import com.archos.mediacenter.video.leanback.movies.MoviesByGenreActivity
import com.archos.mediacenter.video.leanback.movies.MoviesByRatingActivity
import com.archos.mediacenter.video.leanback.movies.MoviesByYearActivity
import com.archos.mediacenter.video.leanback.network.NetworkRootActivity
import com.archos.mediacenter.video.leanback.nonscraped.NonScrapedVideosActivity
import com.archos.mediacenter.video.leanback.scrapping.ManualVideoScrappingActivity
import com.archos.mediacenter.video.leanback.search.VideoSearchActivity
import com.archos.mediacenter.video.leanback.settings.VideoSettingsActivity
import com.archos.mediacenter.video.leanback.tvshow.AllAnimeShowsGridActivity
import com.archos.mediacenter.video.leanback.tvshow.AllTvshowsGridActivity
import com.archos.mediacenter.video.leanback.tvshow.EpisodesByDateActivity
import com.archos.mediacenter.video.leanback.tvshow.TvshowsByAlphaActivity
import com.archos.mediacenter.video.leanback.tvshow.TvshowsByGenreActivity
import com.archos.mediacenter.video.leanback.tvshow.TvshowsByRatingActivity
import com.archos.mediacenter.video.leanback.wizard.SubtitlesWizardActivity
import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediacenter.video.player.PrivateMode
import com.archos.mediacenter.video.ui.common.HomeDestination
import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.model.PlaybackMode
import com.archos.mediacenter.video.ui.navigation.NovaNavHost
import com.archos.mediacenter.video.ui.navigation.NovaNavigation
import com.archos.mediacenter.video.ui.data.internalStorage
import com.archos.mediacenter.video.ui.navigation.browse
import com.archos.mediacenter.video.ui.navigation.ROUTE_NETWORK
import com.archos.mediacenter.video.ui.navigation.ROUTE_SEARCH
import com.archos.mediacenter.video.ui.navigation.SearchRequest
import com.archos.mediacenter.video.ui.navigation.ROUTE_DUPLICATES
import com.archos.mediacenter.video.ui.navigation.ROUTE_NON_SCRAPED
import com.archos.mediacenter.video.ui.navigation.ROUTE_SETTINGS
import com.archos.mediacenter.video.ui.theme.NovaMobileTheme
import com.archos.mediacenter.video.ui.theme.NovaTvTheme
import com.archos.mediacenter.video.ui.tv.TvStatusLayout
import com.archos.mediacenter.video.ui.viewmodel.HomeViewModel
import com.archos.mediacenter.video.utils.ExternalPlayerResultListener
import com.archos.mediacenter.video.utils.ExternalPlayerWithResultStarter
import com.archos.mediacenter.video.utils.PlayUtils
import com.archos.mediacenter.video.utils.SubtitlesDownloaderActivity2
import com.archos.mediacenter.video.utils.ThemeManager
import com.archos.mediacenter.video.utils.VideoPreferencesActivity
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediacenter.video.utils.WebUtils
import com.archos.mediaprovider.video.NetworkAutoRefresh
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ModernMainActivity : FragmentActivity(), ExternalPlayerWithResultStarter, Delete.DeleteListener {

    private val homeViewModel: HomeViewModel by viewModels()
    private lateinit var permissionChecker: PermissionChecker
    private var isTvMode: Boolean = false
    private var hasCompletedInitialResume: Boolean = false
    private var currentUiModeLeanback: String? = null
    private lateinit var navigation: NovaNavigation
    private var activeDelete: Delete? = null
    private var activeDeleteUris: List<Uri> = emptyList()
    private var activeDeleteFileSize: Long = 0L
    private var activeDeleteCompleteCallback: (() -> Unit)? = null

    private var cleanupResults: Channel<Boolean>? = null

    /** FileCore can defer a single local deletion to Android. Await its answer before the next file. */
    internal suspend fun removeCopies(work: suspend (suspend () -> Boolean) -> Boolean): Boolean {
        if (activeDeleteCompleteCallback != null || cleanupResults != null) return false
        val results = Channel<Boolean>(Channel.BUFFERED)
        cleanupResults = results
        return try {
            work { results.receive() }
        } finally {
            results.close()
            cleanupResults = null
            WatchNextManager.refreshWatchNext(this)
        }
    }

    override fun onDestroy() {
        cleanupResults?.close()
        super.onDestroy()
    }

    private val deleteLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val isSuccess = result.resultCode == RESULT_OK
        cleanupResults?.let {
            it.trySend(isSuccess)
            return@registerForActivityResult
        }
        activeDelete?.completeSystemDelete(
            activeDeleteUris,
            isSuccess,
            if (activeDeleteUris.size > 1) Delete.OP_MULTIPLE_FILES else Delete.OP_SINGLE_FILE,
            activeDeleteFileSize
        )
    }

    private val externalPlayerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        ExternalPlayerResultListener.getInstance().onActivityResult(
            PLAY_ACTIVITY_REQUEST_CODE,
            result.resultCode,
            result.data
        )
    }

    private val subtitleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            navigation.onSubtitlesChanged()
        }
    }

    private val preferencesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        when (result.resultCode) {
            VideoPreferencesCommon.ACTIVITY_RESULT_UI_MODE_CHANGED -> {
                val newUiModeLeanback = PreferenceManager.getDefaultSharedPreferences(this)
                    .getString(UiChoiceDialog.UI_CHOICE_LEANBACK_KEY, "-")
                if (newUiModeLeanback != currentUiModeLeanback) {
                    relaunchEntry()
                }
                currentUiModeLeanback = null
            }
            VideoPreferencesCommon.ACTIVITY_RESULT_UI_ZOOM_CHANGED -> {
                if (isTvMode) {
                    DensityTweak(this).forceDensityDialogAtNextStart()
                }
                relaunchEntry()
            }
            VideoPreferencesCommon.ACTIVITY_RESULT_THEME_CHANGED -> {
                ThemeManager.getInstance(this).applyWindowTheme(this)
            }
        }
    }

    private var lastInteractionMs = 0L

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastInteractionMs = SystemClock.elapsedRealtime()
    }

    // Channel and Watch Next rebuilds read the same database as the launcher.
    // Wait for Home and a quiet interval, bounded so continuous browsing cannot starve them.
    private fun scheduleTvRecommendations() {
        lifecycleScope.launch {
            homeViewModel.uiState.first { !it.isLoading }
            val start = SystemClock.elapsedRealtime()
            val deadline = start + 60_000L
            while (true) {
                val due = minOf(deadline, maxOf(start, lastInteractionMs) + 10_000L)
                val remaining = due - SystemClock.elapsedRealtime()
                if (remaining <= 0L) break
                delay(remaining)
            }
            MainActivityLeanback.scheduleRecommendations(applicationContext)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        LauncherPerfTracer.markActivityCreate()
        ThemeManager.getInstance(this).applyWindowTheme(this)
        (application as CustomApplication).loadLocale()
        super.onCreate(savedInstanceState)
        FileUtilsQ.setDeleteLauncher(deleteLauncher)

        isTvMode = UiChoiceDialog.applicationIsInLeanbackMode(this)
        permissionChecker = PermissionChecker(
            FileUtils.hasManageExternalStoragePermission(applicationContext)
        )
        if (isTvMode) {
            scheduleTvRecommendations()
            DensityTweak(this).applyUserDensity().showDensityChoiceIfNeeded()
            CustomApplication.showChangelogDialog(CustomApplication.getChangelog(applicationContext), this)
        }

        navigation = NovaNavigation(
            homeViewModel = homeViewModel,
            isTvMode = isTvMode,
            handleNavigation = ::handleNavigation,
            openPreferences = ::openPreferences,
            startPlayback = ::startPlayback,
            openAddToList = ::openAddToList,
            openManualScrape = ::openManualScrape,
            startDeleteVideo = ::startDeleteVideo,
            openTrailer = ::openTrailer,
            downloadSubtitles = ::downloadSubtitles,
            chooseSubtitles = ::chooseSubtitles
        )
        if (savedInstanceState == null) handleTvSearch(intent)
        setContent {
            if (isTvMode) {
                NovaTvTheme {
                    TvStatusLayout { navigation.NovaNavHost() }
                }
            } else {
                NovaMobileTheme { navigation.NovaNavHost() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleTvSearch(intent)
    }

    private fun handleTvSearch(intent: Intent) {
        if (!isTvMode) return
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.getLongExtra(EXTRA_SEARCH_VIDEO_ID, -1).takeIf { it > 0 }?.let {
                navigation.searchRequests.trySend(SearchRequest.Video(it))
            }
            Intent.ACTION_SEARCH -> navigation.searchRequests.trySend(
                SearchRequest.Query(intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty()))
        }
    }

    override fun onResume() {
        super.onResume()
        (application as CustomApplication).loadLocale()
        if (!UiChoiceDialog.applicationUsesModernUi(this)) {
            relaunchEntry()
            return
        }
        if (isTvMode) {
            scheduleTvRecommendations()
            DensityTweak(this).applyUserDensity()
        }
        permissionChecker.checkAndRequestPermission(this)
        // The player result has been delivered by now. Reconcile playback only once per return.
        if (hasCompletedInitialResume) navigation.onReturn()
        hasCompletedInitialResume = true
    }

    @Suppress("DEPRECATION")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        permissionChecker.onRequestPermissionsResult(requestCode, permissions, grantResults, this)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // Focused controls and popup windows get first refusal. Track only a plain Escape
        // that reaches the activity, so a held key or an orphan release cannot pop twice.
        if (keyCode == KeyEvent.KEYCODE_ESCAPE && event?.hasNoModifiers() == true) {
            if (event.repeatCount == 0) event.startTracking()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_SEARCH) {
            if (event?.repeatCount == 0) {
                if (isTvMode) navigation.searchRequests.trySend(SearchRequest.Key)
                else openSearch()
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_ESCAPE && event?.isTracking == true) {
            if (!event.isCanceled && event.hasNoModifiers()) onBackPressedDispatcher.onBackPressed()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun startActivityWithResultListener(intent: Intent) {
        externalPlayerLauncher.launch(intent)
    }

    private fun startPlayback(video: Video, mode: PlaybackMode) {
        val (resumeMode, resumePos) = when (mode) {
            PlaybackMode.FROM_START -> PlayerActivity.RESUME_NO to 0
            PlaybackMode.LOCAL_RESUME -> PlayerActivity.RESUME_FROM_LOCAL_POS to video.resumeMs
            PlaybackMode.REMOTE_RESUME -> PlayerActivity.RESUME_FROM_REMOTE_POS to video.remoteResumeMs
            PlaybackMode.DEFAULT -> PlayerActivity.RESUME_FROM_LAST_POS to video.resumeMs
        }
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

    private fun downloadSubtitles(video: Video) {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            setClass(this@ModernMainActivity, SubtitlesDownloaderActivity2::class.java)
            putExtra(SubtitlesDownloaderActivity2.FILE_URL, video.filePath)
            if (!video.name.isNullOrBlank()) {
                putExtra(SubtitlesDownloaderActivity2.FILE_NAME, video.name)
            }
        }
        subtitleLauncher.launch(intent)
    }

    private fun chooseSubtitles(video: Video) {
        val uri = video.fileUri ?: return
        val intent = Intent(Intent.ACTION_MAIN).apply {
            setClass(this@ModernMainActivity, SubtitlesWizardActivity::class.java)
            data = uri
        }
        subtitleLauncher.launch(intent)
    }

    private fun openAddToList(video: Video) {
        val dialog = ListDialog().apply {
            arguments = Bundle().apply {
                putSerializable(ListDialog.EXTRA_VIDEO, video)
            }
        }
        dialog.show(supportFragmentManager, "list_dialog")
    }

    private fun openManualScrape(video: Video) {
        if (!NetworkState.isNetworkConnected(this)) {
            Toast.makeText(this, R.string.scrap_no_network, Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(this, ManualVideoScrappingActivity::class.java).apply {
            putExtra(ManualVideoScrappingActivity.EXTRA_VIDEO, video)
        }
        // The active details screen reloads in onResume after manual scraping.
        startActivity(intent)
    }

    internal fun deleteBrowserFiles(uris: List<Uri>, onFinished: () -> Unit) {
        if (uris.isEmpty() || activeDeleteCompleteCallback != null) return
        activeDeleteUris = uris
        activeDeleteFileSize = 0L
        activeDeleteCompleteCallback = onFinished
        val deleter = Delete(this, this)
        activeDelete = deleter
        if (uris.size == 1) deleter.startDeleteProcess(uris.first())
        else deleter.startMultipleDeleteProcess(uris)
    }

    private fun startDeleteVideo(video: Video, onDeleted: () -> Unit) {
        val uri = video.fileUri ?: return
        val deleter = Delete(this, this)
        activeDelete = deleter
        activeDeleteFileSize = video.size
        if (video.size > 0L) {
            deleter.setCurrentVideoFileToDeleteSize(video.size)
        }
        activeDeleteUris = listOf(uri)
        activeDeleteCompleteCallback = onDeleted
        deleter.startDeleteProcess(uri)
    }

    override fun onVideoFileRemoved(videoFile: Uri?, askForFolderRemoval: Boolean, folder: Uri?) {
        WatchNextManager.refreshWatchNext(this)
        Toast.makeText(this, R.string.delete_done, Toast.LENGTH_SHORT).show()
        activeDeleteCompleteCallback?.invoke()
        activeDeleteCompleteCallback = null
    }

    override fun onDeleteVideoFailed(videoFile: Uri?) {
        Toast.makeText(this, R.string.delete_error, Toast.LENGTH_SHORT).show()
        activeDeleteCompleteCallback = null
    }

    override fun onFolderRemoved(folder: Uri?) {
        Toast.makeText(this, R.string.delete_done, Toast.LENGTH_SHORT).show()
        activeDeleteCompleteCallback?.invoke()
        activeDeleteCompleteCallback = null
    }

    override fun onDeleteSuccess() {
        // A system-confirmed batch reports only completion, without per-file callbacks.
        if (activeDeleteUris.size > 1 && activeDeleteCompleteCallback != null) {
            WatchNextManager.refreshWatchNext(this)
            activeDeleteCompleteCallback?.invoke()
            activeDeleteCompleteCallback = null
        }
    }

    private fun openTrailer(url: String) {
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        val activityInfo = browserIntent.resolveActivityInfo(
            packageManager,
            PackageManager.MATCH_DEFAULT_ONLY
        )
        if (activityInfo != null) {
            startActivity(browserIntent)
        } else {
            val tvUrl = url.replace("https://www.youtube.com/watch", "https://www.youtube.com/tv#/watch")
            WebUtils.openWebLink(this, tvUrl)
        }
    }

    private fun openSearch() {
        startActivity(Intent(this, VideoSearchActivity::class.java).apply {
            putExtra(VideoSearchActivity.EXTRA_SEARCH_MODE, VideoSearchActivity.SEARCH_MODE_ALL)
        })
    }

    private fun handleNavigation(destination: HomeDestination, navController: androidx.navigation.NavController) {
        when (destination) {
            HomeDestination.ALL_MOVIES ->
                startActivity(Intent(this, AllMoviesGridActivity::class.java))
            HomeDestination.MOVIES_BY_GENRE ->
                startActivity(Intent(this, MoviesByGenreActivity::class.java))
            HomeDestination.MOVIES_BY_YEAR ->
                startActivity(Intent(this, MoviesByYearActivity::class.java))
            HomeDestination.MOVIES_BY_RATING ->
                startActivity(Intent(this, MoviesByRatingActivity::class.java))
            HomeDestination.MOVIES_BY_ALPHA ->
                startActivity(Intent(this, MoviesByAlphaActivity::class.java))
            HomeDestination.COLLECTIONS ->
                navController.navigate("collections/false")
            HomeDestination.ALL_TV_SHOWS ->
                startActivity(Intent(this, AllTvshowsGridActivity::class.java))
            HomeDestination.TVSHOWS_BY_GENRE ->
                startActivity(Intent(this, TvshowsByGenreActivity::class.java))
            HomeDestination.TVSHOWS_BY_RATING ->
                startActivity(Intent(this, TvshowsByRatingActivity::class.java))
            HomeDestination.EPISODES_BY_DATE ->
                startActivity(Intent(this, EpisodesByDateActivity::class.java))
            HomeDestination.TVSHOWS_BY_ALPHA ->
                startActivity(Intent(this, TvshowsByAlphaActivity::class.java))
            HomeDestination.ALL_ANIMES ->
                startActivity(Intent(this, AllAnimesGridActivity::class.java))
            HomeDestination.ALL_ANIME_SHOWS ->
                startActivity(Intent(this, AllAnimeShowsGridActivity::class.java))
            HomeDestination.ANIMES_BY_GENRE ->
                startActivity(Intent(this, AnimesByGenreActivity::class.java))
            HomeDestination.ANIMES_BY_YEAR ->
                startActivity(Intent(this, AnimesByYearActivity::class.java))
            HomeDestination.ANIME_COLLECTIONS ->
                navController.navigate("collections/true")
            HomeDestination.NETWORK -> {
                if (isTvMode) navController.navigate(ROUTE_NETWORK) { launchSingleTop = true }
                else startActivity(Intent(this, NetworkRootActivity::class.java))
            }
            HomeDestination.FILES ->
                if (isTvMode) navController.browse(internalStorage(this))
                else startActivity(Intent(this, LocalListingActivity::class.java))
            HomeDestination.VIDEO_LISTS ->
                startActivity(Intent(this, VideosByListActivity::class.java))
            HomeDestination.NON_SCRAPED ->
                if (isTvMode) navController.navigate(ROUTE_NON_SCRAPED) { launchSingleTop = true }
                else startActivity(Intent(this, NonScrapedVideosActivity::class.java))
            HomeDestination.DUPLICATES ->
                navController.navigate(ROUTE_DUPLICATES) { launchSingleTop = true }
            HomeDestination.SEARCH ->
                if (isTvMode) navController.navigate(ROUTE_SEARCH) { launchSingleTop = true }
                else openSearch()
            HomeDestination.SETTINGS -> {
                if (isTvMode) navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
                else openPreferences(null)
            }
            HomeDestination.RESCAN ->
                NetworkAutoRefresh.forceRescan(this)
            HomeDestination.PRIVATE_MODE -> {
                if (!PrivateMode.isActive() && PrivateMode.canShowDialog(this)) {
                    PrivateMode.showDialog(this)
                }
                PrivateMode.toggle(this)
                homeViewModel.refresh()
            }
            HomeDestination.CLASSIC_UI -> switchToClassicUi()
        }
    }

    private fun openPreferences(rootKey: String?) {
        currentUiModeLeanback = PreferenceManager.getDefaultSharedPreferences(this)
            .getString(UiChoiceDialog.UI_CHOICE_LEANBACK_KEY, "-")
        val activity = if (isTvMode) VideoSettingsActivity::class.java else VideoPreferencesActivity::class.java
        val intent = Intent(this, activity)
        if (rootKey != null) intent.putExtra(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT, rootKey)
        preferencesLauncher.launch(intent)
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

    companion object {
        const val EXTRA_SEARCH_VIDEO_ID = "nova.search.videoId"
        private const val PLAY_ACTIVITY_REQUEST_CODE = 1
    }
}
