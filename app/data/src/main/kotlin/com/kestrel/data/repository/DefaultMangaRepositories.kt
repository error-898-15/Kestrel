// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

/**
 * Default Novels & Manga extension repositories pre-installed in Settings -> Novels & Manga.
 * Includes 2 live HTTP-200 verified repositories per ecosystem from https://wotaku.wiki/ext/ :
 * - Suwatte: Bergelmir + ldez
 * - Paperback: Inkdex (0.9) + Kodama (0.9)
 * - Aidoku: Aidoku Community + Amqx
 * - Seanime Manga: Seanime Providers (Pal) + Bas1874 Marketplace
 * - Aniyomi / Mihon: Keiyoushi + Yuzono Manga + Yuzono Anime + Secozzi
 * - IReader, LNReader, Tsundoku, Legado, AnymeX & Kotatsu
 */
object DefaultMangaRepositories {
    // Suwatte (2 Wotaku default repos)
    const val SUWATTE_BERGELMIR_URL =
        "https://bergelmir.mantton.com/sources.json"
    const val SUWATTE_LDEZ_URL =
        "https://ld3z.github.io/suwatte-sources/sources.json"

    // Paperback 0.9 (2 Wotaku default repos)
    const val PAPERBACK_INKDEX_URL =
        "https://inkdex.github.io/extensions/0.9/stable/versioning.json"
    const val PAPERBACK_KODAMA_URL =
        "https://itskodama.github.io/paperback-extensions/0.9/stable/versioning.json"

    // Aidoku (2 Wotaku default repos)
    const val AIDOKU_COMMUNITY_URL =
        "https://aidoku-community.github.io/sources/index.min.json"
    const val AIDOKU_AMQX_URL =
        "https://amqx.github.io/sources/index.min.json"

    // Seanime Manga Providers (2 Wotaku default repos)
    const val SEANIME_MANGA_PAL_URL =
        "https://raw.githubusercontent.com/Seanime-contributions/Seanime-Providers/main/marketplace/main.json"
    const val SEANIME_MANGA_BAS1874_URL =
        "https://raw.githubusercontent.com/Bas1874/Seanime-Marketplace/main/Marketplace/Main.json"

    // Aniyomi & Mihon (Wotaku default repos)
    const val KEIYOUSHI_MANGA_URL =
        "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.min.json"
    const val YUZONO_MANGA_URL =
        "https://raw.githubusercontent.com/yuzono/manga-repo/repo/index.min.json"
    const val YUZONO_ANIME_URL =
        "https://raw.githubusercontent.com/yuzono/anime-repo/repo/index.min.json"
    const val SECOZZI_ANIME_URL =
        "https://raw.githubusercontent.com/Secozzi/aniyomi-extensions/refs/heads/repo/index.json"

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

    val DEPRECATED_DEAD_URLS: Set<String> = setOf(
        "https://raw.githubusercontent.com/kodjodevf/mangayomi-extensions/main/index.json",
        "https://raw.githubusercontent.com/kodjodevf/mangayomi-extensions/main/novel_index.json",
        "https://raw.githubusercontent.com/KotaHv/legadoBookSource/main/bookSource.json"
    )

    val ALL: List<String> = listOf(
        // Suwatte (Bergelmir + ldez)
        SUWATTE_BERGELMIR_URL,
        SUWATTE_LDEZ_URL,
        // Paperback (Inkdex + Kodama)
        PAPERBACK_INKDEX_URL,
        PAPERBACK_KODAMA_URL,
        // Aidoku (Community + Amqx)
        AIDOKU_COMMUNITY_URL,
        AIDOKU_AMQX_URL,
        // Seanime Manga (Pal + Bas1874)
        SEANIME_MANGA_PAL_URL,
        SEANIME_MANGA_BAS1874_URL,
        // IReader & LNReader & Tsundoku
        IREADER_NOVELS_URL,
        LNREADER_PLUGINS_URL,
        TSUNDOKU_NOVELS_URL,
        // Legado & AnymeX Novels / Manga
        LEGADO_ENGLISH_NOVELS_URL,
        LEGADO_XIU2_NOVELS_URL,
        ANYMEX_SWAK_NOVELS_URL,
        ANYMEX_NOXIOUS_NOVELS_URL,
        ANYMEX_KEGARETA_MANGA_URL,
        ANYMEX_SWAK_MANGA_URL,
        // Kotatsu
        KOTATSU_PARSERS_URL,
        // Aniyomi / Mihon (Keiyoushi, Yuzono, Secozzi)
        KEIYOUSHI_MANGA_URL,
        YUZONO_MANGA_URL,
        YUZONO_ANIME_URL,
        SECOZZI_ANIME_URL
    )
}
