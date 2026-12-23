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

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.*
import com.archos.mediacenter.video.ui.data.mapper.VideoDetailsFormatter
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.ui.viewmodel.CleanupReview
import com.archos.mediacenter.video.ui.viewmodel.DuplicatesViewModel

private val RetentionPolicy.label get() = when (this) {
    RetentionPolicy.BALANCED -> R.string.cleanup_balanced
    RetentionPolicy.HIGHEST -> R.string.cleanup_highest
    RetentionPolicy.STORAGE -> R.string.cleanup_storage
    RetentionPolicy.EACH -> R.string.cleanup_each
    RetentionPolicy.CUSTOM -> R.string.cleanup_custom
}

private val CleanupDecision.label get() = when (this) {
    CleanupDecision.KEEP -> R.string.cleanup_keep
    CleanupDecision.REMOVE -> R.string.cleanup_remove
    CleanupDecision.REVIEW -> R.string.cleanup_review
    CleanupDecision.UNDECIDED -> R.string.cleanup_unknown
}

private val CleanupReason.label get() = when (this) {
    CleanupReason.PREFERRED -> R.string.cleanup_preferred
    CleanupReason.LOWER -> R.string.cleanup_lower
    CleanupReason.ALTERNATIVE -> R.string.cleanup_alternative
    CleanupReason.PROGRESS -> R.string.cleanup_resume
    CleanupReason.EDITION -> R.string.cleanup_edition
    CleanupReason.RUNTIME -> R.string.cleanup_runtime
    CleanupReason.AUDIO -> R.string.cleanup_audio
    CleanupReason.SUBTITLES -> R.string.cleanup_subtitles
    CleanupReason.HDR -> R.string.cleanup_hdr
    CleanupReason.HIGHER -> R.string.cleanup_higher
    CleanupReason.STEREO_3D -> R.string.cleanup_3d
    CleanupReason.UNREACHABLE -> R.string.cleanup_offline
    CleanupReason.METADATA -> R.string.cleanup_partial
    CleanupReason.LANGUAGES -> R.string.cleanup_languages
    CleanupReason.NO_MATCH -> R.string.cleanup_no_match
    CleanupReason.READ_ONLY -> R.string.cleanup_read_only
    CleanupReason.CHANGED -> R.string.cleanup_changed
}

private val resolutions = listOf("SD", "HD", "FHD", "UHD")

@Composable
internal fun RetentionButton(model: DuplicatesViewModel) {
    val settings by model.settings.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    val text = if (settings.policy == RetentionPolicy.CUSTOM)
        settings.tiers.sortedDescending().joinToString(" + ") { resolutions[it - 1] }
    else stringResource(settings.policy.label)
    Box(Modifier.toolbarMenuAnchor()) {
        ExplorerButton(text, trailingIcon = R.drawable.orb_list) { menu = true }
        if (menu) TvToolbarChoiceMenu(stringResource(R.string.cleanup_policy),
            RetentionPolicy.entries, settings.policy, label = { stringResource(it.label) },
            dismiss = { menu = false }, choose = {
                menu = false
                if (it == RetentionPolicy.CUSTOM) custom = true else model.configure(settings.copy(policy = it))
            })
    }
    if (custom) Dialog(onDismissRequest = { custom = false }) {
        var tiers by remember { mutableStateOf(settings.tiers) }
        val focus = remember { FocusRequester() }
        val colors = NovaTheme.colors
        Column(Modifier.width(360.dp).background(colors.surface, RoundedCornerShape(14.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.cleanup_policy), color = colors.onSurface, fontSize = 19.sp)
            for (tier in 4 downTo 1) {
                val checked = tier in tiers
                ExplorerButton((if (checked) "☑  " else "☐  ") + resolutions[tier - 1],
                    focus.takeIf { tier == 4 }) {
                    if (!checked) tiers = tiers + tier else if (tiers.size > 1) tiers = tiers - tier
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExplorerButton(stringResource(android.R.string.cancel)) { custom = false }
                ExplorerButton(stringResource(android.R.string.ok), accent = true) {
                    model.configure(RetentionSettings(RetentionPolicy.CUSTOM, tiers))
                    custom = false
                }
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

private val keepColor = Color(0xFF80D6A0)
private val removeColor = Color(0xFFFF9090)
private val reviewColor = Color(0xFFFFC46B)

@Composable
internal fun CleanupSummary(review: CleanupReview) {
    val context = LocalContext.current
    val decisions = review.advice.values
    val (label, color) = when {
        review.bytes > 0 -> Formatter.formatShortFileSize(context, review.bytes) to removeColor
        decisions.any { it.decision == CleanupDecision.UNDECIDED } ->
            stringResource(R.string.cleanup_unknown) to NovaTheme.colors.textSecondary
        decisions.any { it.decision == CleanupDecision.REVIEW } ->
            stringResource(R.string.cleanup_review) to reviewColor
        else -> stringResource(R.string.cleanup_keep) to keepColor
    }
    Text(label, color = color, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun CleanupHeader(group: DuplicateGroup, review: CleanupReview?) {
    val colors = NovaTheme.colors
    val count = group.files.size
    Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(pluralStringResource(R.plurals.duplicates_copies, count, count), color = colors.onSurface,
            fontWeight = FontWeight.Bold, fontSize = 17.sp)
        if (review?.ready != true) {
            CircularProgressIndicator(Modifier.size(16.dp), color = colors.primary, strokeWidth = 2.dp)
            Text(stringResource(R.string.cleanup_progress, (review?.copies?.size ?: 0) + 1, count),
                color = colors.textSecondary, fontSize = 14.sp)
        } else {
            Text(stringResource(R.string.cleanup_summary, review.selected.size,
                Formatter.formatShortFileSize(LocalContext.current, review.bytes)),
                color = colors.textSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun CleanupCopyCard(
    file: DuplicateFile, review: CleanupReview?, focus: FocusRequester?, onFocus: () -> Unit,
    toggle: (CleanupReview) -> Boolean, details: () -> Unit
) {
    val context = LocalContext.current
    val colors = NovaTheme.colors
    val info = review?.copies?.firstOrNull { it.file.id == file.id }?.analysis
    val advice = review?.advice?.get(file.id)
    val checked = review?.selected?.contains(file.id) == true
    val ready = review?.ready == true
    val decision = advice?.decision
    val status = when {
        info == null -> null
        !ready && info.missing == null -> R.string.cleanup_measured
        checked && decision != CleanupDecision.REMOVE -> R.string.delete
        else -> decision?.label
    }
    val color = when {
        checked -> removeColor
        !ready -> colors.textSecondary
        decision == CleanupDecision.KEEP -> keepColor
        decision == CleanupDecision.REVIEW -> reviewColor
        decision == CleanupDecision.REMOVE -> removeColor
        else -> colors.textSecondary
    }
    val selectable = ready && decision != CleanupDecision.UNDECIDED && info?.writable == true
    fun select() {
        val message = when {
            review == null || !review.ready -> R.string.cleanup_wait
            advice?.decision == CleanupDecision.UNDECIDED -> advice.reason.label
            !selectable -> R.string.cleanup_read_only
            !toggle(review) -> R.string.cleanup_last
            else -> return
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
    TvFocusableCard(Modifier.fillMaxWidth().semantics { if (selectable) selected = checked },
        focus, onFocus, ::select, scale = 1f, onLongClick = details) {
        Column(Modifier.fillMaxWidth().background(colors.surfaceVariant)
            .padding(horizontal = 11.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (status != null) {
                    val mark = when {
                        checked -> "☑  "
                        selectable -> "☐  "
                        else -> ""
                    }
                    Text(mark + stringResource(status), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        color = color, maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                Text(copySize(file, info), color = colors.onSurface, fontSize = 14.sp)
            }
            CopyInformation(file, info, compact = true)
            if (advice != null && (ready || info?.missing != null)) {
                Text(stringResource(advice.reason.label), fontSize = 13.sp, color = colors.textSecondary,
                    lineHeight = 16.sp)
            }
        }
    }
}

@Composable
private fun copySize(file: DuplicateFile, info: CopyAnalysis?): String {
    val size = if (info != null && info.size > 0) Formatter.formatShortFileSize(LocalContext.current, info.size) else file.size
    val duration = if (info != null && info.duration > 0) VideoDetailsFormatter.formatDuration(info.duration) else file.duration
    return listOf(size, duration).filter { it.isNotBlank() }.joinToString(" · ")
}

@Composable
private fun CopyInformation(file: DuplicateFile, info: CopyAnalysis?, compact: Boolean) {
    val colors = NovaTheme.colors
    Text(file.name, color = colors.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
        maxLines = if (compact) 2 else Int.MAX_VALUE, lineHeight = 17.sp, overflow = TextOverflow.Ellipsis)
    Text(file.folder, color = colors.textSecondary, fontSize = 13.sp, lineHeight = 16.sp,
        maxLines = if (compact) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
    val badges = info?.quality?.toTechnicalBadges().orEmpty().ifEmpty { file.badges }
    BrowserBadges(listOfNotNull(info?.hdr) + badges, background = colors.surface)
    if (info != null && (info.audio.isNotEmpty() || info.subtitles.isNotEmpty())) {
        val audio = info.audio.joinToString(", ") {
            listOfNotNull(it.language.uppercase().ifEmpty { "?" }, it.track.badgeLabel).joinToString(" ")
        }
        val subs = info.subtitles.joinToString(", ") { it.uppercase().ifEmpty { "?" } }
        Text(stringResource(R.string.cleanup_tracks, audio.ifEmpty { "?" }, subs.ifEmpty { "—" }),
            color = colors.textSecondary, fontSize = 13.sp, lineHeight = 16.sp,
            maxLines = if (compact) 2 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun CleanupDeleteButton(review: CleanupReview, click: () -> Unit) {
    ExplorerButton(stringResource(R.string.cleanup_selection, review.selected.size,
        Formatter.formatShortFileSize(LocalContext.current, review.bytes)), accent = true, click = click)
}

/** The only cleanup dialog. Show full paths and the exact selection before any file operation. */
@Composable
internal fun TvDuplicateCleanup(review: CleanupReview, dismiss: () -> Unit, delete: (CleanupReview) -> Unit) {
    val colors = NovaTheme.colors
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, dismissOnClickOutside = false, dismissOnBackPress = !review.deleting
    )) {
        val cancel = remember { FocusRequester() }
        Column(Modifier.fillMaxWidth(.94f).fillMaxHeight(.91f)
            .background(colors.surface, RoundedCornerShape(16.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(stringResource(R.string.cleanup_confirm), fontSize = 21.sp,
                color = colors.onSurface, fontWeight = FontWeight.Bold)
            if (review.deleting) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.cleanup_deleting), color = colors.onSurface, fontSize = 18.sp)
                }
                return@Column
            }
            Text(stringResource(R.string.cleanup_confirm_note), color = colors.textSecondary, fontSize = 14.sp)
            LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(review.copies.sortedByDescending { it.file.id in review.selected }, key = { it.file.id }) { copy ->
                    val id = copy.file.id
                    val checked = id in review.selected
                    TvFocusableCard(Modifier.fillMaxWidth(), null, {}, {}, scale = 1f) {
                        Row(Modifier.fillMaxWidth().background(colors.surfaceVariant).padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Column(Modifier.weight(.33f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(stringResource(if (checked) R.string.delete else R.string.cleanup_keep),
                                    fontWeight = FontWeight.Bold, color = if (checked) removeColor else keepColor,
                                    fontSize = 16.sp)
                                Text(stringResource(review.advice.getValue(id).reason.label),
                                    fontSize = 14.sp, color = colors.textSecondary)
                                Text(copySize(copy.file, copy.analysis), fontSize = 15.sp, color = colors.onSurface)
                            }
                            Column(Modifier.weight(.67f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                CopyInformation(copy.file, copy.analysis, compact = false)
                            }
                        }
                    }
                }
            }
            Text(stringResource(R.string.cleanup_summary, review.selected.size,
                Formatter.formatShortFileSize(LocalContext.current, review.bytes)),
                color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExplorerButton(stringResource(android.R.string.cancel), cancel, click = dismiss)
                ExplorerButton(stringResource(R.string.cleanup_delete, review.selected.size)) { delete(review) }
            }
            LaunchedEffect(Unit) { cancel.requestFocus() }
        }
    }
}
