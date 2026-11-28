// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kestrel.core.designsystem.EmptyStateView
import com.kestrel.core.designsystem.ExtensionPuzzleIcon
import com.kestrel.core.designsystem.KestrelBackdrop
import com.kestrel.core.designsystem.KestrelBackground
import com.kestrel.core.designsystem.LocalGlassState
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberGlassState
import com.kestrel.domain.model.ExtensionMetadata
import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaRepoMetadata
import com.kestrel.domain.model.PlaybackStartMode
import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.ProviderSettingField
import com.kestrel.domain.model.ProviderSettingOption
import com.kestrel.domain.model.ProviderSettingType
import com.kestrel.domain.model.ProviderSettingsUiTarget
import com.kestrel.domain.model.RepoMetadata
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.UserProfile
import kotlin.math.roundToInt
import java.util.Locale

private val OledCanvas = Color(0xFF060608)
private val CardSurface = Color(0xFF121216)
private val CardSurfaceElevated = Color(0xFF1B1B22)
private val DividerLine = Color(0xFF23232C)
private val InkPrimary = Color(0xFFF3F3F5)
private val InkSecondary = Color(0xFF9898A6)
private val CrimsonAccent = Color(0xFFE50914)
private val CrimsonMutedButton = Color(0xFF421014)
private val CrimsonIconBg = Color(0x33E50914)
private val PluginGreen = Color(0xFF22C55E)
private val AddonBlue = Color(0xFF3B82F6)
private val PillSurface = Color(0xFF2A2A36)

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

    KestrelBackground(
        modifier = modifier.fillMaxSize(),
        style = KestrelBackdrop.Dark
    ) {
        CompositionLocalProvider(LocalGlassState provides settingsGlass) {
            Box(modifier = Modifier.fillMaxSize()) {
                when (currentDestination) {
                    null -> SettingsRootMenu(
                        activeProfile = state.activeProfile,
                        profiles = state.profiles,
                        onOpenDestination = { currentDestination = it },
                        onSelectProfile = viewModel::switchProfile,
                        onAddProfile = viewModel::addProfile,
                        onDeleteProfile = viewModel::deleteProfile,
                        navClearance = navClearance
                    )
                    SettingsDestination.PLUGINS -> ExtensionsScreen(
                        state = state,
                        onBack = { currentDestination = null },
                        onInputChanged = viewModel::onPluginInputChanged,
                        onInstallPlugin = viewModel::installPluginFromInput,
                        onToggleEnabled = viewModel::togglePluginEnabled,
                        onUninstallPlugin = viewModel::uninstallPlugin,
                        onRefreshRepo = viewModel::refreshRepo,
                        onOpenSettings = viewModel::openPluginSettings,
                        navClearance = navClearance
                    )
                    SettingsDestination.ADDONS -> AddonsScreen(
                        state = state,
                        onBack = { currentDestination = null },
                        onInputChanged = viewModel::onAddonInputChanged,
                        onInstallAddon = viewModel::installAddonFromInput,
                        onToggleEnabled = viewModel::togglePluginEnabled,
                        onRefreshAddon = viewModel::refreshRepo,
                        onOpenSettings = viewModel::openPluginSettings,
                        onDismissBanner = viewModel::dismissBanner,
                        navClearance = navClearance
                    )
                    SettingsDestination.MANGA_SOURCE -> MangaSourceScreen(
                        state = state,
                        onBack = { currentDestination = null },
                        onInputChanged = viewModel::onMangaRepoInputChanged,
                        onInstallRepo = viewModel::installMangaRepoFromInput,
                        onToggleEnabled = viewModel::toggleMangaRepoEnabled,
                        onUninstallRepo = viewModel::uninstallMangaRepo,
                        onOpenRepoDetails = { repo -> currentDestination = SettingsDestination.MangaRepoDetail(repo) },
                        navClearance = navClearance
                    )
                    is SettingsDestination.MangaRepoDetail -> {
                        val repo = (currentDestination as SettingsDestination.MangaRepoDetail).repo
                        MangaRepoDetailScreen(
                            repo = repo,
                            state = state,
                            onBack = { currentDestination = SettingsDestination.MANGA_SOURCE },
                            onSearchChanged = viewModel::onMangaRepoSearchChanged,
                            onTest = viewModel::testMangaExtension,
                            onTestAll = viewModel::testAllMangaExtensionsInRepo,
                            onInstall = viewModel::installMangaExtension,
                            onInstallAll = viewModel::installAllMangaExtensionsInRepo,
                            onUninstall = viewModel::uninstallMangaExtension,
                            onDismissBanner = viewModel::dismissBanner,
                            navClearance = navClearance
                        )
                    }
                    SettingsDestination.SERVERS -> ServersScreen(
                        state = state,
                        onBack = { currentDestination = null },
                        onToggleSearchAll = viewModel::toggleSearchAllInstalled,
                        onToggleFamily = viewModel::toggleSearchFamilyEverywhere,
                        onToggleSelectedId = viewModel::toggleServerIdSelected,
                        onChangeGlobalTime = viewModel::changeGlobalSearchTimeout,
                        onChangeExtensionTime = viewModel::changeExtensionSearchTimeout,
                        onSelectStartMode = viewModel::selectPlaybackStartMode,
                        onToggleAlwaysShowList = viewModel::toggleAlwaysShowServerList,
                        onToggleAskWhereToPlay = viewModel::toggleAskWhereToPlay,
                        onSelectPlaybackSpeed = viewModel::setDefaultPlaybackSpeed,
                        navClearance = navClearance
                    )
                    SettingsDestination.PLAYER -> PlayerSettingsScreen(
                        state = state,
                        onBack = { currentDestination = null },
                        onSelectOrientation = viewModel::setPlayerOrientationMode,
                        onToggleAutoPlayNext = viewModel::setAutoPlayNextEpisode,
                        onToggleAutoSkipIntros = viewModel::setAutoSkipIntros,
                        navClearance = navClearance
                    )
                    SettingsDestination.ABOUT -> AboutScreen(
                        onBack = { currentDestination = null },
                        navClearance = navClearance
                    )
                }

                if (state.activeSettingsTarget != null) {
                    when (val target = state.activeSettingsTarget!!) {
                        is ProviderSettingsUiTarget.NuvioConfig -> NuvioSettingsDialog(
                            target = target,
                            isSaving = state.isSavingSettings,
                            errorMessage = state.settingsError,
                            onDismiss = viewModel::closePluginSettings,
                            onSave = viewModel::savePluginSettings
                        )
                        is ProviderSettingsUiTarget.StremioConfig -> StremioSettingsDialog(
                            target = target,
                            isSaving = state.isSavingSettings,
                            errorMessage = state.settingsError,
                            onDismiss = viewModel::closePluginSettings,
                            onSave = viewModel::saveStremioManifestSettings
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRootMenu(
    activeProfile: UserProfile,
    profiles: List<UserProfile>,
    onOpenDestination: (SettingsDestination) -> Unit,
    onSelectProfile: (String) -> Unit,
    onAddProfile: (String, String, Long) -> Unit,
    onDeleteProfile: (String) -> Unit,
    navClearance: androidx.compose.ui.unit.Dp
) {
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
                            .background(Color(activeProfile.avatarColorHex)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = activeProfile.initial,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = activeProfile.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = activeProfile.subtitle,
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

        item(key = "switch_profile_btn") {
            OledGroupCard {
                SettingsMenuRow(
                    icon = Icons.Outlined.Storage,
                    title = "Switch Profile",
                    subtitle = "Choose another persona on this account",
                    onClick = { showProfilePicker = true }
                )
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
                    subtitle = "Manage CloudStream, Nuvio & video plugins",
                    onClick = { onOpenDestination(SettingsDestination.PLUGINS) }
                )
            }
        }

        item(key = "menu_addons") {
            OledGroupCard {
                SettingsMenuRow(
                    icon = Icons.Outlined.DeveloperMode,
                    title = "Addons",
                    subtitle = "Install and configure Stremio streaming add-ons",
                    onClick = { onOpenDestination(SettingsDestination.ADDONS) }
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
            activeProfileId = activeProfile.id,
            onDismiss = { showProfilePicker = false },
            onSelect = {
                showProfilePicker = false
                onSelectProfile(it)
            },
            onAdd = {
                showProfilePicker = false
                showAddProfileDialog = true
            },
            onDelete = onDeleteProfile
        )
    }

    if (showAddProfileDialog) {
        AddProfileDialog(
            onDismiss = { showAddProfileDialog = false },
            onConfirm = { name, sub, color ->
                showAddProfileDialog = false
                onAddProfile(name, sub, color)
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
                            .border(1.dp, if (isActive) CrimsonAccent.copy(alpha = 0.5f) else DividerLine, RoundedCornerShape(14.dp))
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
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CrimsonAccent,
                        unfocusedBorderColor = DividerLine,
                        focusedTextColor = InkPrimary,
                        unfocusedTextColor = InkPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    placeholder = { Text("Subtitle / Description") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CrimsonAccent,
                        unfocusedBorderColor = DividerLine,
                        focusedTextColor = InkPrimary,
                        unfocusedTextColor = InkPrimary
                    ),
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
                                Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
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

sealed interface SettingsDestination {
    object PLUGINS : SettingsDestination
    object ADDONS : SettingsDestination
    object MANGA_SOURCE : SettingsDestination
    data class MangaRepoDetail(val repo: MangaRepoMetadata) : SettingsDestination
    object SERVERS : SettingsDestination
    object PLAYER : SettingsDestination
    object ABOUT : SettingsDestination
}
