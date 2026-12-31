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

import android.view.KeyEvent
import java.io.File
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.ui.data.SettingsChoice
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic
import com.archos.mediacenter.video.ui.data.SettingsFiles
import com.archos.mediacenter.video.ui.data.SettingsState
import com.archos.mediacenter.video.ui.data.SettingsToggle
import com.archos.mediacenter.video.ui.data.TraktDeviceSignIn
import com.archos.mediacenter.video.ui.data.TraktLogin
import com.archos.mediacenter.video.ui.data.options
import com.archos.mediacenter.video.ui.model.SettingsDestination as Pane
import com.archos.mediacenter.video.ui.model.SettingsRow
import com.archos.mediacenter.video.ui.model.SettingsSection
import com.archos.mediacenter.video.ui.model.rows
import com.archos.mediacenter.video.ui.theme.NovaTheme
import com.archos.mediacenter.video.utils.MetadataPreferences
import com.archos.mediacenter.video.utils.MetadataPreferences.Action
import com.archos.mediacenter.video.utils.NetworkPreferences.Action as NetworkAction
import com.archos.mediacenter.video.utils.TraktPreferences.Action as TraktAction

@Composable
internal fun TvSettingsScreen(
    state: SettingsState,
    setEnabled: (SettingsToggle, Boolean) -> Unit,
    select: (SettingsChoice, String) -> Unit,
    leaveAdvanced: () -> Unit,
    setDownloads: (Set<String>) -> Unit,
    saveAccount: suspend (String, String) -> Int,
    chooseFontsFolder: () -> Unit,
    onOpenSubtitles: () -> Unit,
    runMetadata: (Action) -> Unit,
    rescanStorage: () -> Unit,
    files: SettingsFiles,
    shareDiagnostics: (File) -> Boolean,
    updateBlocklist: suspend (String) -> Int,
    onOpenNetwork: () -> Unit,
    onOpenTrakt: (Boolean) -> Unit,
    traktLogin: TraktDeviceSignIn,
    runTrakt: (TraktAction) -> Unit,
    openStore: () -> Unit,
    openLink: (String) -> Unit
) {
    val colors = NovaTheme.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var section by rememberSaveable { mutableStateOf(SettingsSection.HOME) }
    var pane by rememberSaveable { mutableStateOf(Pane.SECTIONS) }
    var bookmarks by rememberSaveable { mutableStateOf(mapOf<String, String>()) }
    val scrollStates = rememberSaveableStateHolder()
    val browsingSubtitles = section == SettingsSection.SUBTITLES && pane != Pane.SECTIONS
    LaunchedEffect(browsingSubtitles) {
        if (browsingSubtitles) onOpenSubtitles()
    }
    val definitions = state.definitions
    if (section == SettingsSection.NETWORK) {
        LifecycleResumeEffect(Unit) {
            onOpenNetwork()
            onPauseOrDispose { }
        }
    }
    val rows = remember(section, state) { section.rows(state) }
    // First sign-in needs the initial sync. Trakt.completeSignIn handles replacement accounts.
    val login by traktLogin.state.collectAsStateWithLifecycle()
    val inTrakt = section == SettingsSection.TRAKT && pane != Pane.SECTIONS
    if (inTrakt) {
        var synced by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(state.trakt.signedIn) {
            if (state.trakt.signedIn && !synced) onOpenTrakt(login == TraktLogin.Connected)
            synced = state.trakt.signedIn
        }
    }
    val context = LocalContext.current
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    // A transfer must be confirmed for the same account. Never restore a pending
    // confirmation after process death or silently retarget it to another row.
    val account = state.trakt.takeIf { inTrakt }
    var pending by remember(account?.signedIn, account?.link) { mutableStateOf<String?>(null) }
    val debugClicks = remember(section) { MetadataPreferences.DebugClicks() }
    val detail = rows.find {
        it.id == (if (pane == Pane.CONFIRM) pending else bookmarks[section.name]) &&
            (it.destination == pane || (pane == Pane.DIAGNOSTICS && it.id == SettingsToggle.EXPORT_NFO.key)) &&
            it.id !in state.disabledKeys
    }
    val choice = (detail as? SettingsRow.Choice)?.choice
    // The advanced gesture replaces the focused software switch with a decoder list.
    val bookmark = when (val saved = bookmarks[section.name]) {
        SettingsToggle.SOFTWARE.key -> if (state.advanced) SettingsChoice.VIDEO_DECODER.key else saved
        SettingsChoice.VIDEO_DECODER.key -> if (!state.advanced) SettingsToggle.SOFTWARE.key else saved
        else -> saved
    }
    fun focusable(row: SettingsRow) = row !is SettingsRow.Credit && row.id !in state.disabledKeys
    val target = rows.find { it.id == bookmark && focusable(it) } ?: rows.firstOrNull(::focusable)
    val sectionFocus = remember { FocusRequester() }
    val rowFocus = remember { FocusRequester() }
    fun back() {
        if (pane == Pane.TRAKT_SIGN_IN) traktLogin.cancel()
        pending = null
        pane = if (pane == Pane.ITEMS) Pane.SECTIONS else Pane.ITEMS
    }
    BackHandler(enabled = pane != Pane.SECTIONS) { back() }

    // Each pane is short enough to compose in full. Explicit entry avoids geometric
    // focus search landing on the row closest to the section instead of its bookmark.
    LaunchedEffect(pane, detail?.id, state.disabledKeys, state.advanced, login) {
        // A successful login removes the sign-in row. Show the result before restoring focus.
        // A restored route without an in-memory request never creates a new code.
        if (pane == Pane.TRAKT_SIGN_IN) {
            if (login == TraktLogin.Connected) return@LaunchedEffect
            if (login == null || detail == null) {
                back()
                return@LaunchedEffect
            }
        }
        if (pane != Pane.SECTIONS && target == null) {
            pane = Pane.SECTIONS
            return@LaunchedEffect
        }
        if (pane != Pane.SECTIONS && pane != Pane.ITEMS && detail == null) {
            pane = Pane.ITEMS
            return@LaunchedEffect
        }
        when (pane) {
            Pane.SECTIONS -> sectionFocus
            Pane.ITEMS -> rowFocus
            else -> return@LaunchedEffect
        }.requestFocus()
    }

    Column(
        Modifier.fillMaxSize().background(colors.background)
            .onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                if (key.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                when (key.keyCode) {
                    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> key.repeatCount > 0
                    else -> false
                }
            }
            // Let text fields move their cursor and nested panes handle Back first.
            .onKeyEvent { event ->
                val key = event.nativeKeyEvent
                if (key.keyCode != KeyEvent.KEYCODE_DPAD_LEFT && key.keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) {
                    return@onKeyEvent false
                }
                if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) {
                    val forward = (key.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) != rtl
                    if (!forward && pane != Pane.SECTIONS) back()
                    else if (forward && pane == Pane.SECTIONS && target != null) pane = Pane.ITEMS
                }
                true
            }
    ) {
        TvNovaHeader()
        val inset = Modifier.padding(horizontal = 32.dp)
        Spacer(inset.fillMaxWidth().height(1.dp).background(colors.surfaceVariant))
        Row(inset.weight(1f).padding(vertical = 12.dp)) {
            Column(Modifier.fillMaxWidth(.30f).padding(end = 16.dp)) {
                SettingsTitle(stringResource(R.string.menu_player_settings))
                Column(Modifier.settingsPane()) {
                    SettingsSection.entries.forEach { item ->
                        val active = item == section
                        SettingsButton(
                            title = stringResource(item.title(definitions)),
                            icon = item.icon,
                            selected = active,
                            requester = sectionFocus.takeIf { active },
                            // Android TV may briefly restore focus to the rail when a picker
                            // replaces the focused row. Only explicit navigation changes panes.
                            onFocus = { if (pane == Pane.SECTIONS) section = item },
                            onClick = {
                                if (pane == Pane.TRAKT_SIGN_IN) traktLogin.cancel()
                                section = item
                                pane = Pane.ITEMS
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.fillMaxHeight().width(1.dp).background(colors.surfaceVariant))
            Column(Modifier.weight(1f).padding(start = 24.dp)) {
                val title = when (pane) {
                    Pane.TRAKT_SIGN_IN -> R.string.connect_trakt
                    Pane.DIAGNOSTICS -> R.string.db_export_manual_title
                    else -> detail?.title ?: section.title(definitions)
                }
                SettingsTitle(stringResource(title))
                if (section == SettingsSection.TRAKT && pane != Pane.CONFIRM && pane != Pane.TRAKT_SIGN_IN && !state.trakt.canSignIn) {
                    Text(state.trakt.summary, color = colors.onSurface, fontSize = 15.sp, lineHeight = 19.sp,
                        modifier = Modifier.padding(start = 5.dp, bottom = 10.dp))
                }
                if (pane == Pane.TRAKT_SIGN_IN) {
                    login?.let { TvTraktSignInPane(it, { traktLogin.start(state.trakt) }, ::back) }
                } else if (pane == Pane.CONFIRM && detail != null) {
                    TvSettingConfirmation(detail.summaryText(state), stringResource(detail.title), ::back, focusCancel = true) {
                        back()
                        when (detail) {
                            is SettingsRow.Metadata -> runMetadata(detail.action)
                            is SettingsRow.Network -> rescanStorage()
                            is SettingsRow.Trakt -> runTrakt(detail.action)
                            else -> Unit
                        }
                    }
                } else if (pane == Pane.TORRENT_FOLDER) {
                    TvTorrentFolderPane(files, state.torrent.path, ::back)
                } else if (pane == Pane.RESTORE) {
                    TvRestorePane(files, ::back)
                } else if (pane == Pane.DIAGNOSTICS) {
                    TvDiagnosticsPane(files, shareDiagnostics, ::back)
                } else if (pane == Pane.OPENSUBTITLES) {
                    TvOpenSubtitlesPane(state.accountUsername, ::back, saveAccount)
                } else if (pane == Pane.CREDENTIALS) {
                    TvCredentialsPane(onExit = ::back)
                } else if (pane == Pane.BLOCKLIST) {
                    TvBlocklistEditor(state.torrent.blocklistUrl, ::back, updateBlocklist)
                } else if (pane == Pane.NUMBER && choice != null) {
                    TvNumberEditor(state.values.getValue(choice), detail.summaryText(state), ::back) {
                        select(choice, it)
                        back()
                    }
                } else if (pane == Pane.LICENSES) {
                    TvSettingsPicker(definitions.licenses, onSelect = openLink)
                } else if (pane == Pane.DOWNLOADS) {
                    TvDownloadLanguages(definitions.languages(context), state.downloads, rtl) {
                        setDownloads(it)
                        back()
                    }
                } else if (pane == Pane.CHOICES && choice != null) {
                    val options = remember(state, choice, context, configuration) { state.options(context, choice) }
                    TvSettingsPicker(options, state.values.getValue(choice)) {
                        select(choice, it)
                        back()
                    }
                } else {
                    scrollStates.SaveableStateProvider(section.name) {
                        Column(
                            Modifier.fillMaxWidth().settingsPane(),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            rows.forEach { row ->
                                if (row is SettingsRow.Credit) {
                                    key(row.id) { ProviderCredit(row) }
                                } else key(row.id) {
                                    if (row.group != 0) {
                                        Text(
                                            stringResource(row.group), color = colors.textSecondary,
                                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(start = 6.dp, top = 5.dp)
                                        )
                                    }
                                    val toggle = (row as? SettingsRow.Toggle)?.setting
                                    val value = when (row) {
                                        is SettingsRow.Choice -> remember(context, configuration, state, row.choice) {
                                            val selected = state.values.getValue(row.choice)
                                            if (row.choice.numeric) selected else state.options(context, row.choice)
                                                .find { it.value.equals(selected, ignoreCase = true) }?.label
                                        } ?: stringResource(R.string.status_unavailable)
                                        is SettingsRow.Downloads -> definitions.languages(context)
                                            .filter { it.value in state.downloads }.joinToString { it.label }
                                        is SettingsRow.Network -> when (row.action) {
                                            NetworkAction.FOLDER -> state.torrent.path
                                            NetworkAction.BLOCKLIST -> if (state.torrent.loaded) state.torrent.blocklistUrl
                                                else stringResource(R.string.blocklist_not_loaded)
                                            else -> null
                                        }
                                        is SettingsRow.FontsFolder -> state.fonts.folder
                                        else -> null
                                    }
                                    SettingsButton(
                                        title = if (row is SettingsRow.Version) state.version else stringResource(row.title),
                                        summary = row.summaryText(state),
                                        checked = toggle?.let { it in state.enabled },
                                        value = value,
                                        showArrow = toggle == null,
                                        enabled = row.id !in state.disabledKeys,
                                        requester = rowFocus.takeIf { row.id == target?.id },
                                        onFocus = {
                                            if (pane == Pane.ITEMS) {
                                                bookmarks = bookmarks + (section.name to row.id)
                                            }
                                        },
                                        onClick = {
                                            val destination = row.destination
                                            if (destination != null) {
                                                bookmarks = bookmarks + (section.name to row.id)
                                                if (destination == Pane.CONFIRM) pending = row.id
                                                if (destination == Pane.TRAKT_SIGN_IN) traktLogin.start(state.trakt)
                                                pane = destination
                                            } else when (row) {
                                                is SettingsRow.Toggle -> {
                                                    setEnabled(row.setting, row.setting !in state.enabled)
                                                    if (row.setting == SettingsToggle.EXPORT_NFO && debugClicks.triggered()) {
                                                        bookmarks = bookmarks + (section.name to row.id)
                                                        pane = Pane.DIAGNOSTICS
                                                    }
                                                }
                                                is SettingsRow.Metadata, is SettingsRow.Network -> Unit
                                                is SettingsRow.Version -> openStore()
                                                SettingsRow.Sponsor -> openLink(resources.getString(R.string.sponsor_url))
                                                is SettingsRow.Trakt, is SettingsRow.Credit, is SettingsRow.Licenses, is SettingsRow.Choice,
                                                is SettingsRow.Downloads, is SettingsRow.Account -> Unit
                                                is SettingsRow.FontsFolder -> chooseFontsFolder()
                                                is SettingsRow.LeaveAdvanced -> leaveAdvanced()
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(inset.fillMaxWidth().height(1.dp).background(colors.surfaceVariant))
        Row(inset.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Hint("↕", stringResource(R.string.tv_settings_move))
            Hint("OK", stringResource(if (pane == Pane.DOWNLOADS || (pane == Pane.ITEMS && target is SettingsRow.Toggle))
                R.string.tv_settings_toggle else R.string.tv_settings_select))
            if (pane == Pane.ITEMS) Hint(if (rtl) "→" else "←", stringResource(R.string.tv_settings_sections))
            if (pane == Pane.DOWNLOADS) Hint(if (rtl) "←" else "→", stringResource(android.R.string.ok))
            Hint("↩", stringResource(if (pane == Pane.CHOICES || pane == Pane.DOWNLOADS) android.R.string.cancel else R.string.tv_settings_back))
        }
    }
}

@Composable
private fun SettingsRow.summaryText(state: SettingsState): String? {
    if (id == SettingsChoice.ADAPTIVE_PLAYBACK.key) {
        return stringResource(Classic.adaptivePlaybackSummary(state.values[SettingsChoice.ADAPTIVE_PLAYBACK]))
    }
    if (this is SettingsRow.Account) return state.accountSummary
    if (this is SettingsRow.Trakt && action == TraktAction.SIGN_IN) return state.trakt.summary
    if (id == SettingsToggle.TRAKT_RESUME.key && state.trakt.signedIn && id in state.disabledKeys) {
        return stringResource(R.string.tv_settings_trakt_requires_live)
    }
    if (id in state.disabledKeys) {
        val passthrough = SettingsToggle.FORCE_PASSTHROUGH.key !in state.disabledKeys
        val reason = when (id) {
            SettingsToggle.FULL_SUBTITLES.key, SettingsChoice.SUBTITLE_LANGUAGE.key -> R.string.tv_settings_subtitles_hidden
            SettingsChoice.PASSTHROUGH.key -> R.string.tv_settings_output_unavailable
            SettingsToggle.FORCE_PASSTHROUGH.key -> R.string.tv_settings_passthrough_required
            SettingsChoice.AUDIO_SPEED.key -> if (passthrough) R.string.tv_settings_passthrough_active
                else R.string.tv_settings_codec_speed
            SettingsToggle.DYNAMIC_DELAY.key, SettingsChoice.AUDIO_DECODER.key -> R.string.tv_settings_passthrough_active
            SettingsToggle.SPATIAL.key -> if (passthrough) R.string.tv_settings_passthrough_active
                else R.string.tv_settings_output_unavailable
            SettingsToggle.DOWNMIX_TV.key, SettingsToggle.DISABLE_DOWNMIX.key -> if (passthrough)
                R.string.tv_settings_passthrough_active else R.string.tv_settings_spatial_active
            SettingsToggle.SMB2.key -> R.string.tv_settings_smbj_active
            SettingsChoice.FONT.key -> R.string.tv_settings_font_required
            else -> if (this is SettingsRow.FontsFolder) R.string.subtitle_fonts_folder_summary_no_picker else 0
        }
        if (reason != 0) return stringResource(reason)
    }
    return if (summary != 0) stringResource(summary) else null
}

// Vertical focus search must stay in the current pane, even when the other one is taller.
@Composable
internal fun Modifier.settingsPane() = verticalScroll(rememberScrollState()).settingsFocusGroup()

internal fun Modifier.settingsFocusGroup() = this
    .focusProperties {
        onExit = {
            if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) {
                cancelFocusChange()
            }
        }
    }
    .focusGroup()

// The providers are acknowledgements. Classic deliberately keeps their sites closed on TV.
@Composable
private fun ProviderCredit(row: SettingsRow.Credit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(row.title), modifier = Modifier.weight(1f), color = NovaTheme.colors.onSurface,
            fontSize = 15.sp, lineHeight = 19.sp)
        Image(painterResource(row.logo), contentDescription = row.provider, modifier = Modifier.size(134.dp, 32.dp))
    }
}

@Composable
private fun SettingsTitle(title: String) {
    Text(
        title, color = NovaTheme.colors.onBackground, fontSize = 25.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 5.dp, bottom = 10.dp)
    )
}

@Composable
private fun Hint(key: String, description: String) {
    val colors = NovaTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(key, color = colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.background(colors.surfaceVariant, RoundedCornerShape(5.dp))
                .padding(horizontal = 7.dp, vertical = 2.dp))
        Text(description, color = colors.textSecondary, fontSize = 13.sp)
    }
}

/** One focusable, accessible target per row. The switch and radio are indicators only. */
@Composable
internal fun SettingsButton(
    title: String,
    requester: FocusRequester?,
    summary: String? = null,
    icon: Int? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    checked: Boolean? = null,
    radio: Boolean? = null,
    value: String? = null,
    showArrow: Boolean = false,
    onFocus: () -> Unit = {},
    onClick: () -> Unit
) {
    val colors = NovaTheme.colors
    val isSection = icon != null
    val shape = RoundedCornerShape(9.dp)
    var focused by remember { mutableStateOf(false) }
    val background = when {
        focused -> colors.primary.copy(alpha = .24f).compositeOver(colors.surface)
        selected -> colors.secondary.copy(alpha = .42f).compositeOver(colors.background)
        isSection -> colors.background
        else -> colors.surface
    }
    val interaction = when {
        checked != null -> Modifier.toggleable(checked, enabled = enabled, role = Role.Switch) { onClick() }
        radio != null -> Modifier.selectable(radio, enabled = enabled, role = Role.RadioButton, onClick = onClick)
        isSection -> Modifier.selectable(selected, role = Role.Tab, onClick = onClick)
        else -> Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    }
    Row(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = if (isSection) 39.dp else 49.dp)
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            // TV still needs a D-pad target after mouse or touch input.
            .focusProperties { canFocus = enabled }
            .alpha(if (enabled) 1f else .55f)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .clip(shape).background(background)
            .then(if (focused) Modifier.border(2.dp, colors.focusBorder, shape) else Modifier)
            .then(interaction)
            .padding(horizontal = 13.dp, vertical = if (isSection) 5.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Image(painterResource(icon), contentDescription = null, modifier = Modifier.size(19.dp),
                colorFilter = ColorFilter.tint(if (focused || selected) colors.onBackground else colors.textSecondary))
        }
        if (radio != null) {
            Box(Modifier.size(18.dp).border(2.dp, if (radio) colors.primary else colors.textSecondary, CircleShape),
                contentAlignment = Alignment.Center) {
                if (radio) Box(Modifier.size(10.dp).background(colors.primary, CircleShape))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, lineHeight = 20.sp,
                fontWeight = if (isSection && !selected) FontWeight.Normal else FontWeight.Medium,
                color = if (isSection && !selected && !focused) colors.textSecondary else colors.onBackground)
            if (value != null) {
                Text(value, color = colors.onSurface, fontSize = 14.sp, lineHeight = 18.sp,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (summary != null) {
                Text(summary, color = colors.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
            }
        }
        if (checked != null) {
            Box(
                Modifier.size(36.dp, 20.dp)
                    .background(if (checked) colors.primary else colors.textMuted.copy(alpha = .5f), CircleShape)
                    .padding(3.dp),
                contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
            ) {
                Box(Modifier.size(14.dp).background(if (checked) colors.onPrimary else colors.onSurface, CircleShape))
            }
        } else if (radio == true) {
            Text(stringResource(R.string.tv_settings_current), color = colors.textSecondary, fontSize = 14.sp)
        }
        if (showArrow) {
            Text(if (LocalLayoutDirection.current == LayoutDirection.Rtl) "‹" else "›",
                color = colors.textSecondary, fontSize = 20.sp)
        }
    }
}
