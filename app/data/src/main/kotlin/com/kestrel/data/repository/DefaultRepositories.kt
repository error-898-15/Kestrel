// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

/**
 * Default pre-configured Video, Anime & Echo Music repositories loaded into Kestrel Installs.
 * Includes 2 live HTTP-200 verified repositories per ecosystem sourced from https://wotaku.wiki/ext/ :
 * - Cloudstream: Phisherrepo + CloudX
 * - Echo: All-in-One Echo Extensions + EchoDown
 * - Seanime: Seanime Providers (Pal) + Bas1874 Marketplace
 * - AnymeX / Sora, Vega, Zangetsu, SkyStream & Hikari
 */
object DefaultRepositories {
    // Cloudstream (2 Wotaku default repos)
    const val CLOUDSTREAM_PHISHER_URL =
        "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/builds/repo.json"
    const val CLOUDSTREAM_CLOUDX_URL =
        "https://raw.githubusercontent.com/Asm0d3usX/CloudX/builds/repo.json"

    // Echo Music & Video (2 Wotaku default repos)
    const val ECHO_ALL_IN_ONE_URL =
        "https://raw.githubusercontent.com/itsmechinmoy/echo-extensions/main/echo_extensions.json"
    const val ECHO_DOWN_URL =
        "https://gist.githubusercontent.com/LuftVerbot/81f8748205dc7fc419269c59e7cffdb1/raw/993b221af28a01a6380fd36692935b670a18ee43/echo_extensions.json"

    // Seanime Online Stream & Anime Providers (2 Wotaku default repos)
    const val SEANIME_PROVIDERS_PAL_URL =
        "https://raw.githubusercontent.com/Seanime-contributions/Seanime-Providers/main/marketplace/main.json"
    const val SEANIME_BAS1874_URL =
        "https://raw.githubusercontent.com/Bas1874/Seanime-Marketplace/main/Marketplace/Main.json"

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
        // Cloudstream (Phisherrepo + CloudX)
        CLOUDSTREAM_PHISHER_URL,
        CLOUDSTREAM_CLOUDX_URL,
        // Echo (Music, Lyrics, Radio, Anime & Movie/Series extensions)
        ECHO_ALL_IN_ONE_URL,
        ECHO_DOWN_URL,
        // Seanime (OnlineStream & Anime Providers)
        SEANIME_PROVIDERS_PAL_URL,
        SEANIME_BAS1874_URL,
        // AnymeX Model 1 — Sora Modules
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
