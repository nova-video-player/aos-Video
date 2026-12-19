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
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.preference.PreferenceManager
import com.archos.filecorelibrary.FileUtils
import com.archos.filecorelibrary.FileUtilsQ
import com.archos.mediacenter.video.CustomApplication
import com.archos.mediacenter.video.DensityTweak
import com.archos.mediacenter.video.EntryActivity
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.UiChoiceDialog
import com.archos.mediacenter.video.browser.Delete
import com.archos.mediacenter.video.browser.PermissionChecker
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.BrowserByIndexedVideos.lists.ListDialog
import com.archos.mediacenter.video.leanback.VideosByListActivity
import com.archos.mediacenter.video.leanback.channels.WatchNextManager
import com.archos.mediacenter.video.leanback.scrapping.ManualVideoScrappingActivity
import com.archos.mediacenter.video.leanback.animes.AllAnimesGridActivity
import com.archos.mediacenter.video.leanback.animes.AnimesByGenreActivity
import com.archos.mediacenter.video.leanback.animes.AnimesByYearActivity
import com.archos.mediacenter.video.leanback.filebrowsing.LocalListingActivity
import com.archos.mediacenter.video.leanback.movies.AllMoviesGridActivity
import com.archos.mediacenter.video.leanback.movies.MoviesByAlphaActivity
import com.archos.mediacenter.video.leanback.movies.MoviesByGenreActivity
import com.archos.mediacenter.video.leanback.movies.MoviesByRatingActivity
import com.archos.mediacenter.video.leanback.movies.MoviesByYearActivity
import com.archos.mediacenter.video.leanback.network.NetworkRootActivity
import com.archos.mediacenter.video.leanback.nonscraped.NonScrapedVideosActivity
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
import com.archos.mediacenter.video.ui.common.LocalActiveSharedPosterKey
import com.archos.mediacenter.video.ui.common.LocalAnimatedVisibilityScope
import com.archos.mediacenter.video.ui.common.LocalSharedTransitionScope
import com.archos.mediacenter.video.ui.mobile.MobileCollectionDetailsScreen
import com.archos.mediacenter.video.ui.mobile.MobileCollectionsScreen
import com.archos.mediacenter.video.ui.mobile.MobileHomeScreen
import com.archos.mediacenter.video.ui.mobile.MobileTvShowDetailsScreen
import com.archos.mediacenter.video.ui.mobile.MobileVideoDetailsScreen
import com.archos.mediacenter.video.ui.model.AnimeViewTab
import com.archos.mediacenter.video.ui.model.CollectionPreviewSeed
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.model.MovieViewTab
import com.archos.mediacenter.video.ui.model.PlaybackMode
import com.archos.mediacenter.video.ui.model.TvShowPreviewSeed
import com.archos.mediacenter.video.ui.model.VideoPreviewSeed
import com.archos.mediacenter.video.ui.theme.NovaMobileTheme
import com.archos.mediacenter.video.ui.theme.NovaTvTheme
import com.archos.mediacenter.video.ui.tv.TvCollectionDetailsScreen
import com.archos.mediacenter.video.ui.tv.TvHomeScreen
import com.archos.mediacenter.video.ui.tv.TvShowDetailsScreen
import com.archos.mediacenter.video.ui.tv.TvVideoDetailsScreen
import com.archos.mediacenter.video.ui.viewmodel.CollectionDetailsViewModel
import com.archos.mediacenter.video.ui.viewmodel.AnimesViewModel
import com.archos.mediacenter.video.ui.viewmodel.HomeViewModel
import com.archos.mediacenter.video.ui.viewmodel.MoviesViewModel
import com.archos.mediacenter.video.ui.viewmodel.TvShowDetailsViewModel
import com.archos.mediacenter.video.ui.viewmodel.TvShowsViewModel
import com.archos.mediacenter.video.ui.viewmodel.VideoDetailsViewModel
import com.archos.mediacenter.video.utils.ExternalPlayerResultListener
import com.archos.mediacenter.video.utils.ExternalPlayerWithResultStarter
import com.archos.mediacenter.video.utils.PlayUtils
import com.archos.mediacenter.video.utils.SubtitlesDownloaderActivity2
import com.archos.mediacenter.video.utils.ThemeManager
import com.archos.mediacenter.video.utils.VideoPreferencesActivity
import com.archos.mediacenter.video.utils.VideoPreferencesCommon
import com.archos.mediacenter.video.utils.WebUtils
import com.archos.mediaprovider.video.NetworkAutoRefresh
import com.archos.environment.NetworkState

class ModernMainActivity : FragmentActivity(), ExternalPlayerWithResultStarter, Delete.DeleteListener {

    private val homeViewModel: HomeViewModel by viewModels()
    private val moviesViewModel: MoviesViewModel by viewModels()
    private val tvShowsViewModel: TvShowsViewModel by viewModels()
    private val animesViewModel: AnimesViewModel by viewModels()
    private lateinit var permissionChecker: PermissionChecker
    private var isTvMode: Boolean = false
    private var hasCompletedInitialResume: Boolean = false
    private var currentUiModeLeanback: String? = null
    private var activeDetailsRefresh: (() -> Unit)? = null
    private var activeGroupRefresh: (() -> Unit)? = null
    private var pendingCollectionSeed: CollectionPreviewSeed? = null
    private var pendingTvShowSeed: TvShowPreviewSeed? = null
    private var pendingVideoSeed: VideoPreviewSeed? = null
    private var activePlaybackReconcile: (() -> Unit)? = null
    private var activeSubtitlesRefresh: (() -> Unit)? = null
    private var activeDelete: Delete? = null
    private var activeDeleteUris: List<Uri> = emptyList()
    private var activeDeleteFileSize: Long = 0L
    private var activeDeleteCompleteCallback: (() -> Unit)? = null

    private val deleteLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val isSuccess = result.resultCode == RESULT_OK
        activeDelete?.completeSystemDelete(
            activeDeleteUris,
            isSuccess,
            Delete.OP_SINGLE_FILE,
            activeDeleteFileSize
        )
    }

    private val scrapeLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshLibraries()
        activeDetailsRefresh?.invoke()
    }

    private val externalPlayerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        ExternalPlayerResultListener.getInstance().onActivityResult(
            PLAY_ACTIVITY_REQUEST_CODE,
            result.resultCode,
            result.data
        )
        refreshLibraries()
        activePlaybackReconcile?.invoke() ?: activeDetailsRefresh?.invoke()
        activeGroupRefresh?.invoke()
    }

    private val subtitleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            activeSubtitlesRefresh?.invoke()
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
            DensityTweak(this).applyUserDensity()
        }

        setContent {
            val navController = rememberNavController()
            val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
            val moviesUiState by moviesViewModel.uiState.collectAsStateWithLifecycle()
            val tvShowsUiState by tvShowsViewModel.uiState.collectAsStateWithLifecycle()
            val animesUiState by animesViewModel.uiState.collectAsStateWithLifecycle()

            val content = @OptIn(ExperimentalSharedTransitionApi::class) @androidx.compose.runtime.Composable {
                var activeSharedPosterKey by remember { mutableStateOf<String?>(null) }
                val openItem: (HomeVideoItem) -> Unit = { item ->
                    activeSharedPosterKey = item.posterKey
                    when {
                        item.isCollection -> {
                            pendingCollectionSeed = CollectionPreviewSeed(
                                item.id, item.title, item.subtitle, item.plot, item.posterModel, item.backdropModel
                            )
                            navController.navigate("collection/${item.id}")
                        }
                        item.isTvShow -> {
                            pendingTvShowSeed = TvShowPreviewSeed(
                                showId = item.id, title = item.title, subtitle = item.subtitle,
                                plot = item.plot, posterModel = item.posterModel, backdropModel = item.backdropModel
                            )
                            navController.navigate(tvShowRoute(item.id))
                        }
                        else -> {
                            pendingVideoSeed = VideoPreviewSeed(
                                videoId = item.id, title = item.title, subtitle = item.subtitle,
                                plot = item.plot, posterModel = item.posterModel, backdropModel = item.backdropModel,
                                resolutionBadge = item.resolutionBadge, technicalBadges = item.technicalBadges
                            )
                            navController.navigate(detailsRoute(item.id))
                        }
                    }
                }
                SharedTransitionLayout {
                    CompositionLocalProvider(
                        LocalSharedTransitionScope provides this,
                        LocalActiveSharedPosterKey provides activeSharedPosterKey
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = ROUTE_HOME,
                            enterTransition = { fadeIn(animationSpec = tween(350)) },
                            exitTransition = { fadeOut(animationSpec = tween(350)) },
                            popEnterTransition = { fadeIn(animationSpec = tween(350)) },
                            popExitTransition = { fadeOut(animationSpec = tween(350)) }
                        ) {
                            composable(ROUTE_HOME) {
                                activeDetailsRefresh = null
                                activeGroupRefresh = null
                                CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                                    if (isTvMode) {
                                        TvHomeScreen(
                                            uiState = homeUiState,
                                            moviesUiState = moviesUiState,
                                            moviesViewModel = moviesViewModel,
                                            tvShowsUiState = tvShowsUiState,
                                            tvShowsViewModel = tvShowsViewModel,
                                            animesUiState = animesUiState,
                                            animesViewModel = animesViewModel,
                                            focusStore = homeViewModel,
                                            onVideoClick = openItem,
                                            onNavigate = { handleNavigation(it, navController) }
                                        )
                                    } else {
                                        MobileHomeScreen(
                                            uiState = homeUiState,
                                            onVideoClick = openItem,
                                            onNavigate = { handleNavigation(it, navController) }
                                        )
                                    }
                                }
                            }

                            composable(
                                route = "collections/{anime}",
                                arguments = listOf(navArgument("anime") { type = NavType.BoolType })
                            ) { entry ->
                                val anime = entry.arguments?.getBoolean("anime") == true
                                LaunchedEffect(anime) {
                                    if (anime) animesViewModel.selectTab(AnimeViewTab.COLLECTIONS)
                                    else moviesViewModel.selectTab(MovieViewTab.COLLECTIONS)
                                }
                                CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                                    MobileCollectionsScreen(
                                        anime = anime,
                                        items = if (anime) animesUiState.items else moviesUiState.movies,
                                        loading = if (anime) animesUiState.isLoadingItems else moviesUiState.isLoadingMovies,
                                        onBack = { navController.popBackStack() },
                                        onClick = openItem
                                    )
                                }
                            }

                            composable(
                                route = "collection/{collectionId}",
                                arguments = listOf(navArgument("collectionId") { type = NavType.LongType })
                            ) { entry ->
                                val id = entry.arguments?.getLong("collectionId") ?: -1L
                                val model: CollectionDetailsViewModel = viewModel(entry)
                                pendingCollectionSeed?.takeIf { it.collectionId == id }?.let { seed ->
                                    model.seedPreview(seed)
                                    pendingCollectionSeed = null
                                }
                                val state by model.uiState.collectAsStateWithLifecycle()
                                LaunchedEffect(id) { model.load(id) }
                                DisposableEffect(model) {
                                    activeGroupRefresh = model::refresh
                                    onDispose { activeGroupRefresh = null }
                                }
                                val play: () -> Unit = {
                                    model.currentResumeVideo()?.let {
                                        startPlayback(it, if (state.isWatched) PlaybackMode.FROM_START else PlaybackMode.DEFAULT)
                                    }
                                }
                                val openMovie: (Long) -> Unit = { videoId ->
                                    pendingVideoSeed = state.movies.firstOrNull { it.videoId == videoId }?.let { movie ->
                                        VideoPreviewSeed(
                                            videoId = videoId, title = movie.title,
                                            subtitle = movie.year.takeIf { it > 0 }?.toString().orEmpty(),
                                            plot = movie.plot, posterModel = movie.posterModel,
                                            backdropModel = state.backdropModel, resolutionBadge = movie.resolutionBadge,
                                            technicalBadges = movie.technicalBadges
                                        )
                                    }
                                    navController.navigate(detailsRoute(videoId))
                                }
                                val toggle = { model.toggleCollectionWatched { refreshLibraries() } }
                                val selectArtwork: (Long, Boolean) -> Unit = { artworkId, isBackdrop ->
                                    model.selectArtwork(artworkId, isBackdrop) { ok ->
                                        val message = when {
                                            !ok -> R.string.error
                                            isBackdrop -> R.string.leanback_backdrop_changed
                                            else -> R.string.leanback_poster_changed
                                        }
                                        Toast.makeText(this@ModernMainActivity, message, Toast.LENGTH_SHORT).show()
                                        if (ok) refreshLibraries()
                                    }
                                }
                                CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                                    if (isTvMode) {
                                        TvCollectionDetailsScreen(state, play, openMovie, toggle, selectArtwork)
                                    } else {
                                        MobileCollectionDetailsScreen(
                                            state, { navController.popBackStack() }, play, openMovie, toggle, selectArtwork
                                        )
                                    }
                                }
                            }

                            composable(
                                route = ROUTE_DETAILS,
                                arguments = listOf(
                                    navArgument(ARG_VIDEO_ID) { type = NavType.LongType }
                                )
                            ) { backStackEntry ->
                                val videoId = backStackEntry.arguments?.getLong(ARG_VIDEO_ID) ?: -1L
                                val detailsViewModel: VideoDetailsViewModel = viewModel(backStackEntry)
                                val videoSeed = remember(videoId) {
                                    val pending = pendingVideoSeed?.takeIf { it.videoId == videoId }
                                    pendingVideoSeed = null
                                    if (pending != null) {
                                        detailsViewModel.seedPreview(pending)
                                    }
                                    pending
                                }
                                val detailsUiState by detailsViewModel.uiState.collectAsStateWithLifecycle()
                                val detailsRevision by detailsViewModel.dataRevision.collectAsStateWithLifecycle()

                                LaunchedEffect(videoId) {
                                    detailsViewModel.loadFromRoute(videoId, videoSeed)
                                }
                        LaunchedEffect(detailsRevision) {
                            if (detailsRevision > 0) {
                                refreshLibraries()
                            }
                        }
                        DisposableEffect(detailsViewModel) {
                            activeDetailsRefresh = { detailsViewModel.refresh() }
                            activePlaybackReconcile = { detailsViewModel.reconcilePlaybackReturn() }
                            activeSubtitlesRefresh = { detailsViewModel.refreshSubtitles() }
                            onDispose {
                                activeDetailsRefresh = null
                                activePlaybackReconcile = null
                                activeSubtitlesRefresh = null
                                if (detailsViewModel.dataRevision.value > 0) {
                                    refreshLibraries()
                                }
                            }
                        }

                        val handleAddToList: () -> Unit = {
                            detailsViewModel.currentPlaybackVideo()?.let { video ->
                                openAddToList(video)
                                detailsViewModel.markExternalMutation()
                            }
                        }
                        val handleScrap: () -> Unit = {
                            detailsViewModel.currentPlaybackVideo()?.let { video ->
                                openManualScrape(video)
                                detailsViewModel.markExternalMutation()
                            }
                        }
                        val handleUnscrap: () -> Unit = { detailsViewModel.unscrap() }
                        val handleIndex: () -> Unit = { detailsViewModel.indexVideo() }
                        val handleUnindex: () -> Unit = {
                            detailsViewModel.unindexVideo {
                                refreshLibraries()
                                navController.popBackStack()
                            }
                        }
                        val handleDelete: () -> Unit = {
                            detailsViewModel.currentPlaybackVideo()?.let { video ->
                                startDeleteVideo(video) {
                                    detailsViewModel.markExternalMutation()
                                    refreshLibraries()
                                    navController.popBackStack()
                                }
                            }
                        }

                        val handleOpenTrailer: (String) -> Unit = { url -> openTrailer(url) }
                        val handleSelectPoster: (Long) -> Unit = { artworkId ->
                            detailsViewModel.selectPoster(artworkId) { ok ->
                                Toast.makeText(
                                    this@ModernMainActivity,
                                    if (ok) R.string.leanback_poster_changed else R.string.error,
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (ok) refreshLibraries()
                            }
                        }
                        val handleSelectBackdrop: (Long) -> Unit = { artworkId ->
                            detailsViewModel.selectBackdrop(artworkId) { ok ->
                                Toast.makeText(
                                    this@ModernMainActivity,
                                    if (ok) R.string.leanback_backdrop_changed else R.string.error,
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (ok) refreshLibraries()
                            }
                        }
                        val handleOpenWebLink: (String) -> Unit = { url ->
                            WebUtils.openWebLink(this@ModernMainActivity, url)
                        }

                        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                            if (isTvMode) {
                                TvVideoDetailsScreen(
                                uiState = detailsUiState,
                                onPlay = { mode ->
                                    detailsViewModel.currentPlaybackVideo()?.let {
                                        detailsViewModel.markPlaybackLaunched()
                                        startPlayback(it, mode)
                                    }
                                },
                                onSelectVersion = { versionId ->
                                    detailsViewModel.selectVersion(versionId)
                                },
                                onNextEpisode = { detailsViewModel.loadNextEpisode() },
                                onAllEpisodes = { showId -> navController.navigate(tvShowRoute(showId)) },
                                onRetryProbe = { detailsViewModel.retryProbe() },
                                onToggleWatched = { detailsViewModel.toggleWatched() },
                                onDownloadSubtitles = {
                                    detailsViewModel.currentPlaybackVideo()?.let { downloadSubtitles(it) }
                                },
                                onChooseSubtitles = {
                                    detailsViewModel.currentPlaybackVideo()?.let { chooseSubtitles(it) }
                                },
                                onAddToList = handleAddToList,
                                onScrap = handleScrap,
                                onUnscrap = handleUnscrap,
                                onIndex = handleIndex,
                                onUnindex = handleUnindex,
                                onDelete = handleDelete,
                                onOpenTrailer = handleOpenTrailer,
                                onSelectPoster = handleSelectPoster,
                                onSelectBackdrop = handleSelectBackdrop,
                                onOpenWebLink = handleOpenWebLink
                            )
                        } else {
                            MobileVideoDetailsScreen(
                                uiState = detailsUiState,
                                onBack = { navController.popBackStack() },
                                onPlay = { mode ->
                                    detailsViewModel.currentPlaybackVideo()?.let {
                                        detailsViewModel.markPlaybackLaunched()
                                        startPlayback(it, mode)
                                    }
                                },
                                onSelectVersion = { versionId ->
                                    detailsViewModel.selectVersion(versionId)
                                },
                                onNextEpisode = { detailsViewModel.loadNextEpisode() },
                                onAllEpisodes = { showId -> navController.navigate(tvShowRoute(showId)) },
                                onRetryProbe = { detailsViewModel.retryProbe() },
                                onToggleWatched = { detailsViewModel.toggleWatched() },
                                onDownloadSubtitles = {
                                    detailsViewModel.currentPlaybackVideo()?.let { downloadSubtitles(it) }
                                },
                                onChooseSubtitles = {
                                    detailsViewModel.currentPlaybackVideo()?.let { chooseSubtitles(it) }
                                },
                                onAddToList = handleAddToList,
                                onScrap = handleScrap,
                                onUnscrap = handleUnscrap,
                                onIndex = handleIndex,
                                onUnindex = handleUnindex,
                                onDelete = handleDelete,
                                onOpenTrailer = handleOpenTrailer,
                                onSelectPoster = handleSelectPoster,
                                onSelectBackdrop = handleSelectBackdrop,
                                onOpenWebLink = handleOpenWebLink
                            )
                            }
                        }
                    }

                    composable(
                        route = ROUTE_TVSHOW,
                        arguments = listOf(
                            navArgument(ARG_SHOW_ID) { type = NavType.LongType }
                        )
                    ) { backStackEntry ->
                        val showId = backStackEntry.arguments?.getLong(ARG_SHOW_ID) ?: -1L
                        val showViewModel: TvShowDetailsViewModel = viewModel(backStackEntry)
                        val seed = remember(showId) {
                            val pending = pendingTvShowSeed?.takeIf { it.showId == showId }
                            pendingTvShowSeed = null
                            if (pending != null) {
                                showViewModel.seedPreview(pending)
                            }
                            pending
                        }
                        val showUiState by showViewModel.uiState.collectAsStateWithLifecycle()
                        val showRevision by showViewModel.dataRevision.collectAsStateWithLifecycle()

                        LaunchedEffect(showId) {
                            showViewModel.load(showId, seed)
                        }
                        LaunchedEffect(showRevision) {
                            if (showRevision > 0) {
                                refreshLibraries()
                            }
                        }
                        DisposableEffect(showViewModel) {
                            activeGroupRefresh = { showViewModel.refresh() }
                            onDispose {
                                activeGroupRefresh = null
                                if (showViewModel.dataRevision.value > 0) {
                                    refreshLibraries()
                                }
                            }
                        }

                        val handlePlayResumeEpisode: () -> Unit = {
                            showViewModel.currentResumeVideo()?.let { video ->
                                startPlayback(video, PlaybackMode.DEFAULT)
                            }
                        }
                        val handleEpisodeClick: (Long) -> Unit = { videoId ->
                            navController.navigate(detailsRoute(videoId))
                        }
                        val handleOpenTrailer: (String) -> Unit = { url -> openTrailer(url) }
                        val handleSelectPoster: (Long) -> Unit = { artworkId ->
                            showViewModel.selectPoster(artworkId) { ok ->
                                Toast.makeText(
                                    this@ModernMainActivity,
                                    if (ok) R.string.leanback_poster_changed else R.string.error,
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (ok) refreshLibraries()
                            }
                        }
                        val handleSelectBackdrop: (Long) -> Unit = { artworkId ->
                            showViewModel.selectBackdrop(artworkId) { ok ->
                                Toast.makeText(
                                    this@ModernMainActivity,
                                    if (ok) R.string.leanback_backdrop_changed else R.string.error,
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (ok) refreshLibraries()
                            }
                        }
                        val handleOpenWebLink: (String) -> Unit = { url ->
                            WebUtils.openWebLink(this@ModernMainActivity, url)
                        }

                        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                            if (isTvMode) {
                                TvShowDetailsScreen(
                                uiState = showUiState,
                                onPlayResumeEpisode = handlePlayResumeEpisode,
                                onSelectSeason = { season -> showViewModel.selectSeason(season) },
                                onEpisodeClick = handleEpisodeClick,
                                onToggleSeasonWatched = { showViewModel.toggleSeasonWatched() },
                                onToggleShowWatched = { showViewModel.toggleShowWatched() },
                                onOpenTrailer = handleOpenTrailer,
                                onSelectPoster = handleSelectPoster,
                                onSelectBackdrop = handleSelectBackdrop,
                                onOpenWebLink = handleOpenWebLink
                            )
                        } else {
                            MobileTvShowDetailsScreen(
                                uiState = showUiState,
                                onBack = { navController.popBackStack() },
                                onPlayResumeEpisode = handlePlayResumeEpisode,
                                onSelectSeason = { season -> showViewModel.selectSeason(season) },
                                onEpisodeClick = handleEpisodeClick,
                                onToggleSeasonWatched = { showViewModel.toggleSeasonWatched() },
                                onToggleShowWatched = { showViewModel.toggleShowWatched() },
                                onOpenTrailer = handleOpenTrailer,
                                onSelectPoster = handleSelectPoster,
                                onSelectBackdrop = handleSelectBackdrop,
                                onOpenWebLink = handleOpenWebLink
                            )
                            }
                        }
                    }
                        }
                    }
                }
            }

            if (isTvMode) {
                NovaTvTheme { content() }
            } else {
                NovaMobileTheme { content() }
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
        if (isTvMode) {
            DensityTweak(this).applyUserDensity()
        }
        permissionChecker.checkAndRequestPermission(this)
        if (hasCompletedInitialResume) {
            refreshLibraries()
        } else {
            hasCompletedInitialResume = true
        }
        activePlaybackReconcile?.invoke() ?: activeDetailsRefresh?.invoke()
        activeGroupRefresh?.invoke()
    }

    private fun refreshLibraries() {
        homeViewModel.refresh()
        moviesViewModel.refresh()
        tvShowsViewModel.refresh()
        animesViewModel.refresh()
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
        if (keyCode == KeyEvent.KEYCODE_SEARCH) {
            openSearch()
            return true
        }
        return super.onKeyDown(keyCode, event)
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
        scrapeLauncher.launch(intent)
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
        // Handled per-file via onVideoFileRemoved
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
            HomeDestination.NETWORK ->
                startActivity(Intent(this, NetworkRootActivity::class.java))
            HomeDestination.FILES ->
                startActivity(Intent(this, LocalListingActivity::class.java))
            HomeDestination.VIDEO_LISTS ->
                startActivity(Intent(this, VideosByListActivity::class.java))
            HomeDestination.NON_SCRAPED ->
                startActivity(Intent(this, NonScrapedVideosActivity::class.java))
            HomeDestination.SEARCH -> openSearch()
            HomeDestination.SETTINGS -> {
                currentUiModeLeanback = PreferenceManager.getDefaultSharedPreferences(this)
                    .getString(UiChoiceDialog.UI_CHOICE_LEANBACK_KEY, "-")
                val settingsClass = if (isTvMode) {
                    VideoSettingsActivity::class.java
                } else {
                    VideoPreferencesActivity::class.java
                }
                preferencesLauncher.launch(Intent(this, settingsClass))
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
        private const val PLAY_ACTIVITY_REQUEST_CODE = 1
        private const val ROUTE_HOME = "home"
        private const val ARG_VIDEO_ID = "videoId"
        private const val ROUTE_DETAILS = "details/{$ARG_VIDEO_ID}"
        private const val ARG_SHOW_ID = "showId"
        private const val ROUTE_TVSHOW = "tvshow/{$ARG_SHOW_ID}"

        private fun detailsRoute(videoId: Long): String = "details/$videoId"
        private fun tvShowRoute(showId: Long): String = "tvshow/$showId"
    }
}
