// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

/**
 * Default Novels & Manga extension repositories pre-installed in Settings -> Novels & Manga:
 * - IReader official novel extensions repository (IReaderorg/IReader-extensions)
 * - Tsundoku / NovelSourcery official novel extensions repository
 * - Legado 3.0 BookSource Novel collections (English + Community XIU2)
 * - AnymeX / Mangayomi Novel JS indexes
 * - AnymeX / Kegareta / Mangayomi Manga JS indexes
 * - LNReader, Kotatsu, Aniyomi & Keiyoushi
 * All URLs verified live HTTP 200.
 */
object DefaultMangaRepositories {
    const val IREADER_NOVELS_URL =
        "https://raw.githubusercontent.com/IReaderorg/IReader-extensions/repov2/index.min.json"
    const val TSUNDOKU_NOVELS_URL =
        "https://raw.githubusercontent.com/NovelSourcery/extensions/repo/index.json"
    const val LEGADO_ENGLISH_NOVELS_URL =
        "https://raw.githubusercontent.com/rektpartyaftermath/Legado-booksource-collection/main/AllBooksource.json"
    const val LEGADO_XIU2_NOVELS_URL =
        "https://raw.githubusercontent.com/XIU2/Yuedu/master/shuyuan"
    const val ANYMEX_SWAK_NOVELS_URL =
        "https://raw.githubusercontent.com/Swakshan/mangayomi-swak-extensions/main/novel_index.json"
    const val ANYMEX_NOXIOUS_NOVELS_URL =
        "https://raw.githubusercontent.com/noxius-studium/mangayomi-novel-extensions/main/novel_index.json"
    const val ANYMEX_KEGARETA_MANGA_URL =
        "https://raw.githubusercontent.com/gato404/kegareta-sauces/main/index.json"
    const val ANYMEX_SWAK_MANGA_URL =
        "https://raw.githubusercontent.com/Swakshan/mangayomi-swak-extensions/main/index.json"
    const val LNREADER_PLUGINS_URL =
        "https://raw.githubusercontent.com/lnreader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json"
    const val KOTATSU_PARSERS_URL =
        "https://github.com/KotatsuApp/kotatsu-parsers"

    // Legacy dead 404 URLs auto-pruned if present in older installs
    val DEPRECATED_DEAD_URLS: Set<String> = setOf(
        "https://raw.githubusercontent.com/kodjodevf/mangayomi-extensions/main/index.json",
        "https://raw.githubusercontent.com/kodjodevf/mangayomi-extensions/main/novel_index.json",
        "https://raw.githubusercontent.com/KotaHv/legadoBookSource/main/bookSource.json"
    )

    val ALL: List<String> = listOf(
        // IReader & Tsundoku (NovelSourcery) Novel Sources (pre-installed by default)
        IREADER_NOVELS_URL,
        TSUNDOKU_NOVELS_URL,
        // Legado 3.0 & AnymeX Novel Sources (pre-installed by default)
        LEGADO_ENGLISH_NOVELS_URL,
        LEGADO_XIU2_NOVELS_URL,
        ANYMEX_SWAK_NOVELS_URL,
        ANYMEX_NOXIOUS_NOVELS_URL,
        // AnymeX / Kegareta / Mangayomi Manga Sources (pre-installed by default)
        ANYMEX_KEGARETA_MANGA_URL,
        ANYMEX_SWAK_MANGA_URL,
        // LNReader & Kotatsu
        LNREADER_PLUGINS_URL,
        KOTATSU_PARSERS_URL,
        // Aniyomi / Keiyoushi / Yuzono
        "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.min.json",
        "https://raw.githubusercontent.com/yuzono/manga-repo/repo/index.min.json",
        "https://raw.githubusercontent.com/yuzono/anime-repo/repo/index.min.json"
    )
}
