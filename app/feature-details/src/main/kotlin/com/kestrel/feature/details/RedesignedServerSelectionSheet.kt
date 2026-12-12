// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.details

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.AuthenticServerMetadata
import com.kestrel.core.designsystem.AuthenticServerMetadataParser
import com.kestrel.core.designsystem.KestrelCinematicLoader
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.ProviderServerProgress
import com.kestrel.domain.model.StreamSource

private val SheetCanvasBg = Color(0xFF111214)
private val SheetControlSurface = Color(0xFF18191D)
private val SheetCardSurface = Color(0xFF15161A)
private val SheetBorderSubtle = Color(0xFF282A33)
private val SheetBorderFocused = Color(0xFF5B5CE2)
private val SheetIndigo = Color(0xFF5B5CE2)
private val SheetIndigoDim = Color(0x385B5CE2)
private val SheetTextPrimary = Color(0xFFF3F4F6)
private val SheetTextSecondary = Color(0xFF9CA3AF)
private val SheetTextMuted = Color(0xFF6B7280)

private val ResolutionOptions = listOf("Any", "2160p", "1080p", "720p", "540p", "480p")

private data class EnrichedStreamRow(
    val key: String,
    val source: StreamSource,
    val meta: AuthenticServerMetadata
)

/**
 * Full-screen redesigned Video Server Selection UI matching the dark sheet architecture:
 * - Episode header + Subtitle
 * - Provider selector dropdown with checkmark states
 * - Smart search toggle & live query filter input
 * - Expandable SEARCH SETTINGS panel (Search across providers, Resolution pills, Best releases)
 * - Releases header + Refresh action + Authentic server/release cards (no fabricated tags)
 * - Fixed footer bar: Close | Auto select now / Start selected
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RedesignedServerSelectionSheet(
    title: String,
    episode: Episode?,
    streams: List<StreamSource>,
    providers: List<ProviderServerProgress>,
    selectedProviderId: String?,
    searchAcrossProviders: Boolean,
    isResolving: Boolean,
    completedCount: Int,
    totalCount: Int,
    linkError: String?,
    onSelectFilter: (String?) -> Unit,
    onToggleSearchAcrossProviders: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    onSelect: (StreamSource) -> Unit,
    onDownloadSource: (StreamSource) -> Unit = {}
) {
    var smartSearchEnabled by remember { mutableStateOf(searchAcrossProviders) }
    var searchQuery by remember { mutableStateOf("") }
    var settingsExpanded by remember { mutableStateOf(false) }
    var selectedResolution by remember { mutableStateOf("Any") }
    var bestReleasesOnly by remember { mutableStateOf(false) }
    var providerMenuExpanded by remember { mutableStateOf(false) }
    var selectedStreamKey by remember { mutableStateOf<String?>(null) }

    val availableProviders = remember(providers, streams) {
        if (providers.isNotEmpty()) {
            providers.filter { it.isFetching || it.streams.isNotEmpty() }
                .map { it.providerId to it.providerName }
                .distinctBy { it.first }
        } else {
            streams.map { it.providerId to it.providerName }.distinctBy { it.first }
        }
    }

    val activeProviderLabel = remember(selectedProviderId, availableProviders) {
        if (selectedProviderId == null) {
            if (availableProviders.size == 1) availableProviders.first().second else "All providers"
        } else {
            availableProviders.firstOrNull { it.first == selectedProviderId }?.second ?: "Selected provider"
        }
    }

    val enrichedRows = remember(streams, episode) {
        streams.mapIndexed { idx, source ->
            val key = "${source.providerId}_${source.id}_$idx"
            EnrichedStreamRow(
                key = key,
                source = source,
                meta = AuthenticServerMetadataParser.parse(source = source, episode = episode)
            )
        }
    }

    val filteredRows = remember(
        enrichedRows,
        selectedProviderId,
        searchQuery,
        selectedResolution,
        bestReleasesOnly
    ) {
        var list = enrichedRows
        if (selectedProviderId != null) {
            list = list.filter { it.source.providerId == selectedProviderId }
        }
        val query = searchQuery.trim()
        if (query.isNotEmpty()) {
            list = list.filter { row ->
                row.meta.releaseTitle.contains(query, ignoreCase = true) ||
                    row.meta.providerName.contains(query, ignoreCase = true) ||
                    (row.meta.releaseGroupOrServer?.contains(query, ignoreCase = true) == true) ||
                    (row.meta.resolutionBadge?.contains(query, ignoreCase = true) == true)
            }
        }
        if (selectedResolution != "Any") {
            list = list.filter { row ->
                row.meta.normalizedResolutionKey.equals(selectedResolution, ignoreCase = true) ||
                    (row.meta.resolutionBadge?.contains(selectedResolution.removeSuffix("p"), ignoreCase = true) == true)
            }
        }
        if (bestReleasesOnly) {
            list = list.sortedByDescending { it.source.qualityScore }
        }
        list
    }

    val activeSettingsCount = remember(
        searchAcrossProviders,
        selectedResolution,
        bestReleasesOnly,
        searchQuery
    ) {
        var count = 0
        if (selectedResolution != "Any") count++
        if (bestReleasesOnly) count++
        if (searchQuery.isNotBlank()) count++
        if (!searchAcrossProviders) count++
        count
    }

    val selectedRow = remember(filteredRows, selectedStreamKey) {
        filteredRows.firstOrNull { it.key == selectedStreamKey }
    }

    val headerTitle = remember(episode, title) {
        when {
            episode?.episodeNumber != null -> "Episode ${episode.episodeNumber}"
            episode?.name?.isNotBlank() == true -> episode.name
            else -> title
        }
    }
    val headerSubtitle = remember(episode, title) {
        when {
            episode?.name?.isNotBlank() == true && episode.episodeNumber != null -> episode.name
            episode != null -> title
            else -> "Available video servers & releases"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.92f)
            .background(SheetCanvasBg)
    ) {
        // Scrollable Sheet Content
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: Episode Title + Subtitle
            item(key = "server_sheet_header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = headerTitle,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SheetTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = headerSubtitle,
                        fontSize = 14.sp,
                        color = SheetTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // PROVIDER Dropdown Selector
            item(key = "server_provider_dropdown") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "PROVIDER",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.1.sp,
                        color = SheetTextSecondary
                    )
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SheetControlSurface)
                                .border(1.dp, SheetBorderSubtle, RoundedCornerShape(12.dp))
                                .clickable { providerMenuExpanded = true }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = activeProviderLabel,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = SheetTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (providerMenuExpanded) {
                                    Icons.Outlined.KeyboardArrowUp
                                } else {
                                    Icons.Outlined.KeyboardArrowDown
                                },
                                contentDescription = "Select provider",
                                tint = SheetTextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = providerMenuExpanded,
                            onDismissRequest = { providerMenuExpanded = false },
                            modifier = Modifier
                                .fillMaxWidth(0.88f)
                                .background(Color(0xFF191B20))
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "All providers (${streams.size})",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = SheetTextPrimary
                                        )
                                        if (selectedProviderId == null) {
                                            Icon(
                                                imageVector = Icons.Outlined.Check,
                                                contentDescription = "Selected",
                                                tint = SheetIndigo,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    providerMenuExpanded = false
                                    onSelectFilter(null)
                                }
                            )
                            availableProviders.forEach { (pid, pname) ->
                                val count = streams.count { it.providerId == pid }
                                val isSelected = selectedProviderId == pid
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "$pname ($count)",
                                                fontSize = 14.sp,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = SheetTextPrimary
                                            )
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = "Selected",
                                                    tint = SheetIndigo,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        providerMenuExpanded = false
                                        onSelectFilter(pid)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Smart Search Toggle Row
            item(key = "server_smart_search") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Smart search",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SheetTextPrimary
                        )
                        Text(
                            text = if (smartSearchEnabled) {
                                "Automated search based on given parameters."
                            } else {
                                "Filter or browse streams directly from provider."
                            },
                            fontSize = 12.sp,
                            color = SheetTextSecondary
                        )
                    }
                    SheetPillSwitch(
                        checked = smartSearchEnabled,
                        onCheckedChange = { enabled ->
                            smartSearchEnabled = enabled
                            onToggleSearchAcrossProviders(enabled)
                        }
                    )
                }
            }

            // Search Query Text Input
            item(key = "server_search_query") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Search query",
                        fontSize = 12.5.sp,
                        color = SheetTextSecondary
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SheetControlSurface)
                            .border(1.dp, SheetBorderSubtle, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 13.dp)
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = title,
                                fontSize = 14.sp,
                                color = SheetTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            cursorBrush = SolidColor(Color.White),
                            textStyle = TextStyle(
                                color = SheetTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Normal
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Collapsible SEARCH SETTINGS Accordion Card
            item(key = "server_search_settings") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SheetControlSurface)
                        .border(1.dp, SheetBorderSubtle, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { settingsExpanded = !settingsExpanded }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "SEARCH SETTINGS",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 1.sp,
                                color = SheetTextSecondary
                            )
                            if (activeSettingsCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(SheetIndigoDim)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "$activeSettingsCount active",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFA5B4FC)
                                    )
                                }
                            }
                        }
                        Icon(
                            imageVector = if (settingsExpanded) {
                                Icons.Outlined.KeyboardArrowUp
                            } else {
                                Icons.Outlined.KeyboardArrowDown
                            },
                            contentDescription = "Toggle search settings",
                            tint = SheetTextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    AnimatedVisibility(
                        visible = settingsExpanded,
                        enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                        exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            HorizontalDivider(color = SheetBorderSubtle)

                            // Search across providers toggle
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "Search across providers",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = SheetTextPrimary
                                    )
                                    Text(
                                        text = "Runs the same search against other installed providers.",
                                        fontSize = 11.5.sp,
                                        color = SheetTextSecondary
                                    )
                                }
                                SheetPillSwitch(
                                    checked = searchAcrossProviders,
                                    onCheckedChange = { enabled ->
                                        smartSearchEnabled = enabled
                                        onToggleSearchAcrossProviders(enabled)
                                    }
                                )
                            }

                            // Resolution filter chips
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Resolution",
                                    fontSize = 12.sp,
                                    color = SheetTextSecondary
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ResolutionOptions.forEach { res ->
                                        val isSelected = selectedResolution == res
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(if (isSelected) SheetIndigo else Color(0xFF1F2128))
                                                .border(
                                                    width = 1.dp,
                                                    color = if (isSelected) SheetIndigo else SheetBorderSubtle,
                                                    shape = CircleShape
                                                )
                                                .clickable { selectedResolution = res }
                                                .padding(horizontal = 14.dp, vertical = 7.dp)
                                        ) {
                                            Text(
                                                text = res,
                                                fontSize = 12.5.sp,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = if (isSelected) Color.White else SheetTextSecondary
                                            )
                                        }
                                    }
                                }
                            }

                            // Best releases toggle
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "Best releases",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = SheetTextPrimary
                                    )
                                    Text(
                                        text = "Prefer best-ranked releases when the provider supports it.",
                                        fontSize = 11.5.sp,
                                        color = SheetTextSecondary
                                    )
                                }
                                SheetPillSwitch(
                                    checked = bestReleasesOnly,
                                    onCheckedChange = { bestReleasesOnly = it }
                                )
                            }
                        }
                    }
                }
            }

            // RELEASES + Refresh Row
            item(key = "server_releases_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (filteredRows.isNotEmpty()) {
                            "RELEASES (${filteredRows.size})"
                        } else {
                            "RELEASES"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.1.sp,
                        color = SheetTextSecondary
                    )
                    Text(
                        text = "Refresh",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = SheetTextSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onRefresh)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Cinematic Loader when searching and no servers loaded yet
            if (isResolving && filteredRows.isEmpty()) {
                item(key = "server_cinematic_loader") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        KestrelCinematicLoader(
                            statusText = if (totalCount > 0) {
                                "Checking providers ($completedCount/$totalCount)..."
                            } else {
                                "Searching video servers..."
                            },
                            subtitle = headerSubtitle,
                            compact = false
                        )
                    }
                }
            } else if (isResolving) {
                item(key = "server_inline_resolving") {
                    KestrelCinematicLoader(
                        statusText = if (totalCount > 0) {
                            "Checking remaining providers ($completedCount/$totalCount)..."
                        } else {
                            "Resolving more streams..."
                        },
                        compact = true,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }

            // Empty / Error State
            if (filteredRows.isEmpty() && !isResolving) {
                item(key = "server_empty_state") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SheetCardSurface)
                            .border(1.dp, SheetBorderSubtle, RoundedCornerShape(16.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = Color(0xFFF87171),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = when {
                                    streams.isNotEmpty() -> "No servers match your current filters."
                                    !linkError.isNullOrBlank() -> linkError
                                    else -> "No playable servers returned by providers."
                                },
                                fontSize = 13.5.sp,
                                color = if (streams.isNotEmpty()) SheetTextSecondary else Color(0xFFF87171)
                            )
                        }
                    }
                }
            }

            // Server / Release Cards (strictly authentic provider tags only)
            itemsIndexed(
                items = filteredRows,
                key = { _, row -> row.key }
            ) { _, row ->
                val isSelected = selectedStreamKey == row.key
                AuthenticReleaseServerCard(
                    meta = row.meta,
                    selected = isSelected,
                    onClick = {
                        if (isSelected) {
                            onSelect(row.source)
                        } else {
                            selectedStreamKey = row.key
                        }
                    },
                    onDownload = { onDownloadSource(row.source) }
                )
            }
        }

        // Fixed Bottom Action Bar (Close | Auto select now / Start selected)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SheetCanvasBg)
                .navigationBarsPadding()
        ) {
            HorizontalDivider(color = SheetBorderSubtle.copy(alpha = 0.7f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF1D1F24))
                        .border(1.dp, SheetBorderSubtle, RoundedCornerShape(14.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Close",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SheetTextPrimary
                    )
                }

                val actionTarget = selectedRow?.source ?: filteredRows.firstOrNull()?.source
                val hasActionTarget = actionTarget != null
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (hasActionTarget) Color.White else Color(0xFF2B2D35)
                        )
                        .clickable(enabled = hasActionTarget) {
                            if (actionTarget != null) {
                                onSelect(actionTarget)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (selectedRow != null) "Start selected" else "Auto select now",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (hasActionTarget) Color(0xFF0E1015) else SheetTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuthenticReleaseServerCard(
    meta: AuthenticServerMetadata,
    selected: Boolean,
    onClick: () -> Unit,
    onDownload: () -> Unit
) {
    val cardBorder = if (selected) SheetBorderFocused else SheetBorderSubtle
    val cardBg = if (selected) Color(0xFF1A1B24) else SheetCardSurface

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(if (selected) 1.5.dp else 1.dp, cardBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top Row: Primary Label + Check + Optional Release Group + Optional Resolution Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = meta.primaryLabel,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SheetTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = if (selected) "Selected" else null,
                    tint = if (selected) SheetIndigo else Color(0xFF4B5563),
                    modifier = Modifier.size(15.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!meta.releaseGroupOrServer.isNullOrBlank()) {
                    Text(
                        text = meta.releaseGroupOrServer!!,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFD1D5DB),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!meta.resolutionBadge.isNullOrBlank()) {
                    val resColor = resolutionAccentColor(meta.normalizedResolutionKey)
                    Box(
                        modifier = Modifier
                            .then(
                                if (selected) {
                                    Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(resColor.copy(alpha = 0.16f))
                                        .border(1.dp, resColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        Text(
                            text = meta.resolutionBadge!!,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = resColor
                        )
                    }
                }
            }
        }

        // Original Release / Server Stream Title
        Text(
            text = meta.releaseTitle,
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            color = SheetTextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        // Authentic Metadata Line + Action Button (renders ONLY fields provided by server)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!meta.seedersLabel.isNullOrBlank()) {
                    Text(
                        text = meta.seedersLabel!!,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF34D399)
                    )
                }
                if (!meta.sizeLabel.isNullOrBlank()) {
                    Text(
                        text = meta.sizeLabel!!,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = SheetTextSecondary
                    )
                }
                if (meta.providerName.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Storage,
                            contentDescription = null,
                            tint = SheetTextMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = meta.providerName,
                            fontSize = 11.5.sp,
                            color = SheetTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0xFF1D1F26))
                    .border(1.dp, SheetBorderSubtle, RoundedCornerShape(9.dp))
                    .clickable(onClick = onDownload),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Save or copy server",
                    tint = SheetTextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Genuine Codec / Language / Subtitle Tag Strip (strictly omitted if empty)
        if (
            meta.codecAndContainerTags.isNotEmpty() ||
            !meta.languageOrAudioLabel.isNullOrBlank() ||
            !meta.subtitleLabel.isNullOrBlank()
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                meta.codecAndContainerTags.forEach { tag ->
                    Text(
                        text = tag,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = SheetTextSecondary
                    )
                }
                if (!meta.languageOrAudioLabel.isNullOrBlank()) {
                    Text(
                        text = meta.languageOrAudioLabel!!,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF93C5FD)
                    )
                }
                if (!meta.subtitleLabel.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = null,
                            tint = Color(0xFF60A5FA),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = meta.subtitleLabel!!,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF60A5FA)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetPillSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) Color.White else Color(0xFF24262E),
        animationSpec = tween(180),
        label = "switchTrackColor"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) Color(0xFF111214) else Color(0xFF4B5563),
        animationSpec = tween(180),
        label = "switchThumbColor"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 3.dp,
        animationSpec = tween(180),
        label = "switchThumbOffset"
    )

    Box(
        modifier = Modifier
            .width(48.dp)
            .height(28.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(1.dp, if (checked) Color.White else SheetBorderSubtle, CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

private fun resolutionAccentColor(normalizedKey: String?): Color = when (normalizedKey) {
    "2160p" -> Color(0xFFA78BFA)
    "1440p", "1080p" -> Color(0xFF60A5FA)
    "720p" -> Color(0xFF34D399)
    "540p", "480p", "360p" -> Color(0xFFFBBF24)
    else -> Color(0xFF93C5FD)
}
