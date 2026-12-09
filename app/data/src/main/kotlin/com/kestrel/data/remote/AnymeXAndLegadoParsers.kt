// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.remote

import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaRepoConfig
import com.kestrel.domain.model.MangaSourceDescriptor
import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoConfig
import com.kestrel.domain.model.RepoType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class ParsedAnymeXVideoRepo(
    val repo: RepoConfig,
    val animePlugins: List<PluginMetadata>
)

/**
 * Full-fidelity parser for:
 * 1. AnymeX Model 1 — Sora Modules (`{"repo":..., "modules":[...]}` + standalone Sora JSONs)
 * 2. AnymeX Model 2 — Mangayomi / Kegareta JS extension indexes (`anime_index.json`, `index.json`, `novel_index.json`)
 * 3. Legado 3.0 BookSource JSON arrays/objects (`bookSourceUrl`, `bookSourceName`, `ruleSearch`, `ruleToc`, `ruleContent`)
 */
@Singleton
class AnymeXAndLegadoParsers @Inject constructor(
    private val json: Json
) {
    fun isSoraManifest(rawJson: String, resolvedUrl: String = ""): Boolean {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return false
        if (root is JsonObject) {
            if (root["modules"] is JsonArray) return true
            if (root.str("scriptUrl") != null && (root.str("sourceName") != null || root.str("searchBaseUrl") != null)) {
                return true
            }
        }
        if (root is JsonArray) {
            val first = root.firstOrNull() as? JsonObject ?: return false
            if (first.str("manifestUrl") != null && (first.str("category") != null || resolvedUrl.contains("sora", true))) {
                return true
            }
            if (first.str("scriptUrl") != null && first.str("sourceName") != null) {
                return true
            }
        }
        return false
    }

    fun isAnymeXManifest(rawJson: String, resolvedUrl: String = ""): Boolean {
        if (isSoraManifest(rawJson, resolvedUrl)) return true
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return false
        val items = extractObjects(root)
        val first = items.firstOrNull() ?: return false
        return first.str("sourceCodeUrl") != null ||
            first.str("sourceCodeLanguage") != null ||
            first.int("sourceCodeLanguage") != null ||
            (first.str("baseUrl") != null && first.int("itemType") != null) ||
            (first.str("scriptUrl") != null && first.str("sourceName") != null)
    }

    fun isLegadoManifest(rawJson: String): Boolean {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return false
        val first = when (root) {
            is JsonArray -> root.firstOrNull() as? JsonObject
            is JsonObject -> root
            else -> null
        } ?: return false
        return first.str("bookSourceUrl") != null && first.str("bookSourceName") != null
    }

    fun parseAnymeXVideoRepo(
        rawInputUrl: String,
        resolvedUrl: String,
        rawJson: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ParsedAnymeXVideoRepo {
        val root = json.parseToJsonElement(rawJson)
        val isSora = isSoraManifest(rawJson, resolvedUrl)
        val repoId = stableId("ANYMEX_VIDEO:$resolvedUrl")

        if (isSora) {
            val repoBaseFromJson = (root as? JsonObject)?.str("repo")?.trimEnd('/')
            val items: List<JsonObject> = when (root) {
                is JsonObject -> (root["modules"] as? JsonArray)?.mapNotNull { it as? JsonObject }
                    ?: listOf(root)
                is JsonArray -> root.mapNotNull { it as? JsonObject }
                else -> emptyList()
            }
            val plugins = items.mapNotNull { obj ->
                val name = obj.str("name") ?: obj.str("sourceName") ?: return@mapNotNull null
                val modId = obj.str("id") ?: name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")
                val manifestOrScript = obj.str("scriptUrl")?.let { resolveRelativeUrl(resolvedUrl, it) }
                    ?: obj.str("manifestUrl")?.let { resolveRelativeUrl(resolvedUrl, it) }
                    ?: repoBaseFromJson?.let { base ->
                        val branch = obj.str("branch") ?: "main"
                        "$base/$branch/$modId/$modId.json"
                    }
                    ?: return@mapNotNull null
                val baseUrl = obj.str("baseUrl").orEmpty()
                val icon = obj.str("iconUrl")?.let { resolveRelativeUrl(resolvedUrl, it) }
                    ?: repoBaseFromJson?.let { base ->
                        val branch = obj.str("branch") ?: "main"
                        "$base/$branch/$modId/icon.png"
                    }
                val lang = normalizeLang(obj.str("language") ?: obj.str("lang") ?: "en")
                val version = parseVersionInt(obj.str("version") ?: "1.0.0")
                val note = obj.str("note") ?: obj.str("description") ?: "Sora / AnymeX streaming module"
                val category = obj.str("category").orEmpty()
                if (category.contains("manga", true) ||
                    category.contains("novel", true) ||
                    category.contains("comic", true) ||
                    category.contains("book", true) ||
                    (Regex("\\bmanga\\b", RegexOption.IGNORE_CASE).containsMatchIn(name) &&
                        !name.contains("dub", true) && !name.contains("sub", true) && !category.contains("anime", true))
                ) {
                    return@mapNotNull null
                }
                val sampleQuery = obj.str("sampleQuery").orEmpty().replace("|", " ").trim()
                val tvTypes = buildList {
                    when {
                        category.contains("movie", true) -> add("Movie")
                        category.contains("tv", true) || category.contains("series", true) -> add("TvSeries")
                        category.contains("drama", true) -> add("AsianDrama")
                        category.contains("anime", true) -> add("Anime")
                        else -> {
                            add("Movie")
                            add("TvSeries")
                            add("Anime")
                        }
                    }
                }
                PluginMetadata(
                    id = stableId("$repoId:sora:$modId"),
                    repoId = repoId,
                    repoType = RepoType.ANYMEX,
                    internalName = "SORA|$baseUrl|$modId|$sampleQuery",
                    displayName = name,
                    downloadUrl = manifestOrScript,
                    version = version,
                    apiVersion = 1,
                    status = 1,
                    language = lang,
                    authors = listOf("Sora"),
                    description = note.take(180),
                    iconUrl = icon,
                    tvTypes = tvTypes,
                    repositoryUrl = rawInputUrl,
                    installState = PluginInstallState.NOT_INSTALLED
                )
            }.distinctBy { it.id }

            val repoName = deriveRepoTitle(resolvedUrl, isSora = true, isAnime = true)
            val repo = RepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = repoName,
                description = "Sora / AnymeX Script Modules (${plugins.size} sources)",
                type = RepoType.ANYMEX,
                iconUrl = plugins.firstNotNullOfOrNull { it.iconUrl } ?: githubAvatarFor(resolvedUrl),
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            )
            return ParsedAnymeXVideoRepo(repo = repo, animePlugins = plugins)
        }

        // Model 2: AnymeX / Mangayomi / Kegareta video/anime index JSON
        val items = extractObjects(root)
        val animePlugins = items.mapNotNull { obj ->
            val name = obj.str("name") ?: obj.str("sourceName") ?: return@mapNotNull null
            val itemType = obj.int("itemType") ?: inferItemType(obj, resolvedUrl)
            // Strict tab separation: Manga (0) and Novel (2) NEVER register in Home / Video repos.
            if (itemType == 0 || itemType == 2) return@mapNotNull null
            if (looksLikeMangaOrNovelOnly(obj, name, resolvedUrl)) return@mapNotNull null

            val resolvedCodeUrl = resolveAnymeXScriptUrl(obj, resolvedUrl) ?: return@mapNotNull null
            if (isDartOnlyEntry(obj, resolvedCodeUrl)) return@mapNotNull null
            if (!looksLikeExecutableScriptUrl(resolvedCodeUrl)) return@mapNotNull null

            val lang = normalizeLang(obj.str("lang") ?: obj.str("language") ?: "en")
            val baseUrl = obj.str("baseUrl").orEmpty().trim()
            val apiUrl = obj.str("apiUrl").orEmpty().trim()
            val icon = obj.str("iconUrl")?.let { resolveRelativeUrl(resolvedUrl, it) }
                ?: baseUrl.takeIf { it.startsWith("http") }?.let {
                    val host = it.removePrefix("https://").removePrefix("http://").substringBefore('/')
                    "https://www.google.com/s2/favicons?sz=128&domain=$host"
                }
            val versionStr = obj.str("version") ?: "1.0.0"
            val sourceId = obj.str("id") ?: obj.int("id")?.toString()
                ?: stableId("$name:$baseUrl")
            val tvTypes = inferAnymeXVideoTypes(name, resolvedUrl, baseUrl)

            PluginMetadata(
                id = stableId("$repoId:anymex:$sourceId:$name:$lang"),
                repoId = repoId,
                repoType = RepoType.ANYMEX,
                internalName = "MANGAYOMI|$baseUrl|$sourceId|$apiUrl",
                displayName = name,
                downloadUrl = resolvedCodeUrl,
                version = parseVersionInt(versionStr),
                apiVersion = 1,
                status = 1,
                language = lang,
                authors = listOf("AnymeX"),
                description = obj.str("description")?.ifBlank { null }
                    ?: "AnymeX JS Extension • ${baseUrl.ifBlank { "Multi-server" }}",
                iconUrl = icon,
                tvTypes = tvTypes,
                repositoryUrl = rawInputUrl,
                installState = PluginInstallState.NOT_INSTALLED
            )
        }.distinctBy { it.id }

        if (animePlugins.isEmpty() && items.isNotEmpty()) {
            val hasManga = items.any { (it.int("itemType") ?: inferItemType(it, resolvedUrl)) == 0 }
            val hasNovel = items.any { (it.int("itemType") ?: inferItemType(it, resolvedUrl)) == 2 }
            if (hasNovel || hasManga) {
                val targetTab = if (hasNovel && !hasManga) "Novel Sources" else "Manga Sources"
                throw IllegalArgumentException(
                    "This repository contains Manga/Novel extensions only. Add it under Settings → $targetTab instead of Video Extensions."
                )
            }
        }

        val repoName = deriveRepoTitle(resolvedUrl, isSora = false, isAnime = true)
        val repo = RepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = repoName,
            description = "AnymeX / Kegareta JS Repository (${animePlugins.size} providers)",
            type = RepoType.ANYMEX,
            iconUrl = githubAvatarFor(resolvedUrl) ?: animePlugins.firstNotNullOfOrNull { it.iconUrl },
            addedAtEpochMs = nowEpochMs,
            lastCheckedEpochMs = nowEpochMs,
            isHealthy = true
        )
        return ParsedAnymeXVideoRepo(repo = repo, animePlugins = animePlugins)
    }

    fun parseAnymeXMangaNovelRepo(
        rawInputUrl: String,
        resolvedUrl: String,
        rawJson: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ParsedAniyomiRepo {
        val repoId = stableId("ANYMEX_READ:$resolvedUrl")
        val root = json.parseToJsonElement(rawJson)
        val items = extractObjects(root)
        val extensions = items.mapNotNull { obj ->
            val itemType = obj.int("itemType") ?: inferItemType(obj, resolvedUrl)
            // Strict separation: Video/Anime (itemType == 1) NEVER appears in Manga or Novel repos.
            if (itemType == 1) return@mapNotNull null

            val name = obj.str("name") ?: obj.str("sourceName") ?: return@mapNotNull null
            val codeUrl = resolveAnymeXScriptUrl(obj, resolvedUrl) ?: return@mapNotNull null
            if (isDartOnlyEntry(obj, codeUrl)) return@mapNotNull null
            if (!looksLikeExecutableScriptUrl(codeUrl)) return@mapNotNull null

            val lang = normalizeLang(obj.str("lang") ?: obj.str("language") ?: "en")
            val isNovel = itemType == 2 || (obj.int("itemType") == null && resolvedUrl.contains("novel", ignoreCase = true))
            val prefix = if (isNovel) "anymex.novel" else "anymex.manga"
            val scheme = if (isNovel) "anymex-novel://" else "anymex-manga://"
            val slug = name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "src" }
            val uniqueSuffix = stableId("$name:$codeUrl:$lang").take(6)
            val pkg = "$prefix.$lang.${slug}_$uniqueSuffix"
            val baseUrl = obj.str("baseUrl").orEmpty().trim()
            val apiUrl = obj.str("apiUrl").orEmpty().trim()
            val sourceId = obj.str("id") ?: obj.int("id")?.toString() ?: stableId("$name:$baseUrl:$lang")
            val dateFormat = obj.str("dateFormat").orEmpty()
            val dateFormatLocale = obj.str("dateFormatLocale").orEmpty()
            val additionalParams = obj.str("additionalParams").orEmpty()
            val icon = obj.str("iconUrl")?.let { resolveRelativeUrl(resolvedUrl, it) }
                ?: baseUrl.takeIf { it.startsWith("http") }?.let {
                    val host = it.removePrefix("https://").removePrefix("http://").substringBefore('/')
                    "https://www.google.com/s2/favicons?sz=128&domain=$host"
                }

            val metaJson = JsonObject(
                buildMap {
                    put("id", JsonPrimitive(sourceId))
                    put("baseUrl", JsonPrimitive(baseUrl))
                    put("apiUrl", JsonPrimitive(apiUrl))
                    put("itemType", JsonPrimitive(if (isNovel) 2 else 0))
                    if (dateFormat.isNotBlank()) put("dateFormat", JsonPrimitive(dateFormat))
                    if (dateFormatLocale.isNotBlank()) put("dateFormatLocale", JsonPrimitive(dateFormatLocale))
                    if (additionalParams.isNotBlank()) put("additionalParams", JsonPrimitive(additionalParams))
                }
            ).toString()

            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = name,
                packageName = pkg,
                apkUrl = "$scheme$codeUrl",
                jarUrl = metaJson,
                iconUrl = icon,
                versionName = obj.str("version") ?: "1.0.0",
                versionCode = parseVersionInt(obj.str("version") ?: "1.0.0"),
                lang = lang.uppercase(Locale.US),
                isNsfw = obj.bool("isNsfw") ?: false,
                sources = listOf(
                    MangaSourceDescriptor(
                        id = "anymex:$sourceId:${lang.lowercase(Locale.US)}",
                        name = name,
                        lang = lang,
                        baseUrl = baseUrl,
                        isVideo = false
                    )
                ),
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }.distinctBy { it.id }

        val hasNovels = extensions.any { it.isNovelExtension } || resolvedUrl.contains("novel", ignoreCase = true)
        val hasManga = extensions.any { !it.isNovelExtension }
        val badge = when {
            hasNovels && !hasManga -> "AnymeX Novel"
            hasManga && !hasNovels -> "AnymeX Manga"
            else -> "AnymeX Read"
        }
        val repo = MangaRepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = deriveRepoTitle(resolvedUrl, isSora = false, isAnime = false, isNovel = hasNovels && !hasManga),
            description = "AnymeX ${if (hasNovels && !hasManga) "Novel" else if (hasManga && !hasNovels) "Manga" else "Manga & Novel"} JS Repo (${extensions.size} sources)",
            badgeLabel = badge,
            addedAtEpochMs = nowEpochMs,
            lastCheckedEpochMs = nowEpochMs,
            isHealthy = true
        )
        return ParsedAniyomiRepo(repo = repo, extensions = extensions)
    }

    fun parseLegadoRepo(
        rawInputUrl: String,
        resolvedUrl: String,
        rawJson: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ParsedAniyomiRepo {
        val repoId = stableId("LEGADO:$resolvedUrl")
        val root = json.parseToJsonElement(rawJson)
        val items: List<JsonObject> = when (root) {
            is JsonArray -> root.mapNotNull { it as? JsonObject }
            is JsonObject -> listOf(root)
            else -> emptyList()
        }
        val extensions = items.mapNotNull { obj ->
            val sourceUrl = obj.str("bookSourceUrl")?.trim()?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val sourceName = obj.str("bookSourceName")?.trim()?.takeIf { it.isNotBlank() }
                ?: sourceUrl.removePrefix("https://").removePrefix("http://").substringBefore('/')
            val group = obj.str("bookSourceGroup").orEmpty()
            val bookType = obj.int("bookSourceType") ?: 0 // 0 = Text Novel, 2 = Image/Manga
            val enabled = obj.bool("enabled") ?: true
            if (!enabled) return@mapNotNull null
            val slug = stableId(sourceUrl)
            val isMangaType = bookType == 2
            val pkg = if (isMangaType) "legado.manga.$slug" else "legado.novel.$slug"
            val apkScheme = if (isMangaType) "legado-manga://" else "legado://"
            val host = sourceUrl.removePrefix("https://").removePrefix("http://").substringBefore('/')
            val iconUrl = obj.str("customOrder")?.takeIf { it.startsWith("http") }
                ?: host.takeIf { it.contains('.') }?.let { "https://www.google.com/s2/favicons?sz=128&domain=$it" }
            val displayName = if (group.isNotBlank() && !sourceName.contains(group, true)) {
                "$sourceName ($group)"
            } else {
                sourceName
            }
            val lang = when {
                group.contains("english", true) || group.contains("en", true) || sourceName.all { it.code < 128 } -> "EN"
                else -> "ZH"
            }

            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = displayName,
                packageName = pkg,
                apkUrl = "$apkScheme$sourceUrl",
                jarUrl = obj.toString(),
                iconUrl = iconUrl,
                versionName = if (isMangaType) "3.0 Manga" else "3.0 Novel",
                versionCode = 3,
                lang = lang,
                isNsfw = group.contains("18", true) || group.contains("nsfw", true) || group.contains("R18", true),
                sources = listOf(
                    MangaSourceDescriptor(
                        id = stableId("legado_src:$sourceUrl"),
                        name = sourceName,
                        lang = lang.lowercase(Locale.US),
                        baseUrl = sourceUrl,
                        isVideo = false
                    )
                ),
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }.distinctBy { it.id }

        val repoName = deriveLegadoRepoName(resolvedUrl)
        val hasManga = extensions.any { !it.isNovelExtension }
        val hasNovel = extensions.any { it.isNovelExtension }
        val badge = when {
            hasNovel && !hasManga -> "Legado Novels"
            hasManga && !hasNovel -> "Legado Manga"
            else -> "Legado 3.0"
        }
        val repo = MangaRepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = repoName,
            description = "Legado 3.0 BookSource (${extensions.size} sources)",
            badgeLabel = badge,
            addedAtEpochMs = nowEpochMs,
            lastCheckedEpochMs = nowEpochMs,
            isHealthy = true
        )
        return ParsedAniyomiRepo(repo = repo, extensions = extensions)
    }

    private fun resolveAnymeXScriptUrl(obj: JsonObject, resolvedRepoUrl: String): String? {
        val raw = obj.str("sourceCodeUrl")?.trim()?.takeIf { it.isNotBlank() }
            ?: obj.str("scriptUrl")?.trim()?.takeIf { it.isNotBlank() }
            ?: return null
        var candidate = resolveRelativeUrl(resolvedRepoUrl, raw)
        val pkgPath = obj.str("pkgPath")?.trim()?.takeIf { it.isNotBlank() }
        // Some repos (e.g. Swakshan novel_index.json) accidentally leave sourceCodeUrl as a directory
        // (".../javascript/") while putting the relative script path in pkgPath.
        if (candidate.endsWith("/") && pkgPath != null && pkgPath.endsWith(".js", ignoreCase = true)) {
            candidate = candidate.trimEnd('/') + "/" + pkgPath.trimStart('/')
        }
        return candidate
    }

    private fun isDartOnlyEntry(obj: JsonObject, resolvedCodeUrl: String): Boolean {
        val clean = resolvedCodeUrl.substringBefore('?').substringBefore('#')
        if (clean.endsWith(".dart", ignoreCase = true)) return true
        val langCode = obj.int("sourceCodeLanguage")
        if (langCode == 0 && !clean.endsWith(".js", ignoreCase = true)) return true
        return false
    }

    private fun looksLikeExecutableScriptUrl(url: String): Boolean {
        val clean = url.trim().substringBefore('?').substringBefore('#')
        if (!clean.startsWith("http://", ignoreCase = true) &&
            !clean.startsWith("https://", ignoreCase = true)
        ) return false
        // Reject truncated directory URLs (e.g. ".../javascript/") that return GitHub HTML 404 pages
        if (clean.endsWith("/")) return false
        return clean.endsWith(".js", ignoreCase = true) ||
            clean.endsWith(".mjs", ignoreCase = true) ||
            clean.endsWith(".cjs", ignoreCase = true)
    }

    private fun looksLikeMangaOrNovelOnly(obj: JsonObject, name: String, resolvedUrl: String): Boolean {
        val explicit = obj.int("itemType")
        if (explicit != null) return explicit == 0 || explicit == 2
        val codeUrl = (obj.str("sourceCodeUrl") ?: "").lowercase(Locale.US)
        if ("/novel/" in codeUrl || "/manga/" in codeUrl) return true
        if ("novel_index" in resolvedUrl.lowercase(Locale.US)) return true
        return false
    }

    private fun extractObjects(root: JsonElement): List<JsonObject> = when (root) {
        is JsonArray -> root.mapNotNull { it as? JsonObject }
        is JsonObject -> {
            val nested = (root["sources"] as? JsonArray)
                ?: (root["extensions"] as? JsonArray)
                ?: (root["modules"] as? JsonArray)
            nested?.mapNotNull { it as? JsonObject } ?: listOf(root)
        }
        else -> emptyList()
    }

    private fun inferItemType(obj: JsonObject, url: String): Int {
        val explicit = obj.int("itemType")
        if (explicit != null) return explicit
        val codeUrl = (obj.str("sourceCodeUrl") ?: obj.str("scriptUrl") ?: "").lowercase(Locale.US)
        val lower = url.lowercase(Locale.US)
        return when {
            "/novel/" in codeUrl || "novel" in lower -> 2
            "/anime/" in codeUrl || "anime" in lower || "video" in lower || "movie" in lower || "sora" in lower -> 1
            "/manga/" in codeUrl || "manga" in lower -> 0
            else -> 0
        }
    }

    private fun inferAnymeXVideoTypes(name: String, repoUrl: String, baseUrl: String): List<String> {
        val hay = "$name $repoUrl $baseUrl".lowercase(Locale.US)
        return buildList {
            if ("anime" in hay || "ani" in hay || "hianime" in hay || "gogo" in hay || "zoro" in hay || "pahe" in hay || "koto" in hay) {
                add("Anime")
            }
            if ("movie" in hay || "film" in hay || "cine" in hay || "flix" in hay || "hd" in hay) {
                add("Movie")
                add("TvSeries")
            }
            if ("drama" in hay || "kisskh" in hay || "asian" in hay) {
                add("AsianDrama")
                add("TvSeries")
            }
            if (isEmpty()) {
                add("Anime")
                add("Movie")
                add("TvSeries")
            }
        }
    }

    private fun deriveRepoTitle(
        resolvedUrl: String,
        isSora: Boolean,
        isAnime: Boolean,
        isNovel: Boolean = false
    ): String {
        val gh = Regex("github(?:usercontent)?\\.com/([^/]+)/([^/]+)", RegexOption.IGNORE_CASE)
            .find(resolvedUrl)
        val owner = gh?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
        val suffix = when {
            isSora -> "Sora Modules"
            isAnime -> "AnymeX Anime & Video"
            isNovel -> "AnymeX Novels"
            else -> "AnymeX Manga"
        }
        return if (owner != null) "$owner • $suffix" else suffix
    }

    private fun deriveLegadoRepoName(resolvedUrl: String): String {
        val gh = Regex("github(?:usercontent)?\\.com/([^/]+)/([^/]+)", RegexOption.IGNORE_CASE)
            .find(resolvedUrl)
        if (gh != null) {
            return "${gh.groupValues[1]}/${gh.groupValues[2]} (Legado)"
        }
        val host = resolvedUrl.removePrefix("https://").removePrefix("http://").substringBefore('/')
        return if (host.isNotBlank()) "$host (Legado)" else "Legado 3.0 Sources"
    }

    private fun githubAvatarFor(url: String): String? {
        val owner = Regex("github(?:usercontent)?\\.com/([^/]+)/", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)
        return owner?.let { "https://github.com/$it.png?size=128" }
    }

    private fun resolveRelativeUrl(baseUrl: String, target: String): String {
        val clean = target.trim()
        if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) return clean
        val dir = baseUrl.substringBeforeLast('/')
        return "$dir/${clean.trimStart('/')}"
    }

    private fun normalizeLang(raw: String): String {
        val clean = raw.trim().lowercase(Locale.US)
        return when {
            clean.isBlank() -> "en"
            clean == "all" || clean == "multi" -> "all"
            clean.length >= 2 -> clean.substringBefore('-').substringBefore('_').take(5)
            else -> "en"
        }
    }

    private fun parseVersionInt(raw: String): Int {
        val nums = Regex("\\d+").findAll(raw).mapNotNull { it.value.toIntOrNull() }.toList()
        if (nums.isEmpty()) return 1
        return when (nums.size) {
            1 -> nums[0]
            2 -> nums[0] * 100 + nums[1]
            else -> nums[0] * 10000 + nums[1] * 100 + nums[2]
        }.coerceAtLeast(1)
    }

    private fun stableId(seed: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull
}
