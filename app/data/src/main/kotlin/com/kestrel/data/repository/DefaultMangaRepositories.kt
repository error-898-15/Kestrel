// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

/**
 * Default Novels & Manga extension repositories pre-installed in
 * Settings -> Novels & Manga (Aniyomi, Keiyoushi, LNReader Novels, and Kotatsu Parsers).
 */
object DefaultMangaRepositories {
    const val LNREADER_PLUGINS_URL =
        "https://raw.githubusercontent.com/lnreader/lnreader-plugins/plugins/v3.0.0/.dist/plugins.min.json"

    const val KOTATSU_PARSERS_URL =
        "https://github.com/KotatsuApp/kotatsu-parsers"

    val ALL: List<String> = listOf(
        LNREADER_PLUGINS_URL,
        KOTATSU_PARSERS_URL,
        "https://raw.githubusercontent.com/aniyomiorg/aniyomi-extensions/repo/index.min.json",
        "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.json",
        "https://raw.githubusercontent.com/salmanbappi/extensions-repo/repo/index.json",
        "https://raw.githubusercontent.com/bubz727/anime-repo-id/repo/index.json"
    )
}
