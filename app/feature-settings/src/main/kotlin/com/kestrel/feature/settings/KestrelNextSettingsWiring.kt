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
 * Unified destination router for the 4 new Kestrel Settings Folders on BOTH Phone and Android TV:
 * 1. Browse Repository (Auto GitHub discovery across CS3, Nuvio, Stremio, AnymeX, Legado, etc.)
 * 2. Home Servers (Jellyfin, Emby, Plex, Komga/Kavita, WebDAV)
 * 3. Integrations & Kestrel Auth (TMDB, AniList, Trakt, MAL, Simkl, OMDb, TVDB, Fanart.tv)
 * 4. AI Curator (Multi-AI Chat + Proactive Recommendations)
 *
 * Wired into `SettingsDestination` (phone hub section "Discover & Integrations" and settings search)
 * and the TV "Content" category; both render through `KestrelNextSettingsHost`.
 */
enum class KestrelNextSettingsFolder(
    val title: String,
    val subtitle: String,
    val icon: ImageVector
) {
    BROWSE_REPOSITORY(
        title = "Browse Repository",
        subtitle = "Auto-find & download CS3, Nuvio, Stremio, AnymeX & Legado repos from GitHub",
        icon = Icons.Outlined.Explore
    ),
    HOME_SERVERS(
        title = "Home Servers",
        subtitle = "Jellyfin, Emby, Plex, Komga/Kavita & WebDAV with LAN scan and TV Quick Connect",
        icon = Icons.Outlined.Dns
    ),
    INTEGRATIONS_AUTH(
        title = "Integrations & Auth",
        subtitle = "TMDB, AniList, Trakt, MAL, Simkl, OMDb & Fanart.tv metadata, trailers & rating sync",
        icon = Icons.Outlined.Sync
    ),
    AI_CURATOR(
        title = "AI Curator",
        subtitle = "Multi-AI chat for latest releases & proactive 'Maybe you'll like' notifications",
        icon = Icons.Outlined.AutoAwesome
    )
}

/** Settings back-stack destination that opens this folder. */
val KestrelNextSettingsFolder.destination: SettingsDestination
    get() = when (this) {
        KestrelNextSettingsFolder.BROWSE_REPOSITORY -> SettingsDestination.BROWSE_REPOSITORY
        KestrelNextSettingsFolder.HOME_SERVERS -> SettingsDestination.HOME_SERVERS
        KestrelNextSettingsFolder.INTEGRATIONS_AUTH -> SettingsDestination.INTEGRATIONS_AUTH
        KestrelNextSettingsFolder.AI_CURATOR -> SettingsDestination.AI_CURATOR
    }

/** Folder rendered for a settings destination, or null when the destination is not one of these folders. */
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
            HomeServersPage(isTv = isTv, onBack = onBack)
        KestrelNextSettingsFolder.INTEGRATIONS_AUTH ->
            IntegrationsAndAuthPage(isTv = isTv, onBack = onBack)
        KestrelNextSettingsFolder.AI_CURATOR ->
            AiCuratorPage(isTv = isTv, onBack = onBack, onOpenSearchForPick = onOpenSearchForPick)
    }
}
