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
                val manifestOrScript = obj.str("scriptUrl")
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
                    internalName = "SORA|$baseUrl|$modId",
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
            // Keep video sources (Anime/Movie/Series = itemType 1) strictly in Video, not Manga(0)/Novel(2) unless no video entries exist
            if (itemType == 0 || itemType == 2) return@mapNotNull null
            val codeUrl = obj.str("sourceCodeUrl") ?: obj.str("scriptUrl") ?: return@mapNotNull null
            val resolvedCodeUrl = resolveRelativeUrl(resolvedUrl, codeUrl)
            // Skip Dart-only sources that cannot run in JS engine unless JS URL exists
            val isDartOnly = resolvedCodeUrl.endsWith(".dart", ignoreCase = true) ||
                (obj.int("sourceCodeLanguage") == 0 && !resolvedCodeUrl.endsWith(".js", ignoreCase = true))
            if (isDartOnly) return@mapNotNull null

            val lang = normalizeLang(obj.str("lang") ?: obj.str("language") ?: "en")
            val baseUrl = obj.str("baseUrl").orEmpty()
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
                id = stableId("$repoId:anymex:$sourceId:$name"),
                repoId = repoId,
                repoType = RepoType.ANYMEX,
                internalName = "MANGAYOMI|$baseUrl|$sourceId",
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
            // Strict separation: skip Video/Anime (itemType == 1) in Manga & Novel repos
            if (itemType == 1) return@mapNotNull null

            val name = obj.str("name") ?: obj.str("sourceName") ?: return@mapNotNull null
            val rawCodeUrl = obj.str("sourceCodeUrl") ?: obj.str("scriptUrl") ?: return@mapNotNull null
            val codeUrl = resolveRelativeUrl(resolvedUrl, rawCodeUrl)
            // Skip Dart-only entries (sourceCodeLanguage == 0 or .dart) that cannot execute in QuickJS
            val isDartOnly = codeUrl.endsWith(".dart", ignoreCase = true) ||
                (obj.int("sourceCodeLanguage") == 0 && !codeUrl.endsWith(".js", ignoreCase = true))
            if (isDartOnly) return@mapNotNull null

            val lang = normalizeLang(obj.str("lang") ?: obj.str("language") ?: "en")
            val isNovel = itemType == 2 || resolvedUrl.contains("novel", ignoreCase = true)
            val prefix = if (isNovel) "anymex.novel" else "anymex.manga"
            val scheme = if (isNovel) "anymex-novel://" else "anymex-manga://"
            val slug = name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "src" }
            val uniqueSuffix = stableId("$name:$codeUrl").take(6)
            val pkg = "$prefix.$lang.${slug}_$uniqueSuffix"
            val baseUrl = obj.str("baseUrl").orEmpty()
            val icon = obj.str("iconUrl")?.let { resolveRelativeUrl(resolvedUrl, it) }
                ?: baseUrl.takeIf { it.startsWith("http") }?.let {
                    val host = it.removePrefix("https://").removePrefix("http://").substringBefore('/')
                    "https://www.google.com/s2/favicons?sz=128&domain=$host"
                }

            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = name,
                packageName = pkg,
                apkUrl = "$scheme$codeUrl",
                iconUrl = icon,
                versionName = obj.str("version") ?: "1.0.0",
                versionCode = parseVersionInt(obj.str("version") ?: "1.0.0"),
                lang = lang.uppercase(Locale.US),
                isNsfw = obj.bool("isNsfw") ?: false,
                sources = listOf(
                    MangaSourceDescriptor(
                        id = stableId("anymex_src:$pkg:$baseUrl"),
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
        val badge = if (hasNovels) "AnymeX Novel" else "AnymeX Manga"
        val repo = MangaRepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = deriveRepoTitle(resolvedUrl, isSora = false, isAnime = false, isNovel = hasNovels),
            description = "AnymeX ${if (hasNovels) "Novel" else "Manga"} JS Repo (${extensions.size} sources)",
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
        val lower = url.lowercase(Locale.US)
        return when {
            "novel" in lower -> 2
            "anime" in lower -> 1
            else -> 0
        }
    }

    private fun inferAnymeXVideoTypes(name: String, repoUrl: String, baseUrl: String): List<String> {
        val hay = "$name $repoUrl $baseUrl".lowercase(Locale.US)
        val types = linkedSetOf<String>()
        if ("movie" in hay || "film" in hay || "cinema" in hay || "flix" in hay || "hdfull" in hay || "cuevana" in hay) {
            types.add("Movie")
        }
        if ("tv" in hay || "series" in hay || "show" in hay || "drama" in hay || "hd" in hay) {
            types.add("TvSeries")
        }
        if ("anime" in hay || "ani" in hay || "koto" in hay || "hianime" in hay || "pahe" in hay || "gogo" in hay || "nyaa" in hay) {
            types.add("Anime")
        }
        if (types.isEmpty()) {
            // Default to covering Anime + Movie + TvSeries so AnymeX video providers surface cleanly in Video catalogs
            types.addAll(listOf("Anime", "Movie", "TvSeries"))
        }
        return types.toList()
    }

    private fun deriveRepoTitle(
        url: String,
        isSora: Boolean,
        isAnime: Boolean,
        isNovel: Boolean = false
    ): String {
        val lower = url.lowercase(Locale.US)
        return when {
            isSora -> "Sora (${extractOwnerRepo(url)})"
            "kegareta" in lower -> if (isAnime) "AnymeX · Kegareta Anime" else "AnymeX · Kegareta Manga"
            "mallyd11" in lower -> "AnymeX · Mally Anime"
            "swakshan" in lower -> when {
                isAnime -> "AnymeX · Swak Anime"
                isNovel -> "AnymeX · Swak Novels"
                else -> "AnymeX · Swak Manga"
            }
            "noxius-studium" in lower -> "AnymeX · Noxius Novels"
            else -> "AnymeX (${extractOwnerRepo(url)})"
        }
    }

    private fun deriveLegadoRepoName(url: String): String {
        val lower = url.lowercase(Locale.US)
        return when {
            "rektpartyaftermath" in lower -> "Legado · English Web Novels"
            "xiu2/yuedu" in lower -> "Legado · XIU2 Curated Novels"
            else -> "Legado · ${extractOwnerRepo(url)}"
        }
    }

    private fun extractOwnerRepo(url: String): String {
        val raw = Regex("raw\\.githubusercontent\\.com/([^/]+)/([^/]+)").find(url)
        if (raw != null) return "${raw.groupValues[1]}/${raw.groupValues[2]}"
        val gh = Regex("github\\.com/([^/]+)/([^/]+)").find(url)
        if (gh != null) return "${gh.groupValues[1]}/${gh.groupValues[2]}"
        return url.removePrefix("https://").removePrefix("http://").substringBefore('/')
    }

    private fun githubAvatarFor(url: String): String? {
        val owner = Regex("(?:raw\\.githubusercontent\\.com|github\\.com)/([^/]+)/").find(url)?.groupValues?.get(1)
            ?: return null
        return "https://github.com/$owner.png?size=128"
    }

    private fun resolveRelativeUrl(baseManifestUrl: String, target: String): String {
        val clean = target.trim()
        if (clean.startsWith("http://") || clean.startsWith("https://")) return clean
        val dir = baseManifestUrl.substringBeforeLast('/')
        return "$dir/${clean.trimStart('/')}"
    }

    private fun normalizeLang(raw: String): String {
        val t = raw.trim().lowercase(Locale.US)
        return when {
            t.startsWith("english") || t == "en" -> "en"
            t.startsWith("spanish") || t == "es" -> "es"
            t.startsWith("french") || t == "fr" -> "fr"
            t.startsWith("german") || t == "de" -> "de"
            t.startsWith("hindi") || t == "hi" -> "hi"
            t.startsWith("arabic") || t == "ar" -> "ar"
            t.startsWith("japanese") || t == "ja" || t == "jp" -> "ja"
            t.startsWith("chinese") || t == "zh" -> "zh"
            t.length in 2..4 -> t
            else -> "multi"
        }
    }

    private fun parseVersionInt(v: String): Int {
        val nums = v.split('.').mapNotNull { it.filter(Char::isDigit).toIntOrNull() }
        return when {
            nums.size >= 3 -> nums[0] * 10000 + nums[1] * 100 + nums[2]
            nums.size == 2 -> nums[0] * 100 + nums[1]
            nums.size == 1 -> nums[0]
            else -> 1
        }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun stableId(seed: String): String =
        MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
            .take(10).joinToString("") { "%02x".format(it) }
}
