// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.WithoutPlatformOverscroll
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.kestrelSettingsGlass
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.IntegrationAccount
import com.kestrel.domain.model.IntegrationCatalogItem
import com.kestrel.domain.model.IntegrationLibraryStatus
import com.kestrel.domain.model.IntegrationService
import java.util.Locale

@Composable
fun IntegrationsAndAuthPage(
    isTv: Boolean,
    onBack: () -> Unit,
    onOpenSearchForPick: (String) -> Unit = {},
    viewModel: KestrelNextViewModel = hiltViewModel()
) = RepoThemeScopeHost { headerTextColor, headerSubtextColor ->
    val accounts by viewModel.integrationAccounts.collectAsState()
    val ratings by viewModel.userRatings.collectAsState()
    val ui by viewModel.integrationsUi.collectAsState()
    val context = LocalContext.current
    val colors = KestrelTheme.colors
    val navClearance = kestrelNavClearance()
    var expandedService by remember { mutableStateOf<IntegrationService?>(null) }

    // Auto-launch browser OAuth when ViewModel prepares a redirect URL (just like CloudStream!)
    LaunchedEffect(ui.pendingOAuthUrl) {
        val url = ui.pendingOAuthUrl ?: return@LaunchedEffect
        openExternalUrl(context, url)
        viewModel.consumePendingOAuthUrl()
    }

    // Live Connected Catalog & Synced Library View
    val browsingService = ui.browsingService
    if (browsingService != null) {
        ConnectedIntegrationCatalogView(
            service = browsingService,
            selectedStatus = ui.selectedLibraryStatus,
            items = ui.catalogItems,
            isLoading = ui.isLoadingCatalog,
            notice = ui.notice,
            error = ui.error,
            headerTextColor = headerTextColor,
            headerSubtextColor = headerSubtextColor,
            onDismissBanner = viewModel::clearIntegrationsBanner,
            onBack = viewModel::closeIntegrationCatalog,
            onSelectStatus = { status -> viewModel.openIntegrationCatalog(browsingService, status) },
            onOpenInSearch = onOpenSearchForPick,
            onRateItem = { item, score -> viewModel.rateCatalogItemAndSync(item, score) }
        )
        return@RepoThemeScopeHost
    }

    val connectedCount = remember(accounts) { accounts.count { it.isConnected } }

    WithoutPlatformOverscroll {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            flingBehavior = rememberKestrelFling(),
            contentPadding = PaddingValues(
                start = if (isTv) 32.dp else 16.dp,
                end = if (isTv) 32.dp else 16.dp,
                bottom = navClearance + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "int_header") {
                KestrelSubPageHeader(
                    title = "Integrations & Auth",
                    subtitle = "Connect AniList, TMDB, Trakt, MAL, Simkl & OMDb for synced libraries, trailers & ratings",
                    headerTextColor = headerTextColor,
                    headerSubtextColor = headerSubtextColor,
                    onBack = onBack
                )
            }

            item(key = "int_stats") {
                KestrelStatsSplitCard(
                    leftIcon = Icons.Outlined.Sync,
                    leftValue = "$connectedCount/${accounts.size}",
                    leftLabel = "Connected Sites",
                    leftTint = colors.accent,
                    rightIcon = Icons.Outlined.Star,
                    rightValue = ratings.size.toString(),
                    rightLabel = "Synced Ratings",
                    rightTint = Color(0xFFFBBF24)
                )
            }

            if (!ui.notice.isNullOrBlank()) {
                item(key = "int_notice") {
                    KestrelBannerAlert(ui.notice!!, isError = false, onDismiss = viewModel::clearIntegrationsBanner)
                }
            }
            if (!ui.error.isNullOrBlank()) {
                item(key = "int_error") {
                    KestrelBannerAlert(ui.error!!, isError = true, onDismiss = viewModel::clearIntegrationsBanner)
                }
            }

            // Quick Connected Catalog Launcher Bar (when any catalog-capable service is connected!)
            val connectedCatalogAccounts = accounts.filter { it.isConnected && it.service.supportsCatalog }
            if (connectedCatalogAccounts.isNotEmpty()) {
                item(key = "int_quick_catalogs") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Browse Synced Libraries & Catalogs",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = headerTextColor,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(connectedCatalogAccounts, key = { "cat_${it.service.name}" }) { acc ->
                                KestrelGlassPillButton(
                                    label = "${acc.service.displayName} Library",
                                    icon = Icons.Outlined.Explore,
                                    filled = true,
                                    onClick = { viewModel.openIntegrationCatalog(acc.service, IntegrationLibraryStatus.WATCHING) }
                                )
                            }
                        }
                    }
                }
            }

            items(accounts, key = { "svc_${it.service.name}" }) { account ->
                val isExpanded = expandedService == account.service
                IntegrationServiceGlassCard(
                    account = account,
                    isExpanded = isExpanded,
                    isBusy = ui.isBusy,
                    onToggleExpand = { expandedService = if (isExpanded) null else account.service },
                    onLaunchBrowserAuth = { clientId -> viewModel.launchBrowserOAuth(account.service, clientId) },
                    onSaveCredentials = { key, token, user -> viewModel.saveIntegrationCredentials(account.service, key, token, user) },
                    onStartDeviceAuth = { viewModel.startIntegrationDeviceAuth(account.service) },
                    onBrowseCatalog = { viewModel.openIntegrationCatalog(account.service, IntegrationLibraryStatus.WATCHING) },
                    onOpenPortal = { openExternalUrl(context, account.service.developerPortalUrl) },
                    onCopyRedirect = { uri -> copyToClipboard(context, "Redirect URI", uri) },
                    onDisconnect = { viewModel.disconnectIntegration(account.service) },
                    onUpdateToggles = { syncRate, syncWatch, meta, trail ->
                        viewModel.updateIntegrationToggles(account.service, syncRate, syncWatch, meta, trail)
                    }
                )
            }
        }
    }

    // TV / PIN Device Auth Modal (Trakt & Simkl)
    val deviceAuth = ui.activeDeviceAuth
    if (deviceAuth != null) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = colors.surfaceLow,
            title = { Text("${deviceAuth.service.displayName} Device Pairing", color = colors.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("1. Open ${deviceAuth.verificationUrl} on your phone or browser.", fontSize = 13.sp, color = colors.textSecondary)
                    Text("2. Enter this code:", fontSize = 13.sp, color = colors.textSecondary)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.accentDim)
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(deviceAuth.userCode, fontSize = 26.sp, fontWeight = FontWeight.Black, color = colors.accent, letterSpacing = 3.sp)
                    }
                    KestrelGlassPillButton(
                        label = "Open Activation Page",
                        icon = Icons.AutoMirrored.Outlined.OpenInNew,
                        onClick = { openExternalUrl(context, deviceAuth.verificationUrl) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                KestrelGlassPillButton(
                    label = "I Approved It",
                    filled = true,
                    busy = ui.isBusy,
                    onClick = { viewModel.confirmIntegrationDeviceAuth() }
                )
            }
        )
    }
}

@Composable
private fun IntegrationServiceGlassCard(
    account: IntegrationAccount,
    isExpanded: Boolean,
    isBusy: Boolean,
    onToggleExpand: () -> Unit,
    onLaunchBrowserAuth: (String) -> Unit,
    onSaveCredentials: (String, String, String) -> Unit,
    onStartDeviceAuth: () -> Unit,
    onBrowseCatalog: () -> Unit,
    onOpenPortal: () -> Unit,
    onCopyRedirect: (String) -> Unit,
    onDisconnect: () -> Unit,
    onUpdateToggles: (Boolean, Boolean, Boolean, Boolean) -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    var apiKey by remember(account.apiKey) { mutableStateOf(account.apiKey) }
    var accessToken by remember(account.accessToken) { mutableStateOf(account.accessToken) }
    var showGuide by remember { mutableStateOf(!account.isConnected) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, elevated = true)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Official Brand Logo or Connected User Avatar Overlay
            Box(contentAlignment = Alignment.BottomEnd) {
                IntegrationBrandLogo(service = account.service, size = 48.dp)
                if (account.isConnected && !account.avatarUrl.isNullOrBlank()) {
                    val req = rememberKestrelImageRequest(account.avatarUrl, emptyMap(), 48, 48)
                    if (req != null) {
                        AsyncImage(
                            model = req,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, colors.surfaceLow, CircleShape)
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = account.service.displayName,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Text(
                    text = buildString {
                        append(if (account.isConnected) "Connected • ${account.username}" else "Not Connected")
                        if (account.service.supportsCatalog) append(" • Catalog")
                        if (account.service.supportsRatingSync) append(" • Ratings")
                    },
                    fontSize = 12.sp,
                    color = if (account.isConnected) Color(0xFF4ADE80) else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            KestrelGlassPillButton(
                label = if (isExpanded) "Close" else if (account.isConnected) "Manage" else "Connect",
                accentTint = if (account.isConnected && !isExpanded) Color(0xFF4ADE80) else null,
                onClick = onToggleExpand
            )
        }

        // Quick Catalog button visible right on connected cards!
        if (account.isConnected && account.service.supportsCatalog && !isExpanded) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KestrelGlassPillButton(
                    label = "Open ${account.service.displayName} Catalog & Lists",
                    icon = Icons.Outlined.Explore,
                    filled = true,
                    onClick = onBrowseCatalog,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (isExpanded) {
            // Interactive Step-by-Step User Setup Guide with Direct Portal Link + Copy Redirect URI
            KestrelSetupGuideCard(
                title = "How to connect ${account.service.displayName} (Step-by-Step)",
                steps = account.service.setupSteps,
                portalUrl = account.service.developerPortalUrl,
                portalButtonLabel = "Open ${account.service.displayName} Developer / API Page",
                redirectUri = account.service.redirectUri.takeIf { it.isNotBlank() },
                onOpenUrl = { onOpenPortal() },
                onCopyRedirect = onCopyRedirect
            )

            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = {
                    Text(
                        if (account.service.supportsBrowserOAuth && account.service != IntegrationService.TMDB)
                            "Client ID (from Developer Portal)"
                        else
                            "API Key (v3 / Personal Key)"
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.borderSubtle,
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary
                )
            )

            if (account.service.supportsBrowserOAuth) {
                KestrelGlassPillButton(
                    label = "Authorize ${account.service.displayName} in Browser (Auto-Connect)",
                    icon = Icons.Outlined.Link,
                    filled = true,
                    busy = isBusy,
                    onClick = { onLaunchBrowserAuth(apiKey) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = accessToken,
                onValueChange = { accessToken = it },
                label = { Text("OAuth Access Token (optional / auto-filled after browser login)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.borderSubtle,
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KestrelGlassPillButton(
                    label = "Save Key",
                    icon = Icons.Outlined.Key,
                    busy = isBusy,
                    filled = !account.service.supportsBrowserOAuth,
                    onClick = { onSaveCredentials(apiKey, accessToken, account.username) },
                    modifier = Modifier.weight(1f)
                )
                if (account.service.supportsDeviceAuth) {
                    KestrelGlassPillButton(
                        label = "TV Device Code",
                        icon = Icons.Outlined.Tv,
                        onClick = onStartDeviceAuth,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (account.isConnected) {
                if (account.service.supportsCatalog) {
                    KestrelGlassPillButton(
                        label = "Browse ${account.service.displayName} Catalog & Lists",
                        icon = Icons.Outlined.Explore,
                        filled = true,
                        onClick = onBrowseCatalog,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto-sync my Kestrel ratings", fontSize = 13.sp, color = colors.textPrimary)
                    Switch(
                        checked = account.autoSyncRatings,
                        onCheckedChange = { onUpdateToggles(it, account.autoSyncWatchHistory, account.useForMetadata, account.useForTrailers) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Fetch official metadata & trailers", fontSize = 13.sp, color = colors.textPrimary)
                    Switch(
                        checked = account.useForTrailers,
                        onCheckedChange = { onUpdateToggles(account.autoSyncRatings, account.autoSyncWatchHistory, it, it) }
                    )
                }
                KestrelGlassPillButton(
                    label = "Disconnect ${account.service.displayName}",
                    accentTint = Color(0xFFEF4444),
                    onClick = onDisconnect,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * LIVE Connected Integration Catalog & Synced Library Viewer (like CloudStream's AniList Library tab!).
 */
@Composable
private fun ConnectedIntegrationCatalogView(
    service: IntegrationService,
    selectedStatus: IntegrationLibraryStatus,
    items: List<IntegrationCatalogItem>,
    isLoading: Boolean,
    notice: String?,
    error: String?,
    headerTextColor: Color,
    headerSubtextColor: Color,
    onDismissBanner: () -> Unit,
    onBack: () -> Unit,
    onSelectStatus: (IntegrationLibraryStatus) -> Unit,
    onOpenInSearch: (String) -> Unit,
    onRateItem: (IntegrationCatalogItem, Float) -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()
    var ratingTarget by remember { mutableStateOf<IntegrationCatalogItem?>(null) }
    var ratingSlider by remember { mutableFloatStateOf(8.5f) }

    WithoutPlatformOverscroll {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            flingBehavior = rememberKestrelFling(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = navClearance + 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "cat_header") {
                KestrelSubPageHeader(
                    title = "${service.displayName} Catalog",
                    subtitle = "Your synced library lists, trending titles & 1-tap rating sync",
                    headerTextColor = headerTextColor,
                    headerSubtextColor = headerSubtextColor,
                    onBack = onBack,
                    trailingActions = {
                        IntegrationBrandLogo(service = service, size = 38.dp)
                    }
                )
            }

            item(key = "cat_tabs") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(IntegrationLibraryStatus.entries, key = { it.name }) { status ->
                        KestrelGlassChip(
                            label = status.label,
                            selected = selectedStatus == status,
                            onClick = { onSelectStatus(status) }
                        )
                    }
                }
            }

            if (!notice.isNullOrBlank()) {
                item(key = "cat_notice") { KestrelBannerAlert(notice, isError = false, onDismiss = onDismissBanner) }
            }
            if (!error.isNullOrBlank()) {
                item(key = "cat_error") { KestrelBannerAlert(error, isError = true, onDismiss = onDismissBanner) }
            }

            if (isLoading) {
                item(key = "cat_loading") {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp)
                    }
                }
            } else if (items.isEmpty()) {
                item(key = "cat_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("No titles in ${selectedStatus.label}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                        Text("Try switching to the Trending tab or add shows to your ${service.displayName} account.", fontSize = 12.5.sp, color = colors.textSecondary)
                        KestrelGlassPillButton(
                            label = "Browse Trending",
                            filled = true,
                            onClick = { onSelectStatus(IntegrationLibraryStatus.TRENDING) }
                        )
                    }
                }
            } else {
                items(items, key = { it.id }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 18.dp, elevated = true)
                            .clickable { onOpenInSearch(item.title) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(54.dp)
                                .height(76.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            val req = rememberKestrelImageRequest(item.posterUrl, emptyMap(), 120, 170)
                            if (req != null) {
                                AsyncImage(
                                    model = req,
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(item.title.take(1).uppercase(Locale.US), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.accent)
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = item.title,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOfNotNull(
                                    item.year?.toString(),
                                    item.scoreText,
                                    item.progressText
                                ).joinToString(" • ").ifBlank { item.mediaType.name },
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                KestrelGlassPillButton(
                                    label = "Watch",
                                    icon = Icons.Outlined.Search,
                                    filled = true,
                                    onClick = { onOpenInSearch(item.title) }
                                )
                                if (service.supportsRatingSync) {
                                    KestrelGlassPillButton(
                                        label = "Rate",
                                        icon = Icons.Outlined.Star,
                                        accentTint = Color(0xFFFBBF24),
                                        onClick = { ratingTarget = item }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val target = ratingTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { ratingTarget = null },
            containerColor = colors.surfaceLow,
            title = { Text("Rate & Auto-Sync", color = colors.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(target.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                    Text("Score: ${String.format("%.1f", ratingSlider)} / 10", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFBBF24))
                    Slider(
                        value = ratingSlider,
                        onValueChange = { ratingSlider = (it * 2).toInt() / 2f },
                        valueRange = 1f..10f,
                        steps = 17
                    )
                    Text("Auto-syncs to all connected accounts with Rating Sync enabled.", fontSize = 11.5.sp, color = colors.textSecondary)
                }
            },
            confirmButton = {
                KestrelGlassPillButton(
                    label = "Sync Rating",
                    filled = true,
                    onClick = {
                        onRateItem(target, ratingSlider)
                        ratingTarget = null
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { ratingTarget = null }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}
