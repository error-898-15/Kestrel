// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

/**
 * Default pre-configured video/anime repositories including AnymeX (Mangayomi/Sora),
 * Vega, Zangetsu, SkyStream, and Hikari alongside user-added CloudStream, Nuvio & Stremio repos.
 */
object DefaultRepositories {
    const val ANYMEX_ANIME_DEFAULT_URL =
        "https://raw.githubusercontent.com/kodjodevf/mangayomi-extensions/main/anime_index.json"

    val ALL: List<String> = listOf(
        // AnymeX (Mangayomi / Sora compatible Anime providers)
        ANYMEX_ANIME_DEFAULT_URL,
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
