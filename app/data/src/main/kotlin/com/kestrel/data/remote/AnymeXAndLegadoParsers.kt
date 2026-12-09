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
import javax.inject.Inject
import javax.inject.Singleton

data class ParsedAnymeXVideoRepo(
    val repo: RepoConfig,
    val animePlugins: List<PluginMetadata>
)

/**
 * Auto-detecting parser for:
 * 1. AnymeX / Mangayomi JSON repositories (`anime_index.json`, `index.json`, `novel_index.json`)
 * 2. AnymeX / Sora JSON module repositories (`modules/<name>.json` files or module arrays)
 * 3. Legado 3.0 BookSource JSON repositories (single object or array of BookSource JSON definitions)
 *
 * Also supports ANY user-supplied GitHub repository URL by resolving common index paths automatically.
 */
@Singleton
class AnymeXAndLegadoParsers @Inject constructor(
    private val json: Json
) {
    fun isAnymeXPayload(rawJson: String, resolvedUrl: String = ""): Boolean {
        val el = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return false
        val urlLower = resolvedUrl.lowercase()
        val firstObj = when (el) {
            is JsonArray -> el.firstOrNull() as? JsonObject
            is JsonObject -> {
                if ("sourceName" in el && ("scriptUrl" in el || "streamType" in el)) return true
                (el["extensions"] as? JsonArray)?.firstOrNull() as? JsonObject
                    ?: (el["sources"] as? JsonArray)?.firstOrNull() as? JsonObject
            }
            else -> null
        } ?: return false

        val hasMangayomiKeys = ("sourceCodeUrl" in firstObj || "pkgPath" in firstObj) &&
            ("itemType" in firstObj || "baseUrl" in firstObj || "apiUrl" in firstObj)
        val hasSoraKeys = "sourceName" in firstObj && ("scriptUrl" in firstObj || "streamType" in firstObj)
        val urlHint = "anymex" in urlLower || "mangayomi" in urlLower || "anime_index.json" in urlLower || "novel_index.json" in urlLower
        return hasMangayomiKeys || hasSoraKeys || (urlHint && "baseUrl" in firstObj)
    }

    fun isLegadoPayload(rawJson: String, resolvedUrl: String = ""): Boolean {
        val el = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return false
        val firstObj = when (el) {
            is JsonArray -> el.firstOrNull() as? JsonObject
            is JsonObject -> el
            else -> null
        } ?: return false
        return "bookSourceUrl" in firstObj && "bookSourceName" in firstObj
    }

    fun parseAnymeXAnimeRepo(
        rawInputUrl: String,
        resolvedUrl: String,
        rawJson: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ParsedAnymeXVideoRepo {
        val repoId = stableId("ANYMEX_VIDEO:$resolvedUrl")
        val root = json.parseToJsonElement(rawJson)
        val items: List<JsonObject> = extractObjects(root)
        val animePlugins = items.mapNotNull { obj ->
            val itemType = obj.int("itemType") ?: inferItemType(obj, resolvedUrl)
            val isSora = "sourceName" in obj && "scriptUrl" in obj
            if (!isSora && itemType != 1) return@mapNotNull null

            val displayName = obj.str("sourceName") ?: obj.str("name") ?: return@mapNotNull null
            val codeUrl = resolveRelativeUrl(
                resolvedUrl,
                obj.str("scriptUrl") ?: obj.str("sourceCodeUrl") ?: return@mapNotNull null
            )
            val lang = obj.str("lang") ?: obj.str("language") ?: "en"
            val idSeed = obj.str("id") ?: "${displayName}_${lang}"
            val formatTag = if (isSora) "SORA" else "MANGAYOMI"
            PluginMetadata(
                id = stableId("$repoId:$idSeed"),
                repoId = repoId,
                repoType = RepoType.ANYMEX,
                internalName = "$formatTag|${obj.str("baseUrl").orEmpty()}|$idSeed",
                displayName = displayName,
                downloadUrl = codeUrl,
                version = parseVersionInt(obj.str("version") ?: "1.0"),
                apiVersion = 1,
                status = 1,
                language = lang,
                authors = listOfNotNull(obj.str("author") ?: "AnymeX Community"),
                description = obj.str("description") ?: "AnymeX ($formatTag) Anime Provider",
                iconUrl = obj.str("iconUrl")?.let { resolveRelativeUrl(resolvedUrl, it) },
                tvTypes = listOf("Anime", "OVA"),
                repositoryUrl = rawInputUrl,
                installState = PluginInstallState.NOT_INSTALLED
            )
        }

        val repoName = deriveAnymeXRepoName(resolvedUrl, isAnime = true)
        val repo = RepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = repoName,
            description = "AnymeX Anime & Video Extension Repository (${animePlugins.size} providers)",
            type = RepoType.ANYMEX,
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
            if (itemType == 1) return@mapNotNull null // Anime handled by video repo pipeline

            val name = obj.str("name") ?: obj.str("sourceName") ?: return@mapNotNull null
            val codeUrl = resolveRelativeUrl(
                resolvedUrl,
                obj.str("sourceCodeUrl") ?: obj.str("scriptUrl") ?: return@mapNotNull null
            )
            val lang = (obj.str("lang") ?: "en").lowercase()
            val isNovel = itemType == 2
            val prefix = if (isNovel) "anymex.novel" else "anymex.manga"
            val scheme = if (isNovel) "anymex-novel://" else "anymex-manga://"
            val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "_")
            val pkg = "$prefix.$lang.$slug"
            val baseUrl = obj.str("baseUrl").orEmpty()
            val icon = obj.str("iconUrl")?.let { resolveRelativeUrl(resolvedUrl, it) }

            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = name,
                packageName = pkg,
                apkUrl = "$scheme$codeUrl",
                iconUrl = icon,
                versionName = obj.str("version") ?: "1.0.0",
                versionCode = parseVersionInt(obj.str("version") ?: "1.0.0"),
                lang = lang.uppercase(),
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
        }

        val hasNovels = extensions.any { it.isNovelExtension }
        val badge = if (hasNovels) "AnymeX Novels" else "AnymeX Manga"
        val repo = MangaRepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = deriveAnymeXRepoName(resolvedUrl, isAnime = false),
            description = "AnymeX / Mangayomi ${if (hasNovels) "Novel" else "Manga"} Repo (${extensions.size} sources)",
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
        val entries: List<JsonObject> = when (root) {
            is JsonArray -> root.mapNotNull { it as? JsonObject }
            is JsonObject -> listOf(root)
            else -> emptyList()
        }

        val extensions = entries.mapNotNull { obj ->
            val srcName = obj.str("bookSourceName")?.trim().orEmpty()
            val srcUrl = obj.str("bookSourceUrl")?.trim().orEmpty()
            if (srcName.isBlank() || srcUrl.isBlank()) return@mapNotNull null
            val group = obj.str("bookSourceGroup").orEmpty()
            val slug = stableId(srcUrl).take(10)
            val pkg = "legado.novel.$slug"
            val host = srcUrl.removePrefix("https://").removePrefix("http://").substringBefore('/')
            val favicon = host.takeIf { it.contains('.') }?.let {
                "https://www.google.com/s2/favicons?sz=128&domain=$it"
            }

            // Store the full Legado JSON definition in jarUrl so installing is instant & offline-ready
            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = if (group.isNotBlank()) "$srcName · $group" else srcName,
                packageName = pkg,
                apkUrl = "legado://$srcUrl",
                jarUrl = obj.toString(),
                iconUrl = favicon,
                versionName = "3.0",
                versionCode = 300,
                lang = inferLegadoLang(srcName, group, srcUrl),
                isNsfw = group.contains("18", true) || group.contains("nsfw", true),
                sources = listOf(
                    MangaSourceDescriptor(
                        id = stableId("legado_src:$srcUrl"),
                        name = srcName,
                        lang = inferLegadoLang(srcName, group, srcUrl).lowercase(),
                        baseUrl = srcUrl,
                        isVideo = false
                    )
                ),
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }

        val repoName = deriveLegadoRepoName(resolvedUrl)
        val repo = MangaRepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = repoName,
            description = "Legado 3.0 Novel BookSource Repository (${extensions.size} novel sources)",
            badgeLabel = "Legado",
            addedAtEpochMs = nowEpochMs,
            lastCheckedEpochMs = nowEpochMs,
            isHealthy = true
        )
        return ParsedAniyomiRepo(repo = repo, extensions = extensions)
    }

    /**
     * Expands any user-pasted GitHub repository URL (e.g. `https://github.com/owner/repo`)
     * into candidate raw JSON manifest URLs for AnymeX & Legado so users can add any repo effortlessly.
     */
    fun candidateManifestUrlsForGitHubRepo(inputUrl: String): List<String> {
        val clean = inputUrl.trim().trimEnd('/')
        val ghRegex = Regex("""^https?://github\.com/([^/]+)/([^/]+)(?:/tree/([^/]+))?$""")
        val m = ghRegex.matchEntire(clean) ?: return listOf(clean)
        val owner = m.groupValues[1]
        val repo = m.groupValues[2].removeSuffix(".git")
        val branch = m.groupValues[3].ifBlank { "main" }
        val branches = listOf(branch, "main", "master", "repo", "builds").distinct()
        val files = listOf(
            "anime_index.json",
            "index.json",
            "novel_index.json",
            "bookSource.json",
            "bookSources.json",
            "legado.json",
            "sources.json",
            "repo.json",
            "manifest.json"
        )
        return buildList {
            for (b in branches) {
                for (f in files) {
                    add("https://raw.githubusercontent.com/$owner/$repo/$b/$f")
                }
            }
        }
    }

    private fun extractObjects(root: JsonElement): List<JsonObject> = when (root) {
        is JsonArray -> root.mapNotNull { it as? JsonObject }
        is JsonObject -> {
            val nested = (root["extensions"] as? JsonArray)
                ?: (root["sources"] as? JsonArray)
                ?: (root["modules"] as? JsonArray)
            nested?.mapNotNull { it as? JsonObject } ?: listOf(root)
        }
        else -> emptyList()
    }

    private fun inferItemType(obj: JsonObject, url: String): Int {
        val lowerUrl = url.lowercase()
        val typeStr = (obj.str("type") ?: obj.str("mediaType")).orEmpty().lowercase()
        return when {
            "novel" in lowerUrl || "novel" in typeStr -> 2
            "anime" in lowerUrl || "anime" in typeStr || "video" in typeStr -> 1
            else -> 0
        }
    }

    private fun deriveAnymeXRepoName(url: String, isAnime: Boolean): String {
        val ownerRepo = Regex("""githubusercontent\.com/([^/]+)/([^/]+)/""").find(url)
        val label = ownerRepo?.let { "${it.groupValues[1]}/${it.groupValues[2]}" }
            ?: url.substringAfter("://").substringBefore('/')
        return if (isAnime) "AnymeX · $label" else "AnymeX Read · $label"
    }

    private fun deriveLegadoRepoName(url: String): String {
        val ownerRepo = Regex("""githubusercontent\.com/([^/]+)/([^/]+)/""").find(url)
        return ownerRepo?.let { "Legado · ${it.groupValues[1]}/${it.groupValues[2]}" }
            ?: "Legado BookSources"
    }

    private fun inferLegadoLang(name: String, group: String, url: String): String {
        val sample = "$name $group $url"
        return when {
            sample.any { it in '\u4E00'..'\u9FFF' } -> "ZH"
            "en" in group.lowercase() || ".com" in url -> "EN"
            else -> "MULTI"
        }
    }

    private fun resolveRelativeUrl(baseManifestUrl: String, target: String): String {
        if (target.startsWith("http://") || target.startsWith("https://")) return target
        val dir = baseManifestUrl.substringBeforeLast('/')
        return "$dir/${target.trimStart('/')}"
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
            .take(12).joinToString("") { "%02x".format(it) }
}
