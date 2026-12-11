// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class RepoEcosystemCategory(val label: String, val badge: String) {
    ALL("All Ecosystems", "ALL"),
    CLOUDSTREAM("Cloudstream", "CS3"),
    ECHO("Echo", "ECHO"),
    SEANIME("Seanime", "SEANIME"),
    MANGA_ANIYOMI("Aniyomi / Mihon", "ANIYOMI"),
    SUWATTE("Suwatte", "SUWATTE"),
    PAPERBACK("Paperback", "PAPERBACK"),
    AIDOKU("Aidoku", "AIDOKU"),
    LNREADER("LNReader", "LNREADER"),
    IREADER("IReader", "IREADER"),
    NUVIO("Nuvio", "NUVIO"),
    STREMIO("Stremio", "STREMIO"),
    SORA("Sora (AnymeX)", "SORA"),
    ANYMEX("AnymeX / Kegareta", "ANYMEX"),
    LEGADO("Legado Novels", "LEGADO"),
    VEGA("Vega", "VEGA"),
    ZANGETSU("Zangetsu", "ZANGETSU"),
    SKYSTREAM("SkyStream", "SKY"),
    HIKARI("Hikari", "HIKARI")
}

@Serializable
enum class RepoDiscoveryOrigin(val label: String) {
    CURATED("Curated"),
    COMMUNITY("Community"),
    DISCOVERED("Discovered")
}

@Serializable
data class DiscoveredGitHubRepo(
    val id: String,
    val fullName: String,
    val displayName: String,
    val owner: String,
    val description: String = "",
    val htmlUrl: String,
    val manifestUrl: String,
    val ecosystem: RepoEcosystemCategory,
    val stars: Int = 0,
    val updatedAtIso: String = "",
    val language: String = "",
    val topics: List<String> = emptyList(),
    val isAdded: Boolean = false,
    val addedRepoId: String? = null,
    val isCurated: Boolean = false,
    val estimatedProviderCount: Int? = null,
    val iconUrl: String? = null,
    val origin: RepoDiscoveryOrigin = if (isCurated) RepoDiscoveryOrigin.CURATED else RepoDiscoveryOrigin.DISCOVERED
)

@Serializable
data class DiscoveredProviderPreview(
    val id: String,
    val name: String,
    val language: String = "en",
    val version: String = "1",
    val description: String = "",
    val iconUrl: String? = null,
    val types: List<String> = emptyList(),
    val isInstalled: Boolean = false,
    val pluginId: String? = null,
    val isMangaOrNovel: Boolean = false,
    val downloadUrl: String = ""
)
