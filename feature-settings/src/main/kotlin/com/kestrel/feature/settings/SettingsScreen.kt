// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kestrel.core.designsystem.KestrelBackdrop
import com.kestrel.core.designsystem.KestrelBackground
import com.kestrel.core.designsystem.LocalGlassState
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberGlassState
import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.PlaybackStartMode
import com.kestrel.domain.model.PlayerOrientationMode
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.UserProfile
import com.kestrel.feature.extensions.ExtensionsScreen
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val CardSurface = Color(0xFF121216)
private val CardSurfaceElevated = Color(0xFF1B1B22)
private val DividerLine = Color(0xFF23232C)
private val InkPrimary = Color(0xFFF3F3F5)
private val InkSecondary = Color(0xFF9898A6)
private val CrimsonAccent = Color(0xFFE50914)
private val CrimsonMutedButton = Color(0xFF421014)
private val CrimsonIconBg = Color(0x33E50914)
private val PluginGreen = Color(0xFF22C55E)
private val PillSurface = Color(0xFF2A2A36)

enum class SettingsDestination {
    PLUGINS,
    MANGA_SOURCE,
    SERVERS,
    PLAYER,
    ABOUT
}

@Composable
fun SettingsScreen(
    initialDestination: SettingsDestination? = null,
    navigationNonce: Int = 0,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navClearance = kestrelNavClearance()
    val settingsGlass = rememberGlassState()

    var currentDestination by remember { mutableStateOf<SettingsDestination?>(initialDestination) }

    LaunchedEffect(navigationNonce, initialDestination) {
        if (initialDestination != null) {
            currentDestination = initialDestination
        }
    }

    // Registered before the inner screens, so their own back handlers (extensions pages,
    // manga repo details) win while they are active; otherwise we return to the menu.
    BackHandler(enabled = currentDestination != null) {
        currentDestination = null
    }

    KestrelBackground(
        modifier = modifier.fillMaxSize(),
        style = KestrelBackdrop.Dark
    ) {
        CompositionLocalProvider(LocalGlassState provides settingsGlass) {
            Box(modifier = Modifier.fillMaxSize()) {
                when (currentDestination) {
                    null -> SettingsRootMenu(
                        totalActiveExtensions = state.totalActiveExtensions,
                        onOpenDestination = { currentDestination = it },
                        navClearance = navClearance
                    )
                    SettingsDestination.PLUGINS -> ExtensionsScreen()
                    SettingsDestination.MANGA_SOURCE -> MangaSourceScreen(
                        onBack = { currentDestination = null },
                        navClearance = navClearance
                    )
                    SettingsDestination.SERVERS -> ServersScreen(
                        state = state,
                        viewModel = viewModel,
                        onBack = { currentDestination = null },
                        navClearance = navClearance
                    )
                    SettingsDestination.PLAYER -> PlayerSettingsScreen(
                        state = state,
                        viewModel = viewModel,
                        onBack = { currentDestination = null },
                        navClearance = navClearance
                    )
                    SettingsDestination.ABOUT -> AboutScreen(
                        bannerMessage = state.bannerMessage,
                        bannerIsError = state.actions.bannerIsError,
                        onDismissBanner = viewModel::dismissBanner,
                        onResetDisclaimer = viewModel::resetDisclaimer,
                        onBack = { currentDestination = null },
                        navClearance = navClearance
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Root menu
// ---------------------------------------------------------------------------------------------

@Composable
private fun SettingsRootMenu(
    totalActiveExtensions: Int,
    onOpenDestination: (SettingsDestination) -> Unit,
    navClearance: Dp,
    accountViewModel: AccountPrefsViewModel = hiltViewModel()
) {
    val activeProfile by accountViewModel.activeProfile.collectAsStateWithLifecycle()
    val profiles by accountViewModel.profiles.collectAsStateWithLifecycle()

    var showProfilePicker by remember { mutableStateOf(false) }
    var showAddProfileDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "account_section_title") {
            SectionEyebrow("ACCOUNT & SETTINGS")
        }

        val profile = activeProfile
        if (profile != null) {
            item(key = "account_profile_card") {
                OledGroupCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showProfilePicker = true }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color(profile.avatarColorHex)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = profile.initial,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = profile.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSecondary
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = "Switch profile",
                            tint = InkSecondary
                        )
                    }
                }
            }
        }

        item(key = "general_section_title") {
            SectionEyebrow("CATALOGS & REPOSITORIES")
        }

        item(key = "menu_plugins") {
            OledGroupCard {
                SettingsMenuRow(
                    icon = Icons.Outlined.Extension,
                    title = "Extensions",
                    subtitle = if (totalActiveExtensions > 0) {
                        "$totalActiveExtensions active · CloudStream, Nuvio, Stremio & more"
                    } else {
                        "Manage CloudStream, Nuvio, Stremio & video plugins"
                    },
                    onClick = { onOpenDestination(SettingsDestination.PLUGINS) }
                )
            }
        }

        item(key = "menu_manga_source") {
            OledGroupCard {
                SettingsMenuRow(
                    icon = Icons.Outlined.AutoStories,
                    title = "Manga Source",
                    subtitle = "Aniyomi manga & manhwa repositories",
                    onClick = { onOpenDestination(SettingsDestination.MANGA_SOURCE) }
                )
            }
        }

        item(key = "playback_section_title") {
            SectionEyebrow("PLAYBACK & SERVERS")
        }

        item(key = "menu_servers") {
            OledGroupCard {
                SettingsMenuRow(
                    icon = Icons.Outlined.Search,
                    title = "Servers",
                    subtitle = "Multi-server stream resolution & auto-play order",
                    onClick = { onOpenDestination(SettingsDestination.SERVERS) }
                )
            }
        }

        item(key = "menu_player") {
            OledGroupCard {
                SettingsMenuRow(
                    icon = Icons.Outlined.PlayCircle,
                    title = "Player",
                    subtitle = "Video orientation, speed, intro skip & auto-next",
                    onClick = { onOpenDestination(SettingsDestination.PLAYER) }
                )
            }
        }

        item(key = "info_section_title") {
            SectionEyebrow("SYSTEM & ABOUT")
        }

        item(key = "menu_about") {
            OledGroupCard {
                SettingsMenuRow(
                    icon = Icons.Outlined.Info,
                    title = "About Kestrel",
                    subtitle = "Version 1.2.1 • Open source streaming hub",
                    onClick = { onOpenDestination(SettingsDestination.ABOUT) }
                )
            }
        }
    }

    if (showProfilePicker) {
        ProfilePickerDialog(
            profiles = profiles,
            activeProfileId = activeProfile?.id.orEmpty(),
            onDismiss = { showProfilePicker = false },
            onSelect = {
                showProfilePicker = false
                accountViewModel.switchProfile(it)
            },
            onAdd = {
                showProfilePicker = false
                showAddProfileDialog = true
            },
            onDelete = accountViewModel::deleteProfile
        )
    }

    if (showAddProfileDialog) {
        AddProfileDialog(
            onDismiss = { showAddProfileDialog = false },
            onConfirm = { name, sub, color ->
                showAddProfileDialog = false
                accountViewModel.addProfile(name, sub, color)
            }
        )
    }
}

@Composable
private fun ProfilePickerDialog(
    profiles: List<UserProfile>,
    activeProfileId: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onAdd: () -> Unit,
    onDelete: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        titleContentColor = InkPrimary,
        textContentColor = InkSecondary,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(text = "Switch Profile", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                profiles.forEach { profile ->
                    val isActive = profile.id == activeProfileId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isActive) CardSurfaceElevated else Color.Transparent)
                            .border(
                                1.dp,
                                if (isActive) CrimsonAccent.copy(alpha = 0.5f) else DividerLine,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelect(profile.id) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(Color(profile.avatarColorHex)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = profile.initial,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = InkPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = profile.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSecondary
                            )
                        }
                        if (isActive) {
                            Icon(Icons.Outlined.Check, contentDescription = "Active", tint = CrimsonAccent)
                        } else if (profiles.size > 1) {
                            IconButton(onClick = { onDelete(profile.id) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = InkSecondary)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onAdd,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAccent, contentColor = Color.White)
                ) {
                    Text("+ Add Profile")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = InkSecondary)
            }
        }
    )
}

@Composable
private fun AddProfileDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, Long) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var subtitle by remember { mutableStateOf("Standard Profile") }
    val colorsList = listOf(0xFF1A73E8L, 0xFFE50914L, 0xFF22C55EL, 0xFFF5A623L, 0xFF8B5CF6L, 0xFFEC4899L)
    var selectedColor by remember { mutableStateOf(colorsList.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        titleContentColor = InkPrimary,
        textContentColor = InkSecondary,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Create Profile") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("Profile Name") },
                    singleLine = true,
                    colors = settingsTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    placeholder = { Text("Subtitle / Description") },
                    singleLine = true,
                    colors = settingsTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Avatar Color", style = MaterialTheme.typography.labelLarge, color = InkSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    colorsList.forEach { col ->
                        val selected = col == selectedColor
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(col))
                                .border(
                                    width = if (selected) 2.5.dp else 0.dp,
                                    color = if (selected) Color.White else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = col },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name, subtitle, selectedColor) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonAccent)
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = InkSecondary)
            }
        }
    )
}

// ---------------------------------------------------------------------------------------------
// Servers
// ---------------------------------------------------------------------------------------------

private class ServerFamily(
    val type: RepoType,
    val label: String,
    val searchEvery: Boolean,
    val selectedIds: Set<String>,
    val extensions: List<InstalledServerExtension>
)

private fun SettingsUiState.serverFamilies(): List<ServerFamily> = listOf(
    ServerFamily(RepoType.CLOUDSTREAM, "CloudStream", settings.searchEveryCloudStream, settings.selectedCloudStreamIds, cloudStreamExtensions),
    ServerFamily(RepoType.NUVIO, "Nuvio", settings.searchEveryNuvio, settings.selectedNuvioIds, nuvioExtensions),
    ServerFamily(RepoType.STREMIO, "Stremio", settings.searchEveryStremio, settings.selectedStremioIds, stremioExtensions),
    ServerFamily(RepoType.VEGA, "Vega", settings.searchEveryVega, settings.selectedVegaIds, vegaExtensions),
    ServerFamily(RepoType.ZANGETSU, "Zangetsu", settings.searchEveryZangetsu, settings.selectedZangetsuIds, zangetsuExtensions),
    ServerFamily(RepoType.SKYSTREAM, "SkyStream", settings.searchEverySkyStream, settings.selectedSkyStreamIds, skyStreamExtensions),
    ServerFamily(RepoType.HIKARI, "Hikari", settings.searchEveryHikari, settings.selectedHikariIds, hikariExtensions)
)

@Composable
private fun ServersScreen(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    navClearance: Dp
) {
    val settings = state.settings
    val families = state.serverFamilies().filter { it.extensions.isNotEmpty() }

    var timeoutSlider by remember(settings.globalSearchTimeoutSec) {
        mutableFloatStateOf(settings.globalSearchTimeoutSec.toFloat())
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader(
            title = "Servers",
            subtitle = "Multi-server stream resolution & auto-play order",
            onBack = onBack
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "search_title") { SectionEyebrow("SEARCH") }

            item(key = "search_card") {
                OledGroupCard {
                    ToggleRow(
                        title = "Search all installed extensions",
                        subtitle = "Query every installed server for each title",
                        checked = settings.searchAllInstalled,
                        onCheckedChange = viewModel::setSearchAllInstalled
                    )
                    HorizontalDivider(color = DividerLine)
                    ToggleRow(
                        title = "Same timeout for all servers",
                        subtitle = "Use one search time limit for every extension",
                        checked = settings.sameSearchTimeForAll,
                        onCheckedChange = viewModel::setSameSearchTimeForAll
                    )
                    if (settings.sameSearchTimeForAll) {
                        HorizontalDivider(color = DividerLine)
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Search timeout",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = InkPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${timeoutSlider.roundToInt()}s",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CrimsonAccent
                                )
                            }
                            Slider(
                                value = timeoutSlider,
                                onValueChange = { timeoutSlider = it },
                                onValueChangeFinished = {
                                    viewModel.setGlobalSearchTimeoutSec(timeoutSlider.roundToInt())
                                },
                                valueRange = 5f..60f,
                                colors = SliderDefaults.colors(
                                    thumbColor = CrimsonAccent,
                                    activeTrackColor = CrimsonAccent,
                                    inactiveTrackColor = PillSurface
                                )
                            )
                        }
                    }
                }
            }

            item(key = "playback_title") { SectionEyebrow("PLAYBACK START") }

            item(key = "playback_card") {
                OledGroupCard {
                    ChoiceRow(
                        title = "Start with first server found",
                        subtitle = "Fastest — begins playing as soon as one stream is ready",
                        selected = settings.playbackStartMode == PlaybackStartMode.FIRST_FOUND,
                        onClick = { viewModel.setPlaybackStartMode(PlaybackStartMode.FIRST_FOUND) }
                    )
                    HorizontalDivider(color = DividerLine)
                    ChoiceRow(
                        title = "Wait for more servers",
                        subtitle = "Collects more streams before picking the best one",
                        selected = settings.playbackStartMode == PlaybackStartMode.WAIT_FOR_MORE,
                        onClick = { viewModel.setPlaybackStartMode(PlaybackStartMode.WAIT_FOR_MORE) }
                    )
                    HorizontalDivider(color = DividerLine)
                    ToggleRow(
                        title = "Always show server list",
                        subtitle = "Show the list of servers while resolving streams",
                        checked = settings.alwaysShowServerList,
                        onCheckedChange = viewModel::setAlwaysShowServerList
                    )
                    HorizontalDivider(color = DividerLine)
                    ToggleRow(
                        title = "Ask where to play",
                        subtitle = "Choose a server manually before playback starts",
                        checked = settings.askWhereToPlay,
                        onCheckedChange = viewModel::setAskWhereToPlay
                    )
                }
            }

            item(key = "families_title") { SectionEyebrow("SERVERS BY EXTENSION TYPE") }

            if (families.isEmpty()) {
                item(key = "families_empty") {
                    OledGroupCard {
                        Text(
                            text = "No active extensions yet. Install and enable extensions first, then they will appear here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(families, key = { "family_${it.type.name}" }) { family ->
                    OledGroupCard {
                        ToggleRow(
                            title = "${family.label} (${family.extensions.size})",
                            subtitle = "Search every ${family.label} server",
                            checked = family.searchEvery,
                            onCheckedChange = { viewModel.setSearchEvery(family.type, it) }
                        )
                        if (!family.searchEvery) {
                            HorizontalDivider(color = DividerLine)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = { viewModel.selectAllForFamily(family.type) }) {
                                    Text("Select all", color = CrimsonAccent)
                                }
                                TextButton(onClick = { viewModel.clearAllForFamily(family.type) }) {
                                    Text("Clear", color = InkSecondary)
                                }
                            }
                            family.extensions.forEach { extension ->
                                val timeoutSec = settings.perExtensionTimeoutsSec[extension.id]
                                    ?: settings.globalSearchTimeoutSec
                                ExtensionSelectRow(
                                    extension = extension,
                                    selected = extension.id in family.selectedIds,
                                    showTimeout = !settings.sameSearchTimeForAll,
                                    timeoutSec = timeoutSec,
                                    onToggle = { viewModel.toggleExtensionSelected(family.type, extension.id) },
                                    onTimeoutChange = { viewModel.setExtensionTimeoutSec(extension.id, it) }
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
private fun ExtensionSelectRow(
    extension: InstalledServerExtension,
    selected: Boolean,
    showTimeout: Boolean,
    timeoutSec: Int,
    onToggle: () -> Unit,
    onTimeoutChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Checkbox(
            checked = selected,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor = CrimsonAccent,
                uncheckedColor = InkSecondary,
                checkmarkColor = Color.White
            )
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = extension.name,
                style = MaterialTheme.typography.bodyLarge,
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (extension.language.isNotBlank()) {
                Text(
                    text = extension.language.uppercase(Locale.US),
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
        }
        if (showTimeout) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "−",
                    style = MaterialTheme.typography.titleLarge,
                    color = InkSecondary,
                    modifier = Modifier
                        .clickable { onTimeoutChange(timeoutSec - 5) }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
                Text(
                    text = "${timeoutSec}s",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkPrimary
                )
                Text(
                    text = "+",
                    style = MaterialTheme.typography.titleLarge,
                    color = InkSecondary,
                    modifier = Modifier
                        .clickable { onTimeoutChange(timeoutSec + 5) }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Player
// ---------------------------------------------------------------------------------------------

private val PlaybackSpeedChoices = listOf(
    0.5f to "0.5x",
    0.75f to "0.75x",
    1.0f to "1x",
    1.25f to "1.25x",
    1.5f to "1.5x",
    1.75f to "1.75x",
    2.0f to "2x"
)

@Composable
private fun PlayerSettingsScreen(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    navClearance: Dp,
    accountViewModel: AccountPrefsViewModel = hiltViewModel()
) {
    val autoPlayNext by accountViewModel.autoPlayNextEpisode.collectAsStateWithLifecycle()
    val autoSkipIntros by accountViewModel.autoSkipIntros.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader(
            title = "Player",
            subtitle = "Video orientation, speed, intro skip & auto-next",
            onBack = onBack
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "orientation_title") { SectionEyebrow("ORIENTATION") }

            item(key = "orientation_card") {
                OledGroupCard {
                    ChoiceRow(
                        title = "Landscape",
                        subtitle = "Always open the player in landscape",
                        selected = state.playerOrientationMode == PlayerOrientationMode.LANDSCAPE,
                        onClick = { viewModel.setPlayerOrientationMode(PlayerOrientationMode.LANDSCAPE) }
                    )
                    HorizontalDivider(color = DividerLine)
                    ChoiceRow(
                        title = "Auto",
                        subtitle = "Follow the device rotation",
                        selected = state.playerOrientationMode == PlayerOrientationMode.AUTO,
                        onClick = { viewModel.setPlayerOrientationMode(PlayerOrientationMode.AUTO) }
                    )
                }
            }

            item(key = "speed_title") { SectionEyebrow("DEFAULT PLAYBACK SPEED") }

            item(key = "speed_card") {
                OledGroupCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlaybackSpeedChoices.forEach { (speed, label) ->
                            PillChoice(
                                label = label,
                                selected = abs(state.defaultPlaybackSpeed - speed) < 0.01f,
                                onClick = { viewModel.setDefaultPlaybackSpeed(speed) }
                            )
                        }
                    }
                }
            }

            item(key = "behaviour_title") { SectionEyebrow("BEHAVIOUR") }

            item(key = "behaviour_card") {
                OledGroupCard {
                    ToggleRow(
                        title = "Auto-play next episode",
                        subtitle = "Continue to the next episode when one ends",
                        checked = autoPlayNext,
                        onCheckedChange = accountViewModel::setAutoPlayNextEpisode
                    )
                    HorizontalDivider(color = DividerLine)
                    ToggleRow(
                        title = "Auto-skip intros",
                        subtitle = "Skip intros automatically when they are detected",
                        checked = autoSkipIntros,
                        onCheckedChange = accountViewModel::setAutoSkipIntros
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// About
// ---------------------------------------------------------------------------------------------

@Composable
private fun AboutScreen(
    bannerMessage: String?,
    bannerIsError: Boolean,
    onDismissBanner: () -> Unit,
    onResetDisclaimer: () -> Unit,
    onBack: () -> Unit,
    navClearance: Dp
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader(title = "About Kestrel", subtitle = "Version 1.2.1", onBack = onBack)
        BannerBar(message = bannerMessage, isError = bannerIsError, onDismiss = onDismissBanner)
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "about_card") {
                OledGroupCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Kestrel",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary
                        )
                        Text(
                            text = "An open source streaming hub. Kestrel does not host any content; " +
                                "it only loads what the extensions you install provide.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary
                        )
                        Text(
                            text = "Licensed under GPL-3.0-or-later.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary
                        )
                    }
                }
            }
            item(key = "about_disclaimer") {
                OledGroupCard {
                    SettingsMenuRow(
                        icon = Icons.Outlined.Refresh,
                        title = "Show disclaimer again",
                        subtitle = "Display the first-launch disclaimer on next restart",
                        onClick = onResetDisclaimer
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Manga source
// ---------------------------------------------------------------------------------------------

@Composable
private fun MangaSourceScreen(
    onBack: () -> Unit,
    navClearance: Dp,
    viewModel: MangaSourceViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var openRepoId by remember { mutableStateOf<String?>(null) }
    val openRepo = state.repos.firstOrNull { it.id == openRepoId }

    BackHandler(enabled = openRepo != null) {
        openRepoId = null
    }

    if (openRepo == null) {
        Column(modifier = Modifier.fillMaxSize()) {
            SubScreenHeader(
                title = "Manga Source",
                subtitle = "Aniyomi manga & manhwa repositories",
                onBack = onBack
            )
            BannerBar(
                message = state.bannerMessage,
                isError = state.bannerIsError,
                onDismiss = viewModel::dismissBanner
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "add_repo_title") { SectionEyebrow("ADD REPOSITORY") }

                item(key = "add_repo_card") {
                    OledGroupCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = state.repoInput,
                                onValueChange = viewModel::onMangaRepoInputChanged,
                                placeholder = { Text("Repository URL or index.min.json link") },
                                singleLine = true,
                                colors = settingsTextFieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = viewModel::addMangaRepository,
                                    enabled = state.repoInput.isNotBlank() && !state.isAddingRepo,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CrimsonAccent,
                                        contentColor = Color.White
                                    )
                                ) {
                                    if (state.isAddingRepo) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = Color.White
                                        )
                                    } else {
                                        Text("Add")
                                    }
                                }
                                TextButton(onClick = viewModel::restoreDefaultMangaRepositories) {
                                    Text("Restore defaults", color = InkSecondary)
                                }
                            }
                        }
                    }
                }

                item(key = "repos_title") { SectionEyebrow("REPOSITORIES (${state.repos.size})") }

                if (state.repos.isEmpty()) {
                    item(key = "repos_empty") {
                        OledGroupCard {
                            Text(
                                text = "No manga repositories yet. Add one above or restore the defaults.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(state.repos, key = { it.id }) { repo ->
                        val extensionCount = state.extensions.count { it.repoId == repo.id }
                        val installedCount = state.extensions.count {
                            it.repoId == repo.id && it.installState == MangaExtensionInstallState.INSTALLED
                        }
                        val refreshing = repo.id in state.refreshingRepoIds
                        OledGroupCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.selectMangaRepo(repo.id)
                                        openRepoId = repo.id
                                    }
                                    .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = repo.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = repo.description.ifBlank { repo.url },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$installedCount installed · $extensionCount available",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (repo.isHealthy) PluginGreen else CrimsonAccent
                                    )
                                    if (!repo.isHealthy && !repo.lastError.isNullOrBlank()) {
                                        Text(
                                            text = repo.lastError.orEmpty(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = CrimsonAccent,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (refreshing) {
                                    Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = CrimsonAccent
                                        )
                                    }
                                } else {
                                    IconButton(onClick = { viewModel.refreshMangaRepository(repo.id) }) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", tint = InkSecondary)
                                    }
                                }
                                IconButton(onClick = { viewModel.removeMangaRepository(repo.id) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove", tint = InkSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        val repoExtensions = state.extensions.filter { it.repoId == openRepo.id }
        val query = state.searchQuery.trim()
        val visibleExtensions = if (query.isEmpty()) {
            repoExtensions
        } else {
            repoExtensions.filter {
                it.name.contains(query, ignoreCase = true) ||
                    it.lang.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
            }
        }
        val installingAll = openRepo.id in state.installingAllRepoIds
        val testingAll = openRepo.id in state.testingAllRepoIds

        Column(modifier = Modifier.fillMaxSize()) {
            SubScreenHeader(
                title = openRepo.name,
                subtitle = "${repoExtensions.size} extensions",
                onBack = { openRepoId = null }
            )
            BannerBar(
                message = state.bannerMessage,
                isError = state.bannerIsError,
                onDismiss = viewModel::dismissBanner
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "detail_actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.installAllMangaExtensions(openRepo.id) },
                            enabled = !installingAll && repoExtensions.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonAccent,
                                contentColor = Color.White
                            )
                        ) {
                            Text(if (installingAll) "Installing…" else "Install all")
                        }
                        TextButton(
                            onClick = { viewModel.testAllMangaExtensions(openRepo.id) },
                            enabled = !testingAll && repoExtensions.isNotEmpty()
                        ) {
                            Text(if (testingAll) "Testing…" else "Test all", color = InkSecondary)
                        }
                    }
                }

                item(key = "detail_search") {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::onMangaExtensionSearchChanged,
                        placeholder = { Text("Filter extensions…") },
                        singleLine = true,
                        colors = settingsTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (visibleExtensions.isEmpty()) {
                    item(key = "detail_empty") {
                        OledGroupCard {
                            Text(
                                text = if (repoExtensions.isEmpty()) {
                                    "This repository has no extensions yet. Try refreshing it."
                                } else {
                                    "No extensions match your filter."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(visibleExtensions, key = { it.id }) { extension ->
                        val busy = extension.id in state.busyIds
                        val testing = extension.id in state.testingIds
                        val installed = extension.installState == MangaExtensionInstallState.INSTALLED
                        val testResult = state.testResults[extension.id]
                        OledGroupCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = extension.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = InkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append("v")
                                                append(extension.versionName)
                                                append(" · ")
                                                append(extension.lang.uppercase(Locale.US))
                                                if (extension.isNsfw) append(" · 18+")
                                                if (extension.sources.isNotEmpty()) {
                                                    append(" · ")
                                                    append(extension.sources.size)
                                                    append(" sources")
                                                }
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = InkSecondary
                                        )
                                    }
                                    if (busy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = CrimsonAccent
                                        )
                                    }
                                }
                                if (!extension.lastError.isNullOrBlank()) {
                                    Text(
                                        text = extension.lastError.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CrimsonAccent,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (testResult != null) {
                                    Text(
                                        text = if (testResult.isReachable) {
                                            "Reachable · HTTP ${testResult.statusCode} · ${testResult.latencyMs} ms"
                                        } else {
                                            "Unreachable" + (testResult.error?.let { " · $it" } ?: "")
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (testResult.isReachable) PluginGreen else CrimsonAccent
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (installed) {
                                        TextButton(
                                            onClick = { viewModel.uninstallMangaExtension(extension.id) },
                                            enabled = !busy
                                        ) {
                                            Text("Uninstall", color = CrimsonAccent)
                                        }
                                    } else {
                                        Button(
                                            onClick = { viewModel.installMangaExtension(extension) },
                                            enabled = !busy,
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = CrimsonAccent,
                                                contentColor = Color.White
                                            )
                                        ) {
                                            Text("Install")
                                        }
                                    }
                                    TextButton(
                                        onClick = { viewModel.testMangaExtension(extension.id) },
                                        enabled = !testing
                                    ) {
                                        Text(if (testing) "Testing…" else "Test", color = InkSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Shared building blocks
// ---------------------------------------------------------------------------------------------

@Composable
private fun settingsTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = CrimsonAccent,
    unfocusedBorderColor = DividerLine,
    focusedTextColor = InkPrimary,
    unfocusedTextColor = InkPrimary,
    cursorColor = CrimsonAccent
)

@Composable
private fun SectionEyebrow(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = InkSecondary,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun OledGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardSurface)
            .border(1.dp, DividerLine, shape),
        content = content
    )
}

@Composable
private fun SettingsMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CrimsonIconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = CrimsonAccent)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = InkPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = InkSecondary
        )
    }
}

@Composable
private fun SubScreenHeader(
    title: String,
    subtitle: String?,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back",
                tint = InkPrimary
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun BannerBar(
    message: String?,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    if (message.isNullOrBlank()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isError) CrimsonMutedButton else CardSurfaceElevated)
            .padding(start = 14.dp, top = 2.dp, bottom = 2.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = InkPrimary,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onDismiss) {
            Icon(Icons.Outlined.Close, contentDescription = "Dismiss", tint = InkSecondary)
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = InkPrimary
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = CrimsonAccent,
                uncheckedThumbColor = InkSecondary,
                uncheckedTrackColor = PillSurface,
                uncheckedBorderColor = DividerLine
            )
        )
    }
}

@Composable
private fun ChoiceRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = CrimsonAccent,
                unselectedColor = InkSecondary
            )
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = InkPrimary
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
        }
    }
}

@Composable
private fun PillChoice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) CrimsonAccent else PillSurface)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.White else InkPrimary
        )
    }
}
