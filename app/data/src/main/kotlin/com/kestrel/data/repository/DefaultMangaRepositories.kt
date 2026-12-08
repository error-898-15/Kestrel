// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

/**
 * Default Novels & Manga extension repositories pre-installed in
 * Settings -> Novels & Manga (AnymeX Manga & Novels, Legado Novels, LNReader, Kotatsu, Aniyomi, Keiyoushi).
 */
object DefaultMangaRepositories {
    const val ANYMEX_MANGA_URL =
        "https://raw.githubusercontent.com/kodjodevf/mangayomi-extensions/main/index.json"
    const val ANYMEX_NOVEL_URL =
        "https://raw.githubusercontent.com/kodjodevf/mangayomi-extensions/main/novel_index.json"
    const val LEGADO_BOOKSOURCE_URL =
        "https://raw.githubusercontent.com/KotaHv/legadoBookSource/main/bookSource.json"
    const val LNREADER_PLUGINS_URL =
        "https://raw.githubusercontent.com/lnreader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json"
    const val KOTATSU_PARSERS_URL =
        "https://github.com/KotatsuApp/kotatsu-parsers"

    val ALL: List<String> = listOf(
        ANYMEX_MANGA_URL,
        ANYMEX_NOVEL_URL,
        LEGADO_BOOKSOURCE_URL,
        LNREADER_PLUGINS_URL,
        KOTATSU_PARSERS_URL,
        "https://raw.githubusercontent.com/aniyomiorg/aniyomi-extensions/repo/index.min.json",
        "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.json",
        "https://raw.githubusercontent.com/salmanbappi/extensions-repo/repo/index.json",
        "https://raw.githubusercontent.com/bubz727/anime-repo-id/repo/index.json"
    )
}
