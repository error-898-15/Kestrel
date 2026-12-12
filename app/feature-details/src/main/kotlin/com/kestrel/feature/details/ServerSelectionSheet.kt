// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.details

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.ProviderServerProgress
import com.kestrel.domain.model.ServerQueryOptions
import com.kestrel.domain.model.StreamSource
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SheetBg = Color(0xFF0B0B0F)
private val CardBg = Color(0xFF121217)
private val CardSelectedBg = Color(0xFF171726)
private val InputBg = Color(0xFF14141A)
private val BorderSubtle = Color(0xFF262630)
private val BorderFocused = Color(0xFF6366F1)
private val IndigoAccent = Color(0xFF6366F1)
private val IndigoPillBg = Color(0xFF23244A)
private val IndigoPillText = Color(0xFFA5B4FC)
private val TextPrimary = Color(0xFFF4F4F6)
private val TextSecondary = Color(0xFF9494A3)
private val TextMuted = Color(0xFF6B6B7A)
private val SeedGreen = Color(0xFF34D399)
private val SeedAmber = Color(0xFFFBBF24)
private val ErrorRed = Color(0xFFEF4444)

private val RESOLUTION_OPTIONS = listOf("Any", "2160p", "1080p", "720p", "540p", "480p")

/**
 * Redesigned Video Server / Release Selection Sheet.
 *
 * Displays strictly authentic data from installed providers (`ProviderServerProgress` and
 * `StreamSource`): real provider names, authentic smart-search capabilities, real filenames,
 * real seeders/sizes/dates, and real technical tags present on the release itself.
 * Zero invented tags, qualities, languages, or placeholder servers are ever shown.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ServerSelectionSheet(
    title: String,
    episode: Episode?,
    streams: List<StreamSource>,
    providers: List<ProviderServerProgress>,
    allKnownProviders: List<ProviderServerProgress>,
    selectedProviderId: String?,
    queryOptions: ServerQueryOptions,
    selectedStreamId: String?,
    isResolving: Boolean,
    isResolvingSelectedPlay: Boolean,
    completedCount: Int,
    totalCount: Int,
    linkError: String?,
    toastMessage: String?,
    onSelectProvider: (String?) -> Unit,
    onUpdateQueryOptions: ((ServerQueryOptions) -> ServerQueryOptions, Boolean) -> Unit,
    onSelectStreamCard: (StreamSource?) -> Unit,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
    onStartSelectedOrAuto: (List<StreamSource>) -> Unit,
    onCopyStream: (StreamSource, (String) -> Unit) -> Unit,
    onDismissToast: () -> Unit,
    onDownloadSource: ((StreamSource) -> Unit)? = null
) {
    val clipboard = LocalClipboardManager.current
    var providerMenuExpanded by remember { mutableStateOf(false) }
    var searchSettingsExpanded by remember { mutableStateOf(false) }
    var draftQuery by remember(queryOptions.customQuery) { mutableStateOf(queryOptions.customQuery) }

    val providerPool = remember(allKnownProviders, providers) {
        if (allKnownProviders.isNotEmpty()) allKnownProviders else providers
    }
    val activeProvider = remember(providerPool, selectedProviderId) {
        selectedProviderId?.let { id -> providerPool.firstOrNull { it.providerId == id } }
    }
    val anyProviderSupportsSmart = remember(providerPool) {
        providerPool.any { it.supportsSmartSearch }
    }
    val canUseSmartSearch = when {
        activeProvider != null -> activeProvider.supportsSmartSearch
        providerPool.isEmpty() -> true
        else -> anyProviderSupportsSmart
    }

    val visibleStreams = remember(streams, selectedProviderId, queryOptions) {
        streams.filter { src ->
            if (selectedProviderId != null && src.providerId != selectedProviderId) return@filter false
            if (queryOptions.searchBatches && src.isTorrent && !src.isBatch) return@filter false
            if (queryOptions.bestReleases && src.isTorrent && !src.isBestRelease) return@filter false
            val resFilter = queryOptions.resolution.trim()
            if (resFilter.isNotBlank() && !resFilter.equals("Any", true)) {
                val q = src.qualityLabel
                if (q.isNotBlank() && !q.equals(resFilter, true) && !q.contains(resFilter, true)) {
                    return@filter false
                }
            }
            true
        }
    }

    val activeFilterCount = remember(queryOptions) {
        var c = 0
        if (queryOptions.searchAcrossProviders) c++
        if (queryOptions.customQuery.isNotBlank()) c++
        if (queryOptions.searchBatches) c++
        if (queryOptions.resolution.isNotBlank() && !queryOptions.resolution.equals("Any", true)) c++
        if (queryOptions.bestReleases) c++
        c
    }

    val selectedStream = remember(visibleStreams, selectedStreamId) {
        selectedStreamId?.let { id -> visibleStreams.firstOrNull { it.id == id } }
    }

    val headerPrimary = remember(episode, title) {
        when {
            episode?.episodeNumber != null -> "Episode ${episode.episodeNumber}"
            episode != null && episode.name.isNotBlank() -> episode.name
            else -> title.ifBlank { "Select Server" }
        }
    }
    val headerSubtitle = remember(episode, title) {
        when {
            episode != null && episode.name.isNotBlank() && episode.name != headerPrimary -> episode.name
            episode != null && title.isNotBlank() -> title
            else -> null
        }
    }

    // Auto-dismiss transient copy/status notices after 4 seconds
    LaunchedEffect(toastMessage) {
        if (!toastMessage.isNullOrBlank() && toastMessage.startsWith("Copied")) {
            kotlinx.coroutines.delay(3000L)
            onDismissToast()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.92f)
            .background(SheetBg)
            .navigationBarsPadding()
    ) {
        // Floating Error / Notice Banner at Top (matching Reference Screenshot 2)
        AnimatedVisibility(
            visible = !toastMessage.isNullOrBlank(),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            val isCopied = toastMessage.orEmpty().startsWith("Copied")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1A1A22))
                    .border(1.dp, if (isCopied) SeedGreen.copy(alpha = 0.45f) else BorderSubtle, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (isCopied) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = if (isCopied) SeedGreen else ErrorRed,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = toastMessage.orEmpty(),
                    color = TextPrimary,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Dismiss",
                    tint = TextSecondary,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { onDismissToast() }
                )
            }
        }

        // Header: Episode N / Episode Title + Close X
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = headerPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!headerSubtitle.isNullOrBlank()) {
                    Text(
                        text = headerSubtitle,
                        fontSize = 13.5.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Close",
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Scrollable Sheet Content (Provider Dropdown, Smart Search, Search Settings, Releases)
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. PROVIDER Dropdown Selector
            item(key = "provider_selector") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "PROVIDER",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                        color = TextSecondary
                    )
                    Box(modifier = Modifier.fillMaxWidth()) {
                        val selectorLabel = activeProvider?.providerName
                            ?: if (providerPool.size > 1) "All Providers (${providerPool.size})"
                            else providerPool.firstOrNull()?.providerName ?: "All Providers"

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(InputBg)
                                .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                                .clickable { providerMenuExpanded = true }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = selectorLabel,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (providerMenuExpanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                                contentDescription = "Select provider",
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = providerMenuExpanded,
                            onDismissRequest = { providerMenuExpanded = false },
                            modifier = Modifier
                                .fillMaxWidth(0.90f)
                                .heightIn(max = 320.dp)
                                .background(Color(0xFF15151C))
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (selectedProviderId == null) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = null,
                                                    tint = TextPrimary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            } else {
                                                Spacer(modifier = Modifier.size(16.dp))
                                            }
                                            Text(
                                                text = "All Providers",
                                                color = TextPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = if (selectedProviderId == null) FontWeight.SemiBold else FontWeight.Normal
                                            )
                                        }
                                        Text(
                                            text = "${streams.size}",
                                            color = TextSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                },
                                onClick = {
                                    providerMenuExpanded = false
                                    onSelectProvider(null)
                                }
                            )

                            providerPool.forEach { provider ->
                                val isChosen = selectedProviderId == provider.providerId
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (isChosen) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Check,
                                                        contentDescription = null,
                                                        tint = TextPrimary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                } else {
                                                    Spacer(modifier = Modifier.size(16.dp))
                                                }
                                                Text(
                                                    text = provider.providerName,
                                                    color = TextPrimary,
                                                    fontSize = 14.sp,
                                                    fontWeight = if (isChosen) FontWeight.SemiBold else FontWeight.Normal,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            when {
                                                provider.isFetching -> CircularProgressIndicator(
                                                    modifier = Modifier.size(14.dp),
                                                    strokeWidth = 1.8.dp,
                                                    color = IndigoAccent
                                                )
                                                !provider.errorMessage.isNullOrBlank() && provider.streams.isEmpty() -> Text(
                                                    text = "Error",
                                                    color = ErrorRed,
                                                    fontSize = 11.5.sp
                                                )
                                                else -> Text(
                                                    text = "${provider.streams.size}",
                                                    color = if (provider.streams.isNotEmpty()) SeedGreen else TextMuted,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        providerMenuExpanded = false
                                        onSelectProvider(provider.providerId)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // 2. Smart Search Toggle Card
            item(key = "smart_search_card") {
                val smartSupportSubtitle = when {
                    activeProvider != null && !activeProvider.supportsSmartSearch ->
                        "Smart search is not supported by this provider"
                    activeProvider != null && activeProvider.smartSearchFilters.isNotEmpty() ->
                        "Filters: " + activeProvider.smartSearchFilters.joinToString(", ") { f ->
                            f.replaceFirstChar { it.uppercaseChar() }
                        }
                    activeProvider != null ->
                        "Supported by ${activeProvider.providerName}"
                    anyProviderSupportsSmart ->
                        "Uses smart search on providers that support it"
                    else ->
                        "Standard query search across active providers"
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardBg)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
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
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (canUseSmartSearch) TextPrimary else TextSecondary
                        )
                        Text(
                            text = smartSupportSubtitle,
                            fontSize = 12.sp,
                            color = TextSecondary,
                            lineHeight = 16.sp
                        )
                    }
                    Switch(
                        checked = queryOptions.smartSearch && canUseSmartSearch,
                        enabled = canUseSmartSearch,
                        onCheckedChange = { enabled ->
                            onUpdateQueryOptions({ it.copy(smartSearch = enabled) }, true)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = IndigoAccent,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = Color(0xFF282834),
                            disabledUncheckedTrackColor = Color(0xFF1F1F28),
                            disabledUncheckedThumbColor = TextMuted
                        )
                    )
                }
            }

            // 3. Direct Search Query Input (shown immediately when smart search is off/unsupported, matching Screenshots 1 & 2)
            if (!canUseSmartSearch || !queryOptions.smartSearch) {
                item(key = "direct_search_query") {
                    SearchQueryInputBox(
                        label = "Search query",
                        value = draftQuery,
                        placeholder = title.ifBlank { "Enter search query..." },
                        onValueChange = { draftQuery = it },
                        onSubmit = {
                            onUpdateQueryOptions({ it.copy(customQuery = draftQuery.trim()) }, true)
                        }
                    )
                }
            }

            // 4. Collapsible SEARCH SETTINGS Accordion (matching Screenshots 5, 6, 7)
            item(key = "search_settings_accordion") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardBg)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { searchSettingsExpanded = !searchSettingsExpanded }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "SEARCH SETTINGS",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                                color = TextSecondary
                            )
                            if (activeFilterCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(IndigoPillBg)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "$activeFilterCount active",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = IndigoPillText
                                    )
                                }
                            }
                        }
                        Icon(
                            imageVector = if (searchSettingsExpanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                            contentDescription = "Toggle search settings",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AnimatedVisibility(visible = searchSettingsExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            HorizontalDivider(color = BorderSubtle, thickness = 1.dp)

                            SettingToggleRow(
                                title = "Search across providers",
                                subtitle = "Query all active providers instead of only the selected one",
                                checked = queryOptions.searchAcrossProviders,
                                onCheckedChange = { across ->
                                    onUpdateQueryOptions(
                                        {
                                            it.copy(
                                                searchAcrossProviders = across,
                                                targetProviderId = if (across) null else (it.targetProviderId ?: providerPool.firstOrNull()?.providerId)
                                            )
                                        },
                                        true
                                    )
                                }
                            )

                            SearchQueryInputBox(
                                label = "Search query",
                                value = draftQuery,
                                placeholder = "Override query (optional)",
                                onValueChange = { draftQuery = it },
                                onSubmit = {
                                    onUpdateQueryOptions({ it.copy(customQuery = draftQuery.trim()) }, true)
                                }
                            )

                            SettingToggleRow(
                                title = "Search batches",
                                subtitle = "Show season batch packs when available",
                                checked = queryOptions.searchBatches,
                                onCheckedChange = { batches ->
                                    onUpdateQueryOptions({ it.copy(searchBatches = batches) }, true)
                                }
                            )

                            // Resolution Chips (`Any`, `2160p`, `1080p`, `720p`, `540p`, `480p`)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Resolution",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    RESOLUTION_OPTIONS.forEach { resOption ->
                                        val isAny = resOption == "Any"
                                        val selected = if (isAny) {
                                            queryOptions.resolution.isBlank() || queryOptions.resolution.equals("Any", true)
                                        } else {
                                            queryOptions.resolution.equals(resOption, true)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (selected) Color.White else InputBg)
                                                .border(
                                                    1.dp,
                                                    if (selected) Color.White else BorderSubtle,
                                                    RoundedCornerShape(8.dp)
                                                )
                                                .clickable {
                                                    val nextRes = if (isAny) "" else resOption
                                                    onUpdateQueryOptions({ it.copy(resolution = nextRes) }, true)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                        ) {
                                            Text(
                                                text = resOption,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (selected) Color.Black else TextPrimary
                                            )
                                        }
                                    }
                                }
                            }

                            SettingToggleRow(
                                title = "Best releases",
                                subtitle = "Filter for provider-marked best releases",
                                checked = queryOptions.bestReleases,
                                onCheckedChange = { best ->
                                    onUpdateQueryOptions({ it.copy(bestReleases = best) }, true)
                                }
                            )
                        }
                    }
                }
            }

            // 5. RELEASES Header + Refresh Button + Loading Indicator
            item(key = "releases_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "RELEASES",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                                color = TextSecondary
                            )
                            if (visibleStreams.isNotEmpty()) {
                                Text(
                                    text = "${visibleStreams.size}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = IndigoPillText
                                )
                            } else if (isResolving && totalCount > 0) {
                                Text(
                                    text = "$completedCount/$totalCount",
                                    fontSize = 11.5.sp,
                                    color = TextMuted
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !isResolving) {
                                    if (draftQuery.trim() != queryOptions.customQuery) {
                                        onUpdateQueryOptions({ it.copy(customQuery = draftQuery.trim()) }, true)
                                    } else {
                                        onRefresh()
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Refresh",
                                tint = if (isResolving) TextMuted else TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Refresh",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (isResolving) TextMuted else TextSecondary
                            )
                        }
                    }

                    if (isResolving) {
                        LinearProgressIndicator(
                            progress = {
                                if (totalCount > 0) (completedCount.toFloat() / totalCount.toFloat()).coerceIn(0.08f, 1f)
                                else 0.35f
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp)
                                .clip(CircleShape),
                            color = IndigoAccent,
                            trackColor = BorderSubtle
                        )
                    }
                }
            }

            // 6. Release / Server Cards OR Empty State
            if (visibleStreams.isEmpty()) {
                item(key = "empty_releases") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardBg)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                            .padding(horizontal = 20.dp, vertical = 34.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isResolving) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.2.dp,
                                    color = IndigoAccent
                                )
                                Text(
                                    text = "Fetching releases...",
                                    fontSize = 13.5.sp,
                                    color = TextSecondary
                                )
                            }
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "No releases found",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                                val detailMsg = activeProvider?.errorMessage
                                    ?: linkError
                                    ?: "Try switching providers, adjusting filters, or entering a custom query."
                                Text(
                                    text = detailMsg,
                                    fontSize = 12.5.sp,
                                    color = TextSecondary,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = visibleStreams,
                    key = { idx, s -> "${s.id}_$idx" }
                ) { _, source ->
                    val isSelected = selectedStreamId == source.id
                    AuthenticReleaseCard(
                        source = source,
                        selected = isSelected,
                        onClick = { onSelectStreamCard(source) },
                        onCopyClick = {
                            onCopyStream(source) { resolvedUrl ->
                                clipboard.setText(AnnotatedString(resolvedUrl))
                            }
                        },
                        onDownloadClick = if (onDownloadSource != null && !source.isTorrent) {
                            { onDownloadSource(source) }
                        } else null
                    )
                }
            }
        }

        // Sticky Bottom Action Bar: Close | Auto select now / Start selected
        HorizontalDivider(color = BorderSubtle, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SheetBg)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(0.38f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardBg)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Close",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
            }

            val canStart = visibleStreams.isNotEmpty() && !isResolvingSelectedPlay
            val primaryLabel = when {
                isResolvingSelectedPlay -> "Resolving..."
                selectedStream != null -> "Start selected"
                else -> "Auto select now"
            }
            Box(
                modifier = Modifier
                    .weight(0.62f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (canStart) Color.White else Color(0xFF2A2A35))
                    .clickable(enabled = canStart) {
                        onStartSelectedOrAuto(visibleStreams)
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isResolvingSelectedPlay) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = Color.Black
                        )
                    }
                    Text(
                        text = primaryLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (canStart) Color.Black else TextMuted
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuthenticReleaseCard(
    source: StreamSource,
    selected: Boolean,
    onClick: () -> Unit,
    onCopyClick: () -> Unit,
    onDownloadClick: (() -> Unit)?
) {
    val cardShape = RoundedCornerShape(12.dp)
    val primaryHeader = remember(source) {
        when {
            source.isBatch -> "Batch"
            (source.episodeNumber ?: 0) > 0 -> "Episode ${source.episodeNumber}"
            source.extractorName.isNotBlank() -> source.extractorName
            else -> source.providerName
        }
    }
    val showGroup = !source.releaseGroup.isNullOrBlank() &&
        !source.releaseGroup.equals(primaryHeader, ignoreCase = true)
    val resolutionText = source.qualityLabel.trim().takeIf {
        it.isNotBlank() && !it.equals("Auto", ignoreCase = true)
    }
    val relativeDate = remember(source.releaseDateIso) {
        formatRelativeReleaseDate(source.releaseDateIso)
    }
    val authenticTechTags = remember(source) {
        buildList {
            source.videoCodecTags.forEach { if (it.isNotBlank()) add(it) }
            source.audioTags.forEach { if (it.isNotBlank()) add(it) }
            source.languageTag?.takeIf { it.isNotBlank() }?.let { add(it) }
            source.subtitleTag?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.distinct()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(if (selected) CardSelectedBg else CardBg)
            .border(
                BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) BorderFocused else BorderSubtle
                ),
                cardShape
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Row 1: Primary Label + Verified Check + Release Group + Trailing Resolution Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = primaryHeader,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (source.isConfirmed) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = "Confirmed release",
                        tint = SeedGreen,
                        modifier = Modifier.size(15.dp)
                    )
                }
                if (source.isBestRelease) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(IndigoPillBg)
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "Best",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = IndigoPillText
                        )
                    }
                }
                if (showGroup) {
                    Text(
                        text = source.releaseGroup.orEmpty(),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (resolutionText != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF1E1E2A))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = resolutionText,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                }
            }
        }

        // Row 2: Authentic Raw Release Title / Filename (when present)
        val rawTitle = source.releaseTitle?.trim().orEmpty()
        if (rawTitle.isNotBlank() && !rawTitle.equals(primaryHeader, ignoreCase = true)) {
            Text(
                text = rawTitle,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = Color(0xFFC8C8D4),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Row 3: Authentic Metadata Strip (Seeders, File Size, Date, Provider Badge, Copy / Download)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val seedersValue = source.seeders
                if (seedersValue != null) {
                    val s = seedersValue
                    val seedColor = when {
                        s >= 10 -> SeedGreen
                        s >= 1 -> SeedAmber
                        else -> TextMuted
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(seedColor)
                        )
                        Text(
                            text = "$s",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = seedColor
                        )
                    }
                }
                val fileSizeText = source.fileSizeLabel
                if (!fileSizeText.isNullOrBlank()) {
                    Text(
                        text = fileSizeText,
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
                if (!relativeDate.isNullOrBlank()) {
                    Text(
                        text = relativeDate,
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xFF1A1A24))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = source.providerName,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(InputBg)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(7.dp))
                        .clickable { onCopyClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy link",
                        tint = TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                if (onDownloadClick != null) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(InputBg)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(7.dp))
                            .clickable { onDownloadClick() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = "Download stream",
                            tint = TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        // Row 4: Strictly Authentic Technical Tags (omitted completely when empty)
        if (authenticTechTags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                authenticTechTags.forEach { tag ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color(0xFF191922))
                            .border(1.dp, Color(0xFF2C2C38), RoundedCornerShape(5.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = tag,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchQueryInputBox(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = TextSecondary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(InputBg)
                .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = TextPrimary,
                    fontSize = 14.sp
                ),
                cursorBrush = SolidColor(IndigoAccent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = TextMuted,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    inner()
                }
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(IndigoPillBg)
                    .clickable { onSubmit() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = "Search",
                    tint = IndigoPillText,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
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
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = TextSecondary,
                lineHeight = 15.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = IndigoAccent,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = Color(0xFF282834)
            )
        )
    }
}

internal fun formatRelativeReleaseDate(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    val trimmed = iso.trim()
    val instant = runCatching { Instant.parse(trimmed) }.getOrNull() ?: return trimmed.take(10)
    val now = Instant.now()
    val diff = Duration.between(instant, now)
    val mins = diff.toMinutes()
    val hours = diff.toHours()
    val days = diff.toDays()
    return when {
        mins < 0 -> DateTimeFormatter.ofPattern("MMM d", Locale.US)
            .withZone(ZoneId.systemDefault())
            .format(instant)
        mins < 60 -> "${mins.coerceAtLeast(1)}m ago"
        hours < 24 -> "${hours}h ago"
        days < 14 -> "${days}d ago"
        else -> DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
            .withZone(ZoneId.systemDefault())
            .format(instant)
    }
}
