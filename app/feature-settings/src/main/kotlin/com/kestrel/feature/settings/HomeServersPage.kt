// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.WifiFind
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import com.kestrel.domain.model.HomeServerConfig
import com.kestrel.domain.model.HomeServerType
import java.util.Locale

@Composable
fun HomeServersPage(
    isTv: Boolean,
    onBack: () -> Unit,
    onOpenSearchForPick: (String) -> Unit = {},
    viewModel: KestrelNextViewModel = hiltViewModel()
) = RepoThemeScopeHost { headerTextColor, headerSubtextColor ->
    val servers by viewModel.homeServers.collectAsState()
    val ui by viewModel.homeServerUi.collectAsState()
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()

    var showAddForm by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(servers.isEmpty()) }
    var selectedType by remember { mutableStateOf(HomeServerType.JELLYFIN) }
    var nameInput by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("http://192.168.1.100:8096") }
    var userInput by remember { mutableStateOf("") }
    var passInput by remember { mutableStateOf("") }
    var useTokenDirectly by remember { mutableStateOf(false) }

    // Live Home Server Library Preview View
    val browsing = ui.browsingServer
    if (browsing != null) {
        WithoutPlatformOverscroll {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                flingBehavior = rememberKestrelFling(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = navClearance + 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "srv_lib_header") {
                    KestrelSubPageHeader(
                        title = browsing.name,
                        subtitle = "${browsing.type.displayName} • ${ui.serverItems.size} item(s) loaded",
                        headerTextColor = headerTextColor,
                        headerSubtextColor = headerSubtextColor,
                        onBack = viewModel::closeHomeServerLibrary,
                        trailingActions = { HomeServerBrandLogo(browsing.type, size = 38.dp) }
                    )
                }
                if (ui.isBrowsingServer) {
                    item(key = "srv_lib_loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = colors.accent)
                        }
                    }
                } else if (ui.serverItems.isEmpty()) {
                    item(key = "srv_lib_empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp)
                                .padding(20.dp)
                        ) {
                            Text("No media items returned from ${browsing.name}", fontWeight = FontWeight.Bold, color = colors.textPrimary)
                            Text("Make sure at least one library is toggled on and the server is reachable on Wi-Fi.", fontSize = 12.5.sp, color = colors.textSecondary)
                        }
                    }
                } else {
                    items(ui.serverItems, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .kestrelSettingsGlass(tokens = liquid, cornerRadius = 18.dp, elevated = true)
                                .clickable { onOpenSearchForPick(item.title) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(50.dp)
                                    .height(70.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surfaceHigh),
                                contentAlignment = Alignment.Center
                            ) {
                                val req = rememberKestrelImageRequest(item.posterUrl, emptyMap(), 100, 140)
                                if (req != null) {
                                    AsyncImage(model = req, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                } else {
                                    Text(item.title.take(1).uppercase(Locale.US), fontWeight = FontWeight.Bold, color = colors.accent)
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(item.title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(item.year?.toString() ?: item.type.name, fontSize = 12.sp, color = colors.textSecondary)
                            }
                            KestrelGlassPillButton(
                                label = "Play",
                                icon = Icons.Outlined.Search,
                                filled = true,
                                onClick = { onOpenSearchForPick(item.title) }
                            )
                        }
                    }
                }
            }
        }
        return@RepoThemeScopeHost
    }

    val totalLibraries = remember(servers) { servers.sumOf { it.libraries.size } }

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
            item(key = "hs_header") {
                KestrelSubPageHeader(
                    title = "Home Servers",
                    subtitle = "Stream directly from Jellyfin, Emby, Plex, Komga, Kavita & WebDAV",
                    headerTextColor = headerTextColor,
                    headerSubtextColor = headerSubtextColor,
                    onBack = onBack,
                    trailingActions = {
                        KestrelOrbIconButton(
                            icon = Icons.Outlined.HelpOutline,
                            contentDescription = "Setup Guide",
                            tint = if (showGuide) colors.accent else colors.textPrimary,
                            onClick = { showGuide = !showGuide }
                        )
                    }
                )
            }

            item(key = "hs_stats") {
                KestrelStatsSplitCard(
                    leftIcon = Icons.Outlined.Dns,
                    leftValue = servers.size.toString(),
                    leftLabel = "Home Servers",
                    leftTint = colors.accent,
                    rightIcon = Icons.Outlined.VideoLibrary,
                    rightValue = totalLibraries.toString(),
                    rightLabel = "Synced Libraries",
                    rightTint = Color(0xFF4ADE80)
                )
            }

            // Action Glass Pills matching Kestrel Installs
            item(key = "hs_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KestrelGlassPillButton(
                        label = "Scan LAN",
                        icon = Icons.Outlined.WifiFind,
                        busy = ui.isScanningLan,
                        onClick = viewModel::scanLanHomeServers,
                        modifier = Modifier.weight(1f)
                    )
                    KestrelGlassPillButton(
                        label = if (showAddForm) "Hide Form" else "Add Server",
                        icon = Icons.Outlined.Add,
                        filled = true,
                        onClick = { showAddForm = !showAddForm },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (!ui.notice.isNullOrBlank()) {
                item(key = "hs_notice") { KestrelBannerAlert(ui.notice!!, isError = false, onDismiss = viewModel::clearHomeServerBanner) }
            }
            if (!ui.error.isNullOrBlank()) {
                item(key = "hs_error") { KestrelBannerAlert(ui.error!!, isError = true, onDismiss = viewModel::clearHomeServerBanner) }
            }

            // Interactive Home Server Setup Guide
            if (showGuide) {
                item(key = "hs_guide") {
                    KestrelSetupGuideCard(
                        title = "Home Server Setup Guide (${selectedType.displayName})",
                        steps = homeServerGuideSteps(selectedType)
                    )
                }
            }

            // Discovered LAN Servers
            if (ui.discoveredLan.isNotEmpty()) {
                item(key = "hs_lan") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 18.dp)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Found on Local Wi-Fi", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                        ui.discoveredLan.forEach { lan ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surface)
                                    .clickable {
                                        selectedType = lan.type
                                        nameInput = lan.name
                                        urlInput = lan.address
                                        showAddForm = true
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                HomeServerBrandLogo(lan.type, size = 38.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(lan.name, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                                    Text(lan.address, fontSize = 12.sp, color = colors.textSecondary)
                                }
                                Text("Use >", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = colors.accent)
                            }
                        }
                    }
                }
            }

            // Add Home Server Form
            if (showAddForm) {
                item(key = "hs_add_form") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, elevated = true)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Connect New Home Server", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(HomeServerType.entries, key = { it.name }) { type ->
                                KestrelGlassChip(
                                    label = "${type.displayName} (:${type.defaultPort})",
                                    selected = selectedType == type,
                                    onClick = {
                                        selectedType = type
                                        urlInput = "http://192.168.1.100:${type.defaultPort}"
                                    }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it },
                            label = { Text("Display Name (e.g. Living Room Jellyfin)") },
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
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            label = { Text("Server Address (http://IP:${selectedType.defaultPort} or https://domain)") },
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
                        if (selectedType != HomeServerType.PLEX) {
                            OutlinedTextField(
                                value = userInput,
                                onValueChange = { userInput = it },
                                label = { Text("Username") },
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
                        }
                        OutlinedTextField(
                            value = passInput,
                            onValueChange = { passInput = it },
                            label = {
                                Text(
                                    if (selectedType == HomeServerType.PLEX || useTokenDirectly) "API Key / X-Plex-Token"
                                    else "Password"
                                )
                            },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = colors.borderSubtle,
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary
                            )
                        )
                        if (selectedType == HomeServerType.JELLYFIN || selectedType == HomeServerType.EMBY) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Use API Key instead of password", fontSize = 13.sp, color = colors.textPrimary)
                                Switch(checked = useTokenDirectly, onCheckedChange = { useTokenDirectly = it })
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            KestrelGlassPillButton(
                                label = "Connect Server",
                                filled = true,
                                busy = ui.isConnecting,
                                onClick = {
                                    viewModel.addHomeServer(nameInput, selectedType, urlInput, userInput, passInput, useTokenDirectly)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            if (selectedType == HomeServerType.JELLYFIN || selectedType == HomeServerType.PLEX) {
                                KestrelGlassPillButton(
                                    label = "Quick Connect",
                                    icon = Icons.Outlined.Tv,
                                    onClick = { viewModel.startQuickConnect(selectedType, urlInput) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // Connected Home Server Cards
            items(servers, key = { it.id }) { srv ->
                HomeServerGlassCard(
                    server = srv,
                    onBrowseLibrary = { viewModel.openHomeServerLibrary(srv) },
                    onToggleEnabled = { viewModel.toggleServer(srv.id, it) },
                    onToggleLibrary = { libId, enabled -> viewModel.toggleServerLibrary(srv.id, libId, enabled) },
                    onToggleDirectPlay = { dp -> viewModel.updateServerPlayback(srv.id, dp, srv.maxBitrateMbps) },
                    onDelete = { viewModel.removeServer(srv.id) }
                )
            }
        }
    }

    val qc = ui.activeQuickConnect
    if (qc != null) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = colors.surfaceLow,
            title = { Text("TV Quick Connect", color = colors.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Approve this code inside your ${selectedType.displayName} Dashboard -> Quick Connect:", color = colors.textSecondary, fontSize = 13.sp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.accentDim)
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(qc.code, fontSize = 28.sp, fontWeight = FontWeight.Black, color = colors.accent, letterSpacing = 4.sp)
                    }
                }
            },
            confirmButton = {
                KestrelGlassPillButton(
                    label = "Complete Pairing",
                    filled = true,
                    busy = ui.isConnecting,
                    onClick = { viewModel.completeQuickConnect(nameInput, selectedType, urlInput) }
                )
            }
        )
    }
}

@Composable
private fun HomeServerGlassCard(
    server: HomeServerConfig,
    onBrowseLibrary: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleLibrary: (String, Boolean) -> Unit,
    onToggleDirectPlay: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, elevated = true)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HomeServerBrandLogo(server.type, size = 48.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(server.name, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                Text(
                    text = "${server.type.displayName} • ${server.baseUrl}",
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (server.isReachable) "Online (${server.lastLatencyMs ?: 12}ms) • ${server.libraries.size} libraries" else "Offline",
                    fontSize = 11.5.sp,
                    color = if (server.isReachable) Color(0xFF4ADE80) else Color(0xFFEF4444)
                )
            }
            Switch(checked = server.isEnabled, onCheckedChange = onToggleEnabled)
        }

        if (server.libraries.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(server.libraries, key = { it.id }) { lib ->
                    KestrelGlassChip(
                        label = lib.name,
                        selected = lib.isEnabled,
                        onClick = { onToggleLibrary(lib.id, !lib.isEnabled) }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            KestrelGlassPillButton(
                label = "Browse Library",
                icon = Icons.Outlined.Explore,
                filled = true,
                onClick = onBrowseLibrary,
                modifier = Modifier.weight(1f)
            )
            KestrelGlassPillButton(
                label = if (server.preferDirectPlay) "Direct Play" else "HLS",
                onClick = { onToggleDirectPlay(!server.preferDirectPlay) }
            )
            KestrelOrbIconButton(
                icon = Icons.Outlined.DeleteOutline,
                contentDescription = "Remove Server",
                tint = Color(0xFFEF4444),
                onClick = onDelete
            )
        }
    }
}

private fun homeServerGuideSteps(type: HomeServerType): List<String> = when (type) {
    HomeServerType.JELLYFIN -> listOf(
        "Make sure your phone/TV and your Jellyfin PC/NAS are on the same Wi-Fi (or use your public https:// domain).",
        "Tap 'Scan LAN' above to auto-detect Jellyfin, OR enter http://YOUR-PC-IP:8096.",
        "Sign in with your Jellyfin Username & Password, OR tap 'Quick Connect' and approve the 6-digit code in Jellyfin Dashboard -> General -> Quick Connect.",
        "Once connected, tap 'Browse Library' to stream Movies, Series & Anime with Direct Play or HLS!"
    )
    HomeServerType.EMBY -> listOf(
        "Enter your Emby Server URL (default port :8096, e.g. http://192.168.1.100:8096).",
        "Sign in with your Emby Username & Password, or enable 'Use API Key' and paste a key from Emby Dashboard -> Advanced -> API Keys.",
        "Toggle which libraries to show in Kestrel Home & Search."
    )
    HomeServerType.PLEX -> listOf(
        "Enter your Plex Media Server URL (default port :32400, e.g. http://192.168.1.100:32400).",
        "Tap 'Quick Connect' to pair with a 4-character Plex PIN on plex.tv/link, OR paste your X-Plex-Token.",
        "Once paired, all Movies, TV Shows & Anime libraries appear automatically."
    )
    HomeServerType.KOMGA_KAVITA -> listOf(
        "Enter your Komga (:25600) or Kavita (:5000) server URL (e.g. http://192.168.1.100:25600).",
        "Sign in with your username/email & password (or paste your OPDS/API key) to read your self-hosted Manga, Comics & Novels inside Kestrel."
    )
    HomeServerType.WEBDAV -> listOf(
        "Enter your WebDAV folder URL (e.g. http://192.168.1.100:8080/media or Nextcloud WebDAV URL).",
        "Enter your WebDAV username and password to stream video files directly."
    )
}
