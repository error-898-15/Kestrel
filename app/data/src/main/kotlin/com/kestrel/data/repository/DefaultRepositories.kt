// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

/**
 * Default pre-configured video & anime repositories loaded into Kestrel Installs:
 * - AnymeX Model 1 (Sora Modules — 176 live community sources)
 * - AnymeX Model 2 (Mangayomi / Kegareta JS Anime indexes)
 * - Vega, Zangetsu, SkyStream & Hikari repositories
 * All URLs verified live HTTP 200.
 */
object DefaultRepositories {
    const val SORA_MODULES_DEFAULT_URL =
        "https://raw.githubusercontent.com/xdfkenny/Sora-Modules/main/modules.json"

    const val ANYMEX_ANIME_MALLY_URL =
        "https://raw.githubusercontent.com/Mallyd11/mangayomi-anime-extensions/main/anime_index.json"

    const val ANYMEX_ANIME_SWAK_URL =
        "https://raw.githubusercontent.com/Swakshan/mangayomi-swak-extensions/main/anime_index.json"

    const val ANYMEX_KEGARETA_ANIME_URL =
        "https://raw.githubusercontent.com/gato404/kegareta-sauces/main/anime_index.json"

    // Legacy dead URLs auto-pruned if present in older installs
    val DEPRECATED_DEAD_URLS: Set<String> = setOf(
        "https://raw.githubusercontent.com/kodjodevf/mangayomi-extensions/main/anime_index.json"
    )

    val ALL: List<String> = listOf(
        // AnymeX Model 1 — Sora Modules (176 anime/movie/TV sources)
        SORA_MODULES_DEFAULT_URL,
        // AnymeX Model 2 — Mangayomi / Kegareta JS Anime Extensions
        ANYMEX_ANIME_MALLY_URL,
        ANYMEX_ANIME_SWAK_URL,
        ANYMEX_KEGARETA_ANIME_URL,
        // Vega Repositories
        "https://raw.githubusercontent.com/DHR-Store/vega-providers/main/manifest.json",
        "https://raw.githubusercontent.com/Zenda-Cross/vega-providers/main/manifest.json",
        // Zangetsu Repository
        "https://raw.githubusercontent.com/Spyou/zangetsu-providers/main/index.json",
        // SkyStream Repositories
        "https://raw.githubusercontent.com/akashdh11/skystream-plugins/main/repo.json",
        "https://raw.githubusercontent.com/akashdh11/sky-universe/main/mega_repo.json",
        // Hikari Repository
        "https://raw.githubusercontent.com/codegeasse1/hikari-extensions/builds/repo.json"
    )
}
