// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.remote

import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoConfig
import com.kestrel.domain.model.RepoType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class CloudStreamRepoDto(
    val name: String = "Unnamed Repository",
    val description: String = "",
    val manifestVersion: Int = 1,
    val pluginLists: List<String> = emptyList(),
    val iconUrl: String? = null,
    val icon: String? = null,
    val logo: String? = null
)

@Serializable
data class CloudStreamPluginDto(
    val url: String = "",
    val name: String = "",
    val internalName: String = "",
    val version: Int = 1,
    val status: Int = 1,
    val language: String = "en",
    val authors: List<String> = emptyList(),
    val description: String = "",
    val iconUrl: String? = null,
    val tvTypes: List<String> = emptyList(),
    val apiVersion: Int = 1,
    val fileSize: Long? = null,
    val repositoryUrl: String? = null
)

@Serializable
data class StremioManifestDto(
    val id: String = "",
    val name: String = "",
    val version: String = "1.0.0",
    val description: String = "",
    val logo: String? = null,
    val types: List<String> = emptyList(),
    val catalogs: List<JsonElement> = emptyList(),
    val resources: List<JsonElement> = emptyList()
)

sealed interface ParsedRepoPayload {
    val repo: RepoConfig

    data class CloudStream(
        override val repo: RepoConfig,
        val pluginListUrls: List<String>,
        val inlinePlugins: List<PluginMetadata> = emptyList()
    ) : ParsedRepoPayload

    data class CloudStreamMega(
        override val repo: RepoConfig,
        val childRepoUrls: List<String>
    ) : ParsedRepoPayload

    data class Nuvio(
        override val repo: RepoConfig,
        val plugins: List<PluginMetadata>
    ) : ParsedRepoPayload

    data class Stremio(
        override val repo: RepoConfig,
        val addonPlugin: PluginMetadata
    ) : ParsedRepoPayload

    data class Vega(
        override val repo: RepoConfig,
        val plugins: List<PluginMetadata>
    ) : ParsedRepoPayload

    data class Zangetsu(
        override val repo: RepoConfig,
        val plugins: List<PluginMetadata>
    ) : ParsedRepoPayload

    data class SkyStream(
        override val repo: RepoConfig,
        val pluginListUrls: List<String>,
        val inlinePlugins: List<PluginMetadata> = emptyList()
    ) : ParsedRepoPayload

    data class SkyStreamMega(
        override val repo: RepoConfig,
        val childRepoUrls: List<String>
    ) : ParsedRepoPayload

    data class Hikari(
        override val repo: RepoConfig,
        val plugins: List<PluginMetadata>
    ) : ParsedRepoPayload

    data class AnymeX(
        override val repo: RepoConfig,
        val plugins: List<PluginMetadata>
    ) : ParsedRepoPayload

    data class Echo(
        override val repo: RepoConfig,
        val plugins: List<PluginMetadata>
    ) : ParsedRepoPayload

    data class Seanime(
        override val repo: RepoConfig,
        val plugins: List<PluginMetadata>
    ) : ParsedRepoPayload
}

@Singleton
class RepoJsonParser @Inject constructor(
    private val json: Json,
    private val anymeXAndLegadoParsers: AnymeXAndLegadoParsers
) {
    constructor(json: Json) : this(json, AnymeXAndLegadoParsers(json))
    fun detectType(rawJson: String, resolvedUrl: String = ""): RepoType {
        if (anymeXAndLegadoParsers.isSoraManifest(rawJson, resolvedUrl) ||
            anymeXAndLegadoParsers.isAnymeXManifest(rawJson, resolvedUrl)
        ) {
            return RepoType.ANYMEX
        }
        val root = json.parseToJsonElement(rawJson)
        if (root is JsonArray) {
            val objects = root.mapNotNull { it as? JsonObject }
            val firstObj = objects.firstOrNull()
            if (firstObj != null) {
                if (isEchoExtensionsArray(objects, resolvedUrl)) {
                    return RepoType.ECHO
                }
                if (isSeanimeMarketplaceArray(objects, resolvedUrl)) {
                    return RepoType.SEANIME
                }
                if ("display_name" in firstObj && "value" in firstObj) {
                    return RepoType.VEGA
                }
                if (objects.any { obj ->
                        val itemUrl = obj.stringField("url").orEmpty()
                        "packageName" in obj || itemUrl.endsWith(".sky", ignoreCase = true)
                    }
                ) {
                    return RepoType.SKYSTREAM
                }
                if (("filename" in firstObj || "file" in firstObj || "script" in firstObj || "supportedTypes" in firstObj) &&
                    "internalName" !in firstObj && "apiVersion" !in firstObj
                ) {
                    return RepoType.NUVIO
                }
            }
            return RepoType.CLOUDSTREAM
        }

        val obj: JsonObject = root.jsonObject
        return when {
            // Zangetsu index.json
            "sources" in obj && obj["sources"] is JsonArray -> RepoType.ZANGETSU
            // SkyStream mega_repo.json
            "repos" in obj && obj["repos"] is JsonArray -> RepoType.SKYSTREAM
            // Hikari repo.json or standalone Hikari JS extension manifest ({"name":"AnimeToast","type":"source","main":"main.js"})
            "plugins" in obj && obj["plugins"] is JsonArray -> RepoType.HIKARI
            isStandaloneHikariJsManifest(obj) -> RepoType.HIKARI
            // Nuvio manifests (check before manifestVersion because some Nuvio manifests include manifestVersion)
            "scrapers" in obj || "providers" in obj -> RepoType.NUVIO
            // SkyStream repo.json (uses packageName or id + pluginLists)
            "pluginLists" in obj && ("packageName" in obj || "id" in obj) -> RepoType.SKYSTREAM
            // CloudStream repo.json (note: SkyStream repos without packageName are auto-upgraded when pluginLists contain .sky)
            "pluginLists" in obj || "manifestVersion" in obj -> RepoType.CLOUDSTREAM
            // Stremio addon manifest
            ("resources" in obj || "catalogs" in obj) && "id" in obj -> RepoType.STREMIO
            resolvedUrl.endsWith("/manifest.json", ignoreCase = true) && "id" in obj -> RepoType.STREMIO
            else -> throw IllegalArgumentException("Unrecognized repository manifest format")
        }
    }

    fun parseRepositoryManifest(
        rawInputUrl: String,
        resolvedUrl: String,
        rawJson: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ParsedRepoPayload {
        val type = detectType(rawJson, resolvedUrl)
        val repoId = stableId("${type.name}:$resolvedUrl")
        val root = json.parseToJsonElement(rawJson)

        return when (type) {
            RepoType.CLOUDSTREAM -> {
                if (root is JsonArray && isCloudStreamMegaArray(root)) {
                    val childRepoUrls = parseCloudStreamMegaUrls(rawJson)
                    val repo = RepoConfig(
                        id = repoId,
                        url = rawInputUrl,
                        resolvedUrl = resolvedUrl,
                        name = "CloudStream MegaRepo",
                        description = "CloudStream Mega repository index (${childRepoUrls.size} repos)",
                        type = RepoType.CLOUDSTREAM,
                        iconUrl = resolveRepoIconUrl(null, resolvedUrl, rawInputUrl),
                        manifestVersion = 1,
                        pluginListUrls = childRepoUrls,
                        addedAtEpochMs = nowEpochMs,
                        lastCheckedEpochMs = nowEpochMs,
                        isHealthy = true
                    )
                    return ParsedRepoPayload.CloudStreamMega(
                        repo = repo,
                        childRepoUrls = childRepoUrls
                    )
                }
                if (root is JsonArray) {
                    val repoName = deriveRepoLabel(resolvedUrl, "CloudStream Plugins")
                    val repo = RepoConfig(
                        id = repoId,
                        url = rawInputUrl,
                        resolvedUrl = resolvedUrl,
                        name = repoName,
                        description = "Direct plugins.json repository",
                        type = RepoType.CLOUDSTREAM,
                        iconUrl = resolveRepoIconUrl(null, resolvedUrl, rawInputUrl),
                        manifestVersion = 1,
                        pluginListUrls = listOf(resolvedUrl),
                        addedAtEpochMs = nowEpochMs,
                        lastCheckedEpochMs = nowEpochMs,
                        isHealthy = true
                    )
                    val inline = parseCloudStreamPluginsList(
                        repoId = repoId,
                        listUrl = resolvedUrl,
                        rawJson = rawJson,
                        supportedApiVersion = 1
                    )
                    return ParsedRepoPayload.CloudStream(
                        repo = repo,
                        pluginListUrls = emptyList(),
                        inlinePlugins = inline
                    )
                }

                val dto = json.decodeFromString(CloudStreamRepoDto.serializer(), rawJson)
                val resolvedLists = dto.pluginLists.map { rewriteGitUrl(resolveRelativeUrl(resolvedUrl, it)) }
                val explicitIcon = dto.iconUrl ?: dto.icon ?: dto.logo
                ParsedRepoPayload.CloudStream(
                    repo = RepoConfig(
                        id = repoId,
                        url = rawInputUrl,
                        resolvedUrl = resolvedUrl,
                        name = dto.name.ifBlank { "CloudStream Repository" },
                        description = dto.description,
                        type = RepoType.CLOUDSTREAM,
                        iconUrl = resolveRepoIconUrl(explicitIcon, resolvedUrl, rawInputUrl),
                        manifestVersion = dto.manifestVersion,
                        pluginListUrls = resolvedLists,
                        addedAtEpochMs = nowEpochMs,
                        lastCheckedEpochMs = nowEpochMs,
                        isHealthy = true
                    ),
                    pluginListUrls = resolvedLists
                )
            }

            RepoType.NUVIO -> parseNuvioPayload(
                repoId = repoId,
                rawInputUrl = rawInputUrl,
                resolvedUrl = resolvedUrl,
                root = root,
                nowEpochMs = nowEpochMs
            )

            RepoType.STREMIO -> {
                val dto = json.decodeFromString(StremioManifestDto.serializer(), rawJson)
                val repo = RepoConfig(
                    id = repoId,
                    url = rawInputUrl,
                    resolvedUrl = resolvedUrl,
                    name = dto.name.ifBlank { dto.id.ifBlank { "Stremio Add-on" } },
                    description = dto.description,
                    type = RepoType.STREMIO,
                    iconUrl = resolveRepoIconUrl(dto.logo, resolvedUrl, rawInputUrl),
                    manifestVersion = 1,
                    addedAtEpochMs = nowEpochMs,
                    lastCheckedEpochMs = nowEpochMs,
                    isHealthy = true
                )
                val internal = dto.id.ifBlank { repoId }
                val addon = PluginMetadata(
                    id = stableId("$repoId:$internal"),
                    repoId = repoId,
                    repoType = RepoType.STREMIO,
                    internalName = internal,
                    displayName = dto.name.ifBlank { internal },
                    downloadUrl = resolvedUrl,
                    version = parseSemverMajorMinor(dto.version),
                    apiVersion = 1,
                    status = 1,
                    language = "multi",
                    description = dto.description,
                    iconUrl = dto.logo?.let { expandIconSize(resolveRelativeUrl(resolvedUrl, it)) },
                    tvTypes = dto.types,
                    isEnabled = true,
                    installState = PluginInstallState.INSTALLED
                )
                ParsedRepoPayload.Stremio(repo = repo, addonPlugin = addon)
            }

            RepoType.VEGA -> parseVegaPayload(
                repoId = repoId,
                rawInputUrl = rawInputUrl,
                resolvedUrl = resolvedUrl,
                array = root.jsonArray,
                nowEpochMs = nowEpochMs
            )

            RepoType.ZANGETSU -> parseZangetsuPayload(
                repoId = repoId,
                rawInputUrl = rawInputUrl,
                resolvedUrl = resolvedUrl,
                obj = root.jsonObject,
                nowEpochMs = nowEpochMs
            )

            RepoType.SKYSTREAM -> parseSkyStreamPayload(
                repoId = repoId,
                rawInputUrl = rawInputUrl,
                resolvedUrl = resolvedUrl,
                root = root,
                nowEpochMs = nowEpochMs
            )

            RepoType.ANYMEX -> {
                val parsedAnymeX = anymeXAndLegadoParsers.parseAnymeXVideoRepo(
                    rawInputUrl = rawInputUrl,
                    resolvedUrl = resolvedUrl,
                    rawJson = rawJson,
                    nowEpochMs = nowEpochMs
                )
                ParsedRepoPayload.AnymeX(
                    repo = parsedAnymeX.repo,
                    plugins = parsedAnymeX.animePlugins
                )
            }
            RepoType.LEGADO,
            RepoType.HOME_SERVER -> throw IllegalArgumentException(
                "${type.name} repositories are not parsed by RepoJsonParser"
            )

            RepoType.HIKARI -> parseHikariPayload(
                repoId = repoId,
                rawInputUrl = rawInputUrl,
                resolvedUrl = resolvedUrl,
                obj = root.jsonObject,
                nowEpochMs = nowEpochMs
            )
            RepoType.ECHO -> parseEchoPayload(
                repoId = repoId,
                rawInputUrl = rawInputUrl,
                resolvedUrl = resolvedUrl,
                array = root.jsonArray,
                nowEpochMs = nowEpochMs
            )
            RepoType.SEANIME -> parseSeanimePayload(
                repoId = repoId,
                rawInputUrl = rawInputUrl,
                resolvedUrl = resolvedUrl,
                array = root.jsonArray,
                nowEpochMs = nowEpochMs
            )
        }
    }

    private fun isEchoExtensionsArray(objects: List<JsonObject>, resolvedUrl: String): Boolean {
        if (resolvedUrl.contains("echo_extensions", ignoreCase = true)) return true
        return objects.any { obj ->
            val t = (obj["type"] as? JsonPrimitive)?.contentOrNull?.lowercase().orEmpty()
            "updateUrl" in obj && (t == "music" || t == "lyrics" || t == "tracker" || t == "misc")
        }
    }

    private fun isSeanimeMarketplaceArray(objects: List<JsonObject>, resolvedUrl: String): Boolean {
        if (resolvedUrl.contains("seanime", ignoreCase = true) && objects.any { "manifestURI" in it }) return true
        return objects.any { obj ->
            val t = (obj["type"] as? JsonPrimitive)?.contentOrNull?.lowercase().orEmpty()
            "manifestURI" in obj && (
                t == "onlinestream-provider" ||
                    t == "manga-provider" ||
                    t == "anime-torrent-provider" ||
                    t == "custom-source" ||
                    t == "plugin"
                )
        }
    }

    private fun parseEchoPayload(
        repoId: String,
        rawInputUrl: String,
        resolvedUrl: String,
        array: JsonArray,
        nowEpochMs: Long
    ): ParsedRepoPayload.Echo {
        val repoName = when {
            resolvedUrl.contains("itsmechinmoy", true) -> "All-in-One Echo"
            resolvedUrl.contains("LuftVerbot", true) -> "EchoDown"
            else -> deriveRepoLabel(resolvedUrl, "Echo Extensions")
        }
        val repo = RepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = repoName,
            description = "Echo Music, Radio, Lyrics & Video Extensions",
            type = RepoType.ECHO,
            iconUrl = resolveRepoIconUrl(null, resolvedUrl, rawInputUrl),
            manifestVersion = 1,
            addedAtEpochMs = nowEpochMs,
            lastCheckedEpochMs = nowEpochMs,
            isHealthy = true
        )
        val plugins = array.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val subtitle = (obj["subtitle"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val echoType = (obj["type"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase().orEmpty()
            val updateUrl = (obj["updateUrl"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val pageUrl = (obj["url"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val icon = (obj["iconUrl"] as? JsonPrimitive)?.contentOrNull?.trim()
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            if (echoType == "tracker") return@mapNotNull null
            val downloadUrl = updateUrl.ifBlank { pageUrl }
            if (downloadUrl.isBlank()) return@mapNotNull null

            val blob = "$id $name $subtitle".lowercase()
            val isVideo = blob.contains("anime") || blob.contains("anikoto") ||
                blob.contains("anidb") || blob.contains("kisskh") ||
                blob.contains("torrentio") || blob.contains("iptv") ||
                blob.contains("movie") || blob.contains("tv show") || blob.contains("drama")
            val tvTypes = when {
                echoType == "lyrics" -> listOf("Lyrics", "Music")
                isVideo && blob.contains("iptv") -> listOf("Live")
                isVideo && (blob.contains("anime") || blob.contains("anikoto") || blob.contains("anidb")) -> listOf("Anime")
                isVideo -> listOf("Movie", "TvSeries")
                else -> listOf("Music")
            }
            PluginMetadata(
                id = stableId("$repoId:echo:$id"),
                repoId = repoId,
                repoType = RepoType.ECHO,
                internalName = id,
                displayName = name,
                downloadUrl = downloadUrl,
                version = 1,
                apiVersion = 1,
                status = 1,
                language = "multi",
                description = subtitle.ifBlank { if (isVideo) "Echo Video Provider" else "Echo Music Provider" },
                iconUrl = icon?.takeIf { it.startsWith("http") },
                tvTypes = tvTypes,
                repositoryUrl = pageUrl.takeIf { it.isNotBlank() } ?: rawInputUrl
            )
        }.distinctBy { it.id }
        return ParsedRepoPayload.Echo(repo = repo, plugins = plugins)
    }

    private fun parseSeanimePayload(
        repoId: String,
        rawInputUrl: String,
        resolvedUrl: String,
        array: JsonArray,
        nowEpochMs: Long
    ): ParsedRepoPayload.Seanime {
        val repoName = when {
            resolvedUrl.contains("Seanime-contributions", true) -> "Seanime Providers (Pal)"
            resolvedUrl.contains("Bas1874", true) -> "Bas1874 Seanime Marketplace"
            else -> deriveRepoLabel(resolvedUrl, "Seanime Extensions")
        }
        val repo = RepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = repoName,
            description = "Seanime Anime & OnlineStream Providers",
            type = RepoType.SEANIME,
            iconUrl = resolveRepoIconUrl(null, resolvedUrl, rawInputUrl),
            manifestVersion = 1,
            addedAtEpochMs = nowEpochMs,
            lastCheckedEpochMs = nowEpochMs,
            isHealthy = true
        )
        val plugins = array.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val kind = (obj["type"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase().orEmpty()
            // Route manga-provider exclusively to Manga tab (parsed by AniyomiRepoParser)
            if (kind == "manga-provider" || kind == "plugin") return@mapNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val manifestUri = (obj["manifestURI"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (id.isBlank() || name.isBlank() || manifestUri.isBlank()) return@mapNotNull null
            val desc = (obj["description"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val icon = (obj["icon"] as? JsonPrimitive)?.contentOrNull?.trim()
            val author = (obj["author"] as? JsonPrimitive)?.contentOrNull?.trim()
            val lang = (obj["lang"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty().ifBlank { "en" }
            val versionStr = (obj["version"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val tvTypes = when (kind) {
                "anime-torrent-provider" -> listOf("Anime", "Movie")
                else -> listOf("Anime", "TvSeries")
            }
            PluginMetadata(
                id = stableId("$repoId:seanime:$id"),
                repoId = repoId,
                repoType = RepoType.SEANIME,
                internalName = id,
                displayName = name,
                downloadUrl = rewriteGitUrl(manifestUri),
                version = parseSemverMajorMinor(versionStr.ifBlank { "1.0.0" }),
                apiVersion = 1,
                status = 1,
                language = lang,
                authors = listOfNotNull(author?.takeIf { it.isNotBlank() }),
                description = desc.ifBlank { "Seanime $kind" },
                iconUrl = icon?.takeIf { it.startsWith("http") },
                tvTypes = tvTypes,
                repositoryUrl = rawInputUrl
            )
        }.distinctBy { it.id }
        return ParsedRepoPayload.Seanime(repo = repo, plugins = plugins)
    }

    private fun parseVegaPayload(
        repoId: String,
        rawInputUrl: String,
        resolvedUrl: String,
        array: JsonArray,
        nowEpochMs: Long
    ): ParsedRepoPayload.Vega {
        val baseUrl = resolvedUrl.substringBeforeLast('/', missingDelimiterValue = resolvedUrl)
        val ownerName = extractRepoOwner(resolvedUrl)
        val repoName = if (!ownerName.isNullOrBlank()) "$ownerName Vega Providers" else "Vega Providers"

        val repo = RepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = repoName,
            description = "Vega modular JavaScript providers",
            type = RepoType.VEGA,
            iconUrl = resolveRepoIconUrl(null, resolvedUrl, rawInputUrl),
            manifestVersion = 1,
            pluginListUrls = listOf(resolvedUrl),
            addedAtEpochMs = nowEpochMs,
            lastCheckedEpochMs = nowEpochMs,
            isHealthy = true
        )

        val plugins = array.mapIndexedNotNull { _, el ->
            val item = el as? JsonObject ?: return@mapIndexedNotNull null
            val disabled = (item["disabled"] as? JsonPrimitive)?.booleanOrNull ?: false
            if (disabled) return@mapIndexedNotNull null
            val value = item.stringField("value")?.trim()?.takeIf { it.isNotBlank() }
                ?: return@mapIndexedNotNull null
            val displayName = item.stringField("display_name")?.trim()?.ifBlank { value } ?: value
            val versionStr = item.primitiveText("version") ?: "1"
            val providerType = item.stringField("type")?.trim().orEmpty()
            val iconUrl = item.stringField("icon")?.takeIf { it.isNotBlank() }?.let {
                expandIconSize(rewriteGitUrl(resolveRelativeUrl(resolvedUrl, it)))
            }

            PluginMetadata(
                id = stableId("$repoId:$value"),
                repoId = repoId,
                repoType = RepoType.VEGA,
                internalName = value,
                displayName = displayName,
                downloadUrl = "vega://$baseUrl/dist/$value",
                version = parseSemverMajorMinor(versionStr),
                apiVersion = 1,
                status = 1,
                language = "en",
                description = if (providerType.isNotBlank()) "Vega $providerType provider ($value)" else "Vega provider",
                iconUrl = iconUrl,
                tvTypes = listOfNotNull(providerType.takeIf { it.isNotBlank() }),
                isEnabled = false,
                installState = PluginInstallState.NOT_INSTALLED
            )
        }

        return ParsedRepoPayload.Vega(repo = repo, plugins = plugins)
    }

    private fun parseZangetsuPayload(
        repoId: String,
        rawInputUrl: String,
        resolvedUrl: String,
        obj: JsonObject,
        nowEpochMs: Long
    ): ParsedRepoPayload.Zangetsu {
        val repoName = obj.stringField("name")?.ifBlank { null } ?: "Zangetsu Providers"
        val repoDesc = obj.stringField("description").orEmpty()
        val sources = obj["sources"]?.jsonArray ?: JsonArray(emptyList())

        val explicitZangetsuIcon = obj.stringField("iconUrl") ?: obj.stringField("icon") ?: obj.stringField("logo")
        val repo = RepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = repoName,
            description = repoDesc,
            type = RepoType.ZANGETSU,
            iconUrl = resolveRepoIconUrl(explicitZangetsuIcon, resolvedUrl, rawInputUrl),
            manifestVersion = 1,
            pluginListUrls = listOf(resolvedUrl),
            addedAtEpochMs = nowEpochMs,
            lastCheckedEpochMs = nowEpochMs,
            isHealthy = true
        )

        val plugins = sources.mapIndexedNotNull { index, el ->
            val item = el as? JsonObject ?: return@mapIndexedNotNull null
            val filePath = item.stringField("file")?.trim()?.takeIf { it.isNotBlank() }
                ?: return@mapIndexedNotNull null
            val internal = item.stringField("id")?.trim()?.ifBlank { null }
                ?: filePath.substringAfterLast('/').removeSuffix(".js").ifBlank { "zangetsu_$index" }
            val displayName = item.stringField("name")?.trim()?.ifBlank { internal } ?: internal
            val downloadUrl = rewriteGitUrl(resolveRelativeUrl(resolvedUrl, filePath))
            val logoPath = item.stringField("logo")?.takeIf { it.isNotBlank() }
            val iconUrl = logoPath?.let { expandIconSize(rewriteGitUrl(resolveRelativeUrl(resolvedUrl, it))) }
            val versionStr = item.primitiveText("version") ?: "1"
            val lang = item.stringField("lang")?.ifBlank { null } ?: "en"
            val mediaType = item.stringField("type")?.trim()?.takeIf { it.isNotBlank() }
            val isNsfw = (item["nsfw"] as? JsonPrimitive)?.booleanOrNull ?: false

            PluginMetadata(
                id = stableId("$repoId:$internal"),
                repoId = repoId,
                repoType = RepoType.ZANGETSU,
                internalName = internal,
                displayName = displayName,
                downloadUrl = downloadUrl,
                version = parseSemverMajorMinor(versionStr),
                apiVersion = 1,
                status = 1,
                language = lang,
                description = if (isNsfw) "NSFW · Zangetsu provider" else "Zangetsu provider",
                iconUrl = iconUrl,
                tvTypes = listOfNotNull(mediaType),
                isEnabled = false,
                installState = PluginInstallState.NOT_INSTALLED
            )
        }

        return ParsedRepoPayload.Zangetsu(repo = repo, plugins = plugins)
    }

    private fun parseSkyStreamPayload(
        repoId: String,
        rawInputUrl: String,
        resolvedUrl: String,
        root: JsonElement,
        nowEpochMs: Long
    ): ParsedRepoPayload {
        if (root is JsonArray) {
            val repoName = deriveRepoLabel(resolvedUrl, "SkyStream Plugins")
            val repo = RepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = repoName,
                description = "SkyStream plugins repository",
                type = RepoType.SKYSTREAM,
                iconUrl = resolveRepoIconUrl(null, resolvedUrl, rawInputUrl),
                manifestVersion = 1,
                pluginListUrls = listOf(resolvedUrl),
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            )
            val inline = parseSkyStreamPluginsList(
                repoId = repoId,
                listUrl = resolvedUrl,
                rawJson = root.toString()
            )
            return ParsedRepoPayload.SkyStream(
                repo = repo,
                pluginListUrls = emptyList(),
                inlinePlugins = inline
            )
        }

        val obj = root.jsonObject
        val name = obj.stringField("name")?.ifBlank { null } ?: "SkyStream Repository"
        val description = obj.stringField("description").orEmpty()
        val manifestVersion = (obj["manifestVersion"] as? JsonPrimitive)?.intOrNull ?: 1

        if ("repos" in obj && obj["repos"] is JsonArray) {
            val childRepos = obj.stringListField("repos").map {
                rewriteGitUrl(resolveRelativeUrl(resolvedUrl, it))
            }
            val explicitIcon = obj.stringField("iconUrl") ?: obj.stringField("icon") ?: obj.stringField("logo")
            val repo = RepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = name,
                description = description,
                type = RepoType.SKYSTREAM,
                iconUrl = resolveRepoIconUrl(explicitIcon, resolvedUrl, rawInputUrl),
                manifestVersion = manifestVersion,
                pluginListUrls = childRepos,
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            )
            return ParsedRepoPayload.SkyStreamMega(
                repo = repo,
                childRepoUrls = childRepos
            )
        }

        val resolvedLists = obj.stringListField("pluginLists").map {
            rewriteGitUrl(resolveRelativeUrl(resolvedUrl, it))
        }
        val explicitIcon = obj.stringField("iconUrl") ?: obj.stringField("icon") ?: obj.stringField("logo")
        val repo = RepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = name,
            description = description,
            type = RepoType.SKYSTREAM,
            iconUrl = resolveRepoIconUrl(explicitIcon, resolvedUrl, rawInputUrl),
            manifestVersion = manifestVersion,
            pluginListUrls = resolvedLists,
            addedAtEpochMs = nowEpochMs,
            lastCheckedEpochMs = nowEpochMs,
            isHealthy = true
        )
        return ParsedRepoPayload.SkyStream(
            repo = repo,
            pluginListUrls = resolvedLists
        )
    }

    private fun isStandaloneHikariJsManifest(obj: JsonObject): Boolean {
        if ("resources" in obj || "catalogs" in obj) return false
        val mainScript = obj.stringField("main") ?: obj.stringField("script") ?: obj.stringField("entry") ?: return false
        if (!mainScript.substringBefore('?').endsWith(".js", ignoreCase = true)) return false
        val kind = obj.stringField("type")?.lowercase().orEmpty()
        return kind in setOf("source", "plugin", "extension", "anime", "manga", "hikari", "")
    }

    private fun parseHikariPayload(
        repoId: String,
        rawInputUrl: String,
        resolvedUrl: String,
        obj: JsonObject,
        nowEpochMs: Long
    ): ParsedRepoPayload.Hikari {
        val repoName = obj.stringField("name")?.ifBlank { null } ?: "Hikari Extensions"
        val repoDesc = obj.stringField("description").orEmpty()
        val pluginsArr = obj["plugins"]?.jsonArray

        val explicitHikariIcon = obj.stringField("iconUrl") ?: obj.stringField("icon") ?: obj.stringField("logo")
        val repo = RepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = repoName,
            description = repoDesc,
            type = RepoType.HIKARI,
            iconUrl = resolveRepoIconUrl(explicitHikariIcon, resolvedUrl, rawInputUrl),
            manifestVersion = 1,
            pluginListUrls = listOf(resolvedUrl),
            addedAtEpochMs = nowEpochMs,
            lastCheckedEpochMs = nowEpochMs,
            isHealthy = true
        )

        if (pluginsArr == null && isStandaloneHikariJsManifest(obj)) {
            val mainScript = (obj.stringField("main") ?: obj.stringField("script") ?: obj.stringField("entry")).orEmpty()
            val resolvedDownload = rewriteGitUrl(resolveRelativeUrl(resolvedUrl, mainScript))
            val internal = obj.stringField("id")?.ifBlank { null }
                ?: repoName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val version = (obj["version"] as? JsonPrimitive)?.intOrNull
                ?: obj.primitiveText("version")?.let { parseSemverMajorMinor(it) }
                ?: 1
            val iconUrl = explicitHikariIcon?.takeIf { it.isNotBlank() }?.let {
                expandIconSize(rewriteGitUrl(resolveRelativeUrl(resolvedUrl, it)))
            } ?: resolveRepoIconUrl(null, resolvedUrl, rawInputUrl)
            val tvTypes = obj.stringListField("tvTypes").ifEmpty { listOf("Anime") }
            val single = PluginMetadata(
                id = stableId("$repoId:$internal"),
                repoId = repoId,
                repoType = RepoType.HIKARI,
                internalName = internal,
                displayName = repoName,
                downloadUrl = resolvedDownload,
                version = version,
                apiVersion = 1,
                status = 1,
                language = obj.stringField("language")?.ifBlank { null } ?: "en",
                authors = obj.stringListField("authors"),
                description = repoDesc,
                iconUrl = iconUrl,
                tvTypes = tvTypes,
                isEnabled = false,
                installState = PluginInstallState.NOT_INSTALLED
            )
            return ParsedRepoPayload.Hikari(repo = repo, plugins = listOf(single))
        }

        val plugins = (pluginsArr ?: JsonArray(emptyList())).mapIndexedNotNull { index, el ->
            val item = el as? JsonObject ?: return@mapIndexedNotNull null
            val url = item.stringField("url")?.trim()?.takeIf { it.isNotBlank() }
                ?: return@mapIndexedNotNull null
            val displayName = item.stringField("name")?.trim()?.ifBlank { null }
                ?: url.substringAfterLast('/').removeSuffix(".hiki").ifBlank { "hikari_$index" }
            val internal = url.substringAfterLast('/').removeSuffix(".hiki").ifBlank { displayName }
            val resolvedDownload = rewriteGitUrl(resolveRelativeUrl(resolvedUrl, url))
            val version = (item["version"] as? JsonPrimitive)?.intOrNull
                ?: item.primitiveText("version")?.let { parseSemverMajorMinor(it) }
                ?: 1
            val iconUrl = item.stringField("iconUrl")?.takeIf { it.isNotBlank() }?.let {
                expandIconSize(rewriteGitUrl(resolveRelativeUrl(resolvedUrl, it)))
            }

            PluginMetadata(
                id = stableId("$repoId:$internal"),
                repoId = repoId,
                repoType = RepoType.HIKARI,
                internalName = internal,
                displayName = displayName,
                downloadUrl = resolvedDownload,
                version = version,
                apiVersion = 1,
                status = 1,
                language = item.stringField("language")?.ifBlank { null } ?: "en",
                authors = item.stringListField("authors"),
                description = item.stringField("description").orEmpty(),
                iconUrl = iconUrl,
                tvTypes = item.stringListField("tvTypes"),
                isEnabled = false,
                installState = PluginInstallState.NOT_INSTALLED
            )
        }

        return ParsedRepoPayload.Hikari(repo = repo, plugins = plugins)
    }

    private fun parseNuvioPayload(
        repoId: String,
        rawInputUrl: String,
        resolvedUrl: String,
        root: JsonElement,
        nowEpochMs: Long
    ): ParsedRepoPayload.Nuvio {
        val obj = root as? JsonObject
        val repoName = obj?.stringField("name")?.ifBlank { null } ?: "Nuvio Scrapers"
        val repoDesc = obj?.stringField("description").orEmpty()
        val manifestBaseUrl = obj?.stringField("baseUrl")?.takeIf { it.isNotBlank() } ?: resolvedUrl
        val scraperArray = when {
            root is JsonArray -> root
            obj != null && "scrapers" in obj && obj["scrapers"] is JsonArray -> obj["scrapers"]!!.jsonArray
            obj != null && "providers" in obj && obj["providers"] is JsonArray -> obj["providers"]!!.jsonArray
            else -> JsonArray(emptyList())
        }

        val explicitNuvioIcon = obj?.stringField("iconUrl") ?: obj?.stringField("icon") ?: obj?.stringField("logo")
        val repo = RepoConfig(
            id = repoId,
            url = rawInputUrl,
            resolvedUrl = resolvedUrl,
            name = repoName,
            description = repoDesc,
            type = RepoType.NUVIO,
            iconUrl = resolveRepoIconUrl(explicitNuvioIcon, resolvedUrl, rawInputUrl),
            manifestVersion = 1,
            addedAtEpochMs = nowEpochMs,
            lastCheckedEpochMs = nowEpochMs,
            isHealthy = true
        )

        val plugins = scraperArray.mapIndexedNotNull { index, el ->
            val item = el as? JsonObject ?: return@mapIndexedNotNull null
            val scriptPath = listOf("url", "rawUrl", "scriptUrl", "filename", "file", "script", "path")
                .firstNotNullOfOrNull { key -> item.stringField(key)?.takeIf { it.isNotBlank() } }
                ?: return@mapIndexedNotNull null
            val scriptUrl = rewriteGitUrl(resolveRelativeUrl(manifestBaseUrl, scriptPath))
            val name = item.stringField("name")?.ifBlank { null }
            val internal = item.stringField("id")?.ifBlank { null }
                ?: name
                ?: scriptPath.substringAfterLast('/').removeSuffix(".js").ifBlank { "scraper_$index" }
            val langs = item.stringListField("contentLanguage") + item.stringListField("language")
            val primaryLang = langs.firstOrNull { it.isNotBlank() }
                ?: item.stringField("language")?.ifBlank { null }
                ?: "en"
            val authors = (item.stringListField("authors") + listOfNotNull(item.stringField("author")))
                .filter { it.isNotBlank() }
                .distinct()
            val supportedTypes = (item.stringListField("supportedTypes") +
                item.stringListField("tvTypes") +
                item.stringListField("types")).distinct()
            val logoPath = item.stringField("logo") ?: item.stringField("icon") ?: item.stringField("iconUrl")
            val iconUrl = logoPath?.takeIf { it.isNotBlank() }?.let {
                expandIconSize(rewriteGitUrl(resolveRelativeUrl(manifestBaseUrl, it)))
            }
            val versionStr = item.primitiveText("version") ?: "1"
            val versionInt = parseSemverMajorMinor(versionStr)

            PluginMetadata(
                id = stableId("$repoId:$internal"),
                repoId = repoId,
                repoType = RepoType.NUVIO,
                internalName = internal,
                displayName = name ?: internal,
                downloadUrl = scriptUrl,
                version = versionInt,
                apiVersion = 1,
                status = 1,
                language = primaryLang,
                authors = authors,
                description = item.stringField("description").orEmpty(),
                iconUrl = iconUrl,
                tvTypes = supportedTypes,
                isEnabled = false,
                installState = PluginInstallState.NOT_INSTALLED
            )
        }

        return ParsedRepoPayload.Nuvio(repo = repo, plugins = plugins)
    }

    fun isSkyStreamPluginsList(rawJson: String): Boolean {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() as? JsonArray ?: return false
        return root.any { el ->
            val obj = el as? JsonObject ?: return@any false
            val url = obj.stringField("url").orEmpty()
            "packageName" in obj || url.endsWith(".sky", ignoreCase = true)
        }
    }

    fun parseSkyStreamPluginsList(
        repoId: String,
        listUrl: String,
        rawJson: String
    ): List<PluginMetadata> {
        val array = json.parseToJsonElement(rawJson).jsonArray
        return array.mapIndexedNotNull { index, el ->
            val obj = el as? JsonObject ?: return@mapIndexedNotNull null
            val url = obj.stringField("url").orEmpty()
            val name = obj.stringField("name").orEmpty()
            val pkg = obj.stringField("packageName").orEmpty()
            if (url.isBlank() || (pkg.isBlank() && name.isBlank())) {
                return@mapIndexedNotNull null
            }
            val internal = pkg.ifBlank { name.ifBlank { "sky_$index" } }
            val display = name.ifBlank { internal }
            val resolvedDownload = rewriteGitUrl(resolveRelativeUrl(listUrl, url))
            val version = (obj["version"] as? JsonPrimitive)?.intOrNull
                ?: obj.primitiveText("version")?.let { parseSemverMajorMinor(it) }
                ?: 1
            val langs = obj.stringListField("languages") + listOfNotNull(obj.stringField("language"))
            val primaryLang = langs.firstOrNull { it.isNotBlank() } ?: "en"
            val authors = obj.stringListField("authors")
            val description = obj.stringField("description").orEmpty()
            val iconUrl = (obj.stringField("iconUrl") ?: obj.stringField("icon"))
                ?.takeIf { it.isNotBlank() }
                ?.let { expandIconSize(rewriteGitUrl(resolveRelativeUrl(listUrl, it))) }
            val tvTypes = (obj.stringListField("categories") + obj.stringListField("tvTypes")).distinct()
            val repositoryUrl = obj.stringField("baseUrl")?.takeIf { it.isNotBlank() }

            PluginMetadata(
                id = stableId("$repoId:$internal"),
                repoId = repoId,
                repoType = RepoType.SKYSTREAM,
                internalName = internal,
                displayName = display,
                downloadUrl = resolvedDownload,
                version = version,
                apiVersion = 1,
                status = 1,
                language = primaryLang,
                authors = authors,
                description = description,
                iconUrl = iconUrl,
                tvTypes = tvTypes,
                repositoryUrl = repositoryUrl,
                isEnabled = false,
                installState = PluginInstallState.NOT_INSTALLED
            )
        }
    }

    fun parseCloudStreamPluginsList(
        repoId: String,
        listUrl: String,
        rawJson: String,
        supportedApiVersion: Int
    ): List<PluginMetadata> {
        val array = json.parseToJsonElement(rawJson).jsonArray
        return array.mapIndexedNotNull { index, el ->
            val obj = el as? JsonObject ?: return@mapIndexedNotNull null
            val url = obj.stringField("url").orEmpty()
            val name = obj.stringField("name").orEmpty()
            val internalName = obj.stringField("internalName").orEmpty()
            if (url.isBlank() || (internalName.isBlank() && name.isBlank())) {
                return@mapIndexedNotNull null
            }
            val internal = internalName.ifBlank { name }
            val display = name.ifBlank { internal }
            val resolvedDownload = rewriteGitUrl(resolveRelativeUrl(listUrl, url))
            val apiVersion = (obj["apiVersion"] as? JsonPrimitive)?.intOrNull ?: 1
            val version = (obj["version"] as? JsonPrimitive)?.intOrNull
                ?: obj.primitiveText("version")?.let { parseSemverMajorMinor(it) }
                ?: 1
            val status = (obj["status"] as? JsonPrimitive)?.intOrNull ?: 1
            val language = obj.stringField("language")?.ifBlank { null } ?: "en"
            val authors = obj.stringListField("authors")
            val description = obj.stringField("description").orEmpty()
            val iconUrl = obj.stringField("iconUrl")?.takeIf { it.isNotBlank() }?.let {
                expandIconSize(rewriteGitUrl(resolveRelativeUrl(listUrl, it)))
            }
            val tvTypes = obj.stringListField("tvTypes")
            val fileSize = (obj["fileSize"] as? JsonPrimitive)?.longOrNull
            val repositoryUrl = obj.stringField("repositoryUrl")?.takeIf { it.isNotBlank() }
            val supported = apiVersion in 0..supportedApiVersion

            PluginMetadata(
                id = stableId("$repoId:$internal"),
                repoId = repoId,
                repoType = RepoType.CLOUDSTREAM,
                internalName = internal,
                displayName = display,
                downloadUrl = resolvedDownload,
                version = version,
                apiVersion = apiVersion,
                status = status,
                language = language,
                authors = authors,
                description = description,
                iconUrl = iconUrl,
                tvTypes = tvTypes,
                fileSizeBytes = fileSize,
                repositoryUrl = repositoryUrl,
                isEnabled = false,
                installState = if (supported) {
                    PluginInstallState.NOT_INSTALLED
                } else {
                    PluginInstallState.UNSUPPORTED_API
                },
                lastError = if (supported) null else "Requires API v$apiVersion (supported: v$supportedApiVersion)"
            )
        }
    }

    fun parseCloudStreamMegaUrls(rawJson: String): List<String> {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() as? JsonArray
            ?: return emptyList()
        return root.mapNotNull { el ->
            val rawUrl = when (el) {
                is JsonPrimitive -> el.takeIf { it.isString }?.contentOrNull?.trim()
                is JsonObject -> el.stringField("url")?.trim()
                else -> null
            }
            rawUrl?.takeIf {
                it.startsWith("http://", ignoreCase = true) ||
                    it.startsWith("https://", ignoreCase = true)
            }?.let { rewriteGitUrl(it) }
        }
            .filterNot { it.contains("self-similarity/MegaRepo", ignoreCase = true) }
            .distinct()
    }

    private fun isCloudStreamMegaArray(array: JsonArray): Boolean {
        if (array.isEmpty()) return false
        var hasUrl = false
        for (el in array) {
            when (el) {
                is JsonPrimitive -> {
                    val v = el.takeIf { it.isString }?.contentOrNull?.trim().orEmpty()
                    if (v.startsWith("http://", ignoreCase = true) || v.startsWith("https://", ignoreCase = true)) {
                        hasUrl = true
                    } else {
                        return false
                    }
                }
                is JsonObject -> {
                    if ("internalName" in el || "apiVersion" in el || "packageName" in el ||
                        "display_name" in el || "filename" in el || "file" in el ||
                        "script" in el || "supportedTypes" in el || "pluginUrl" in el
                    ) {
                        return false
                    }
                    val u = el.stringField("url")?.trim().orEmpty()
                    if (u.startsWith("http://", ignoreCase = true) || u.startsWith("https://", ignoreCase = true)) {
                        hasUrl = true
                    } else {
                        return false
                    }
                }
                else -> return false
            }
        }
        return hasUrl
    }

    fun expandIconSize(url: String, sizePx: Int = 128): String =
        url.replace("%size%", sizePx.toString())

    fun resolveRepoIconUrl(
        explicitIcon: String?,
        baseUrl: String,
        fallbackSourceUrl: String = baseUrl
    ): String? {
        explicitIcon?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
            return expandIconSize(rewriteGitUrl(resolveRelativeUrl(baseUrl, raw)))
        }
        return deriveGitHostAvatarUrl(baseUrl) ?: deriveGitHostAvatarUrl(fallbackSourceUrl)
    }

    private fun deriveGitHostAvatarUrl(url: String): String? {
        val clean = url.trim().removePrefix("https://").removePrefix("http://")
        if (clean.isBlank() || clean == url.trim()) return null
        val parts = clean.split('/')
        val host = parts.firstOrNull()?.lowercase()?.substringBefore(':') ?: return null
        val owner = when (host) {
            "github.com",
            "raw.githubusercontent.com",
            "gitlab.com",
            "codeberg.org" -> parts.getOrNull(1)?.takeIf { it.isNotBlank() }
            "cdn.jsdelivr.net" -> if (parts.getOrNull(1) == "gh") {
                parts.getOrNull(2)?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            else -> null
        } ?: return null
        return when (host) {
            "github.com", "raw.githubusercontent.com", "cdn.jsdelivr.net" ->
                "https://github.com/$owner.png?size=128"
            "gitlab.com" -> "https://gitlab.com/$owner.png"
            "codeberg.org" -> "https://codeberg.org/$owner.png"
            else -> null
        }
    }

    fun resolveRelativeUrl(baseUrl: String, target: String): String {
        val trimmed = target.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed.replace(" ", "%20")
        }
        val base = baseUrl.substringBeforeLast('/', missingDelimiterValue = baseUrl)
        val cleanTarget = trimmed.removePrefix("./").removePrefix("/")
        return "$base/$cleanTarget".replace(" ", "%20")
    }

    private fun deriveRepoLabel(resolvedUrl: String, fallback: String): String =
        resolvedUrl.substringAfter("://")
            .split('/')
            .getOrNull(2)
            ?.takeIf { it.isNotBlank() }
            ?: fallback

    private fun extractRepoOwner(resolvedUrl: String): String? =
        resolvedUrl.substringAfter("://")
            .split('/')
            .getOrNull(1)
            ?.takeIf { it.isNotBlank() }

    private fun rewriteGitUrl(url: String): String {
        val ghBlob = Regex("^https?://github\\.com/([^/]+)/([^/]+)/(?:blob|raw)/([^/]+)/(.*)$")
        ghBlob.matchEntire(url)?.let { m ->
            return "https://raw.githubusercontent.com/${m.groupValues[1]}/${m.groupValues[2]}/${m.groupValues[3]}/${m.groupValues[4]}"
        }
        val cbSrc = Regex("^https?://codeberg\\.org/([^/]+)/([^/]+)/src/(branch|commit|tag)/([^/]+)(?:/(.*))?$")
        cbSrc.matchEntire(url)?.let { m ->
            val path = m.groupValues[5].trim('/')
            return if (path.isEmpty()) {
                "https://codeberg.org/${m.groupValues[1]}/${m.groupValues[2]}/raw/${m.groupValues[3]}/${m.groupValues[4]}"
            } else {
                "https://codeberg.org/${m.groupValues[1]}/${m.groupValues[2]}/raw/${m.groupValues[3]}/${m.groupValues[4]}/$path"
            }
        }
        return url
    }

    private fun JsonObject.stringField(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonObject.primitiveText(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.stringListField(key: String): List<String> {
        val el = this[key] ?: return emptyList()
        return when (el) {
            is JsonArray -> el.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            is JsonPrimitive -> el.contentOrNull?.let { listOf(it) } ?: emptyList()
            else -> emptyList()
        }
    }

    private fun parseSemverMajorMinor(version: String): Int {
        val parts = version.split('.').mapNotNull { it.filter(Char::isDigit).toIntOrNull() }
        return when {
            parts.size >= 2 -> parts[0] * 100 + parts[1]
            parts.size == 1 -> parts[0]
            else -> 1
        }
    }

    private fun stableId(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
