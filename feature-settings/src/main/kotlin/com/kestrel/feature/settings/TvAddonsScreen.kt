// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.PluginMetadata
import java.util.Locale

private val TvAddonGold = Color(0xFFFDE047)
private val TvAddonGoldBorder = Color(0xFFEAB308)
private val TvAddonCardBg = Color(0xFF1A1E25)
private val TvAddonCardFocusBg = Color(0xFF222731)
private val TvAddonPillBg = Color(0xFF2B303A)

private enum class TvAddonFilter { ALL, ACTIVE, DISABLED }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TvAddonsScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onInputChanged: (String) -> Unit,
    onInstallAddon: () -> Unit,
    onRefreshAddon: (String) -> Unit,
    onOpenSettings: (PluginMetadata) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onDeleteAddon: (String) -> Unit,
    onDismissBanner: () -> Unit
) {
    val addons = state.stremioAddons
    var filterMode by remember { mutableStateOf(TvAddonFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    val searchInputFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var searchFocused by remember { mutableStateOf(false) }

    val visibleAddons = remember(addons, filterMode, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        addons.filter { addon ->
            val matchesState = when (filterMode) {
                TvAddonFilter.ALL -> true
                TvAddonFilter.ACTIVE -> addon.isEnabled
                TvAddonFilter.DISABLED -> !addon.isEnabled
            }
            val matchesQuery = q.isEmpty() ||
                addon.displayName.lowercase(Locale.US).contains(q) ||
                addon.description.lowercase(Locale.US).contains(q) ||
                addon.tvTypes.any { it.lowercase(Locale.US).contains(q) }
            matchesState && matchesQuery
        }
    }

    val isRefreshingAny = addons.any { it.repoId in state.actions.refreshingRepoIds }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF111317))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 36.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header Row matching TvPluginsScreen
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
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
                                focusedBackground = Color.White.copy(alpha = 0.18f),
                                unfocusedBackground = Color.White.copy(alpha = 0.08f),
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
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Addons & Catalogs",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${addons.size} installed • ${addons.count { it.isEnabled }} active Stremio add-ons",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "${visibleAddons.size} add-ons",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TvAddonGold
                    )
                    if (addons.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.08f,
                                    focusedBorderColor = Color.White,
                                    focusedBackground = Color.White.copy(alpha = 0.16f),
                                    unfocusedBackground = Color.White.copy(alpha = 0.07f),
                                    onClick = { addons.forEach { onRefreshAddon(it.repoId) } }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isRefreshingAny) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = TvAddonGold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Refresh",
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.05f,
                                focusedBorderColor = TvAddonGold,
                                focusedBackground = Color.White.copy(alpha = 0.18f),
                                unfocusedBackground = Color.White.copy(alpha = 0.09f),
                                onClick = { showAddDialog = true }
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Add Addon",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }

            if (!state.actions.bannerMessage.isNullOrBlank()) {
                val isErr = state.actions.bannerIsError
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(
                            shape = RoundedCornerShape(12.dp),
                            focusedBorderColor = Color.White,
                            focusedBackground = if (isErr) Color(0xFF7F1D1D) else Color(0xFF14532D),
                            unfocusedBackground = if (isErr) Color(0xFF5C1515) else Color(0xFF103F21),
                            onClick = onDismissBanner
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.actions.bannerMessage.orEmpty(),
                        fontSize = 13.sp,
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    Text("Dismiss", fontSize = 11.sp, color = Color.White.copy(alpha = 0.72f))
                }
            }

            // State Filter Strip
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item(key = "tv_addon_filter_all") {
                    TvAddonFilterPill(
                        label = "All (${addons.size})",
                        selected = filterMode == TvAddonFilter.ALL,
                        onClick = { filterMode = TvAddonFilter.ALL }
                    )
                }
                item(key = "tv_addon_filter_active") {
                    TvAddonFilterPill(
                        label = "Active (${addons.count { it.isEnabled }})",
                        selected = filterMode == TvAddonFilter.ACTIVE,
                        onClick = { filterMode = TvAddonFilter.ACTIVE }
                    )
                }
                item(key = "tv_addon_filter_disabled") {
                    TvAddonFilterPill(
                        label = "Disabled (${addons.count { !it.isEnabled }})",
                        selected = filterMode == TvAddonFilter.DISABLED,
                        onClick = { filterMode = TvAddonFilter.DISABLED }
                    )
                }
            }

            // Search Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .tvFocusable(
                        shape = RoundedCornerShape(23.dp),
                        focusedScale = 1.0f,
                        focusedBorderColor = TvAddonGoldBorder,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                        focusedBackground = TvAddonCardFocusBg,
                        unfocusedBackground = TvAddonCardBg,
                        onClick = {
                            searchInputFocusRequester.requestFocus()
                            keyboardController?.show()
                        }
                    )
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = if (searchFocused) TvAddonGold else Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(18.dp)
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search add-ons by name or type...",
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.45f)
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                        cursorBrush = SolidColor(TvAddonGold),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchInputFocusRequester)
                            .onFocusChanged { searchFocused = it.isFocused }
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyUp &&
                                    (ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                                ) {
                                    keyboardController?.hide()
                                    true
                                } else {
                                    false
                                }
                            }
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .tvFocusable(
                                shape = CircleShape,
                                focusedBorderColor = Color.White,
                                focusedBackground = Color.White.copy(alpha = 0.18f),
                                unfocusedBackground = Color.Transparent,
                                onClick = { searchQuery = "" }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear",
                            tint = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (addons.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .tvFocusable(
                            shape = RoundedCornerShape(23.dp),
                            focusedScale = 1.01f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = TvAddonGoldBorder,
                            focusedBackground = TvAddonCardFocusBg,
                            unfocusedBackground = TvAddonCardBg,
                            onClick = { addons.forEach { onRefreshAddon(it.repoId) } }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isRefreshingAny) "Refreshing add-ons..." else "Refresh all add-ons (${addons.size})",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // Full-width gold "+ Install Stremio Add-on" CTA matching TvPluginsScreen Install all pill
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .tvFocusable(
                        shape = RoundedCornerShape(24.dp),
                        focusedScale = 1.01f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = TvAddonGold,
                        focusedBackground = Color(0xFFFEF08A),
                        unfocusedBackground = TvAddonGold,
                        onClick = { showAddDialog = true }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        tint = Color(0xFF141414),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Install Add-on URL or Shortcode",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF141414)
                    )
                }
            }

            if (visibleAddons.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Extension,
                            contentDescription = null,
                            tint = TvAddonGold,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = if (addons.isEmpty()) "No add-ons installed yet" else "No add-ons match your filter",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Select \"+ Add Addon\" above to install a Stremio manifest URL or CloudStream shortcode.",
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(
                        items = visibleAddons,
                        key = { idx, item -> "tv_addon_${item.id}_$idx" }
                    ) { _, addon ->
                        val isRefreshing = addon.repoId in state.actions.refreshingRepoIds
                        val isConfigurable = addon.id in state.configurablePluginIds
                        TvAddonGridCard(
                            addon = addon,
                            isRefreshing = isRefreshing,
                            isConfigurable = isConfigurable,
                            onToggleEnabled = { onToggleEnabled(addon.id, !addon.isEnabled) },
                            onOpenSettings = { onOpenSettings(addon) },
                            onRefresh = { onRefreshAddon(addon.repoId) },
                            onDelete = { onDeleteAddon(addon.repoId) }
                        )
                    }
                }
            }
        }

        if (showAddDialog) {
            TvAddAddonDialog(
                input = state.actions.addonInput,
                isAdding = state.actions.isAddingAddon,
                onInputChanged = onInputChanged,
                onSubmit = {
                    onInstallAddon()
                    showAddDialog = false
                },
                onDismiss = { showAddDialog = false }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TvAddonGridCard(
    addon: PluginMetadata,
    isRefreshing: Boolean,
    isConfigurable: Boolean,
    onToggleEnabled: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit
) {
    val iconReq = rememberKestrelImageRequest(addon.iconUrl, emptyMap(), 120, 120)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(TvAddonCardBg)
            .border(
                width = 1.dp,
                color = if (addon.isEnabled) Color(0xFF22C55E).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF252A34)),
                contentAlignment = Alignment.Center
            ) {
                if (iconReq != null) {
                    AsyncImage(
                        model = iconReq,
                        contentDescription = addon.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = addon.displayName.take(1).uppercase(Locale.US),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TvAddonGold
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = addon.displayName,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Stremio • v${addon.version}",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.62f)
                )
            }
        }

        if (addon.tvTypes.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                addon.tvTypes.take(4).forEach { t ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(TvAddonPillBg)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = t.replaceFirstChar { it.uppercaseChar() },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        Text(
            text = addon.description.ifBlank { addon.downloadUrl },
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.66f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .tvFocusable(
                        shape = RoundedCornerShape(10.dp),
                        focusedScale = 1.04f,
                        focusedBorderColor = Color.White,
                        focusedBackground = if (addon.isEnabled) Color(0xFF16A34A) else TvAddonGold,
                        unfocusedBackground = if (addon.isEnabled) Color(0xFF14532D) else TvAddonPillBg,
                        onClick = onToggleEnabled
                    )
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = if (addon.isEnabled) "Active" else "Enable",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isConfigurable) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .tvFocusable(
                                shape = RoundedCornerShape(10.dp),
                                focusedBorderColor = Color.White,
                                focusedBackground = Color.White.copy(alpha = 0.22f),
                                unfocusedBackground = TvAddonPillBg,
                                onClick = onOpenSettings
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Configure",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            focusedBorderColor = Color.White,
                            focusedBackground = Color.White.copy(alpha = 0.22f),
                            unfocusedBackground = TvAddonPillBg,
                            onClick = onRefresh
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = TvAddonGold
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            focusedBorderColor = Color(0xFFFB7185),
                            focusedBackground = Color(0xFF4C0519),
                            unfocusedBackground = TvAddonPillBg,
                            onClick = onDelete
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Remove",
                        tint = Color(0xFFFB7185),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TvAddonFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.04f,
                focusedBorderColor = TvAddonGoldBorder,
                unfocusedBorderColor = if (selected) TvAddonGold else Color.White.copy(alpha = 0.16f),
                focusedBackground = if (selected) TvAddonGold else TvAddonCardFocusBg,
                unfocusedBackground = if (selected) TvAddonGold else TvAddonCardBg,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color(0xFF141414) else Color.White
        )
    }
}

@Composable
private fun TvAddAddonDialog(
    input: String,
    isAdding: Boolean,
    onInputChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    val inputFocus = remember { FocusRequester() }
    TvModalFocusScope(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f)),
        initialFocus = inputFocus,
        contentAlignment = Alignment.Center,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.56f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF1A1E25))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Install Stremio Add-on",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = "Enter a Stremio manifest.json URL, stremio:// link, or shortcode (e.g. megarepo).",
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.72f)
            )
            OutlinedTextField(
                value = input,
                onValueChange = onInputChanged,
                singleLine = true,
                placeholder = { Text("https://.../manifest.json or shortcode", color = Color.White.copy(alpha = 0.45f)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TvAddonGold,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = TvAddonGold
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(inputFocus)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedBorderColor = Color.White,
                            focusedBackground = Color.White.copy(alpha = 0.16f),
                            unfocusedBackground = TvAddonPillBg,
                            onClick = onDismiss
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text("Cancel", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedBorderColor = Color.White,
                            focusedBackground = Color(0xFFFEF08A),
                            unfocusedBackground = TvAddonGold,
                            onClick = { if (input.isNotBlank() && !isAdding) onSubmit() }
                        )
                        .padding(horizontal = 22.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = if (isAdding) "Installing..." else "Install Addon",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF141414)
                    )
                }
            }
        }
    }
}
