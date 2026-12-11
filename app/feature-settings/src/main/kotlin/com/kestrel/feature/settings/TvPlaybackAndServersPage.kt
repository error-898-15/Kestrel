// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.PlaybackStartMode
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ServerSearchSettings
import java.util.Locale

private val TvServersCardBg = Color(0xFF171A21)
private val TvServersFocusBg = Color(0xFF232834)
private val TvServersAccent = Color(0xFFF97316)

/**
 * TV-only D-Pad friendly version of Stream Selection & Auto-Play (`SettingsDestination.SERVERS`).
 * Every toggle, picker row, timeout stepper, start-mode option, and speed chip renders a
 * crisp white focus outline via `.tvFocusable(focusedBorderColor = Color.White)` so remote
 * navigation is always clearly highlighted.
 */
@Composable
internal fun TvPlaybackAndServersPage(
    state: SettingsUiState,
    onBack: () -> Unit,
    onToggleSearchAll: (Boolean) -> Unit,
    onToggleSearchEvery: (RepoType, Boolean) -> Unit,
    onOpenFamilyPicker: (RepoType) -> Unit,
    onToggleSameTime: (Boolean) -> Unit,
    onChangeGlobalTime: (Int) -> Unit,
    onChangeExtensionTime: (String, Int) -> Unit,
    onSelectStartMode: (PlaybackStartMode) -> Unit,
    onToggleAlwaysShowList: (Boolean) -> Unit,
    onToggleAskWhereToPlay: (Boolean) -> Unit,
    onSelectPlaybackSpeed: (Float) -> Unit
) {
    val s = state.settings
    val speedOptions = remember { listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f) }

    var showNuvioTimers by remember { mutableStateOf(false) }
    var showStremioTimers by remember { mutableStateOf(false) }
    var showCloudStreamTimers by remember { mutableStateOf(false) }
    var showVegaTimers by remember { mutableStateOf(false) }
    var showZangetsuTimers by remember { mutableStateOf(false) }
    var showSkyStreamTimers by remember { mutableStateOf(false) }
    var showHikariTimers by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E1015)),
        contentPadding = PaddingValues(horizontal = 34.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "tv_srv_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.08f,
                            focusedBorderColor = Color.White,
                            focusedBackground = TvServersFocusBg,
                            unfocusedBackground = TvServersCardBg,
                            onClick = onBack
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = "Stream selection",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        item(key = "tv_srv_eyebrow_1") {
            TvServerEyebrow("STREAM AUTO-PLAY & SERVER SEARCH")
        }

        item(key = "tv_srv_search_all") {
            TvServerSwitchRow(
                title = "Search all installed extensions",
                subtitle = if (s.searchAllInstalled) {
                    "All enabled providers across every family are searched"
                } else {
                    "Search origin extension plus enabled families below"
                },
                checked = s.searchAllInstalled,
                enabled = true,
                onCheckedChange = onToggleSearchAll
            )
        }

        item(key = "tv_srv_family_nuvio") {
            TvServerFamilyBlock(
                toggleTitle = "Search every Nuvio provider",
                toggleSubtitle = if (s.searchEveryNuvio) "All enabled Nuvio providers are searched" else "Only selected Nuvio plugins below",
                pickerTitle = "Allowed Nuvio Plugins",
                pickerSubtitle = if (s.searchEveryNuvio) {
                    "All enabled Nuvio providers (${state.nuvioExtensions.size})"
                } else {
                    "${s.selectedNuvioIds.size} of ${state.nuvioExtensions.size} selected"
                },
                checked = s.searchEveryNuvio || s.searchAllInstalled,
                switchEnabled = !s.searchAllInstalled,
                onCheckedChange = { onToggleSearchEvery(RepoType.NUVIO, it) },
                onOpenPicker = { onOpenFamilyPicker(RepoType.NUVIO) }
            )
        }

        item(key = "tv_srv_family_stremio") {
            TvServerFamilyBlock(
                toggleTitle = "Search every Stremio addon",
                toggleSubtitle = if (s.searchEveryStremio) "All enabled Stremio addons are searched" else "Only selected Stremio addons below",
                pickerTitle = "Allowed Addons",
                pickerSubtitle = if (s.searchEveryStremio) {
                    "All installed addons (${state.stremioExtensions.size})"
                } else {
                    "${s.selectedStremioIds.size} of ${state.stremioExtensions.size} selected"
                },
                checked = s.searchEveryStremio || s.searchAllInstalled,
                switchEnabled = !s.searchAllInstalled,
                onCheckedChange = { onToggleSearchEvery(RepoType.STREMIO, it) },
                onOpenPicker = { onOpenFamilyPicker(RepoType.STREMIO) }
            )
        }

        item(key = "tv_srv_family_cloudstream") {
            TvServerFamilyBlock(
                toggleTitle = "Search every CloudStream",
                toggleSubtitle = if (s.searchEveryCloudStream) "All enabled CloudStream plugins are searched" else "Plays from the CloudStream repo you opened it from",
                pickerTitle = "Allowed CloudStream Plugins",
                pickerSubtitle = if (s.searchEveryCloudStream) {
                    "All enabled CloudStream plugins (${state.cloudStreamExtensions.size})"
                } else {
                    "${s.selectedCloudStreamIds.size} of ${state.cloudStreamExtensions.size} selected"
                },
                checked = s.searchEveryCloudStream || s.searchAllInstalled,
                switchEnabled = !s.searchAllInstalled,
                onCheckedChange = { onToggleSearchEvery(RepoType.CLOUDSTREAM, it) },
                onOpenPicker = { onOpenFamilyPicker(RepoType.CLOUDSTREAM) }
            )
        }

        item(key = "tv_srv_family_vega") {
            TvServerFamilyBlock(
                toggleTitle = "Search every Vega provider",
                toggleSubtitle = if (s.searchEveryVega) "All enabled Vega providers are searched" else "Only selected Vega providers below",
                pickerTitle = "Allowed Vega Providers",
                pickerSubtitle = if (s.searchEveryVega) {
                    "All enabled Vega providers (${state.vegaExtensions.size})"
                } else {
                    "${s.selectedVegaIds.size} of ${state.vegaExtensions.size} selected"
                },
                checked = s.searchEveryVega || s.searchAllInstalled,
                switchEnabled = !s.searchAllInstalled,
                onCheckedChange = { onToggleSearchEvery(RepoType.VEGA, it) },
                onOpenPicker = { onOpenFamilyPicker(RepoType.VEGA) }
            )
        }

        item(key = "tv_srv_family_zangetsu") {
            TvServerFamilyBlock(
                toggleTitle = "Search every Zangetsu source",
                toggleSubtitle = if (s.searchEveryZangetsu) "All enabled Zangetsu sources are searched" else "Only selected Zangetsu sources below",
                pickerTitle = "Allowed Zangetsu Sources",
                pickerSubtitle = if (s.searchEveryZangetsu) {
                    "All enabled Zangetsu sources (${state.zangetsuExtensions.size})"
                } else {
                    "${s.selectedZangetsuIds.size} of ${state.zangetsuExtensions.size} selected"
                },
                checked = s.searchEveryZangetsu || s.searchAllInstalled,
                switchEnabled = !s.searchAllInstalled,
                onCheckedChange = { onToggleSearchEvery(RepoType.ZANGETSU, it) },
                onOpenPicker = { onOpenFamilyPicker(RepoType.ZANGETSU) }
            )
        }

        item(key = "tv_srv_family_skystream") {
            TvServerFamilyBlock(
                toggleTitle = "Search every SkyStream plugin",
                toggleSubtitle = if (s.searchEverySkyStream) "All enabled SkyStream plugins are searched" else "Only selected SkyStream plugins below",
                pickerTitle = "Allowed SkyStream Plugins",
                pickerSubtitle = if (s.searchEverySkyStream) {
                    "All enabled SkyStream plugins (${state.skyStreamExtensions.size})"
                } else {
                    "${s.selectedSkyStreamIds.size} of ${state.skyStreamExtensions.size} selected"
                },
                checked = s.searchEverySkyStream || s.searchAllInstalled,
                switchEnabled = !s.searchAllInstalled,
                onCheckedChange = { onToggleSearchEvery(RepoType.SKYSTREAM, it) },
                onOpenPicker = { onOpenFamilyPicker(RepoType.SKYSTREAM) }
            )
        }

        item(key = "tv_srv_family_hikari") {
            TvServerFamilyBlock(
                toggleTitle = "Search every Hikari extension",
                toggleSubtitle = if (s.searchEveryHikari) "All enabled Hikari extensions are searched" else "Only selected Hikari extensions below",
                pickerTitle = "Allowed Hikari Extensions",
                pickerSubtitle = if (s.searchEveryHikari) {
                    "All enabled Hikari extensions (${state.hikariExtensions.size})"
                } else {
                    "${s.selectedHikariIds.size} of ${state.hikariExtensions.size} selected"
                },
                checked = s.searchEveryHikari || s.searchAllInstalled,
                switchEnabled = !s.searchAllInstalled,
                onCheckedChange = { onToggleSearchEvery(RepoType.HIKARI, it) },
                onOpenPicker = { onOpenFamilyPicker(RepoType.HIKARI) }
            )
        }

        item(key = "tv_srv_eyebrow_timeout") {
            TvServerEyebrow("STREAM SELECTION TIMEOUT")
        }

        item(key = "tv_srv_same_timeout") {
            TvServerSwitchRow(
                title = "Same search time for every extension",
                subtitle = if (s.sameSearchTimeForAll) {
                    "Wait up to ${s.globalSearchTimeoutSec}s across extensions"
                } else {
                    "Customize timeout per extension below"
                },
                checked = s.sameSearchTimeForAll,
                enabled = true,
                onCheckedChange = onToggleSameTime
            )
        }

        if (s.sameSearchTimeForAll) {
            item(key = "tv_srv_global_timeout") {
                TvServerTimeoutStepperRow(
                    title = "Stream Selection Timeout",
                    subtitle = "Maximum wait per server before moving on (5s – 60s)",
                    seconds = s.globalSearchTimeoutSec,
                    onDecrement = { onChangeGlobalTime((s.globalSearchTimeoutSec - 5).coerceIn(5, 60)) },
                    onIncrement = { onChangeGlobalTime((s.globalSearchTimeoutSec + 5).coerceIn(5, 60)) }
                )
            }
        }

        item(key = "tv_srv_timers_nuvio") {
            TvFamilyTimerExpandable(
                familyTitle = "Nuvio",
                extensions = state.nuvioExtensions,
                settings = s,
                expanded = showNuvioTimers,
                onToggleExpand = { showNuvioTimers = !showNuvioTimers },
                onChangeExtensionTime = onChangeExtensionTime
            )
        }

        item(key = "tv_srv_timers_stremio") {
            TvFamilyTimerExpandable(
                familyTitle = "Stremio",
                extensions = state.stremioExtensions,
                settings = s,
                expanded = showStremioTimers,
                onToggleExpand = { showStremioTimers = !showStremioTimers },
                onChangeExtensionTime = onChangeExtensionTime
            )
        }

        item(key = "tv_srv_timers_cs") {
            TvFamilyTimerExpandable(
                familyTitle = "CloudStream",
                extensions = state.cloudStreamExtensions,
                settings = s,
                expanded = showCloudStreamTimers,
                onToggleExpand = { showCloudStreamTimers = !showCloudStreamTimers },
                onChangeExtensionTime = onChangeExtensionTime
            )
        }

        item(key = "tv_srv_timers_vega") {
            TvFamilyTimerExpandable(
                familyTitle = "Vega",
                extensions = state.vegaExtensions,
                settings = s,
                expanded = showVegaTimers,
                onToggleExpand = { showVegaTimers = !showVegaTimers },
                onChangeExtensionTime = onChangeExtensionTime
            )
        }

        item(key = "tv_srv_timers_zangetsu") {
            TvFamilyTimerExpandable(
                familyTitle = "Zangetsu",
                extensions = state.zangetsuExtensions,
                settings = s,
                expanded = showZangetsuTimers,
                onToggleExpand = { showZangetsuTimers = !showZangetsuTimers },
                onChangeExtensionTime = onChangeExtensionTime
            )
        }

        item(key = "tv_srv_timers_skystream") {
            TvFamilyTimerExpandable(
                familyTitle = "SkyStream",
                extensions = state.skyStreamExtensions,
                settings = s,
                expanded = showSkyStreamTimers,
                onToggleExpand = { showSkyStreamTimers = !showSkyStreamTimers },
                onChangeExtensionTime = onChangeExtensionTime
            )
        }

        item(key = "tv_srv_timers_hikari") {
            TvFamilyTimerExpandable(
                familyTitle = "Hikari",
                extensions = state.hikariExtensions,
                settings = s,
                expanded = showHikariTimers,
                onToggleExpand = { showHikariTimers = !showHikariTimers },
                onChangeExtensionTime = onChangeExtensionTime
            )
        }

        item(key = "tv_srv_eyebrow_start") {
            TvServerEyebrow("PLAYBACK START & SPEED")
        }

        item(key = "tv_srv_start_first") {
            TvServerRadioRow(
                title = "Play as soon as the first server is found",
                subtitle = "Instant — falls back if a stream fails",
                selected = s.playbackStartMode == PlaybackStartMode.FIRST_FOUND,
                onClick = { onSelectStartMode(PlaybackStartMode.FIRST_FOUND) }
            )
        }

        item(key = "tv_srv_start_wait") {
            TvServerRadioRow(
                title = "Wait for more servers first",
                subtitle = "Or when every extension has finished",
                selected = s.playbackStartMode == PlaybackStartMode.WAIT_FOR_MORE,
                onClick = { onSelectStartMode(PlaybackStartMode.WAIT_FOR_MORE) }
            )
        }

        item(key = "tv_srv_always_list") {
            TvServerSwitchRow(
                title = "Always show server list",
                subtitle = if (s.alwaysShowServerList) {
                    "Pick a stream quality manually before playing"
                } else {
                    "Auto-play best stream without opening server drawer"
                },
                checked = s.alwaysShowServerList,
                enabled = true,
                onCheckedChange = onToggleAlwaysShowList
            )
        }

        item(key = "tv_srv_ask_where") {
            TvServerSwitchRow(
                title = "Ask where to play",
                subtitle = if (s.askWhereToPlay) {
                    "On — Ask before searching all servers vs origin only"
                } else {
                    "Off — Play uses your server-search choices directly"
                },
                checked = s.askWhereToPlay,
                enabled = true,
                onCheckedChange = onToggleAskWhereToPlay
            )
        }

        item(key = "tv_srv_default_speed") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(TvServersCardBg)
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Default playback speed",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(speedOptions, key = { "tv_srv_spd_$it" }) { spd ->
                        val selected = state.defaultPlaybackSpeed == spd
                        val label = if (spd == 1.0f) "1x" else "${spd}x"
                        var focused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .onFocusChanged { focused = it.isFocused || it.hasFocus }
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.06f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = if (selected) TvServersAccent else Color.White.copy(alpha = 0.18f),
                                    focusedBackground = if (selected) TvServersAccent else Color.White,
                                    unfocusedBackground = if (selected) TvServersAccent else Color(0xFF232732),
                                    onClick = { onSelectPlaybackSpeed(spd) }
                                )
                                .padding(horizontal = 18.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    selected -> Color.White
                                    focused -> Color.Black
                                    else -> Color.White
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvServerEyebrow(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.1.sp,
        color = Color.White.copy(alpha = 0.56f),
        modifier = Modifier.padding(top = 8.dp, start = 4.dp)
    )
}

@Composable
private fun TvServerSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(16.dp),
                focusedScale = 1.015f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                focusedBackground = TvServersFocusBg,
                unfocusedBackground = TvServersCardBg,
                onClick = { if (enabled) onCheckedChange(!checked) }
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) Color.White else Color.White.copy(alpha = 0.5f)
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = if (enabled) 0.68f else 0.38f)
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = TvServersAccent,
                uncheckedThumbColor = Color.White.copy(alpha = 0.85f),
                uncheckedTrackColor = Color(0xFF2D323E)
            )
        )
    }
}

@Composable
private fun TvServerFamilyBlock(
    toggleTitle: String,
    toggleSubtitle: String,
    pickerTitle: String,
    pickerSubtitle: String,
    checked: Boolean,
    switchEnabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpenPicker: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TvServerSwitchRow(
            title = toggleTitle,
            subtitle = toggleSubtitle,
            checked = checked,
            enabled = switchEnabled,
            onCheckedChange = onCheckedChange
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusable(
                    shape = RoundedCornerShape(14.dp),
                    focusedScale = 1.015f,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                    focusedBackground = TvServersFocusBg,
                    unfocusedBackground = Color(0xFF14171D),
                    onClick = onOpenPicker
                )
                .padding(horizontal = 18.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = pickerTitle,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text(
                    text = pickerSubtitle,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "Configure",
                tint = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun TvServerTimeoutStepperRow(
    title: String,
    subtitle: String,
    seconds: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(TvServersCardBg)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(text = title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text(text = subtitle, fontSize = 12.sp, color = Color.White.copy(alpha = 0.65f))
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvServerStepBtn(icon = Icons.Outlined.Remove, contentDescription = "Decrease", onClick = onDecrement)
            Text(
                text = "${seconds}s",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TvServersAccent
            )
            TvServerStepBtn(icon = Icons.Outlined.Add, contentDescription = "Increase", onClick = onIncrement)
        }
    }
}

@Composable
private fun TvServerStepBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(34.dp)
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.08f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                focusedBackground = Color.White,
                unfocusedBackground = Color(0xFF232732),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (focused) Color.Black else Color.White,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun TvFamilyTimerExpandable(
    familyTitle: String,
    extensions: List<InstalledServerExtension>,
    settings: ServerSearchSettings,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onChangeExtensionTime: (String, Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(TvServersCardBg)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusable(
                    shape = RoundedCornerShape(16.dp),
                    focusedScale = 1.01f,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.Transparent,
                    focusedBackground = TvServersFocusBg,
                    unfocusedBackground = TvServersCardBg,
                    onClick = onToggleExpand
                )
                .padding(horizontal = 18.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "$familyTitle extension timers",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text(
                    text = "${extensions.size} active extensions",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.62f)
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.size(20.dp)
            )
        }

        if (expanded) {
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            if (extensions.isEmpty()) {
                Text(
                    text = "No enabled $familyTitle extensions installed.",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.56f),
                    modifier = Modifier.padding(16.dp)
                )
            } else {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    extensions.forEach { ext ->
                        val curSec = settings.perExtensionTimeoutsSec[ext.id] ?: settings.globalSearchTimeoutSec
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = ext.name,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TvServerStepBtn(
                                    icon = Icons.Outlined.Remove,
                                    contentDescription = "Decrease ${ext.name} timeout",
                                    onClick = { onChangeExtensionTime(ext.id, (curSec - 5).coerceIn(5, 60)) }
                                )
                                Text(
                                    text = "${curSec}s",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TvServersAccent
                                )
                                TvServerStepBtn(
                                    icon = Icons.Outlined.Add,
                                    contentDescription = "Increase ${ext.name} timeout",
                                    onClick = { onChangeExtensionTime(ext.id, (curSec + 5).coerceIn(5, 60)) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvServerRadioRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(16.dp),
                focusedScale = 1.015f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = if (selected) TvServersAccent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.08f),
                focusedBackground = TvServersFocusBg,
                unfocusedBackground = TvServersCardBg,
                onClick = onClick
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(text = title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text(text = subtitle, fontSize = 12.sp, color = Color.White.copy(alpha = 0.66f))
        }
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .border(
                    width = 2.dp,
                    color = if (selected) TvServersAccent else Color.White.copy(alpha = 0.35f),
                    shape = CircleShape
                )
                .background(if (selected) TvServersAccent else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = "Selected",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
internal fun TvServerExtensionPickerDialog(
    family: RepoType,
    extensions: List<InstalledServerExtension>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val closeFocus = remember { FocusRequester() }
    val familyLabel = when (family) {
        RepoType.NUVIO -> "Nuvio"
        RepoType.STREMIO -> "Stremio"
        RepoType.CLOUDSTREAM -> "CloudStream"
        RepoType.VEGA -> "Vega"
        RepoType.ZANGETSU -> "Zangetsu"
        RepoType.SKYSTREAM -> "SkyStream"
        RepoType.HIKARI -> "Hikari"
        RepoType.ANYMEX -> "AnymeX"
        RepoType.ECHO -> "Echo"
        RepoType.SEANIME -> "Seanime"
        RepoType.LEGADO -> "Legado"
        RepoType.HOME_SERVER -> "Home Server"
    }
    val filtered = remember(extensions, query) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) extensions
        else extensions.filter { it.name.lowercase(Locale.US).contains(q) }
    }

    TvModalFocusScope(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f)),
        initialFocus = closeFocus,
        contentAlignment = Alignment.Center,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.58f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF171A21))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$familyLabel servers",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.08f,
                            focusedBorderColor = Color.White,
                            focusedBackground = Color.White.copy(alpha = 0.22f),
                            unfocusedBackground = Color(0xFF232732),
                            focusRequester = closeFocus,
                            onClick = onDismiss
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Text(
                text = "Only selected extensions are queried when the family toggle is off.",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.70f)
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search $familyLabel extensions", color = Color.White.copy(alpha = 0.45f)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Color.White
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvPickerPill(
                    label = "Select all",
                    selected = extensions.isNotEmpty() && selectedIds.size == extensions.size,
                    onClick = onSelectAll
                )
                TvPickerPill(
                    label = "Clear",
                    selected = selectedIds.isEmpty(),
                    onClick = onClearAll
                )
            }

            if (filtered.isEmpty()) {
                Text(
                    text = if (extensions.isEmpty()) {
                        "No enabled $familyLabel extensions installed yet."
                    } else {
                        "No $familyLabel extensions match \"$query\"."
                    },
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 330.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(filtered, key = { idx, ext -> "${ext.id}_$idx" }) { _, ext ->
                        val isSelected = ext.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusable(
                                    shape = RoundedCornerShape(14.dp),
                                    focusedScale = 1.015f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = if (isSelected) TvServersAccent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.10f),
                                    focusedBackground = TvServersFocusBg,
                                    unfocusedBackground = if (isSelected) TvServersAccent.copy(alpha = 0.14f) else Color(0xFF14171D),
                                    onClick = { onToggle(ext.id) }
                                )
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(
                                        width = 1.5.dp,
                                        color = if (isSelected) TvServersAccent else Color.White.copy(alpha = 0.35f),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .background(if (isSelected) TvServersAccent else Color.Transparent),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ext.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (ext.language.isNotBlank()) {
                                    Text(
                                        text = ext.language.uppercase(Locale.US),
                                        fontSize = 11.sp,
                                        color = Color.White.copy(alpha = 0.56f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvPickerPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.05f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = if (selected) TvServersAccent else Color.White.copy(alpha = 0.18f),
                focusedBackground = if (selected) TvServersAccent else Color.White,
                unfocusedBackground = if (selected) TvServersAccent else Color(0xFF232732),
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = when {
                selected -> Color.White
                focused -> Color.Black
                else -> Color.White
            }
        )
    }
}
