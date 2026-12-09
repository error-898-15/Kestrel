// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Unified destination router for the 4 Kestrel Settings Folders on BOTH Phone and Android TV:
 * 1. Browse Repository (Auto-discovered CS3, Nuvio, Stremio, Sora, AnymeX, Legado & community repos)
 * 2. Home Servers (Jellyfin, Emby, Plex, Komga/Kavita & WebDAV with LAN scan, Quick Connect & Guide)
 * 3. Integrations & Auth (AniList, TMDB, Trakt, MAL, Simkl, OMDb, TVDB, Fanart.tv, MDBList + Live Catalogs)
 * 4. AI Curator (Multi-AI Chat + Proactive "Maybe you'll like" Recommendations)
 */
enum class KestrelNextSettingsFolder(
    val title: String,
    val subtitle: String,
    val icon: ImageVector
) {
    BROWSE_REPOSITORY(
        title = "Browse Repository",
        subtitle = "Auto-find & download CS3, Nuvio, Stremio, Sora, AnymeX & Legado repos",
        icon = Icons.Outlined.Explore
    ),
    HOME_SERVERS(
        title = "Home Servers",
        subtitle = "Jellyfin, Emby, Plex, Komga/Kavita & WebDAV with LAN scan & setup guide",
        icon = Icons.Outlined.Dns
    ),
    INTEGRATIONS_AUTH(
        title = "Integrations & Auth",
        subtitle = "AniList, TMDB, Trakt, MAL, Simkl & OMDb browser OAuth, catalogs & rating sync",
        icon = Icons.Outlined.Sync
    ),
    AI_CURATOR(
        title = "AI Curator",
        subtitle = "Multi-AI chat for latest releases & proactive 'Maybe you'll like' picks",
        icon = Icons.Outlined.AutoAwesome
    )
}

val KestrelNextSettingsFolder.destination: SettingsDestination
    get() = when (this) {
        KestrelNextSettingsFolder.BROWSE_REPOSITORY -> SettingsDestination.BROWSE_REPOSITORY
        KestrelNextSettingsFolder.HOME_SERVERS -> SettingsDestination.HOME_SERVERS
        KestrelNextSettingsFolder.INTEGRATIONS_AUTH -> SettingsDestination.INTEGRATIONS_AUTH
        KestrelNextSettingsFolder.AI_CURATOR -> SettingsDestination.AI_CURATOR
    }

fun SettingsDestination.toKestrelNextFolder(): KestrelNextSettingsFolder? =
    KestrelNextSettingsFolder.entries.firstOrNull { it.destination == this }

@Composable
fun KestrelNextSettingsHost(
    folder: KestrelNextSettingsFolder,
    isTv: Boolean,
    onBack: () -> Unit,
    onOpenSearchForPick: (String) -> Unit
) {
    when (folder) {
        KestrelNextSettingsFolder.BROWSE_REPOSITORY ->
            BrowseRepositoryPage(isTv = isTv, onBack = onBack)
        KestrelNextSettingsFolder.HOME_SERVERS ->
            HomeServersPage(isTv = isTv, onBack = onBack, onOpenSearchForPick = onOpenSearchForPick)
        KestrelNextSettingsFolder.INTEGRATIONS_AUTH ->
            IntegrationsAndAuthPage(isTv = isTv, onBack = onBack, onOpenSearchForPick = onOpenSearchForPick)
        KestrelNextSettingsFolder.AI_CURATOR ->
            AiCuratorPage(isTv = isTv, onBack = onBack, onOpenSearchForPick = onOpenSearchForPick)
    }
}
