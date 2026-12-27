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

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Text
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.leanback.overlay.Clock
import com.archos.mediacenter.video.player.Player
import com.archos.mediacenter.video.player.PlayerService
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.viewmodel.DownloadViewModel
import com.archos.mediacenter.video.utils.ActiveOperationMonitor
import com.archos.mediaprovider.ImportState
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.NetworkScannerReceiver
import com.archos.mediaprovider.video.NetworkScannerServiceVideo
import com.archos.mediascraper.AllCollectionScrapeService
import com.archos.mediascraper.AutoScrapeService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

// Keep scrolling details below the status row while the backdrop fills the screen.
internal val TvStatusRowInset = 44.dp

/** One overlay above the TV navigation host, including during shared poster transitions. */
@Composable
internal fun TvStatusLayout(
    downloads: DownloadViewModel = viewModel(),
    content: @Composable () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        content()
        TvStatusOverlay(Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 20.dp))
        TvDownloadOverlay(downloads, Modifier.align(Alignment.TopCenter).padding(top = 4.dp))
    }
}

/** Progress updates recompose only this strip. Never grab focus from the underlying route. */
@Composable
private fun TvDownloadOverlay(downloads: DownloadViewModel, modifier: Modifier) {
    val progress by downloads.progress.collectAsStateWithLifecycle()
    val transfer = progress ?: return
    val colors = NovaTheme.colors
    val context = LocalContext.current
    val fraction = transfer.fraction
    val label = if (fraction == null) stringResource(R.string.copying) else {
        val done = Formatter.formatShortFileSize(context, transfer.bytes)
        val total = Formatter.formatShortFileSize(context, transfer.total)
        if (transfer.count == 1) stringResource(R.string.pasting_copy_one, done, total)
        else stringResource(R.string.pasting_copy_many, transfer.index, transfer.count, done, total)
    }
    Row(
        modifier.background(colors.surface, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.width(232.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(transfer.name, color = colors.onSurface, fontSize = 11.sp, lineHeight = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (fraction == null) LinearProgressIndicator(color = colors.primary, trackColor = colors.progressTrack)
            else LinearProgressIndicator(progress = { fraction }, color = colors.primary, trackColor = colors.progressTrack)
            Text(label, color = colors.textSecondary, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1)
        }
        if (!transfer.canceling) TvFocusableCard(Modifier, null, {}, downloads::cancel, scale = 1f) {
            Text(stringResource(android.R.string.cancel), color = colors.onSurface,
                fontSize = 12.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp))
        }
    }
}

/** Match Classic's RescanBoxItemPresenter. Discovery and metadata scraping are independent. */
@Composable
internal fun Modifier.rescanIcon(): Modifier {
    var running by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        val listener = NetworkScannerServiceVideo.ScannerListener {
            running = NetworkScannerServiceVideo.isScannerAlive()
        }
        NetworkScannerServiceVideo.addListener(listener)
        listener.onScannerStateChanged()
        onPauseOrDispose {
            NetworkScannerServiceVideo.removeListener(listener)
            running = false
        }
    }
    if (!running) return this

    return spinningIcon(stringResource(R.string.scan_running))
}

@Composable
internal fun Modifier.spinningIcon(status: String): Modifier {
    val angle = rememberInfiniteTransition(label = "Network rescan").animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
        label = "Rescan icon"
    )
    // Read the angle in the layer so only the icon updates on each frame.
    return semantics { stateDescription = status }.graphicsLayer { rotationZ = angle.value }
}

private data class ScanProgressState(
    val isActive: Boolean = false,
    val badge: String = "",
    val count: Int = 0,
    val isNetworkScan: Boolean = false
)

/**
 * Top-right TV overlay displaying the current time (matching legacy Clock)
 * and active network/local scanning or scraping spinwheel + counter
 * (matching legacy ScannerAndScraperProgress).
 */
@Composable
private fun TvStatusOverlay(modifier: Modifier) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val colors = NovaTheme.colors

    val badgeDomainLocal = stringResource(R.string.badge_domain_local)
    val badgeDomainNetwork = stringResource(R.string.badge_domain_network)
    val badgeOpScan = stringResource(R.string.badge_op_scan)
    val badgeOpDelete = stringResource(R.string.badge_op_delete)
    val badgeOpIdentify = stringResource(R.string.badge_op_identify)
    val badgeOpExport = stringResource(R.string.badge_op_export)

    var clockText by remember { mutableStateOf(formatCurrentClock(context)) }
    var scanState by remember { mutableStateOf(ScanProgressState()) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, context) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            clockText = formatCurrentClock(context)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    clockText = formatCurrentClock(context)
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            try {
                while (true) {
                    scanState = readScanProgressState(
                        badgeDomainLocal = badgeDomainLocal,
                        badgeDomainNetwork = badgeDomainNetwork,
                        badgeOpScan = badgeOpScan,
                        badgeOpDelete = badgeOpDelete,
                        badgeOpIdentify = badgeOpIdentify,
                        badgeOpExport = badgeOpExport
                    )
                    ActiveOperationMonitor.updateKeepScreenOn(activity)
                    delay(1000L)
                }
            } finally {
                context.unregisterReceiver(receiver)
                ActiveOperationMonitor.clearKeepScreenOn(activity)
            }
        }
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AnimatedVisibility(
            visible = scanState.isActive,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val indicatorColor = if (scanState.isNetworkScan) colors.primary else colors.onSurface
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.background.copy(alpha = 0.65f))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = indicatorColor,
                    trackColor = colors.onSurface.copy(alpha = 0.25f),
                    strokeWidth = 2.dp
                )
                if (scanState.badge.isNotEmpty()) {
                    Text(
                        text = scanState.badge,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = indicatorColor,
                        maxLines = 1
                    )
                    Text(
                        text = scanState.count.toString(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = indicatorColor,
                        maxLines = 1
                    )
                }
            }
        }
        Text(
            text = clockText,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(colors.background.copy(alpha = 0.55f))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

private fun formatCurrentClock(context: Context): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
    val formatter = SimpleDateFormat(pattern, Locale.getDefault())
    val now = System.currentTimeMillis()
    val currentClockText = formatter.format(Date(now))

    val playerService = PlayerService.sPlayerService
    val player = Player.sPlayer
    val hasFloatingPlayer = playerService != null &&
        player != null &&
        player.isFloatingPlayer() &&
        player.isPlaying()

    if (hasFloatingPlayer) {
        val duration = player.getDuration()
        val position = player.getCurrentPosition()
        val rawSpeed = playerService.getAudioSpeed()
        val speed = if (rawSpeed > 0f) rawSpeed else 1.0f
        if (duration > 0 && duration > position) {
            val remainingMs = ((duration - position) / speed).toLong()
            val endClockText = formatter.format(Date(now + remainingMs))
            return Clock.formatTimeWithArrow(currentClockText, endClockText)
        }
    }
    return currentClockText
}

private fun readScanProgressState(
    badgeDomainLocal: String,
    badgeDomainNetwork: String,
    badgeOpScan: String,
    badgeOpDelete: String,
    badgeOpIdentify: String,
    badgeOpExport: String
): ScanProgressState {
    val scanningOnGoing = NetworkScannerReceiver.isScannerWorking() ||
        LoaderUtils.getScrapeInProgress() ||
        AutoScrapeService.isNfoExportInProgress() ||
        AllCollectionScrapeService.isCollectionScrapeInProgress() ||
        ImportState.VIDEO.isInitialImport() ||
        ImportState.VIDEO.isRegularImport()

    if (!scanningOnGoing) {
        return ScanProgressState(isActive = false)
    }

    return when {
        NetworkScannerReceiver.isScannerWorking() -> {
            if (NetworkScannerServiceVideo.isDeleting()) {
                ScanProgressState(
                    isActive = true,
                    badge = "$badgeDomainNetwork:$badgeOpDelete",
                    count = NetworkScannerServiceVideo.getRemainingDeletesCount(),
                    isNetworkScan = true
                )
            } else {
                ScanProgressState(
                    isActive = true,
                    badge = "$badgeDomainNetwork:$badgeOpScan",
                    count = NetworkScannerServiceVideo.getFilesFoundCount(),
                    isNetworkScan = true
                )
            }
        }
        ImportState.VIDEO.isInitialImport() || ImportState.VIDEO.isRegularImport() -> {
            if (ImportState.VIDEO.isDeleting()) {
                ScanProgressState(
                    isActive = true,
                    badge = "$badgeDomainLocal:$badgeOpDelete",
                    count = ImportState.VIDEO.getNumberOfFilesRemainingToDelete()
                )
            } else {
                ScanProgressState(
                    isActive = true,
                    badge = "$badgeDomainLocal:$badgeOpScan",
                    count = ImportState.VIDEO.getNumberOfFilesRemainingToImport()
                )
            }
        }
        AutoScrapeService.isNfoExportInProgress() -> {
            ScanProgressState(
                isActive = true,
                badge = badgeOpExport,
                count = AutoScrapeService.getNumberOfFilesRemainingToExport()
            )
        }
        LoaderUtils.getScrapeInProgress() || AutoScrapeService.getNumberOfFilesRemainingToProcess() > 0 -> {
            ScanProgressState(
                isActive = true,
                badge = badgeOpIdentify,
                count = AutoScrapeService.getNumberOfFilesRemainingToProcess()
            )
        }
        AllCollectionScrapeService.isCollectionScrapeInProgress() -> {
            ScanProgressState(
                isActive = true,
                badge = badgeOpIdentify,
                count = AllCollectionScrapeService.getNumberOfCollectionsRemainingToProcess()
            )
        }
        else -> ScanProgressState(isActive = true)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
